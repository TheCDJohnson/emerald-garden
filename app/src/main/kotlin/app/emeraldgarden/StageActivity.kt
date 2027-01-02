package app.emeraldgarden

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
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
import app.emeraldgarden.haul.Haul
import app.emeraldgarden.haul.Item
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import kotlin.random.Random
import org.json.JSONObject

/** Plays a stage or a boss of SA2B as Sonic or Shadow in Dolphin, from the disc of the garden, with the items it drops on the other screen. The 2D games have [GameActivity]. */
class StageActivity : TwoScreenActivity(), LevelActions {
    override val prefsName = "stage"
    private val prefs by lazy { getSharedPreferences(prefsName, MODE_PRIVATE) }
    private val main = Handler(Looper.getMainLooper())
    private val config by lazy { App.config(assets) }
    private val journal by lazy { App.journal(this) }
    private val disk = Executors.newSingleThreadExecutor()
    /** Keeps and brings back states of the console, which takes a moment. */
    private val states = Executors.newSingleThreadExecutor()
    private val files by lazy { GardenFiles(this) }
    private lateinit var map: GardenProfile
    private lateinit var game: Game
    private lateinit var act: Act
    private lateinit var guide: StageGuide
    private val focus by lazy { GardenFocus(map, Dolphin.memory) }
    /** Where the garden keeps its graphics, which count here too. The two never run at once. */
    private val shared by lazy { getSharedPreferences("garden", MODE_PRIVATE) }
    private val inOrder by lazy { intent.getBooleanExtra(GameActivity.EXTRA_ORDER, false) }
    private val skipped = ArrayList<String>()
    private val dir by lazy { File(noBackupFilesDir, "stage").apply { mkdirs() } }
    /** The console on the main menu of the game, which saves the way there. */
    private val menuState by lazy { File(dir, "menu.state") }
    private val startState by lazy { File(dir, "start.state") }

