package app.emeraldgarden

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import app.emeraldgarden.haul.HaulConfig
import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.Snapshot
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import kotlin.random.Random

/** Plays an act in one of the two cores for the 2D games, with the items it drops on the other screen, and offers the garden after it. */
class GameActivity : TwoScreenActivity(), LevelActions, EngineListener {
    override val prefsName = "game"
    private val prefs by lazy { getSharedPreferences(prefsName, MODE_PRIVATE) }
    private val journal by lazy { App.journal(this) }
    /** Writes the journal in order, away from the thread that has to keep the game's time. */
    private val disk = Executors.newSingleThreadExecutor()
    private lateinit var config: HaulConfig
    private var games: List<Game> = emptyList()
    private val acts get() = games.flatMap { it.profile.acts }
    /** The acts a random level comes from. */
    private val pool get() = Runner.acts(games.map { it.profile }, App.runner(this))
    /** The one that runs. The core plays only one per process. */
    private var game: Game? = null
    private var engine: Engine? = null
    private var panel: LevelPanel? = null
    private var cover: LoadingCover? = null
    private var bar: SlotsView? = null
    /** The act whose items are in it. */
    private var barAct: String? = null
    private var status: LevelStatus? = null
    private var end: EndPage? = null
    private var endSince = 0L
    private var emblems = 0
    private var picture = "4:3"
    private var rate = "original"
    /** Whether this process has the faster processor. */
    private var started = true
    private var rateText: TextView? = null
    private var rateSince = 0L
    private var rateCount = 0
    private val countRate = Runnable { rate() }
    private var reported = 0L
    private val main = Handler(Looper.getMainLooper())
    private var countdown: Countdown? = null
    private val tick = Runnable { count() }
    private var hidden = true
    /** The picture needs a new surface once the level goes on. */
    private var renew = false
    /** The acts the player turned down since the last one they played. */
    private val skipped = ArrayList<String>()
    private var keys = 0
    private var stick = 0
    private var glass = 0
    private val pad by lazy { App.pad(this) }
    /** The player takes the levels of the game one after the other. */
    private val inOrder by lazy { intent.getBooleanExtra(EXTRA_ORDER, false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DiscIcons.load(this)
        config = App.config(assets)
        emblems = journal.emblems
        games = App.games(this)
        if (games.isEmpty()) { arrange(); return failed("Add your game file again on the home screen.") }
        intent.getStringArrayExtra(EXTRA_SKIPPED)?.let(skipped::addAll)
        val level = if (inOrder) games.firstOrNull { g -> g.profile.acts.any { it.key == intent.getStringExtra(EXTRA_ACT) } }?.let { Kept.read(this, it) } else null
        val act = level?.let { l -> acts.first { it.key == l.act } } ?: chosen() ?: pick()
        val g = games.first { act in it.profile.acts }.also { game = it }
        val p = g.profile
        val file = widen(g, level?.wide ?: wideFor(EXTRA_WIDE))
        rate = intent.getStringExtra(EXTRA_RATE) ?: "original"
        // Every game so far makes 60 pictures a second by itself, so only 120 asks for something.
        smooth = rate == "120"
        started = level?.fast ?: App.fast(this)
        draw(stage)
        arrange()
        Crash.watch(this)
        val dir = Crash.coreFolder(this)
        val library = File(applicationInfo.nativeLibraryDir, "lib${core(p)}_core.so").path
        val advance = p.advance
        engine = Engine(p, config, this, { Core.open(library, file.path, dir.path, Core.ram, Core.times, if (advance != null) IntArray(WidePicture.NUMBERS) else p.wide?.numbers, wide, smooth, started, advance?.lines ?: p.disc?.list(wide)) }, ::onStatus, ::failed).also {
            it.invincible = invincible
            it.runner = App.runner(this)
            it.focus = App.focus(this)
            it.start(act, journal.attempt(act.key), level)
        }
    }

    /** Sets [wide], and gives the game file to play: a changed copy in the cache, unless the game needs no change. */
    private fun widen(g: Game, asked: Boolean): File {
        val change = g.profile.wide
        if (g.profile.advance != null) { wide = asked; narrow = 3f / 2; picture = if (wide) "16:9" else "3:2"; return g.file }
        if (g.profile.disc != null) { wide = asked && change != null; picture = if (wide) "16:9" else "4:3"; return g.file }
        if (!asked && change?.alwaysChanges != true) return g.file
        if (change == null) { picture = "4:3, the only one this game has so far"; return g.file }
        val copy = File(cacheDir, "wide.md")
        val problem = runCatching { copy.writeBytes(change.apply(g.rom.bytes, asked)) }.exceptionOrNull()
        wide = asked && problem == null
        picture = if (wide) "16:9" else if (problem == null) "4:3" else "4:3, because of ${problem.message}"
        return if (problem == null) copy else g.file
    }

    /** The act picked on the home screen, which offers only open ones, or the one [pick] gave before the game had to change. */
    private fun chosen(): Act? = acts.firstOrNull { it.key == intent.getStringExtra(EXTRA_ACT) }?.also { journal.levelStarted(it.key) }

    /** Chooses the next act and notes it as played. */
    private fun pick(): Act {
        if (inOrder) game?.profile?.let { p -> return App.inOrder(this, p).also { journal.levelStarted(it.key) } }
        if (LevelPicker.left(pool, journal.knockedOut).isEmpty()) journal.newRound(pool.map { it.key })
        return LevelPicker.next(pool, games.first().profile.firstAct, journal.lastCleared != null, journal.knockedOut, journal.recent, config.levelsBeforeRepeat, skipped).also { journal.levelStarted(it.key) }
    }

    /** True when the list has a level to do besides [act]. */
    private fun others(act: Act) = LevelPicker.left(pool, journal.knockedOut).let { left -> left.isEmpty() || left.any { it.key != act.key } }

    /** Goes on with [act] through [here], or with another process when it is from another game. */
    private fun goTo(act: Act, here: (Act) -> Unit) {
        if (act in (game ?: return).profile.acts) return here(act)
        App.change(this, act, skipped)
        finish()
    }

    override fun onSurface(surface: Surface?) = Core.surface(surface)

    override fun cover(context: Context): View = FrameLayout(context).apply {
        val gap = Ui.dp(context, 10)
        rateText = Ui.text(context, "", 15f, Ui.accent, true).apply { setShadowLayer(4f, 1f, 1f, Color.BLACK) }.also {
            addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply { setMargins(gap, gap, gap, gap) })
        }
        addView(LoadingCover(context).also { cover = it; coverUp() })
        showRate()
    }

