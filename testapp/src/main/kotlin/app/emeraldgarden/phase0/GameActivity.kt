package app.emeraldgarden.phase0

import android.app.Activity
import android.app.AlertDialog
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File

/** Plays the game on one screen and shows the numbers on the other. Runs in its own process, which ends with it. */
class GameActivity : Activity(), DisplayManager.DisplayListener {
    private lateinit var profile: Profile
    private lateinit var engine: Engine
    private lateinit var core: String
    private var second: SecondScreen? = null
    private var panel: StatsPanel? = null
    private var status: Status? = null
    private var swapped = false
    private var keys = 0
    private var stick = 0
    private var lastBack = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        core = intent.getStringExtra(EXTRA_CORE)!!
        profile = Profile(assets.open(PROFILE).bufferedReader().readText())
        val dir = File(cacheDir, "core").apply { mkdirs() }
        val library = File(applicationInfo.nativeLibraryDir, "lib${core}_core.so").path
        engine = Engine(profile, { Core.open(library, intent.getStringExtra(EXTRA_ROM)!!, dir.path, Core.ram, Core.times) }, ::onStatus, ::onFailed)
        swapped = getSharedPreferences("game", MODE_PRIVATE).getBoolean("swapped", false)
        arrange()
        engine.start()
        getSystemService(DisplayManager::class.java).registerDisplayListener(this, null)
    }

    /** Puts the game and the numbers on their screens. With one screen they share it. */
    private fun arrange() {
        second?.dismiss()
        second = null
        val here = if (android.os.Build.VERSION.SDK_INT >= 30) display?.displayId ?: Display.DEFAULT_DISPLAY
            else @Suppress("DEPRECATION") windowManager.defaultDisplay.displayId
        val other = SecondScreen.find(this, here)
        if (other == null) {
            val wide = resources.displayMetrics.run { widthPixels > heightPixels }
            setContentView(LinearLayout(this).apply {
                orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                val part = { weight: Float -> if (wide) LinearLayout.LayoutParams(0, MATCH_PARENT, weight) else LinearLayout.LayoutParams(MATCH_PARENT, 0, weight) }
                addView(GameView(context), part(3f))
                addView(panel(context, false), part(2f))
            })
        } else {
            val onOther: (android.content.Context) -> View = { if (swapped) GameView(it) else panel(it, true) }
            setContentView(if (swapped) panel(this, true) else GameView(this))
            second = SecondScreen(this, other, onOther).also {
                try { it.show() } catch (_: WindowManager.InvalidDisplayException) { second = null }
            }
        }
        SecondScreen.fullScreen(window)
        status?.let { panel?.show(it) }
    }

    private fun panel(context: android.content.Context, canSwap: Boolean): StatsPanel {
        val version = intent.getStringExtra(EXTRA_VERSION)!!
        val warning = if (version.startsWith(profile.headerVersion)) null else
            "This is not Sonic 2 revision 01 ($version). Speed is still right, enemy counts may not be."
        return StatsPanel(context, warning, engine::speedTest, engine::resetTiming, if (canSwap) ::swap else null, {
            report()?.let { Report.share(this, it) } ?: Toast.makeText(this, "Nothing to share yet", Toast.LENGTH_SHORT).show()
        }, ::finish).also { panel = it }
    }

    private fun swap() {
        swapped = !swapped
        getSharedPreferences("game", MODE_PRIVATE).edit().putBoolean("swapped", swapped).apply()
        window.decorView.post(::arrange)
    }

    private fun onFailed(reason: String) {
        Log.e("emerald-garden", "$core did not start: $reason")
        if (isFinishing) return
        AlertDialog.Builder(this).setTitle("The game did not start").setMessage("$core: $reason")
            .setPositiveButton("Back") { _, _ -> finish() }.setCancelable(false).show()
    }

    private fun onStatus(s: Status) {
        val testDone = s.speedTest != status?.speedTest
        status = s
        panel?.show(s)
        if (testDone) report()
    }

    private fun report(): String? = status?.let {
        Report.write(this, core, intent.getStringExtra(EXTRA_TITLE)!!, intent.getStringExtra(EXTRA_VERSION)!!, intent.getStringExtra(EXTRA_SHA1)!!, profile, it)
    }

    override fun onStart() { super.onStart(); engine.running = true }

    override fun onStop() {
        super.onStop()
        engine.running = false
        keys = 0
        stick = 0
        engine.buttons = 0
        report()
        // The cores cannot start twice in one process, so the next game needs a new one. Android may
        // take seconds to call onDestroy, long enough to press Play again, so end it here.
        if (isFinishing) {
            second?.dismiss()
            Process.killProcess(Process.myPid())
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(this)
        second?.dismiss()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) SecondScreen.fullScreen(window)
    }

    override fun onDisplayAdded(displayId: Int) { if (second == null) arrange() }
    override fun onDisplayRemoved(displayId: Int) { if (second?.display?.displayId == displayId) arrange() }
    override fun onDisplayChanged(displayId: Int) = Unit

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
            KeyEvent.KEYCODE_BACK -> { if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) back(); return true }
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

    private fun back() {
        val now = SystemClock.uptimeMillis()
        if (now - lastBack < 2500) finish() else Toast.makeText(this, "Press back again to quit", Toast.LENGTH_SHORT).show()
        lastBack = now
    }

    companion object {
        const val PROFILE = "sonic2-genesis-rev01.json"
        const val EXTRA_CORE = "core"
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
