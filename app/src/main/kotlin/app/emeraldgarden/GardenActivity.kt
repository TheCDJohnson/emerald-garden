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
import android.widget.Toast
import app.emeraldgarden.haul.Item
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
    private lateinit var reader: ChaoReader
    private lateinit var camera: GardenCamera
    @Volatile private var chao: ChaoList? = null
    private var chaoCount = -1
    /** A chao and its new name, for the game's thread to write. */
    private val newName = AtomicReference<Pair<String, String>?>()
    private var heldOne = false
    private lateinit var jukebox: Jukebox
    private val care = AtomicReference<Care?>()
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
    @Volatile private var pictureLost = false
    /** How often in a row the graphics driver has stopped on the way to the garden. Each new try is more careful. */
    private var driverStops = 0
    private var backend = App.DEFAULT_GRAPHICS
    /** What happened in the tries before this one, for the report. */
    private var earlier = ""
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
        graphics = GardenGraphics.of(choices.getString("graphics", null))
        // Still there when the garden stopped with these graphics: do not let them lock the player out.
        if (choices.getBoolean("trying graphics", false)) {
            log("the garden stopped with graphics $graphics")
            Toast.makeText(this, "The garden did not run with the ${graphics.preset.title} graphics last time, so it uses Low now.", Toast.LENGTH_LONG).show()
            graphics = graphics.with(Preset.LOW).reset()
        }
        choices.edit().putString("graphics", graphics.save()).putBoolean("trying graphics", graphics.look != Preset.LOW.own).commit()
        guide = GardenGuide(profile, Dolphin.memory, items.map(profile::kind), special.map(profile.bought::item), rings,
            { journal.ringsHandedOver(it, files.mark()) }, { count, places -> journal.itemsHandedOver(count, files.mark(), places.map(special::get)) },
            { button, down -> Dolphin.setControl(button, if (down) 1f else 0f) }, config.maxRings, sent, ::log)
        reader = ChaoReader(profile, Dolphin.memory)
        growing = ChaoGrowth(profile, Dolphin.memory, reader)
        growing.times = choices.getInt("growth", 1).takeIf { it in ChaoGrowth.CHOICES } ?: 1
        focus = GardenFocus(profile, Dolphin.memory)
        camera = GardenCamera(profile, Dolphin.memory, config.camera, ::log)
        jukebox = Jukebox(profile.music, Dolphin.memory, ::log)
        jukebox.want = choices.getInt("song", -1).takeIf { it >= 0 }
        wide = intent.getBooleanExtra(EXTRA_WIDE, true)
        // Taken out right away, so a try that ends in any other way does not count for the next visit.
        driverStops = choices.getInt("driver stops", 0)
        earlier = choices.getString("earlier tries", null).orEmpty()
        choices.edit().remove("driver stops").remove("earlier tries").commit()
        backend = if (driverStops >= 2) "OGL" else intent.getStringExtra(EXTRA_GRAPHICS)!!
        if (driverStops > 0) log("try ${driverStops + 1}, with $backend and without hurry")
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
            Dolphin.alertListener = { text -> text.take(200).lineSequence().first().let { if ("DEVICE_LOST" !in it) { log("Dolphin: $it"); problem = it } else if (!pictureLost) { pictureLost = true; log("Dolphin: $it"); main.post(::lost) } } }
            files.backUp()
            files.gameSettings(profile.discId, if (wide) profile.wideSettings else null)
            Dolphin.init(files.userDir.path, files.sysDir().path, files.card().path, backend, wide)
            Dolphin.setScene(profile.scene.end, profile.scene.shadowMarker)
            Dolphin.draw(graphics.look)
            discName = Dolphin.setDisc(disc!!.fd) ?: return@runCatching "Dolphin cannot read that disc file."
            if (!discName.startsWith(profile.discId)) return@runCatching "This is $discName. The app needs the USA version of Sonic Adventure 2 Battle (${profile.discId})."
            cardFiles = files.stamps().size
            Dolphin.fieldListener = {
                val before = guide.phase
                guide.onField()
                camera.onField(guide.walking)
                jukebox.onField(guide.walking)
                val sharpAt = if (guide.walking && graphics.look.blur != Blur.OFF) focus.distance() else 0f
                if (sharpAt > 0f) lastSharp = sharpAt
                Dolphin.setFocus(sharpAt)
                care.getAndSet(null)?.let(::careForAll)
                newName.getAndSet(null)?.let { (id, name) -> nameChao(id, name) }
                if (guide.phase == GardenPhase.CHAO_WORLD && guide.fields % CHAO_FIELDS == 0L) readChao()
                if (guide.phase != before) main.post(::arrived)
                // Before the game can draw its menu. Dolphin writes the memory card out as it stops.
                if (guide.phase == GardenPhase.LEFT) Dolphin.stop()
            }
            started = SystemClock.elapsedRealtime()
            running = true
            fast = driverStops == 0
            Dolphin.setFast(fast)
            main.post(::tick)
            if (Dolphin.run() != 0) "Dolphin could not start the disc. ${problem.orEmpty()}" else null
        }.getOrElse { it.message ?: it.toString() }
        running = false
        // Dolphin came back in one piece, so the character did no harm.
        choices.edit().remove("trying").remove("trying graphics").commit()
        main.post { if (reason != null) failed(reason) else closed() }
    }

    /** On the game's thread, twice a second. */
    private fun readChao() {
        if (growing.update()) log("children grow ${growing.times}x")
        val area = guide.area
        val now = reader.read(area, clock.minutes(rules))
        clock.update(now, guide.fields, guide.walking)
        if (rules == null) rules = reader.rules?.also { log("chao rules $it") }
        if (guide.handedOver) reader.leftovers().let { if (it == null && leftovers != null) log("cannot read what is left in the gardens"); leftovers = it }
        for (one in now.all) firstLives.putIfAbsent(one.id, one)
        if (now.known && now.all.size != chaoCount) { chaoCount = now.all.size; log("chao $chaoCount") }
        if (!now.known && chao?.known != false) log("the chao are not where the profile says")
        if (now.held != null && !heldOne) { heldOne = true; log("${guide.hero.title} holds one of the chao") }
        chao = now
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
        if (running && guide.phase == GardenPhase.CHAO_WORLD) this.care.set(care) else panel?.cared("Wait until the garden is open.", false)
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

    /** The device's graphics driver gave up, and there will be no more pictures. On the way to the garden there is nothing to save yet, so it opens again: first without hurry, then with OpenGL. */
    private fun lost() {
        if (isFinishing || quitting) return
        when {
            guide.visited -> { problem = "The picture has stopped. Press Save and quit, then open the garden again."; refresh() }
            driverStops >= 2 -> {
                choices.edit().remove("trying").commit()
                failed("The graphics driver stopped three times in a row. Restart your device and try again. Your items are still in the app.", "The garden did not open")
            }
            else -> {
                log("the graphics driver stopped, so the garden opens again")
                choices.edit().putInt("driver stops", driverStops + 1)
                    .putString("earlier tries", earlier + "Try ${driverStops + 1}, $backend:\n" + events.toList().takeLast(40).joinToString("\n") + "\n").commit()
                report()
                comeBack = true
                quitNow()
            }
        }
    }

    private fun arrived() {
        if (guide.phase == GardenPhase.CHAO_WORLD) {
            choices.edit().remove("trying").commit()
            if (driverStops >= 2) {
                App.prefs(this).edit().putString("graphics", backend).apply()
                Toast.makeText(this, "Vulkan stopped twice, so the garden uses OpenGL now. You can change it under Files and settings.", Toast.LENGTH_LONG).show()
            }
            settle()
            if (guide.hero != sent) Toast.makeText(this, "${sent.title} could not come to Chao World, so ${guide.hero.title} went. Please share the results.", Toast.LENGTH_LONG).show()
        }
        refresh()
    }

    /** Dolphin has stopped and the memory card is on the disk. */
    private fun closed() {
        main.removeCallbacksAndMessages(null)
        refresh()
        journal.visitEnded(files.mark(), guide.stock, gameRings())
        report()
        val saved = status?.onDisk == true
        when {
            quitting -> goOn()
            saved -> {
                Toast.makeText(applicationContext, "Your garden is saved", Toast.LENGTH_SHORT).show()
                goOn()
            }
            !guide.visited -> failed("The game could not load or make a save. Try again, or choose your own save files under Files and settings. Your items are still in the app.")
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
    override fun shareResults() = share(report())
    override fun quit() { comeBack = false; end() }

    override val quitHint get() = if (guide.phase == GardenPhase.CHAO_WORLD) "Press back again to save and quit" else super.quitHint

    /** From the garden the game saves first, and then the app closes by itself. Before that there is nothing to save. */
    private fun end() {
        if (running && guide.phase == GardenPhase.CHAO_WORLD) { guide.saveAndLeave(); refresh() } else quitNow()
    }

    /** Stops Dolphin properly, so a save it is still holding reaches the disk. */
    private fun quitNow() {
        if (quitting || !running) return goOn()
        quitting = true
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
        val hurry = guide.hurry && driverStops == 0
        if (hurry != fast) { fast = hurry; Dolphin.setFast(hurry) }
        if (phase == GardenPhase.CHAO_WORLD) {
            loudest = maxOf(loudest, now[3])
            if (gardenAfter == null) gardenAfter = (SystemClock.elapsedRealtime() - started) / 1000f
            else if (visible) gardenSpeeds.add(now[2])
        }
        val stamps = files.stamps()
        if (phase == GardenPhase.CHAO_WORLD && status?.phase != phase) before = stamps
        val onDisk = guide.saved && !running && stamps != before
        if (onDisk && status?.onDisk != true) log("the save is on disk")
        status = GardenStatus(phase, now[0], now[2], if (guide.handedOver) leftovers.orEmpty() else items + special, !guide.handedOver, chao, listOfNotNull(itemsText(), specialText(), ringsText()).joinToString("\n"), minOf(gameRings() ?: ringsBefore, config.maxRings), guide.saving, guide.saved, onDisk, problem, events.toList(), !quitting && problem == null && guide.loading).also { panel?.show(it) }
        cover?.show(coverText())
        guide.saveProblem?.let { if (it !== shownProblem) { shownProblem = it; askToQuit(it) } }
    }

    /** The words over the game picture, or null to show the game: in Chao World, or when the game needs the player. */
    private fun coverText() = when {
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
                if (waiting > 0) "\nThe garden floor is full. ${count(waiting)} will come next time." else ""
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

    override fun cover(context: Context) = LoadingCover(context).also { cover = it; it.with(chosenHero).show(coverText()) }

    private fun report(): String? {
        val s = status ?: return null
        // The first two seconds still average in the hurry before.
        val speeds = gardenSpeeds.drop(4).sorted()
        return Report.writeGarden(this, buildString {
            appendLine("Garden in Dolphin, $backend" + if (driverStops > 0) ", try ${driverStops + 1}" else "")
            appendLine("Picture: ${if (wide) "16:9" else "4:3"}")
            appendLine("Disc: $discName")
            appendLine("Profile: ${profile.id}")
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
            if (earlier.isNotEmpty()) append("\nBefore this try:\n$earlier")
        })
    }

    override fun panel(context: Context, canSwap: Boolean): GardenPanel {
        swapScreens = if (canSwap) ::swap else null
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
    private fun resume() { if (visible && hasSurface) Dolphin.setPaused(false) }

    override fun onHidden() {
        visible = false
        camera.turn = 0f
        camera.tilt = 0f
        report()
        Dolphin.setPaused(true)
    }

    // ---- controls ----

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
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
            KeyEvent.KEYCODE_BACK -> { if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) backTwiceToQuit(); return true }
            else -> return super.dispatchKeyEvent(event)
        }
        // Letting go always gets through, so no button stays down.
        if (event.repeatCount == 0 && (!guide.locked || event.action != KeyEvent.ACTION_DOWN)) Dolphin.setControl(control, if (event.action == KeyEvent.ACTION_DOWN) 1f else 0f)
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
        val axis = { which: Int -> if (guide.locked) 0f else event.getAxisValue(which) }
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
        if (x != hatX) { hatX = x; Dolphin.setControl(8, if (x < -0.5f) 1f else 0f); Dolphin.setControl(9, if (x > 0.5f) 1f else 0f) }
        if (y != hatY) { hatY = y; Dolphin.setControl(6, if (y < -0.5f) 1f else 0f); Dolphin.setControl(7, if (y > 0.5f) 1f else 0f) }
        return true
    }

    companion object {
        /** How many video fields lie between two looks at the chao. */
        private const val CHAO_FIELDS = 30L
        const val PROFILE = "sa2b-gamecube-usa.json"
        const val EXTRA_GRAPHICS = "graphics"
        /** Show the picture 16:9. */
        const val EXTRA_WIDE = "wide"
    }
}