    /** On one screen the items lie along the bottom of the game. */
    override fun bar(context: Context) = SlotsView(context, config.slots, bar = true, onSlot = null).also { it.alpha = 0.9f; bar = it; barAct = null; status?.let(::fillBar) }
    private fun fillBar(s: LevelStatus) {
        bar?.show(s.slots, animate = s.act.key == barAct && s.phase == LevelPhase.PLAYING)
        barAct = s.act.key
    }

    private fun showRate() {
        rateText?.visibility = if (showRate) View.VISIBLE else View.GONE
        rateSince = 0
        main.removeCallbacks(countRate)
        if (showRate && !hidden) rate()
    }

    /** Counts the new pictures on the screen. One in which the game had not moved on is not new. */
    private fun rate() {
        val now = SystemClock.uptimeMillis()
        val count = runCatching { Core.shown() }.getOrDefault(0) - (engine?.behind ?: 0) * if (smooth) 2 else 1
        if (rateSince != 0L) rateText?.text = "%d FPS".format(((count - rateCount) * 1000.0 / (now - rateSince)).roundToInt().coerceAtLeast(0))
        rateSince = now
        rateCount = count
        main.postDelayed(countRate, 1000)
    }

    private fun coverUp() {
        val s = status
        cover?.show(when (s?.phase) {
            null -> "Loading"
            LevelPhase.STARTING -> "Loading ${s.act.name}"
            LevelPhase.PLAYING -> null
            LevelPhase.CLEARED -> "${s.act.name} cleared"
            LevelPhase.GAME_OVER -> "Game over"
            LevelPhase.STUCK -> "The level did not start"
            LevelPhase.BROKEN -> "${game?.profile?.title} stopped working"
        }, working = s == null || s.phase == LevelPhase.STARTING, color = s?.act?.color)
    }

    override fun panel(context: Context, canSwap: Boolean): LevelPanel {
        swapScreens = if (canSwap) ::swap else null
        resume = if (canSwap) null else ::closeMenu
        return LevelPanel(context, config.slots, this).also { p -> panel = p; p.tally(emblems, journal.ringTotal); status?.let(p::show); end?.let { page -> p.end(page); main.post { if (end != null) openMenu() } } }
    }

    // ---- what the engine says ----

    override fun checkpoint(act: Act, kept: Snapshot) { disk.execute { journal.saveAttempt(act.key, kept) } }