    /** The items, for the thread of the game and this one. */
    private val lock = Any()
    private lateinit var haul: Haul
    private val events = ArrayDeque<String>()
    private var level: Kept? = null
    /** What to do on the game's thread once a state is back. */
    private val cameBack = AtomicReference<(() -> Unit)?>()
    /** A state is on its way. Only for the game's thread. */
    private var bringing = false
    @Volatile private var menuKept = false
    @Volatile private var menuAsked = false
    @Volatile private var hasStart = false
    @Volatile private var status: LevelStatus? = null
    @Volatile private var running = false
    private var console: Thread? = null
    private var shown: LevelPhase? = null
    private var quick = false
    private var visible = false
    private var hasSurface = false
    private var busy = false
    private var kept = false
    private var disc: ParcelFileDescriptor? = null
    private var problem: String? = null
    private var panel: LevelPanel? = null
    private var cover: LoadingCover? = null
    private var bar: SlotsView? = null
    private var rateText: TextView? = null
    private val speed = FloatArray(4)
    private var slowest = 1000f
    private var end: EndPage? = null
    private var endSince = 0L
    private var emblems = 0
    private var countdown: Countdown? = null
    private val tick = Runnable { count() }
    private val pad by lazy { App.pad(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DiscIcons.load(this)
        emblems = journal.emblems
        map = GardenProfile(App.asset(assets, GardenActivity.PROFILE))
        game = App.stages(this)
        act = game.profile.acts.firstOrNull { it.key == intent.getStringExtra(GameActivity.EXTRA_ACT) } ?: game.profile.firstAct
        intent.getStringArrayExtra(GameActivity.EXTRA_SKIPPED)?.let(skipped::addAll)
        level = if (inOrder) Kept.read(this, game)?.takeIf { it.act == act.key } else null
        wide = level?.wide ?: wideFor(GameActivity.EXTRA_WIDE)
        // The process may have ended while it brought this one back.
        if (prefs.getBoolean("trying menu", false)) { menuState.delete(); prefs.edit().remove("trying menu").commit() }
        graphics = GardenGraphics.of(shared.getString("graphics", null))
        // Still there when a stage stopped with these graphics: do not let them lock the player out.
        if (prefs.getBoolean("trying graphics", false)) {
            Toast.makeText(this, "The level did not run with the ${graphics!!.preset.title} graphics last time, so it uses Low now.", Toast.LENGTH_LONG).show()
            graphics = graphics!!.with(Preset.LOW).reset()
            shared.edit().putString("graphics", graphics!!.save()).commit()
            prefs.edit().remove("trying graphics").commit()
        }
        journal.levelStarted(act.key)
        guide = StageGuide(map, Dolphin.memory, act, object : LevelEvents {
            override fun enemyDefeated(spawnId: Int) { synchronized(lock) { haul.enemyDefeated(spawnId) } }
            override fun checkpoint() { val safe = synchronized(lock) { haul.checkpoint(); haul.banked }; disk.execute { journal.saveAttempt(act.key, safe) } }
            override fun death() = synchronized(lock) { haul.death() }
        }, { button, down -> Dolphin.setControl(button, if (down) 1f else 0f) }, ::atMenu, ::log)
        guide.invincible = invincible
        haul = Haul(config, Random.Default, journal.attempt(act.key), App.focus(this))
        arrange()
        console = thread(name = "dolphin", block = ::play)
    }

    private fun log(text: String) = synchronized(events) {
        events.addLast("%7.1f  %s".format(if (::guide.isInitialized) guide.fields / 60.0 else 0.0, text))
        if (events.size > 300) events.removeFirst()
    }

    /** Dolphin's host thread, from power-on to the end. */
    private fun play() {
        val reason = runCatching {
            disc = runCatching { contentResolver.openFileDescriptor(App.disc(this)!!, "r") }.getOrNull() ?: return@runCatching "The app can no longer open your SA2B disc file. Choose it again under Settings, Games."
            Dolphin.alertListener = { text -> text.take(200).lineSequence().first().let { log("Dolphin: $it"); problem = it } }
            // Not the garden's: nothing that happens in a stage may reach the player's save. The game makes a new one on an empty card.
            val user = File(dir, "user").apply { mkdirs() }
            val card = File(dir, "card").apply { deleteRecursively(); mkdirs() }
            GardenFiles.gameSettings(user, map.discId, if (wide) map.wideSettings else null)
            Dolphin.init(user.path, files.sysDir().path, card.path, "OGL", wide)
            Dolphin.setScene(map.scene.end, map.scene.shadowMarker)
            Dolphin.draw(graphics!!.look)
            log("graphics: $graphics")
            val name = Dolphin.setDisc(disc!!.fd) ?: return@runCatching "Dolphin cannot read that disc file."
            if (!name.startsWith(map.discId)) return@runCatching "This is $name. The app needs the USA version of Sonic Adventure 2 Battle (${map.discId})."
            Dolphin.fieldListener = ::onField
            running = true
            quick = true
            Dolphin.setFast(true)
            if (Dolphin.run() != 0) "Dolphin could not start the disc. ${problem.orEmpty()}" else null
        }.getOrElse { it.message ?: it.toString() }
        running = false
        if (reason != null) main.post { failed(reason) }
    }

    // ---- on the game's thread ----

    private var version = -1
    private fun onField() {
        cameBack.getAndSet(null)?.let { bringing = false; it() }
        // What the guide did now would be undone without its knowledge.
        if (bringing) return
        val before = guide.phase
        guide.onField()
        Dolphin.setFocus(if (guide.playing && graphics!!.look.blur != Blur.OFF) focus.distance() else 0f)
        if (guide.fields == STATE_FIELDS) bringBack()
        if (guide.hurry != quick) { quick = guide.hurry; Dolphin.setFast(quick) }
        val phase = guide.phase
        if (phase == LevelPhase.PLAYING && before == LevelPhase.STARTING) keepStart()
        if (phase == LevelPhase.CLEARED && before != phase) { val items = synchronized(lock) { haul.finish() }; val rings = guide.rings; cleared(items, rings) }
        val now = synchronized(lock) { haul.version }
        if (phase != before || now != version || guide.fields % STATUS_FIELDS == 0L) {
            version = now
            tell()
        }
    }

    private fun tell() {
        val s = LevelStatus(guide.phase, act, guide.minutes, guide.seconds, guide.rings, guide.lives, 0f, guide.checkpoints, synchronized(lock) { haul.slots }, guide.defeated,
            Timing(0, 1000.0 / 60, 0.0, 0.0, 0.0, 0, 0.0, 0), synchronized(events) { events.toList() })
        status = s
        main.post { onStatus(s) }
    }

    /** The first time, the app keeps the menu for the next stage. */
    private fun atMenu(): Boolean {
        if (menuKept) return true
        if (!menuAsked) {
            menuAsked = true
            states.execute {
                val fresh = File(menuState.path + ".new")
                if (Dolphin.state(fresh.path, false) && fresh.renameTo(menuState)) { prefs.edit().putString("menu", stamp()).commit(); log("kept the menu") }
                menuKept = true
            }
        }
        return false
    }

    /** What a state has to fit. */
    private fun stamp() = App.stageStamp(this, wide)

    private fun keepStart() = states.execute { hasStart = Dolphin.state(startState.path, false); log(if (hasStart) "kept the start" else "could not keep the start") }

    /** The console is on. Goes to where the player left, or at least past the titles of the game. */
    private fun bringBack() {
        val own = level
        bringing = own != null || menuState.exists() && prefs.getString("menu", null) == stamp()
        if (own != null) states.execute {
            val done = Dolphin.state(Kept.console(this, game.profile.game).path, true)
            cameBack.set {
                level = null
                if (done && guide.back(own.said.getJSONObject("guide"))) {
                    synchronized(lock) { haul = Haul(config, Random.Default, own.said.getJSONObject("haul"), App.focus(this)) }
                    log("back in ${act.name}")
                    tell()
                    main.post(::showWhere)
                    keepStart()
                } else log("could not go on with ${act.name}")
            }
        } else if (bringing) states.execute {
            prefs.edit().putBoolean("trying menu", true).commit()
            menuKept = true
            val done = Dolphin.state(menuState.path, true)
            prefs.edit().remove("trying menu").commit()
            cameBack.set { log(if (done) "back on the menu" else "could not go back to the menu") }
        }
    }

    // ---- what happens to the level ----

    private fun cleared(items: List<Item>, rings: Int) = disk.execute {
        val prize = config.special.roll(Random.Default, act.boss)
        val wrong = runCatching { journal.actCleared(act.key, items, rings, prize) }.exceptionOrNull()
        if (wrong == null && inOrder) { App.inOrder(this, game.profile, game.profile.after(act, App.runner(this))); Kept.drop(this, game.profile.game) }
        runOnUiThread { if (wrong != null) failed("Your items and rings could not be saved. Is the device full?", "Not saved") else {
            val had = emblems
            emblems = journal.emblems
            show(EndPages.cleared(this, act, items.size, rings, emblems > had, journal, Reel.of(prize, config.special, SystemClock.uptimeMillis()),
                if (inOrder && act == game.profile.inOrder(App.runner(this)).last()) game.profile.title else null, ::toGarden, ::nextLevel, ::home))
            panel?.tally(emblems, journal.ringTotal)
        } }
    }

    private fun onStatus(s: LevelStatus) {
        if (isDestroyed) return
        val changed = s.phase != shown
        shown = s.phase
        panel?.show(s)
        playable = guide.playing
        one?.ready = guide.playing
        bar?.show(s.slots, animate = !changed && s.phase == LevelPhase.PLAYING)
        Dolphin.speed(speed)
        if (s.phase == LevelPhase.PLAYING && !changed && speed[2] > 0) slowest = minOf(slowest, speed[2])
        if (s.phase == LevelPhase.PLAYING) panel?.speed(speed[2])
        rateText?.text = "%d FPS".format(speed[0].roundToInt())
        if (!changed) return
        if (s.phase != LevelPhase.PLAYING && end == null) closeMenu()
        coverUp()
        resume()
        when (s.phase) {
            LevelPhase.GAME_OVER -> { if (inOrder) Kept.drop(this, game.profile.game); show(EndPages.over(s, listOfNotNull("Try again" to ::retry, another(), "Home screen" to ::home))) }
            LevelPhase.STUCK -> show(EndPage("The level did not start", "Please share the results from the home screen.", listOfNotNull("Back to the home screen" to ::home, another())))
            else -> Unit
        }
        report()
    }

    private fun another() = if (canReroll && others()) "Another level" to ::nextLevel else null
    private fun others() = LevelPicker.left(pool, journal.knockedOut).let { left -> left.isEmpty() || left.any { it.key != act.key } }
    private val games by lazy { App.games(this) }
    private val pool get() = Runner.acts(games.map { it.profile }, App.runner(this))

    private fun coverUp() {
        cover?.show(when (shown) {
            null, LevelPhase.STARTING -> if (level != null) "Back to ${act.name}" else "Loading ${act.name}"
            LevelPhase.CLEARED -> "${act.name} cleared"
            LevelPhase.GAME_OVER -> "Game over"
            LevelPhase.STUCK -> "The level did not start"
            else -> null
        }, working = shown == null || shown == LevelPhase.STARTING, color = act.color)
    }

    /** The player sees for a moment where they are before it goes on. */
    private fun showWhere() {
        busy = true
        resume()
        main.postDelayed({ busy = false; resume() }, 1500)
    }

    private fun show(page: EndPage?) {
        end = page
        endSince = SystemClock.uptimeMillis()
        panel?.end(page)
        if (page != null) openMenu() else closeMenu()
        resume()
        startCountdown()
    }

    private fun startCountdown() {
        main.removeCallbacks(tick)
        countdown = if (end?.countdown == true && visible) Countdown(config.gardenCountdownSeconds, SystemClock.uptimeMillis()) else null
        count()
    }

    private fun count() {
        val c = countdown ?: return
        val now = SystemClock.uptimeMillis()
        panel?.countdown(c.progress(now), c.secondsLeft(now))
        if (c.done(now)) toGarden() else main.postDelayed(tick, 33)
    }

    private fun nextLevel() {
        if (isFinishing) return
        countdown = null
        val next = if (inOrder) App.inOrder(this, game.profile) else LevelPicker.choose(pool, games, journal, config, skipped.also { it.clear() })
        App.change(this, next, emptyList(), inOrder)
        finish()
    }

    override fun reroll() {
        if (isFinishing || !guide.playing) return
        if (!others()) return Toast.makeText(this, "This is the last level on your list. Clear it, and all of them are back.", Toast.LENGTH_LONG).show()
        if (!playing) journal.levelSkipped(act.key)
        skipped += act.key
        App.change(this, LevelPicker.choose(pool, games, journal, config, skipped), skipped)
        finish()
    }

    /** From the start of the stage, with what the last checkpoint kept. */
    private fun retry() {
        if (!hasStart) { App.change(this, act, skipped, inOrder); return finish() }
        show(null)
        cover?.show("Loading ${act.name}", color = act.color)
        states.execute {
            val done = Dolphin.state(startState.path, true)
            cameBack.set {
                if (done && guide.back(null)) { synchronized(lock) { haul.death() }; log("trying again"); tell() }
                else main.post { App.change(this, act, skipped, inOrder); finish() }
            }
            // It stood still at the end of the game, and the rest happens on its thread.
            main.post { busy = false; Dolphin.setPaused(false) }
        }
    }

    private fun toGarden() {
        if (isFinishing) return
        countdown = null
        App.garden(this)
        finish()
    }

    // ---- what the second screen asks for ----

    override val pixels = false
    @Volatile override var graphics: GardenGraphics? = null; private set
    override fun draw(graphics: GardenGraphics) {
        this.graphics = graphics
        log("graphics: $graphics")
        shared.edit().putString("graphics", graphics.save()).commit()
        prefs.edit().putBoolean("trying graphics", true).commit()
        Dolphin.draw(graphics.look)
        slowest = 1000f
        main.removeCallbacks(safe)
        main.postDelayed(safe, 5000)
    }
    /** They count as safe after they have run for a while. */
    private val safe = Runnable { prefs.edit().remove("trying graphics").apply() }
    override var sharp = true
    override var stage = Stage()
    override var fast = false
    override var invincible: Boolean
        get() = prefs.getBoolean("invincible", false)
        set(on) { prefs.edit().putBoolean("invincible", on).apply(); guide.invincible = on }
    override var showRate: Boolean
        get() = prefs.getBoolean("showRate", false)
        set(on) { prefs.edit().putBoolean("showRate", on).apply(); rateText?.visibility = if (on) View.VISIBLE else View.GONE }
    override var touch: Boolean by ::touching
    override fun lockItem(slot: Int) { synchronized(lock) { haul.lock(slot) }; if (running) tellNow() }
    /** The game may stand still under the panel. */
    private fun tellNow() { status?.let { s -> onStatus(LevelStatus(s.phase, s.act, s.minutes, s.seconds, s.rings, s.lives, s.progress, s.checkpoints, synchronized(lock) { haul.slots }, s.defeated, s.timing, s.events).also { status = it }) } }
    override val canReroll get() = !inOrder && journal.lastCleared != null
    override val playing get() = guide.playing && status?.let { it.minutes * 60 + it.seconds >= config.playedAfterSeconds || it.slots.any { s -> !s.banked } } == true
    override var swapScreens: (() -> Unit)? = null
    override var resume: (() -> Unit)? = null
    override val keeps get() = inOrder
    override fun home() { countdown = null; quit() }
    override fun quit() { keep(); kept = true; finish() }

    /** Keeps the level as it is, for "Resume game". */
    private fun keep() {
        if (!inOrder || kept || !running || !guide.playing) return
        Dolphin.setPaused(true)
        val name = game.profile.game
        val fresh = File(Kept.console(this, name).path + ".new")
        val said = JSONObject().put("act", act.key).put("guide", guide.toJson()).put("haul", synchronized(lock) { haul.toJson() }).put("version", Kept.VERSION).put("profile", game.profile.id)
            .put("size", 0).put("wide", wide).put("fast", false).put("name", act.name).put("stamp", stamp())
        runCatching {
            check(states.submit<Boolean> { Dolphin.state(fresh.path, false) }.get()) { "no state" }
            Kept.drop(this, name)
            check(fresh.renameTo(Kept.console(this, name))) { "no room" }
            Kept(said, ByteArray(0)).write(this, name)
        }.onFailure { log("could not keep the level: ${it.message}"); Toast.makeText(this, "Your place in the level could not be saved. Is the device full?", Toast.LENGTH_LONG).show() }
    }

    override fun panel(context: Context, canSwap: Boolean): LevelPanel {
        swapScreens = if (canSwap) ::swap else null
        resume = if (canSwap) null else ::closeMenu
        return LevelPanel(context, config.slots, this).also { p -> panel = p; p.tally(emblems, journal.ringTotal); status?.let(p::show); end?.let { page -> p.end(page); main.post { if (end != null) openMenu() } } }
    }

    override fun cover(context: Context): View = FrameLayout(context).apply {
        val gap = Ui.dp(context, 10)
        rateText = Ui.text(context, "", 15f, Ui.accent, true).apply { setShadowLayer(4f, 1f, 1f, Color.BLACK); visibility = if (showRate) View.VISIBLE else View.GONE }.also {
            addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply { setMargins(gap, gap, gap, gap) })
        }
        addView(LoadingCover(context).also { cover = it; coverUp() })
    }

