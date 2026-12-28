package app.emeraldgarden

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager

/** Shows one view full screen on the other display. The controls always stay with the game's activity. */
class SecondScreen(private val host: Activity, display: Display, private val content: (Context) -> View) : Presentation(host, display) {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setCancelable(false)
        window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        setContentView(content(context))
    }

    override fun onStart() {
        super.onStart()
        window?.let { fullScreen(it) }
    }

    override fun dispatchKeyEvent(event: KeyEvent) = host.dispatchKeyEvent(event)
    override fun dispatchGenericMotionEvent(event: MotionEvent) = host.dispatchGenericMotionEvent(event)

    companion object {
        /** The screen to use beside the one [host] is on, or null when the device has only one or the player wants only one. */
        fun wanted(host: Activity): Display? = if (App.screens(host) == "single") null else find(host)

        /** A display other than the one [host] is on, or null on a device with one screen. */
        fun find(host: Activity): Display? {
            // Android 11 has a newer way, which gives the same and fails in the tests.
            @Suppress("DEPRECATION") val current = host.windowManager.defaultDisplay.displayId
            val manager = host.getSystemService(DisplayManager::class.java)
            val usable = { d: Display -> d.isValid && d.displayId != current && d.flags and Display.FLAG_PRIVATE == 0 }
            return manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull(usable) ?: manager.displays.firstOrNull(usable)
        }

        /** Whether 16:9 fits [display] best, or without one the display that [host] is on. */
        @Suppress("DEPRECATION")
        fun wide(host: Activity, display: Display? = null): Boolean {
            val size = Point().also((display ?: host.windowManager.defaultDisplay)::getRealSize)
            return App.fitsWide(size.x, size.y)
        }

        fun fullScreen(w: Window) {
            w.attributes = w.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false)
                w.decorView.windowInsetsController?.apply {
                    systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsets.Type.systemBars())
                }
            } else {
                @Suppress("DEPRECATION")
                w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            }
        }
    }
}