    /** The page with the garden button comes only once everything is on the disk, the machine's prize too. */
    override fun cleared(act: Act, items: List<Item>, rings: Int) = disk.execute {
        val prize = config.special.roll(Random.Default, act.boss)
        val problem = runCatching { journal.actCleared(act.key, items, rings, prize) }.exceptionOrNull()
        if (problem == null && inOrder) game?.profile?.let { p -> App.inOrder(this, p, p.after(act, App.runner(this))); Kept.drop(this, p.game) }
        runOnUiThread { if (problem != null) failed("Your items and rings could not be saved. Is the device full?", "Not saved") else {
            val had = emblems
            emblems = journal.emblems
            show(clearedPage(items.size, rings, emblems > had, Reel.of(prize, config.special, SystemClock.uptimeMillis())))
            panel?.tally(emblems, journal.ringTotal)
        } }
    }

    private fun onStatus(s: LevelStatus) {
        val changed = s.phase != status?.phase
        status = s
        panel?.show(s)
        playable = s.phase == LevelPhase.PLAYING
        one?.ready = s.phase == LevelPhase.PLAYING
        fillBar(s)
        if (changed && s.phase != LevelPhase.PLAYING && end == null) closeMenu()
        if (!changed) {
            // The report has to be there when the process ends without a word.
            if (SystemClock.uptimeMillis() - reported > REPORT_EVERY_MS) report()
            return
        }
        coverUp()
        when (s.phase) {
            LevelPhase.GAME_OVER -> { if (inOrder) game?.let { Kept.drop(this, it.profile.game) }; show(gameOverPage(s)) }
            LevelPhase.STUCK -> show(EndPage("The level did not start", "Please share the results from the home screen.", listOf("Back to the home screen" to ::home)))
            LevelPhase.BROKEN -> show(brokenPage(s))
            else -> Unit
        }
        report()
    }

    private fun clearedPage(count: Int, rings: Int, emblem: Boolean, reel: Reel): EndPage {
        val name = status?.act?.name.orEmpty()
        val waiting = journal.pending.size
        val last = game?.profile?.let { p -> inOrder && status?.act == p.inOrder(App.runner(this)).last() } == true
        val next = (if (last) "Start over" else "Next level") to ::nextLevel
        val home = "Home screen" to ::home
        val allRings = journal.rings
        val found = "You got " + listOfNotNull(App.haul(count, rings).ifEmpty { null }, if (emblem) "an emblem for clearing it" else null).joinToString(", and ").ifEmpty { "nothing this time" } + "." +
            (if (last) " That was the last level of ${game?.profile?.title}!" else "") + if (status?.act?.boss == true) " After a boss, eggs come up more often." else ""
        return if (App.disc(this) == null)
            EndPage("$name cleared", "$found To take it all to the garden, add your SA2B disc on the home screen. Everything waits for you.", listOf(next, home), reel = reel)
        else EndPage("$name cleared", found + if (waiting > count || allRings > rings) " With the levels before: ${App.haul(waiting, allRings)}." else "",
            listOf("Go to the Chao Garden" to ::toGarden, next, home), countdown = true, reel = reel)
    }

    private fun gameOverPage(s: LevelStatus) = EndPage(
        "Game over", if (s.slots.isEmpty()) "No items were safe." else "The items from your last checkpoint are safe for your next try at this act.",
        listOfNotNull("Try again" to ::retry, if (canReroll && others(s.act)) "Another level" to ::nextLevel else null, "Home screen" to ::home),
    )

    private fun brokenPage(s: LevelStatus) = EndPage(
        "${game?.profile?.title} stopped working", "The game crashed, not you. The items from your last checkpoint are safe for your next try. Please share the level results from the home screen.",
        listOfNotNull("Try again" to ::retry, if (canReroll && others(s.act)) "Another level" to ::nextLevel else null, "Home screen" to ::home),
    )

    private fun show(page: EndPage?) {
        end = page
        endSince = SystemClock.uptimeMillis()
        panel?.end(page)
        if (page != null) openMenu() else closeMenu()
        startCountdown()
    }

    /** With one screen the panel lies over the game, so the level waits. */
    private val waits get() = menuOpen && end == null
    override fun onMenu(open: Boolean) {
        keys = 0
        stick = 0
        engine?.buttons = 0
        if (!open && renew) { renew = false; view?.renew() }
        if (!hidden) engine?.running = !waits
    }

    /** Starts from the top whenever the page comes up or the player comes back to the app. */
    private fun startCountdown() {
        main.removeCallbacks(tick)
        countdown = if (end?.countdown == true && !hidden) Countdown(config.gardenCountdownSeconds, SystemClock.uptimeMillis()) else null
        count()
    }

    private fun count() {
        val c = countdown ?: return
        val now = SystemClock.uptimeMillis()
        panel?.countdown(c.progress(now), c.secondsLeft(now))
        if (c.done(now)) toGarden() else main.postDelayed(tick, 33)
    }

