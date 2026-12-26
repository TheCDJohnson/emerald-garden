package app.emeraldgarden.phase0

import android.content.Context
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import java.io.File

/** Plays Sonic 2 in BlastEm and shows what the app reads from it. */
class GameActivity : TwoScreenActivity() {
    override val prefsName = "game"
    private lateinit var profile: Profile
    private lateinit var engine: Engine
    private var panel: StatsPanel? = null
    private var status: Status? = null
    private var keys = 0
    private var stick = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val profiles = PROFILES.map { Profile(assets.open(it).bufferedReader().readText()) }
        val version = intent.getStringExtra(EXTRA_VERSION)!!
        profile = profiles.firstOrNull { version.startsWith(it.headerVersion) } ?: profiles.first()
        val dir = File(cacheDir, "core").apply { mkdirs() }
        val library = File(applicationInfo.nativeLibraryDir, "lib${CORE}_core.so").path
        engine = Engine(profile, { Core.open(library, intent.getStringExtra(EXTRA_ROM)!!, dir.path, Core.ram, Core.times) }, ::onStatus, ::failed)
        arrange()
        engine.start()
    }

    override fun onSurface(surface: Surface?) = Core.surface(surface)

    override fun panel(context: Context, canSwap: Boolean): StatsPanel {
        val version = intent.getStringExtra(EXTRA_VERSION)!!
        val warning = if (version.startsWith(profile.headerVersion)) null else
            "This is not Sonic 2 revision 00 or 01 ($version). Speed is still right, enemy counts may not be."
        return StatsPanel(context, warning, engine::speedTest, engine::resetTiming, if (canSwap) ::swap else null, { share(report()) }, ::finish)
            .also { p -> panel = p; status?.let(p::show) }
    }

    private fun onStatus(s: Status) {
        val testDone = s.speedTest != status?.speedTest
        status = s
        panel?.show(s)
        if (testDone) report()
    }

    private fun report(): String? = status?.let {
        Report.write(this, CORE, intent.getStringExtra(EXTRA_TITLE)!!, intent.getStringExtra(EXTRA_VERSION)!!, intent.getStringExtra(EXTRA_SHA1)!!, profile, it)
    }

    override fun onStart() { super.onStart(); engine.running = true }

    override fun onHidden() {
        engine.running = false
        keys = 0
        stick = 0
        engine.buttons = 0
        report()
    }

    // ---- controls ----

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val bit = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_Z -> PAD_SOUTH
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_X -> PAD_EAST
            KeyEvent.KEYCODE_BUTTON_X -> PAD_WEST
            KeyEvent.KEYCODE_BUTTON_Y -> PAD_NORTH
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_ENTER -> PAD_START
            KeyEvent.KEYCODE_BUTTON_SELECT -> PAD_SELECT
            KeyEvent.KEYCODE_DPAD_UP -> PAD_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> PAD_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> PAD_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> PAD_RIGHT
            KeyEvent.KEYCODE_BACK -> { if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) backTwiceToQuit(); return true }
            else -> return super.dispatchKeyEvent(event)
        }
        keys = if (event.action == KeyEvent.ACTION_DOWN) keys or bit else keys and bit.inv()
        engine.buttons = keys or stick
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
        val x = event.getAxisValue(MotionEvent.AXIS_HAT_X).takeIf { it != 0f } ?: event.getAxisValue(MotionEvent.AXIS_X)
        val y = event.getAxisValue(MotionEvent.AXIS_HAT_Y).takeIf { it != 0f } ?: event.getAxisValue(MotionEvent.AXIS_Y)
        stick = (if (x < -0.5f) PAD_LEFT else 0) or (if (x > 0.5f) PAD_RIGHT else 0) or (if (y < -0.5f) PAD_UP else 0) or (if (y > 0.5f) PAD_DOWN else 0)
        engine.buttons = keys or stick
        return true
    }

    companion object {
        const val CORE = "blastem"
        val PROFILES = listOf("sonic2-genesis-rev01.json", "sonic2-genesis-rev00.json")
        const val EXTRA_ROM = "rom"
        const val EXTRA_TITLE = "title"
        const val EXTRA_VERSION = "version"
        const val EXTRA_SHA1 = "sha1"

        // Bits are libretro's joypad button numbers.
        private const val PAD_SOUTH = 1 shl 0
        private const val PAD_WEST = 1 shl 1
        private const val PAD_SELECT = 1 shl 2
        private const val PAD_START = 1 shl 3
        private const val PAD_UP = 1 shl 4
        private const val PAD_DOWN = 1 shl 5
        private const val PAD_LEFT = 1 shl 6
        private const val PAD_RIGHT = 1 shl 7
        private const val PAD_EAST = 1 shl 8
        private const val PAD_NORTH = 1 shl 9
    }
}
