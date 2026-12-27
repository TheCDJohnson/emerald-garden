package app.emeraldgarden

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.Surface
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.Toast

/**
 * An emulator's picture on one screen and a panel on the other, or both on one. Runs in its own process, which ends
 * with it, because the emulators cannot start twice in one process.
 */
abstract class TwoScreenActivity : Activity(), DisplayManager.DisplayListener {
    /** Where this activity remembers which screen the game is on. */
    protected abstract val prefsName: String
    /** The game picture is 16:9. Set before [arrange]. */
    protected var wide = false
    /** The game gives 120 pictures a second. Set before [arrange]. */
    protected var smooth = false
    private var second: SecondScreen? = null
    private var swapped = false
    /** The game's picture. */
    protected var view: GameView? = null
        private set
    private var lastBack = 0L

    protected abstract fun panel(context: Context, canSwap: Boolean): View
    /** Something to lie over the game picture, or null. */
    protected open fun cover(context: Context): View? = null
    protected abstract fun onSurface(surface: Surface?)
    /** The activity left the screen. The process ends right after this when it is finishing. */
    protected abstract fun onHidden()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        swapped = getSharedPreferences(prefsName, MODE_PRIVATE).getBoolean("swapped", false)
        getSystemService(DisplayManager::class.java).registerDisplayListener(this, null)
    }

    private fun game(context: Context) = GameView(context, wide, ::onSurface, cover(context), smooth).also { view = it }

    /** Puts the game and the panel on their screens. With one screen they share it. */
    protected fun arrange() {
        second?.dismiss()
        second = null
        val here = if (Build.VERSION.SDK_INT >= 30) display?.displayId ?: Display.DEFAULT_DISPLAY
            else @Suppress("DEPRECATION") windowManager.defaultDisplay.displayId
        val other = SecondScreen.find(this, here)
        if (other == null) {
            val wide = resources.displayMetrics.run { widthPixels > heightPixels }
            setContentView(LinearLayout(this).apply {
                orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                val part = { weight: Float -> if (wide) LinearLayout.LayoutParams(0, MATCH_PARENT, weight) else LinearLayout.LayoutParams(MATCH_PARENT, 0, weight) }
                addView(game(context), part(3f))
                addView(panel(context, false), part(2f))
            })
        } else {
            val onOther: (Context) -> View = { if (swapped) game(it) else panel(it, true) }
            setContentView(if (swapped) panel(this, true) else game(this))
            second = SecondScreen(this, other, onOther).also {
                try { it.show() } catch (_: WindowManager.InvalidDisplayException) { second = null }
            }
        }
        SecondScreen.fullScreen(window)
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

    protected fun backTwiceToQuit() {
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

    override fun onDisplayAdded(displayId: Int) { if (second == null) arrange() }
    override fun onDisplayRemoved(displayId: Int) { if (second?.display?.displayId == displayId) arrange() }
    override fun onDisplayChanged(displayId: Int) = Unit
}