    private fun nextLevel() {
        show(null)
        skipped.clear()
        goTo(pick()) { engine?.next(it, journal.attempt(it.key)) }
    }

    /** The very first playthrough has its fixed level. */
    override val canReroll get() = !inOrder && journal.lastCleared != null
    /** True once the current act is more than a glance, so giving it up should not happen by accident. */
    override val playing get() = status?.let { it.phase == LevelPhase.PLAYING && (it.minutes * 60 + it.seconds >= config.playedAfterSeconds || it.slots.any { s -> !s.banked }) } == true

    override fun reroll() {
        val s = status ?: return
        if (s.phase != LevelPhase.PLAYING) return
        if (!others(s.act)) return Toast.makeText(this, "This is the last level on your list. Clear it, and all of them are back.", Toast.LENGTH_LONG).show()
        if (!playing) journal.levelSkipped(s.act.key)
        skipped += s.act.key
        closeMenu()
        goTo(pick()) { engine?.reroll(it, journal.attempt(it.key)) }
    }

    private fun retry() { show(null); engine?.retry() }

    private fun toGarden() {
        if (isFinishing) return
        countdown = null
        engine?.running = false
        App.garden(this)
        finish()
    }

    // ---- what the second screen asks for ----

    override var invincible: Boolean
        get() = prefs.getBoolean("invincible", false)
        set(on) { prefs.edit().putBoolean("invincible", on).apply(); engine?.invincible = on }
    override var showRate: Boolean
        get() = prefs.getBoolean("showRate", false)
        set(on) { prefs.edit().putBoolean("showRate", on).apply(); showRate() }
    override var fast: Boolean
        get() = App.fast(this)
        set(on) { App.prefs(this).edit().putBoolean("fast", on).apply() }
    override var touch: Boolean by ::touching
    override var stage: Stage
        get() = App.stage(this)
        set(new) { App.stage(this, new); redraw() }
    override var sharp: Boolean
        get() = App.sharp(this)
        set(on) { App.sharp(this, on); redraw() }
    private fun redraw() { if (draw(stage)) { if (waits) renew = true else view?.renew() } }
    private fun draw(s: Stage) = Core.effects(sharp, s.on, s.blur, s.depth, s.shadows, s.light)
    override fun lockItem(slot: Int) { engine?.lock(slot) }
    override var swapScreens: (() -> Unit)? = null
    override var resume: (() -> Unit)? = null
    override val keeps get() = inOrder
    override fun home() { countdown = null; quit() }
    /** The home screen comes up before this one is over, and has to find the level there. */
    override fun quit() { engine?.running = false; keep(); kept = true; finish() }
    private var kept = false

    /** Keeps the level as it is, for "Resume game". Over once the level is. */
    private fun keep() {
        val g = game ?: return
        if (!inOrder || status == null) return
        val (said, state) = engine?.keep() ?: return
        said.put("version", Kept.VERSION).put("profile", g.profile.id).put("size", g.rom.bytes.size).put("wide", wide).put("fast", started)
            .put("name", acts.first { it.key == said.getString("act") }.name)
        runCatching { Kept(said, state).write(this, g.profile.game) }.onFailure { Toast.makeText(this, "Your place in the level could not be saved. Is the device full?", Toast.LENGTH_LONG).show() }
    }

    private fun report() {
        val s = status ?: return
        val g = game ?: return
        reported = SystemClock.uptimeMillis()
        Report.write(this, core(g.profile), picture + (if (smooth) Report.smoothness(runCatching { Core.smoothness() }.getOrNull()) else ", frame rate: $rate") + "\n${DiscIcons.state(this)}\nPixels: ${if (sharp) "sharp" else "smooth"}\n2.5D look: $stage${runCatching { Core.effectsProblem() }.getOrNull()?.let { ", not possible here: $it" } ?: ""}" + "\nNo slowdown: ${if (started) "on" else "off"}; the game fell behind in ${engine?.behind ?: 0} frames", g.rom, g.profile, invincible, s)
    }

    override fun onStart() {
        super.onStart()
        // They may have come from the disc only now.
        if (!DiscIcons.ready) DiscIcons.load(this)
        engine?.running = !waits
        hidden = false
        Crash.running(this, true)
        showRate()
        startCountdown()
    }

