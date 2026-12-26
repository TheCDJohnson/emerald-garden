package app.emeraldgarden.phase0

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
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Runs the user's SA2B disc in Dolphin and takes Sonic straight to the Chao Garden. */
class GardenActivity : TwoScreenActivity() {
    override val prefsName = "garden"
    private val main = Handler(Looper.getMainLooper())
    private val files by lazy { GardenFiles(this) }
    private val events = CopyOnWriteArrayList<String>()
    private lateinit var profile: GardenProfile
    private lateinit var guide: GardenGuide
    private var disc: ParcelFileDescriptor? = null
    private var discName = ""
    private var panel: GardenPanel? = null
    private var status: GardenStatus? = null
    private var problem: String? = null
    private var visible = false
    private var hasSurface = false
    private var started = 0L
    private var gardenAfter: Float? = null
    private var fast = false
    private var cardFiles = 0
    private var before = emptyMap<String, String>()
    private var latest = emptyMap<String, String>()
    private var unchangedTicks = 0
    private val now = FloatArray(3)
    private val gardenSpeeds = ArrayList<Float>()
    private var hatX = 0f
    private var hatY = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        profile = GardenProfile(assets.open(PROFILE).bufferedReader().readText())
        guide = GardenGuide(profile, Dolphin.memory, if (intent.getBooleanExtra(EXTRA_ITEMS, false)) profile.testItems else emptyList(),
            { button, down -> Dolphin.setControl(button, if (down) 1f else 0f) }, ::log)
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
            Dolphin.init(files.userDir.path, files.sysDir().path, files.card().path, intent.getStringExtra(EXTRA_GRAPHICS)!!)
            discName = Dolphin.setDisc(disc!!.fd) ?: return@runCatching "Dolphin cannot read that disc file."
            if (!discName.startsWith(profile.discId)) return@runCatching "This is $discName. The test needs the USA version of Sonic Adventure 2 Battle (${profile.discId})."
            cardFiles = files.stamps().size
            Dolphin.fieldListener = guide::onField
            started = SystemClock.elapsedRealtime()
            fast = true
            Dolphin.setFast(true)
            main.post(::tick)
            if (Dolphin.run() != 0) "Dolphin could not start the disc. ${problem.orEmpty()}" else null
        }.getOrElse { it.message ?: it.toString() }
        if (reason != null) main.post { failed(reason) }
    }

    /** Twice a second: speed, progress, and whether the save reached the disk. */
    private fun tick() {
        if (isDestroyed) return
        Dolphin.speed(now)
        val phase = guide.phase
        // Hurry through the menus, and run at normal speed whenever the user has something to do.
        val hurry = phase == GardenPhase.STARTING || phase == GardenPhase.LOADING_SAVE || phase == GardenPhase.LOADING_GARDEN
        if (hurry != fast) { fast = hurry; Dolphin.setFast(hurry) }
        if (phase == GardenPhase.GARDEN) {
            if (gardenAfter == null) gardenAfter = (SystemClock.elapsedRealtime() - started) / 1000f
            else if (visible) gardenSpeeds.add(now[2])
        }
        // Both of the game's save files have to be written, so wait until nothing has changed for three seconds.
        val stamps = files.stamps()
        if (phase == GardenPhase.GARDEN && status?.phase != phase) before = stamps
        unchangedTicks = if (stamps == latest) unchangedTicks + 1 else 0
        latest = stamps
        val onDisk = guide.saved && stamps != before && unchangedTicks >= 6
        if (onDisk && status?.onDisk != true) log("the save is on disk")
        status = GardenStatus(phase, now[0], now[2], gardenAfter, guide.stock, guide.saved, onDisk, problem, events.toList()).also { panel?.show(it) }
        main.postDelayed(::tick, 500)
    }

    private fun report(): String? {
        val s = status ?: return null
        // The first two seconds still average in the hurry before.
        val speeds = gardenSpeeds.drop(4).sorted()
        return Report.writeGarden(this, buildString {
            appendLine("Garden test in Dolphin, ${intent.getStringExtra(EXTRA_GRAPHICS)}")
            appendLine("Disc: $discName")
            appendLine("Profile: ${profile.id}")
            appendLine("Memory card: $cardFiles files at the start")
            appendLine("Extra items: ${if (intent.getBooleanExtra(EXTRA_ITEMS, false)) "yes" else "no"}")
            appendLine()
            appendLine("Phase: ${s.phase}")
            appendLine("Time to the garden: ${s.secondsToGarden?.let { "%.1f s".format(it) } ?: "not reached"}")
            appendLine("Garden speed: " + if (speeds.isEmpty()) "not measured" else
                "mean %.1f%%, lowest %.1f%%, slowest tenth under %.1f%% (%d samples)".format(speeds.average(), speeds.first(), speeds[speeds.size / 10], speeds.size))
            appendLine("Items carried now: ${s.stock}")
            appendLine("Saved: ${s.saved}, on disk: ${s.onDisk}")
            appendLine("Events, in seconds:")
            events.forEach { appendLine(it) }
        })
    }

    override fun panel(context: Context, canSwap: Boolean) =
        GardenPanel(context, if (canSwap) ::swap else null, { share(report()) }, ::finish).also { p -> panel = p; status?.let(p::show) }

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
        if (event.repeatCount == 0) Dolphin.setControl(control, if (event.action == KeyEvent.ACTION_DOWN) 1f else 0f)
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
        val axis = { which: Int -> event.getAxisValue(which) }
        Dolphin.setControl(14, axis(MotionEvent.AXIS_X))
        Dolphin.setControl(15, -axis(MotionEvent.AXIS_Y))
        Dolphin.setControl(16, axis(MotionEvent.AXIS_Z))
        Dolphin.setControl(17, -axis(MotionEvent.AXIS_RZ))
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
        const val PROFILE = "sa2b-gamecube-usa.json"
        const val EXTRA_ITEMS = "items"
        const val EXTRA_GRAPHICS = "graphics"
    }
}
