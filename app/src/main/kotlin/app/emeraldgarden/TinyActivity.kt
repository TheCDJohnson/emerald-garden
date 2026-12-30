package app.emeraldgarden

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Process
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout

/**
 * The Tiny Chao Garden from the main menu. With two screens it is large on the first one, for the controller, and with
 * buttons on the second one, for the fingers. It is saved whenever it leaves the screen.
 */
class TinyActivity : Activity(), DisplayManager.DisplayListener {
    private val player by lazy { TinyPlayer(TinyCartridge.of(this), sound = true, onLeft = ::finish) }
    private var second: SecondScreen? = null
    private var views = emptyList<TinyView>()
    private var visible = false
    private var keys = 0
    private var stick = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        getSystemService(DisplayManager::class.java).registerDisplayListener(this, null)
    }

    private fun arrange() {
        player.close()
        second?.dismiss()
        second = null
        val other = SecondScreen.wanted(this)
        fun around(c: Context, inside: View) = FrameLayout(c).apply {
            addView(Backdrop(c, Ui.green, moves = false))
            val pad = Ui.dp(c, 8)
            addView(inside.apply { setPadding(pad, pad, pad, pad) })
        }
        fun panel(c: Context, buttons: Boolean) = TinyPanel(c, buttons, TinyPanel.HINT + if (buttons) "" else " L or Y opens the shop.", "Save and quit", ::finish)
        views = if (other == null) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            val one = panel(this, App.touch(this))
            setContentView(around(this, one))
            listOf(one.view)
        } else {
            val large = TinyView(this, false)
            setContentView(around(this, large))
            var small: TinyPanel? = null
            second = SecondScreen(this, other) { c -> panel(c, true).also { small = it }.let { around(c, it) } }.also {
                try { it.show() } catch (_: WindowManager.InvalidDisplayException) { second = null }
            }
            listOfNotNull(large, small?.view)
        }
        SecondScreen.fullScreen(window)
        views.forEach { it.say(player.closed ?: "") }
        player.open(views)
    }

    override fun onStart() { super.onStart(); visible = true; keys = 0; stick = 0; arrange() }

    override fun onStop() {
        super.onStop()
        visible = false
        player.close()
        second?.dismiss()
        second = null
        // So that the next visit, a backup or an update finds nothing still open.
        if (isFinishing) Process.killProcess(Process.myPid())
    }

    override fun onDestroy() {
        super.onDestroy()
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(this)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val bit = Tiny.key(event.keyCode)
        if (bit == 0) return super.dispatchKeyEvent(event)
        keys = if (event.action == KeyEvent.ACTION_DOWN) keys or bit else keys and bit.inv()
        player.pad = keys or stick
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        stick = tinyStick(event) ?: return super.dispatchGenericMotionEvent(event)
        player.pad = keys or stick
        return true
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) SecondScreen.fullScreen(window)
    }

    override fun onDisplayAdded(displayId: Int) { if (visible && second == null && SecondScreen.wanted(this) != null) arrange() }
    override fun onDisplayRemoved(displayId: Int) { if (visible && second?.display?.displayId == displayId) arrange() }
    override fun onDisplayChanged(displayId: Int) = Unit
}

/** The stick and the D-pad as buttons, or null when [event] is not about them. */
fun tinyStick(event: MotionEvent): Int? {
    if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) return null
    val x = event.getAxisValue(MotionEvent.AXIS_HAT_X).takeIf { it != 0f } ?: event.getAxisValue(MotionEvent.AXIS_X)
    val y = event.getAxisValue(MotionEvent.AXIS_HAT_Y).takeIf { it != 0f } ?: event.getAxisValue(MotionEvent.AXIS_Y)
    return (if (x < -0.5f) Tiny.LEFT else 0) or (if (x > 0.5f) Tiny.RIGHT else 0) or (if (y < -0.5f) Tiny.UP else 0) or (if (y > 0.5f) Tiny.DOWN else 0)
}