    override fun bar(context: Context) = SlotsView(context, config.slots, bar = true, onSlot = null).also { it.alpha = 0.9f; bar = it; status?.let { s -> it.show(s.slots, animate = false) } }

    private fun report() {
        val s = status ?: return
        Report.write(this, "dolphin, OpenGL", (if (wide) "16:9" else "4:3") + "\n${DiscIcons.state(this)}\n${IntArray(4).also(Dolphin::graphicsWork).let { "Graphics: $graphics\nGraphics work: ${it[0]} samples, ${it[1]} scenes, ${it[2]} blurred, ${it[3]} shadows" }}\nSlowest: " + if (slowest < 1000f) "%.1f%% of full speed".format(slowest) else "not measured", game.rom, game.profile, invincible, s)
    }

    // ---- the picture ----

    override fun onSurface(surface: Surface?) {
        hasSurface = surface != null
        Dolphin.setSurface(surface)
        resume()
    }

    /** The game runs while the player can see it and nothing of ours lies over it. */
    private fun resume() {
        if (!running) return
        val over = end != null || menuOpen || busy || shown.let { it != null && it != LevelPhase.STARTING && it != LevelPhase.PLAYING }
        Dolphin.setPaused(!(visible && hasSurface && !over))
    }

    override fun onMenu(open: Boolean) {
        letGo()
        resume()
    }

