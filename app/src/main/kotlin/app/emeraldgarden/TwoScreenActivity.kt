package app.emeraldgarden

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.ActivityInfo
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.widget.Toast

/**
 * An emulator's picture on one screen and a panel on the other, or on a device with one screen the panel over the picture when the player asks for it. Runs in its own process, which ends
 * with it, because the emulators cannot start twice in one process.
 */
abstract class TwoScreenActivity : Activity(), DisplayManager.DisplayListener {
    /** Where this activity remembers which screen the game is on. */
    protected abstract val prefsName: String
    /** The game picture is 16:9. Set before [arrange]. */
    protected var wide = false
    /** How many times as wide as high the picture is when it is not [wide]. */
    protected var narrow = 4f / 3
    /** The game gives 120 pictures a second. Set before [arrange]. */
    protected var smooth = false
    private var second: SecondScreen? = null
    private var swapped = false
    /** The game's picture. */
    protected var view: GameView? = null
        private set
    private var lastBack = 0L
    /** Null while there are two screens. */
    protected var one: OneScreen? = null
        private set
    /** The panel lies over the game. Never with two screens. */
    protected val menuOpen get() = one?.isOpen == true
    /** B went down while the panel was open, so letting go of it closes the panel. */
    private var closing = false
    private var pad: TouchPad? = null
    /** The game takes buttons now. */
    protected var playable = false
        set(value) { if (field != value) { field = value; showPad() } }
    /** Whether there are buttons on the glass. Both games and the home screen share it. */
    protected var touching = false
        set(value) { field = value; App.touch(this, value); showPad() }