    override fun onHidden() {
        hidden = true
        Crash.running(this, false)
        main.removeCallbacks(countRate)
        countdown = null
        engine?.running = false
        keys = 0
        stick = 0
        engine?.buttons = 0
        if (!kept) keep()
        report()
        // The process may end right after this, so let the journal finish first.
        if (isFinishing) { disk.shutdown(); disk.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS) }
    }

    // ---- controls ----

    private fun press() { engine?.buttons = keys or stick or glass }

    override val inGarden = false
    override val threeButtons get() = game?.profile?.advance != null
    override fun onTouched(touched: Touched) {
        glass = (if (TouchKey.JUMP in touched.keys) PAD_SOUTH else 0) or (if (TouchKey.ATTACK in touched.keys) PAD_EAST else 0) or (if (TouchKey.TRICK in touched.keys) PAD_R else 0) or
            (if (TouchKey.START in touched.keys) PAD_START else 0) or
            (if (touched.left) PAD_LEFT else 0) or (if (touched.right) PAD_RIGHT else 0) or (if (touched.up) PAD_UP else 0) or (if (touched.down) PAD_DOWN else 0)
        press()
    }

    override val menu get() = panel

    override fun dispatchKeyEvent(sent: KeyEvent): Boolean {
        val event = pad.fix(sent)
        if (end == null && select(event)) return true
        val bit = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_Z -> PAD_SOUTH
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_X -> PAD_EAST
            KeyEvent.KEYCODE_BUTTON_X -> PAD_WEST
            KeyEvent.KEYCODE_BUTTON_Y -> PAD_NORTH
            KeyEvent.KEYCODE_BUTTON_L1 -> PAD_L
            KeyEvent.KEYCODE_BUTTON_R1 -> PAD_R
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_ENTER -> PAD_START
            KeyEvent.KEYCODE_DPAD_UP -> PAD_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> PAD_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> PAD_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> PAD_RIGHT
            KeyEvent.KEYCODE_BACK -> { if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) back(mayClose = end == null); return true }
            else -> return super.dispatchKeyEvent(event)
        }
        end?.let { page ->
            // A jump button pressed at the last moment must not choose anything.
            val choice = when (bit) { PAD_SOUTH -> 0; PAD_EAST -> 1; else -> -1 }
            val waited = SystemClock.uptimeMillis() - endSince > END_WAIT_MS
            // On one screen A takes what the player selected, which is the first choice until they move.
            if (menuOpen && bit != PAD_EAST) return if (event.action == KeyEvent.ACTION_DOWN && !waited) true else menuKey(event)
            val fresh = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && waited
            if (fresh) page.choices.getOrNull(choice)?.second?.invoke()
            keys = 0
            engine?.buttons = 0
            return true
        }
        if (menuOpen) return menuKey(event)
        keys = if (event.action == KeyEvent.ACTION_DOWN) keys or bit else keys and bit.inv()
        press()
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
        if (menuOpen) return super.dispatchGenericMotionEvent(event)
        val x = event.getAxisValue(MotionEvent.AXIS_HAT_X).takeIf { it != 0f } ?: event.getAxisValue(MotionEvent.AXIS_X)
        val y = event.getAxisValue(MotionEvent.AXIS_HAT_Y).takeIf { it != 0f } ?: event.getAxisValue(MotionEvent.AXIS_Y)
        stick = (if (x < -0.5f) PAD_LEFT else 0) or (if (x > 0.5f) PAD_RIGHT else 0) or (if (y < -0.5f) PAD_UP else 0) or (if (y > 0.5f) PAD_DOWN else 0)
        press()
        return true
    }

    companion object {
        /** Show the picture 16:9. Without it, what fits the screen. */
        const val EXTRA_WIDE = "wide"
        /** The frame rate, as in [App.rate]. */
        const val EXTRA_RATE = "rate"
        /** The key of the act to start with. Without it, a random one. */
        const val EXTRA_ACT = "act"
        /** The game's other acts come after it, one after the other. */
        const val EXTRA_ORDER = "order"
        /** The acts the player turned down just before. */
        const val EXTRA_SKIPPED = "skipped"
        private fun core(p: Profile) = if (p.advance != null) "advance" else "blastem"
        private const val END_WAIT_MS = 800L
        private const val REPORT_EVERY_MS = 3000L

        // Bits are libretro's joypad button numbers.
        private const val PAD_SOUTH = 1 shl 0
        private const val PAD_WEST = 1 shl 1
        private const val PAD_START = 1 shl 3
        private const val PAD_UP = 1 shl 4
        private const val PAD_DOWN = 1 shl 5
        private const val PAD_LEFT = 1 shl 6
        private const val PAD_RIGHT = 1 shl 7
        private const val PAD_EAST = 1 shl 8
        private const val PAD_NORTH = 1 shl 9
        private const val PAD_L = 1 shl 10
        private const val PAD_R = 1 shl 11
    }
}
