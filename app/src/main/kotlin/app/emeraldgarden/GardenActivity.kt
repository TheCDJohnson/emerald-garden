package app.emeraldgarden

import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.widget.Toast
import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.RingPurse
import app.emeraldgarden.haul.RingSlip
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/** Runs the user's SA2B disc in Dolphin and takes the player straight to the Chao Garden. */
class GardenActivity : TwoScreenActivity(), GardenActions {
    override val prefsName = "garden"
    private val main = Handler(Looper.getMainLooper())
    private val files by lazy { GardenFiles(this) }
    private val events = CopyOnWriteArrayList<String>()
    private lateinit var profile: GardenProfile
    private val config by lazy { App.config(assets) }
    private lateinit var guide: GardenGuide
    private val journal by lazy { App.journal(this) }
    private var items = emptyList<Item>()
    private var special = emptyList<Item>()
    private var rings = 0
    private var ringsBefore = 0
    private val slip by lazy { RingSlip(journal) }
    private var purse: RingPurse? = null
    private var tinyOwed = 0
    private lateinit var reader: ChaoReader
    private lateinit var camera: GardenCamera
    @Volatile private var chao: ChaoList? = null
    private var chaoCount = -1
    /** A chao and its new name, for the game's thread to write. */
    private val newName = AtomicReference<Pair<String, String>?>()
    private var heldOne = false
    private lateinit var jukebox: Jukebox
    private val care = AtomicReference<Care?>()
    /** The chao whose animal parts go, or empty for all. */
    private val undress = AtomicReference<String?>()
    @Volatile private var over = Overlay.APP
    override var overlay: Overlay
        get() = over
        set(new) {
            over = new
            choices.edit().putString("overlay", new.name).apply()
            log("over the garden: ${new.name.lowercase()}")
            if (new != Overlay.APP) glass?.prompt(null)
            showHeld()
            showCorner()
        }
    override val traits get() = config.traits.keys.toList()
    override var dropsFor: String?
        get() = App.focus(this)
        set(new) = App.focus(this, new)
    private val pad by lazy { App.pad(this) }
    /** Only this process reads and writes them. */
    private val choices by lazy { getSharedPreferences(prefsName, MODE_PRIVATE) }
    override var chosenHero = Hero.SONIC; private set
    override val hero get() = guide.hero
    override val song get() = jukebox.want
    @Volatile override var graphics = GardenGraphics(); private set
    private lateinit var focus: GardenFocus
    @Volatile private var lastSharp = 0f
    /** Open the garden again after this visit, as another character. */
    private var comeBack = false
    private var sent = Hero.SONIC
    private var disc: ParcelFileDescriptor? = null
    private var discName = ""
    private var panel: GardenPanel? = null
    private var status: GardenStatus? = null
    private var cover: LoadingCover? = null
    /** Our own windows over the garden, and the last look of it without the game's. */
    @Volatile private var glass: GardenGlass? = null
    private var picture: android.graphics.Bitmap? = null
    /** The player paused. Dolphin stands still, and the game knows nothing of it. */
    private var paused = false
    /** Sonic walks in the lobby or a garden, for the thread of the screens. */
    @Volatile private var roams = false
    /** Between the player's wish to save and the start of it. */
    private var ending = false
    private var stickY = 0
    private var corner: Tally? = null
    private var cards: HeldCards? = null
    private lateinit var box: HeldBox
    private lateinit var prompt: ActionPrompt
    /** The word that shows now. */
    @Volatile private var word: String? = null
    private val cartridge by lazy { TinyCartridge.of(this) }
    @Volatile private var plugged = false
    private var tinyOut = false
    private fun tryTiny(on: Boolean) { choices.edit().putBoolean("trying tiny", on).commit() }
    private var linked = false
    private var tinyView: TinyView? = null
    /** The views that show the tiny garden now. */
    private var tinyViews = emptyList<TinyView>()
    private val tinyPictures by lazy { List(3) { Tiny.picture() } }
    private var tinyShown = 0
    private var tinyCount = 0
    private var tinyLeft = 0
    private var tinyPad = 0
    private var tinyGlass = 0
    private var tinyTouch = Tiny.NO_TOUCH
    /** The record of the chao whose stats the game would show, for Sonic holds it or gives it something. The app's cards stand in for them. */
    @Volatile private var showing = 0
    private val emblems by lazy { journal.emblems }
    private var shownProblem: String? = null
    private var problem: String? = null
    private val clock = ChaoClock()
    private lateinit var growing: ChaoGrowth
    @Volatile private var rules: Rules? = null
    /** What the chao have not taken yet, or null when that is not known. */
    @Volatile private var leftovers: List<Item>? = null
    private val firstLives = java.util.concurrent.ConcurrentHashMap<String, Chao>()
    private var visible = false
    private var hasSurface = false
    private var started = 0L
    private var gardenAfter: Float? = null
    private var fast = false
    private var running = false
    private var quitting = false
    private var cardFiles = 0
    private var before = emptyMap<String, String>()
    private val now = FloatArray(4)
    private val gardenSpeeds = ArrayList<Float>()
    /** The loudest sound in the garden, 0 to 1, or -1 without a sound output. */
    private var loudest = -1f
    private var hatX = 0f
    private var hatY = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DiscIcons.load(this)
        profile = GardenProfile(assets.open(PROFILE).bufferedReader().readText())
        // A visit that ended in a crash is settled first, so nothing is delivered twice.
        journal.visitEnded(files.mark())
        items = journal.pending
        special = journal.special
        rings = journal.rings
        ringsBefore = journal.ringTotal
        chosenHero = Hero.of(choices.getString("hero", null))
        // Still there when the last visit ended before Chao World: do not let one character lock the player out.
        val tried = choices.getString("trying", null) == chosenHero.id
        sent = if (tried) Hero.SONIC else chosenHero
        if (tried) {
            log("${chosenHero.title} did not arrive last time")
            Toast.makeText(this, "The garden did not open with ${chosenHero.title} last time, so Sonic goes. Choose ${chosenHero.title} again to try again.", Toast.LENGTH_LONG).show()
            chosenHero = Hero.SONIC
        }
        choices.edit().putString("hero", chosenHero.id).putString("trying", sent.id.takeIf { profile.cast.create(sent) != null }).commit()
        over = Overlay.of(choices.getString("overlay", null))
        graphics = GardenGraphics.of(choices.getString("graphics", null))
        // Still there when the garden stopped with these graphics: do not let them lock the player out.
        if (choices.getBoolean("trying graphics", false)) {
            log("the garden stopped with graphics $graphics")
            Toast.makeText(this, "The garden did not run with the ${graphics.preset.title} graphics last time, so it uses Low now.", Toast.LENGTH_LONG).show()
            graphics = graphics.with(Preset.LOW).reset()
        }
        choices.edit().putString("graphics", graphics.save()).putBoolean("trying graphics", graphics.look != Preset.LOW.own).commit()
        // The same for the tiny garden, which then stays out for one visit.
        if (choices.getBoolean("trying tiny", false)) {
            log("the garden stopped with the tiny garden in")
            Toast.makeText(this, "The garden stopped last time with the tiny garden in it, so it stays out for this visit.", Toast.LENGTH_LONG).show()
            tinyOut = true
            tryTiny(false)
        }
        guide = GardenGuide(profile, Dolphin.memory, items.map(profile::kind), special.map(profile.bought::item), rings,
            { journal.ringsHandedOver(it, files.mark()) }, { count, places, back -> journal.itemsHandedOver(count, files.mark(), places.map(special::get), back.mapNotNull(profile.itemOf::get)) },
            { button, down -> Dolphin.setControl(button, if (down) 1f else 0f) }, config.maxRings, sent, log = ::log)
        reader = ChaoReader(profile, Dolphin.memory)
        growing = ChaoGrowth(profile, Dolphin.memory, reader)
        growing.times = choices.getInt("growth", 1).takeIf { it in ChaoGrowth.CHOICES } ?: 1
        box = HeldBox(profile, Dolphin.memory, reader, ::log)
        prompt = ActionPrompt(profile, Dolphin.memory, ::log)
        focus = GardenFocus(profile, Dolphin.memory)
        camera = GardenCamera(profile, Dolphin.memory, config.camera, ::log)
        jukebox = Jukebox(profile.music, Dolphin.memory, ::log)
        jukebox.want = choices.getInt("song", -1).takeIf { it >= 0 }
        wide = wideFor(EXTRA_WIDE)
        arrange()
        thread(name = "dolphin", block = ::play)
    }

    private fun log(text: String) {
        events.add("%6.1f  %s".format(if (started == 0L) 0f else (SystemClock.elapsedRealtime() - started) / 1000f, text))
    }

    /** Dolphin's host thread, from power-on to the end. */
    private fun play() {
        val reason = runCatching {
            // Android takes the permission back when the file is moved, replaced or deleted.
            disc = runCatching { contentResolver.openFileDescriptor(intent.data!!, "r") }.getOrNull()
                ?: return@runCatching "The app can no longer open your disc file. Go back and choose it again."
            Dolphin.alertListener = { text -> text.take(200).lineSequence().first().let { log("Dolphin: $it"); problem = it } }
            files.backUp()
            files.gameSettings(profile.discId, if (wide) profile.wideSettings else null)
            Dolphin.init(files.userDir.path, files.sysDir().path, files.card().path, "OGL", wide)
            Dolphin.setScene(profile.scene.end, profile.scene.shadowMarker)
            Dolphin.draw(graphics.look)
            discName = Dolphin.setDisc(disc!!.fd) ?: return@runCatching "Dolphin cannot read that disc file."
            if (!discName.startsWith(profile.discId)) return@runCatching "This is $discName. The app needs the USA version of Sonic Adventure 2 Battle (${profile.discId})."
            cardFiles = files.stamps().size
            Dolphin.fieldListener = {
                val before = guide.phase
                guide.onField()
                roams = guide.walking && !guide.locked
                camera.onField(guide.walking)
                jukebox.onField(guide.walking)
                val sharpAt = if (guide.walking && graphics.look.blur != Blur.OFF) focus.distance() else 0f
                if (sharpAt > 0f) lastSharp = sharpAt
                Dolphin.setFocus(sharpAt)
                care.getAndSet(null)?.let(::careForAll)
                undress.getAndSet(null)?.let(::removeParts)
                newName.getAndSet(null)?.let { (id, name) -> nameChao(id, name) }
                if (guide.phase == GardenPhase.CHAO_WORLD && guide.fields % CHAO_FIELDS == 0L) readChao()
                val free = guide.phase == GardenPhase.CHAO_WORLD && guide.walking
                val shows = if (free) box.onField(ours = over != Overlay.GAME && cards != null && chao?.known == true) else 0
                if (shows != showing) { showing = shows; if (shows != 0) readChao(); main.post(::showHeld) }
                else if (showing != 0 && guide.fields % LIVE_FIELDS == 0L) watchChao()
                prompt.onField(ours = free && over != Overlay.GAME && glass != null)
                val says = if (over == Overlay.APP) prompt.word else null
                if (says != word) { word = says; main.post { glass?.prompt(word) } }
                if (guide.phase == GardenPhase.CHAO_WORLD && plugged) shareRings()
                if (guide.phase != before) main.post(::arrived)
                // Before the game can draw its menu. Dolphin writes the memory card out as it stops.
                if (guide.phase == GardenPhase.LEFT) Dolphin.stop()
            }
            started = SystemClock.elapsedRealtime()
            running = true
            fast = true
            Dolphin.setFast(true)
            main.post(::tick)
            if (Dolphin.run() != 0) "Dolphin could not start the disc. ${problem.orEmpty()}" else null
        }.getOrElse { it.message ?: it.toString() }
        running = false
        if (plugged) tryTiny(false)
        // Dolphin came back in one piece, so the character did no harm.
        choices.edit().remove("trying").remove("trying graphics").commit()
        main.post { if (reason != null) failed(reason) else closed() }
    }

    /** On the game's thread, twice a second. */
    private fun readChao() {
        if (growing.update()) log("children grow ${growing.times}x")
        val area = guide.area
        val now = reader.read(area, clock.minutes(rules), showing)
        clock.update(now, guide.fields, guide.walking)
        if (rules == null) rules = reader.rules?.also { log("chao rules $it") }
        if (guide.handedOver) reader.leftovers().let { if (it == null && leftovers != null) log("cannot read what is left in the gardens"); leftovers = it }
        for (one in now.all) firstLives.putIfAbsent(one.id, one)
        if (now.known && now.all.size != chaoCount) { chaoCount = now.all.size; log("chao $chaoCount") }
        if (!now.known && chao?.known != false) log("the chao are not where the profile says")
        if (now.held != null && showing == 0 && !heldOne) { heldOne = true; log("${guide.hero.title} holds one of the chao") }
        chao = now
    }

    /** On the game's thread. While a card shows a chao, what it takes shows at once. */
    private fun watchChao() {
        val news = reader.read(guide.area, clock.minutes(rules), showing)
        if (!news.known || news.all == chao?.all && news.held == chao?.held) return
        chao = news
        main.post { showHeld(); panel?.watch(news) }
    }

    override fun rename(id: String, name: String) = newName.set(id to name)

    /** On the game's thread, between two of its frames. The game saves the name with everything else. */
    private fun nameChao(id: String, name: String) {
        val done = guide.phase == GardenPhase.CHAO_WORLD && !guide.saving && reader.rename(id, name)
        log(if (done) "a chao got a new name" else "a chao could not get its new name")
        if (done) readChao()
        main.post { if (done) refresh() else Toast.makeText(this, "The name did not change. Pick the chao up and try again.", Toast.LENGTH_LONG).show() }
    }

    override fun care(care: Care) {
        if (paused) panel?.cared("The garden is paused. Continue first.", false)
        else if (running && guide.phase == GardenPhase.CHAO_WORLD) this.care.set(care) else panel?.cared("Wait until the garden is open.", false)
    }

    override fun undress(id: String) {
        if (paused) panel?.cared("The garden is paused. Continue first.", false)
        else if (running && guide.phase == GardenPhase.CHAO_WORLD) undress.set(id) else panel?.cared("Wait until the garden is open.", false)
    }

    /** On the game's thread, between two of its frames. */
    private fun removeParts(id: String) {
        val here = guide.walking && !guide.saving
        val done = if (here) reader.removeParts(id) else null
        log("animal parts of ${if (id.isEmpty()) "all" else "one"}: ${done ?: if (here) "the chao are not where the profile says" else "not in a garden"}")
        val text = when {
            !here -> "Not now. Close the game's menu and go to the lobby or a garden first."
            done == null -> "The app could not find the parts, so it changed nothing. Please share the results."
            done == 0 -> "No animal parts to remove."
            else -> (if (done == 1) "The parts of one chao are" else "The parts of $done chao are") + " off. You see it the next time you come into the garden: go to the lobby and back."
        }
        main.post { panel?.cared(text, here && done != null) }
    }

    /** On the game's thread, between two of its frames. */
    private fun careForAll(care: Care) {
        val here = guide.walking
        val done = if (!here) null else if (care == Care.HUNGRY) reader.makeHungry() else reader.wake()
        log("$care: ${done ?: if (here) "the chao are not where the profile says" else "not in a garden"}")
        val text = when {
            !here -> "Not now. Close the game's menu and go to the lobby or a garden first."
            done == null -> "The app could not find your chao, so it changed nothing. Please share the results."
            done == 0 -> "You have no hatched chao yet."
            else -> (if (done == 1) "Your chao is " else "All $done chao are ") + if (care == Care.HUNGRY) "very hungry now." else "rested now."
        }
        main.post { panel?.cared(text, here && done != null) }
    }

    override val growth get() = growing.times
    override fun grow(times: Int) {
        growing.times = times
        choices.edit().putInt("growth", times).apply()
    }

    override fun play(song: Int?) {
        jukebox.want = song
        choices.edit().putInt("song", song ?: -1).apply()
    }

    override fun draw(graphics: GardenGraphics) {
        this.graphics = graphics
        log("graphics: $graphics")
        choices.edit().putString("graphics", graphics.save()).putBoolean("trying graphics", true).commit()
        Dolphin.draw(graphics.look)
        settle()
    }

    /** The graphics count as safe after they have run for a while. */
    private fun settle() {
        main.removeCallbacks(safe)
        main.postDelayed(safe, 5000)
    }
    private val safe = Runnable { choices.edit().remove("trying graphics").apply() }

    override fun choose(hero: Hero) {
        chosenHero = hero
        choices.edit().putString("hero", hero.id).remove("trying").commit()
    }

    override fun changeNow() { comeBack = true; end() }

    override val tiny: TinyDoor? by lazy { object : TinyDoor {
        override val closed get() = if (cartridge == null) "The Tiny Chao Garden is on Sonic Advance. Add your copy under Settings, Games." else if (tinyOut) "The tiny garden stays out for this visit. It is back on the next one." else null
        override fun open(views: List<TinyView>) {
            // Both gardens run together.
            goOnPlaying()
            for (v in views) {
                v.say("Opening the tiny garden")
                v.onInput = { keys, touch -> tinyGlass = keys; tinyTouch = touch; tinyInput() }
            }
            tinyViews = views + listOfNotNull(tinyView)
            tinyShown = 0
        }
        override fun close() {
            tinyViews = listOfNotNull(tinyView)
            tinyPad = 0
            tinyGlass = 0
            tinyTouch = Tiny.NO_TOUCH
            if (plugged) { tinyInput(); Dolphin.tinySave() }
        }
    } }
    private fun tinyInput() { if (plugged) Dolphin.tinyKeys(tinyGlass or tinyPad, tinyTouch) }

    /** Once the player can walk. The game looks for a Game Boy Advance all the time in the garden. */
    private fun plugTiny() {
        val c = cartridge ?: return
        if (plugged || tinyOut) return
        plugged = true
        tryTiny(true)
        Dolphin.tinyStart(c.rom.path, c.save.path, c.game.numbers)
        log("tiny garden in port 2")
        android.view.Choreographer.getInstance().postFrameCallback(::drawTiny)
    }

    /** On the game's thread, once per field: one purse for the game, the tiny garden and the app. */
    private fun shareRings() {
        gameRings() ?: return
        val now = Dolphin.memory.i32(profile.ringTotal)
        val p = purse ?: RingPurse(now, config.maxRings).also { purse = it; Dolphin.tinyPurse(it.tiny, !journal.tinyJoined) }
        val won = Dolphin.tinyRings(tinyOwed).takeIf { it != Tiny.NOT_YET }
        slip.turn(won)
        val refused = p.refused
        tinyOwed = p.turn(now, won ?: 0, Dolphin.tinyLinked())
        if (won != null && won != 0) log("$won rings in the tiny garden, ${p.game} now")
        if (p.refused != refused) log("a chao brought its ${now - p.game} rings along, which are the same ones")
        if (p.game != now) Dolphin.memory.write(profile.ringTotal, p.game, 4)
    }

    /** Takes over each new picture while somebody sees it. */
    private fun drawTiny(@Suppress("UNUSED_PARAMETER") time: Long) {
        if (isDestroyed || !running) return
        // It has saved by now, and goes on out of sight for the link.
        val left = Dolphin.tinyLeft()
        if (left != tinyLeft) { tinyLeft = left; log("save and exit in the tiny garden"); panel?.leaveTiny() }
        val seen = tinyViews.filter { it.isShown }
        if (seen.isNotEmpty()) {
            val picture = tinyPictures[tinyCount % 3]
            val n = Dolphin.tinyPicture(picture)
            if (n != 0 && n != tinyShown) { tinyShown = n; tinyCount++; seen.forEach { it.show(picture) } }
        }
        android.view.Choreographer.getInstance().postFrameCallback(::drawTiny)
    }

    private fun followLink() {
        val on = plugged && running && Dolphin.tinyLinked()
        if (on != linked) { linked = on; if (on) tryTiny(true); log(if (on) "tiny garden linked" else "tiny garden let go"); panel?.link(on) }
        one?.showTiny = on && guide.phase == GardenPhase.CHAO_WORLD
    }

    override fun tinyCorner(context: Context): View? = if (cartridge == null) null else TinyView(context, false).also { tinyView = it; tinyViews = listOf(it) }

    private fun arrived() {
        if (guide.phase == GardenPhase.CHAO_WORLD) {
            plugTiny()
            choices.edit().remove("trying").commit()
            settle()
            if (guide.hero != sent) Toast.makeText(this, "${sent.title} could not come to Chao World, so ${guide.hero.title} went. Please share the results.", Toast.LENGTH_LONG).show()
        }
        refresh()
    }

    /** Dolphin has stopped and the memory card is on the disk. */
    private fun closed() {
        main.removeCallbacksAndMessages(null)
        refresh()
        slip.flush()
        journal.visitEnded(files.mark(), guide.stock, gameRings())
        report()
        val saved = status?.onDisk == true
        when {
            quitting -> goOn()
            saved -> {
                Toast.makeText(applicationContext, "Your garden is saved", Toast.LENGTH_SHORT).show()
                goOn()
            }
            !guide.visited -> failed("The game could not load or make a save. Try again, or choose your own save files under Settings, Games. Your items are still in the app.")
            else -> failed("The game left Chao World, but the app did not see the save reach the memory card. Please share the results.", "The garden closed")
        }
    }

    /** Back to the main menu, which waits below, or into the garden again as another character. */
    private fun goOn() {
        if (isFinishing) return
        if (quitting) choices.edit().remove("trying").remove("trying graphics").commit()
        if (comeBack) App.gardenAgain(this, chosenHero)
        finish()
    }

    override var swapScreens: (() -> Unit)? = null
    override var resume: (() -> Unit)? = null
    override fun corner(context: Context) = Ui.slab(context) { addView(Tally(context).also { corner = it }) }

    override fun held(context: Context) = HeldCards(context).also { cards = it }
    private fun showCorner() { one?.showCorner = over == Overlay.APP && guide.phase == GardenPhase.CHAO_WORLD }
    private fun showHeld() { cards?.run { wear(guide.hero); show(chao, over == Overlay.APP && showing != 0 && !guide.saving) } }

    // ---- our own pause menu and saving window ----

    private fun pause() {
        if (paused || ending || !running || !guide.mayPause) return
        paused = true
        onMenu(true)
        // The tiny garden saves in between two of its pictures.
        if (plugged) { Dolphin.tinySave(); SystemClock.sleep(60) }
        Dolphin.setPaused(true)
        slip.flush()
        log("paused")
        picture = null
        showGlass()
        // Behind the menu, in case the screen comes back without the game's picture.
        view?.copy { if (paused) { picture = it; showGlass() } }
        refresh()
    }

    private fun unpause() {
        if (!paused) return
        paused = false
        stickY = 0
        showGlass()
        resume()
    }

    /** Out of the pause menu and into the garden, whose old picture is of no use then. */
    private fun goOnPlaying() { if (paused) { picture = null; unpause() } }

    private fun choose(choice: GardenGlass.Choice) = when {
        !paused -> Unit
        choice == GardenGlass.Choice.CONTINUE -> { goOnPlaying(); refresh() }
        guide.inRace -> { guide.leaveRace(); unpause(); refresh() }
        else -> quit()
    }

    private fun showGlass() {
        val g = glass ?: return
        g.wear(guide.hero)
        when {
            guide.saving || ending -> g.busy(picture, if (comeBack) "Changing character" else "Saving your garden", "Keep the app open for a moment.", true)
            guide.leavingRace -> g.busy(picture, "Leaving the race", "Back to the lobby.", true)
            guide.phase == GardenPhase.LEFT && picture != null -> g.busy(picture, if (guide.saved) "Your garden is saved" else "Closing", if (comeBack) "The garden opens again in a moment." else "Back to the main menu.", false)
            paused -> g.menu(picture, guide.inRace)
            else -> g.clear()
        }
    }

    /** What the buttons do in the pause menu. */
    private fun pauseKey(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) return true
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> glass?.move(false)
            KeyEvent.KEYCODE_DPAD_DOWN -> glass?.move(true)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_Z -> glass?.let { choose(it.at) }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK -> choose(GardenGlass.Choice.CONTINUE)
        }
        return true
    }

    private fun pauseStick(event: MotionEvent) {
        val y = event.getAxisValue(MotionEvent.AXIS_Y) + event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val now = if (y > 0.6f) 1 else if (y < -0.6f) -1 else if (y > -0.3f && y < 0.3f) 0 else stickY
        if (now != stickY) { stickY = now; if (now != 0) glass?.move(now > 0) }
    }

    /** Lets go of everything the player held. The garden goes on, because saving and the chao need the game. */
    override fun onMenu(open: Boolean) {
        if (!open) return
        for (control in 0..15) Dolphin.setControl(control, 0f)
        camera.turn = 0f
        camera.tilt = 0f
        hatX = 0f
        hatY = 0f
    }
    override fun shareResults() = share(report())
    override fun quit() { comeBack = false; end() }

    override val quitHint get() = if (guide.phase == GardenPhase.CHAO_WORLD) "Press back again to save and quit" else super.quitHint

    /** From the garden the game saves first, and then the app closes by itself. Before that there is nothing to save. */
    private fun end() {
        if (!running || guide.phase != GardenPhase.CHAO_WORLD) return quitNow()
        if (ending || guide.saving) return
        ending = true
        closeMenu()
        val go = { shot: android.graphics.Bitmap? ->
            if (ending) {
                ending = false
                if (shot != null) picture = shot
                guide.saveAndLeave()
                unpause()
                refresh()
            }
        }
        // Saving never waits for the picture for long.
        main.postDelayed({ go(null) }, 700)
        // First the garden as it looks now, which then covers the game's own windows.
        if (paused && picture != null) go(null) else { picture = null; view?.copy(go) ?: go(null) }
        showGlass()
    }

    /** Stops Dolphin properly, so a save it is still holding reaches the disk. */
    private fun quitNow() {
        if (quitting || !running) return goOn()
        quitting = true
        unpause()
        Dolphin.stop()
        main.postDelayed(::goOn, 5000)
    }

    private fun tick() {
        refresh()
        main.postDelayed(::tick, 500)
    }

    /** Twice a second and at each new phase: speed, progress, and whether the save reached the disk. */
    private fun refresh() {
        if (isDestroyed) return
        Dolphin.speed(now)
        val phase = guide.phase
        val hurry = guide.hurry
        if (hurry != fast) { fast = hurry; Dolphin.setFast(hurry) }
        if (phase == GardenPhase.CHAO_WORLD) {
            loudest = maxOf(loudest, now[3])
            if (gardenAfter == null) gardenAfter = (SystemClock.elapsedRealtime() - started) / 1000f
            else if (visible && !paused) gardenSpeeds.add(now[2])
        }
        val stamps = files.stamps()
        if (phase == GardenPhase.CHAO_WORLD && status?.phase != phase) before = stamps
        val onDisk = guide.saved && !running && stamps != before
        if (onDisk && status?.onDisk != true) log("the save is on disk")
        status = GardenStatus(phase, now[0], now[2], if (guide.handedOver) leftovers.orEmpty() else items + special, !guide.handedOver, chao, listOfNotNull(itemsText(), specialText(), ringsText()).joinToString("\n"), minOf(gameRings() ?: ringsBefore, config.maxRings), guide.saving, guide.saved, onDisk, problem, events.toList(), !quitting && problem == null && guide.loading).also { panel?.show(it) }
        followLink()
        cover?.show(coverText())
        corner?.show(emblems, status!!.rings)
        showHeld()
        showGlass()
        playable = !paused && !status!!.loading && !guide.saving && phase != GardenPhase.LEFT
        one?.run { ready = !paused && !guide.saving && !status!!.loading && phase != GardenPhase.LEFT; showCorner() }
        guide.saveProblem?.let { if (it !== shownProblem) { shownProblem = it; picture = null; askToQuit(it) } }
    }

    /** The words over the game picture, or null to show the game: in Chao World, or when the game needs the player. */
    private fun coverText() = when {
        guide.phase == GardenPhase.LEFT && picture != null -> null
        guide.phase == GardenPhase.LEFT -> if (guide.saved) "Your garden is saved" else "Closing"
        guide.loading -> if (guide.phase == GardenPhase.MAKING_SAVE) guide.phase.text else "Opening your garden"
        else -> null
    }

    private fun itemsText(): String? {
        val waiting = items.size - guide.delivered
        return when {
            items.isEmpty() -> null
            guide.floorUnknown -> "The app could not check the garden floor, so your ${count(items.size)} stayed safe in the app. Please share the results."
            guide.delivered > 0 -> "${hero.title} brought: " + items.take(guide.delivered).joinToString { ItemArt.name(it).lowercase() } + "." +
                (if (guide.tookBack > 0) "\nTo make room, ${count(guide.tookBack)} from the ground went back into your haul for next time." else "") +
                if (waiting > 0) "\nThe gardens hold ${profile.floorCount} on the ground. ${count(waiting)} will come next time." else ""
            guide.handedOver -> "The garden floor is full. Your ${count(items.size)} will come next time."
            guide.phase == GardenPhase.CHAO_WORLD -> "Pick a garden. Your ${count(items.size)} will drop in the first one you enter."
            else -> "${hero.title} is bringing ${count(items.size)}"
        }
    }

    private fun specialText(): String? {
        if (special.isEmpty()) return null
        val names = { list: List<Item> -> list.joinToString { ItemArt.name(it).lowercase() } }
        if (!guide.handedOver) return "Special items for the first garden you enter: ${names(special)}"
        val brought = guide.deliveredSpecial.map(special::get)
        val waiting = special.filterIndexed { i, _ -> i !in guide.deliveredSpecial }
        return listOfNotNull(
            if (brought.isEmpty()) null else "Special items for you: ${names(brought)}.",
            if (waiting.isEmpty()) null else "No room for them now, so they wait for a later visit: ${names(waiting)}.",
        ).joinToString("\n")
    }

    /** The game's own total, once Sonic is in Chao World and if it is where the profile says. */
    private fun gameRings() = guide.ringTotal.takeIf { guide.ringsKnown && it in 0..profile.ringMax }

    private fun ringsText() = when {
        !guide.ringsKnown -> if (rings > 0) "Bringing ${App.haul(0, rings)}" else null
        guide.ringTotal !in 0..profile.ringMax -> "The app could not find the game's ring total, so your rings stayed safe in the app. Please share the results."
        else -> (if (guide.deliveredRings > 0) "You brought ${App.haul(0, guide.deliveredRings)}. " else "") + "Rings to spend at the black market: %,d".format(guide.ringTotal)
    }

    private fun count(n: Int) = if (n == 1) "1 item" else "$n items"

    private fun askToQuit(problem: String) {
        if (isFinishing) return
        AlertDialog.Builder(this).setTitle("Your garden is not saved").setMessage(problem)
            .setPositiveButton("Keep playing") { _, _ -> comeBack = false }.setNegativeButton("Quit without saving") { _, _ -> quitNow() }.show()
    }

    override fun cover(context: Context): View = android.widget.FrameLayout(context).apply {
        // With one screen, held() replaces these cards.
        val held = HeldCards(context).also { cards = it }
        addView(GardenGlass(context, if (wide) 16f / 9 else narrow, held.stats, ::choose).also { glass = it; showGlass() })
        addView(LoadingCover(context).also { cover = it; it.with(chosenHero).show(coverText()) })
    }

    private fun report(): String? {
        val s = status ?: return null
        // The first two seconds still average in the hurry before.
        val speeds = gardenSpeeds.drop(4).sorted()
        return Report.writeGarden(this, buildString {
            appendLine("Garden in Dolphin, OpenGL")
            appendLine("Picture: ${if (wide) "16:9" else "4:3"}")
            appendLine("Disc: $discName")
            appendLine("Profile: ${profile.id}")
            appendLine(DiscIcons.state(this@GardenActivity))
            appendLine("Character: ${hero.title}, chosen ${chosenHero.title}")
            appendLine("Graphics: $graphics")
            appendLine(IntArray(4).also(Dolphin::graphicsWork).let { "Graphics work: ${it[0]} samples, ${it[1]} scenes, ${it[2]} blurred, ${it[3]} shadows, sharp at %.1f".format(lastSharp) })
            appendLine("Chao time: ${clock.ticks} ticks in ${clock.fields} fields, %.2f minutes for one older, children grow ${growing.times}x".format(clock.minutes(rules)))
            chao?.all?.filter { it.life != null }?.forEachIndexed { i, one ->
                val a = firstLives[one.id]?.life
                val b = one.life!!
                appendLine("Chao ${i + 1}: ${b.stage.name.lowercase()}, place ${one.place}, age ${a?.age} to ${b.age}, ticks ${a?.ticks} to ${b.ticks}, stage %.1f%% to %.1f%%, ${b.left} left".format((a?.progress ?: 0f) * 100, b.progress * 100))
            }
            appendLine("Song: ${song?.let { "$it, ${Songs.title(it)}" } ?: "the garden's own"}")
            appendLine("Memory card: $cardFiles files at the start")
            appendLine("Items: ${items.size} waiting at the start, ${guide.delivered} given to the game, ${guide.stock} still carried, ${journal.pending.size} waiting now")
            appendLine("Special items: ${special.joinToString().ifEmpty { "none" }} waiting at the start, ${guide.deliveredSpecial.size} given to the game, ${journal.special.size} waiting now")
            appendLine("Rings: $rings waiting at the start, ${guide.deliveredRings} added, game total ${guide.ringTotal}, ${journal.rings} waiting now")
            appendLine()
            appendLine("Phase: ${s.phase}")
            appendLine("Time to Chao World: ${gardenAfter?.let { "%.1f s".format(it) } ?: "not reached"}")
            appendLine("Garden speed: " + if (speeds.isEmpty()) "not measured" else
                "mean %.1f%%, lowest %.1f%%, slowest tenth under %.1f%% (%d samples)".format(speeds.average(), speeds.first(), speeds[speeds.size / 10], speeds.size))
            appendLine("Sound: " + if (loudest < 0) "no output" else "loudest %.3f of 1".format(loudest))
            appendLine("Saved: ${s.saved}, on disk: ${s.onDisk}")
            appendLine("Events, in seconds:")
            events.forEach { appendLine(it) }
        })
    }

    override fun panel(context: Context, canSwap: Boolean): GardenPanel {
        swapScreens = if (canSwap) ::swap else null
        resume = if (canSwap) null else ::closeMenu
        return GardenPanel(context, journal.emblems, this).also { p -> panel = p; status?.let(p::show) }
    }

    override fun onSurface(surface: Surface?) {
        hasSurface = surface != null
        Dolphin.setSurface(surface)
        resume()
    }

    override fun onStart() {
        super.onStart()
        visible = true
        resume()
    }

    /** Dolphin cannot draw without a surface, so both have to be back. */
    private fun resume() { if (visible && hasSurface && !paused) Dolphin.setPaused(false) }

    override fun onHidden() {
        visible = false
        camera.turn = 0f
        camera.tilt = 0f
        report()
        // The tiny garden saves in between two of its pictures, so the game has to go on for a moment.
        if (plugged && running) { Dolphin.tinySave(); SystemClock.sleep(60) }
        Dolphin.setPaused(true)
        slip.flush()
        // Android may end the app from here on, which is no crash.
        if (plugged) tryTiny(false)
    }

    // ---- controls ----

    override var touch: Boolean by ::touching
    override val inGarden = true
    private var fingers = Touched()

    /** Only passes on what changed, so a gamepad keeps working beside it. */
    override fun onTouched(touched: Touched) {
        val old = fingers
        if (TouchKey.START in touched.keys && TouchKey.START !in old.keys && over != Overlay.GAME && guide.mayPause) return pause()
        val new = if (guide.locked) Touched() else touched
        fingers = new
        for ((key, control) in listOf(TouchKey.A to 0, TouchKey.B to 1, TouchKey.X to 2, TouchKey.Y to 3, TouchKey.START to 5))
            if ((key in new.keys) != (key in old.keys)) Dolphin.setControl(control, if (key in new.keys) 1f else 0f)
        if (new.x != old.x) Dolphin.setControl(14, new.x)
        if (new.y != old.y) Dolphin.setControl(15, -new.y)
        if (new.turn != old.turn) camera.turn = new.turn
        if (new.tilt != old.tilt) camera.tilt = -new.tilt
    }

    override val menu get() = panel

    /** The keys that are down and went to the panel on the second screen. */
    private val panelKeys = HashSet<Int>()
    private val letGo = Runnable { panel?.letGo() }

    /**
     * With two screens the D-pad moves through the panel. While something is selected there, A chooses and B goes back. The left stick, another button or a
     * few seconds without a press give everything back to Sonic. True when [event] was for the panel. In the game's own menus and races the game keeps the D-pad.
     */
    private fun panelKey(event: KeyEvent): Boolean {
        val p = panel ?: return false
        val code = event.keyCode
        if (event.action != KeyEvent.ACTION_DOWN) {
            if (!panelKeys.remove(code)) return false
            if (tinyPad and Tiny.key(code) != 0) { tinyPad = tinyPad and Tiny.key(code).inv(); tinyInput() }
            return true
        }
        val way = WAYS[code]
        if (event.repeatCount > 0) {
            if (code !in panelKeys) return false
            if (way != null && !p.inTiny) { p.move(way); stay() }
            return true
        }
        if (one != null || paused || ending) return false
        if (!roams || way == null && !(p.steered && (code == KeyEvent.KEYCODE_BUTTON_A || code == KeyEvent.KEYCODE_BUTTON_B))) {
            if (code != KeyEvent.KEYCODE_BACK) p.letGo()
            return false
        }
        panelKeys += code
        stay()
        if (p.inTiny) {
            if (!p.steered) p.move(way!!)
            tinyPad = tinyPad or Tiny.key(code)
            tinyInput()
        } else if (way != null) p.move(way)
        else if (code == KeyEvent.KEYCODE_BUTTON_A) p.choose()
        else if (!p.back()) p.letGo()
        return true
    }

    private fun stay() { main.removeCallbacks(letGo); main.postDelayed(letGo, STEER_MS) }

    /** One direction of a D-pad that comes as a stick. It has no repeats of its own. */
    private fun hat(on: Boolean, was: Boolean, control: Int, code: Int) {
        if (on == was) return
        val mine = panelKey(KeyEvent(if (on) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code))
        if (!mine) Dolphin.setControl(control, if (on) 1f else 0f)
        main.removeCallbacks(hatAgain)
        if (mine && on) { hatCode = code; main.postDelayed(hatAgain, 400) }
    }
    private var hatCode = 0
    private val hatAgain: Runnable = object : Runnable {
        override fun run() { if (hatCode in panelKeys) { panelKey(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, hatCode, 1)); main.postDelayed(this, 130) } }
    }

    override fun dispatchKeyEvent(sent: KeyEvent): Boolean {
        val event = pad.fix(sent)
        if (select(event)) return true
        if (panelKey(event)) return true
        if (paused && !menuOpen) return pauseKey(event)
        if (!menuOpen && over != Overlay.GAME && guide.mayPause && (event.keyCode == KeyEvent.KEYCODE_BUTTON_START || event.keyCode == KeyEvent.KEYCODE_ENTER)) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) pause()
            return true
        }
        val control = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_Z -> 0
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_X -> 1
            KeyEvent.KEYCODE_BUTTON_X -> 2
            KeyEvent.KEYCODE_BUTTON_Y -> 3
            KeyEvent.KEYCODE_BUTTON_R1 -> 4
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_ENTER -> 5
            KeyEvent.KEYCODE_DPAD_UP -> 6
            KeyEvent.KEYCODE_DPAD_DOWN -> 7
            KeyEvent.KEYCODE_DPAD_LEFT -> 8
            KeyEvent.KEYCODE_DPAD_RIGHT -> 9
            KeyEvent.KEYCODE_BUTTON_L2 -> 10
            KeyEvent.KEYCODE_BUTTON_R2 -> 11
            KeyEvent.KEYCODE_BACK -> { if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) back(); return true }
            else -> return super.dispatchKeyEvent(event)
        }
        val tinyKey = if (menuOpen && panel?.inTiny == true) Tiny.key(event.keyCode) else 0
        if (tinyKey != 0) { tinyPad = if (event.action == KeyEvent.ACTION_DOWN) tinyPad or tinyKey else tinyPad and tinyKey.inv(); tinyInput(); return true }
        if (menuOpen) return menuKey(event)
        // Letting go always gets through, so no button stays down.
        if (event.repeatCount == 0 && (!guide.locked || event.action != KeyEvent.ACTION_DOWN)) Dolphin.setControl(control, if (event.action == KeyEvent.ACTION_DOWN) 1f else 0f)
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
        if (menuOpen && panel?.inTiny == true) { tinyStick(event)?.let { tinyPad = tinyPad and (Tiny.LEFT or Tiny.RIGHT or Tiny.UP or Tiny.DOWN).inv() or it; tinyInput() }; return true }
        if (menuOpen) return super.dispatchGenericMotionEvent(event)
        if (paused) { pauseStick(event); return true }
        val axis = { which: Int -> if (guide.locked) 0f else event.getAxisValue(which) }
        if (maxOf(Math.abs(axis(MotionEvent.AXIS_X)), Math.abs(axis(MotionEvent.AXIS_Y))) > 0.4f) panel?.letGo()
        Dolphin.setControl(14, axis(MotionEvent.AXIS_X))
        Dolphin.setControl(15, -axis(MotionEvent.AXIS_Y))
        // The game does not use its second stick, so it turns the camera.
        camera.turn = axis(MotionEvent.AXIS_Z)
        camera.tilt = -axis(MotionEvent.AXIS_RZ)
        Dolphin.setControl(12, maxOf(axis(MotionEvent.AXIS_LTRIGGER), axis(MotionEvent.AXIS_BRAKE)))
        Dolphin.setControl(13, maxOf(axis(MotionEvent.AXIS_RTRIGGER), axis(MotionEvent.AXIS_GAS)))
        // Only on a change, so a pad that sends its D-pad as keys keeps working.
        val x = axis(MotionEvent.AXIS_HAT_X)
        val y = axis(MotionEvent.AXIS_HAT_Y)
        val (oldX, oldY) = hatX to hatY
        hatX = x
        hatY = y
        // What is let go first, so that it cannot end the repeats of what comes after it.
        val all = listOf(HatWay(x < -0.5f, oldX < -0.5f, 8, KeyEvent.KEYCODE_DPAD_LEFT), HatWay(x > 0.5f, oldX > 0.5f, 9, KeyEvent.KEYCODE_DPAD_RIGHT),
            HatWay(y < -0.5f, oldY < -0.5f, 6, KeyEvent.KEYCODE_DPAD_UP), HatWay(y > 0.5f, oldY > 0.5f, 7, KeyEvent.KEYCODE_DPAD_DOWN))
        for (way in all.sortedBy { it.on }) hat(way.on, way.was, way.control, way.code)
        return true
    }

    private class HatWay(val on: Boolean, val was: Boolean, val control: Int, val code: Int)

    companion object {
        /** So long the panel on the second screen keeps the buttons after a press. */
        private const val STEER_MS = 8000L
        private val WAYS = mapOf(KeyEvent.KEYCODE_DPAD_UP to View.FOCUS_UP, KeyEvent.KEYCODE_DPAD_DOWN to View.FOCUS_DOWN, KeyEvent.KEYCODE_DPAD_LEFT to View.FOCUS_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT to View.FOCUS_RIGHT)
        /** How many video fields lie between two looks at the chao. */
        private const val CHAO_FIELDS = 30L
        private const val LIVE_FIELDS = 6L
        const val PROFILE = "sa2b-gamecube-usa.json"
        /** Show the picture 16:9. Without it, what fits the screen. */
        const val EXTRA_WIDE = "wide"
    }
}