    override fun onStart() {
        super.onStart()
        visible = true
        if (!DiscIcons.ready) DiscIcons.load(this)
        resume()
        startCountdown()
    }

    /** While the picture is still there, which Dolphin needs for this. */
    override fun onPause() {
        super.onPause()
        keep()
    }

    override fun onResume() {
        super.onResume()
        resume()
    }

    override fun onHidden() {
        visible = false
        countdown = null
        letGo()
        if (running && !isFinishing) Dolphin.setPaused(true)
        report()
        if (isFinishing) {
            prefs.edit().remove("trying graphics").commit()
            // It puts its own things away. The process ends after this.
            if (running) { Dolphin.stop(); console?.join(3000) }
            disk.shutdown(); disk.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS)
        }
    }

    // ---- controls, as in the garden ----

    override val inGarden = true
    override val menu get() = panel
    private var fingers = Touched()

    private fun letGo() { for (control in 0..15) Dolphin.setControl(control, 0f) }

    /** Start opens the app's own panel. The game's pause menu could leave the stage. */
    private fun pause() = if (one != null) openMenu() else menu?.flipOptions()

    override fun onTouched(touched: Touched) {
        val old = fingers
        fingers = touched
        if (TouchKey.START in touched.keys && TouchKey.START !in old.keys) { pause(); return }
        if (!guide.playing) return
        for ((key, control) in listOf(TouchKey.A to 0, TouchKey.B to 1, TouchKey.X to 2, TouchKey.Y to 3)) if ((key in touched.keys) != (key in old.keys)) Dolphin.setControl(control, if (key in touched.keys) 1f else 0f)
        if (touched.x != old.x) Dolphin.setControl(14, touched.x)
        if (touched.y != old.y) Dolphin.setControl(15, -touched.y)
        if (touched.turn != old.turn) turn(touched.turn, 0f, 0f)
    }

    /** The game turns its camera with the two shoulder buttons. The right stick does the same. */
    private fun turn(stick: Float, left: Float, right: Float) {
        Dolphin.setControl(12, maxOf(left, if (stick < -0.3f) 1f else 0f))
        Dolphin.setControl(13, maxOf(right, if (stick > 0.3f) 1f else 0f))
    }

    override fun dispatchKeyEvent(sent: KeyEvent): Boolean {
        val event = pad.fix(sent)
        if (end == null && select(event)) return true
        val down = event.action == KeyEvent.ACTION_DOWN
        val control = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_Z -> 0
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_X -> 1
            KeyEvent.KEYCODE_BUTTON_X -> 2
            KeyEvent.KEYCODE_BUTTON_Y -> 3
            KeyEvent.KEYCODE_BUTTON_R1 -> 4
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_ENTER -> START
            KeyEvent.KEYCODE_DPAD_UP -> 6
            KeyEvent.KEYCODE_DPAD_DOWN -> 7
            KeyEvent.KEYCODE_DPAD_LEFT -> 8
            KeyEvent.KEYCODE_DPAD_RIGHT -> 9
            KeyEvent.KEYCODE_BUTTON_L2 -> 10
            KeyEvent.KEYCODE_BUTTON_R2 -> 11
            KeyEvent.KEYCODE_BACK -> { if (!down && !event.isCanceled) back(mayClose = end == null); return true }
            else -> return super.dispatchKeyEvent(event)
        }
        end?.let { page ->
            val waited = SystemClock.uptimeMillis() - endSince > END_WAIT_MS
            if (menuOpen && control != 1) return if (down && !waited) true else menuKey(event)
            if (down && event.repeatCount == 0 && waited) page.choices.getOrNull(if (control == 0) 0 else if (control == 1) 1 else -1)?.second?.invoke()
            return true
        }
        if (menuOpen) { if (control == START) { if (down && event.repeatCount == 0) closeMenu(); return true }; return menuKey(event) }
        if (control == START) { if (down && event.repeatCount == 0 && guide.playing) pause(); return true }
        if (event.repeatCount == 0 && (guide.playing || !down)) Dolphin.setControl(control, if (down) 1f else 0f)
        // The D-pad walks too, for a keyboard. The game itself has no use for it in a stage.
        if (event.repeatCount == 0 && (guide.playing || !down)) when (control) {
            6 -> Dolphin.setControl(15, if (down) 1f else 0f)
            7 -> Dolphin.setControl(15, if (down) -1f else 0f)
            8 -> Dolphin.setControl(14, if (down) -1f else 0f)
            9 -> Dolphin.setControl(14, if (down) 1f else 0f)
        }
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
        if (menuOpen) return super.dispatchGenericMotionEvent(event)
        if (!guide.playing) return true
        val x = event.getAxisValue(MotionEvent.AXIS_HAT_X).takeIf { it != 0f } ?: event.getAxisValue(MotionEvent.AXIS_X)
        val y = event.getAxisValue(MotionEvent.AXIS_HAT_Y).takeIf { it != 0f } ?: event.getAxisValue(MotionEvent.AXIS_Y)
        Dolphin.setControl(14, x)
        Dolphin.setControl(15, -y)
        turn(event.getAxisValue(MotionEvent.AXIS_Z), maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)), maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS)))
        return true
    }

    private companion object {
        /** When the console has started and can take a state. */
        const val STATE_FIELDS = 90L
        const val STATUS_FIELDS = 15L
        const val END_WAIT_MS = 800L
        const val START = 5
    }
}