    protected abstract fun panel(context: Context, canSwap: Boolean): View
    /** Something small for the top left corner of the game on a device with one screen, or null. */
    protected open fun corner(context: Context): View? = null
    /** Something for the bottom edge of the game on a device with one screen, or null. */
    protected open fun bar(context: Context): View? = null
    /** What shows over the game on a device with one screen while Sonic holds a chao, or null. */
    protected open fun held(context: Context): HeldCards? = null
    /** The picture of the tiny garden, for a corner of the game on a device with one screen, or null. */
    protected open fun tinyCorner(context: Context): View? = null
    /** The touch controls are those of the garden, not of a level. */
    protected abstract val inGarden: Boolean
    /** The level needs more buttons than the one to jump. */
    protected open val threeButtons get() = false
    /** What the fingers hold on the touch controls. */
    protected abstract fun onTouched(touched: Touched)
    /** The panel came over the game, or went away again. */
    protected open fun onMenu(open: Boolean) = Unit
    /** Something to lie over the game picture, or null. */
    protected open fun cover(context: Context): View? = null
    protected abstract fun onSurface(surface: Surface?)
    /** The activity left the screen. The process ends right after this when it is finishing. */
    protected abstract fun onHidden()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (App.touch(this)) touching = true
        swapped = getSharedPreferences(prefsName, MODE_PRIVATE).getBoolean("swapped", false)
        getSystemService(DisplayManager::class.java).registerDisplayListener(this, null)
    }

    /** Whether to show the game 16:9: what the player chose in [extra], or else what fits the screen that the game is on. */
    protected fun wideFor(extra: String): Boolean {
        if (intent.hasExtra(extra)) return intent.getBooleanExtra(extra, true)
        return SecondScreen.wide(this, if (swapped) SecondScreen.wanted(this) else null)
    }

    private fun game(context: Context) = GameView(context, if (wide) 16f / 9 else narrow, ::onSurface, cover(context), smooth).also {
        view = it
        // Over everything else on the picture.
        it.addView(TouchPad(context, inGarden, threeButtons, ::onTouched).also { p -> pad = p })
    }

    private fun showPad() {
        pad?.show(touching && playable && !menuOpen)
        one?.between = touching
    }

    /** Puts the game and the panel on their screens. With one screen they share it. */
    protected fun arrange() {
        second?.dismiss()
        second = null
        one = null
        pad?.release()
        val other = SecondScreen.wanted(this)
        if (other == null) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            one = OneScreen(this, game(this), corner(this), bar(this), panel(OneScreen.panelContext(this), false), held(this), tinyCorner(this), ::openMenu)
            setContentView(one)
        } else {
            val onOther: (Context) -> View = { if (swapped) game(it) else panel(it, true) }
            setContentView(if (swapped) panel(this, true) else game(this))
            second = SecondScreen(this, other, onOther).also {
                try { it.show() } catch (_: WindowManager.InvalidDisplayException) { second = null }
            }
        }
        SecondScreen.fullScreen(window)
        showPad()
        onMenu(false)
    }

    protected fun openMenu() {
        closing = false
        if (one == null) return
        one?.open()
        menu?.opened()
        showPad()
        onMenu(true)
    }

    protected fun closeMenu() {
        if (!menuOpen) return
        one?.close()
        showPad()
        onMenu(false)
    }

    protected abstract val menu: Menu?

    /** Select brings the options and puts them away again. True when [event] was about it. */
    protected fun select(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BUTTON_SELECT) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) when {
            one == null -> menu?.flipOptions()
            menuOpen -> closeMenu()
            one?.ready == true -> openMenu()
        }
        return true
    }

    /** What the buttons do while the panel lies over the game: the D-pad and the stick move, A chooses, and B goes back and in the end closes it. */
    protected fun menuKey(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        return when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_B -> {
                if (down) { if (event.repeatCount == 0) closing = true } else if (closing) { closing = false; menuBack() }
                true
            }
            KeyEvent.KEYCODE_BUTTON_A -> {
                if (down && event.repeatCount == 0 && one?.findFocus() == null) menu?.steer()
                else if (event.repeatCount == 0) super.dispatchKeyEvent(KeyEvent(event.action, KeyEvent.KEYCODE_DPAD_CENTER))
                true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_ENTER -> super.dispatchKeyEvent(event)
            else -> true
        }
    }

    private fun menuBack() { if (menu?.back() != true) closeMenu() }

    /** Back on the device: on one screen it opens and closes the panel, which has the ways out. */
    protected fun back(mayClose: Boolean = true) = when {
        menuOpen && mayClose -> menuBack()
        one?.ready == true && !menuOpen -> openMenu()
        else -> backTwiceToQuit()
    }

    protected fun swap() {
        swapped = !swapped
        getSharedPreferences(prefsName, MODE_PRIVATE).edit().putBoolean("swapped", swapped).apply()
        window.decorView.post(::arrange)
    }

    protected fun share(report: String?) {
        if (report != null) Report.share(this, report) else Toast.makeText(this, "Nothing to share yet", Toast.LENGTH_SHORT).show()
    }

    protected fun failed(reason: String, title: String = "The game did not start") {
        Log.e("emerald-garden", "$title: $reason")
        if (isFinishing) return
        AlertDialog.Builder(this).setTitle(title).setMessage(reason)
            .setPositiveButton("Back") { _, _ -> finish() }.setCancelable(false).show()
    }

    protected open val quitHint = "Press back again to quit"

    /** The player asked to stop. */
    protected open fun quit() = finish()

    private fun backTwiceToQuit() {
        val now = SystemClock.uptimeMillis()
        if (now - lastBack < 2500) quit() else Toast.makeText(this, quitHint, Toast.LENGTH_SHORT).show()
        lastBack = now
    }

    override fun onStop() {
        super.onStop()
        onHidden()
        // Android may take seconds to call onDestroy, long enough to press Play again, so end the process here.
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

    override fun onDisplayAdded(displayId: Int) { if (second == null && SecondScreen.wanted(this) != null) arrange() }
    override fun onDisplayRemoved(displayId: Int) { if (second?.display?.displayId == displayId) arrange() }
    override fun onDisplayChanged(displayId: Int) = Unit
}
