package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.view.Gravity
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout

/** The game picture, 16:9 or 4:3, as large as fits. [cover] lies over it. */
@SuppressLint("ViewConstructor")
class GameView(context: Context, wide: Boolean, private val onSurface: (Surface?) -> Unit, cover: View? = null, private val smooth: Boolean = false) : FrameLayout(context), SurfaceHolder.Callback {
    private val surface = SurfaceView(context)
    private val across = if (wide) 16 else 4
    private val down = if (wide) 9 else 3

    init {
        setBackgroundColor(Color.BLACK)
        surface.holder.addCallback(this)
        addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER))
        if (cover != null) addView(cover, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        val fit = minOf(w, h * across / down)
        surface.layoutParams = (surface.layoutParams as LayoutParams).apply { width = fit; height = fit * down / across }
        super.onMeasure(widthSpec, heightSpec)
    }

    /** Gets a new surface, because one belongs for good to whatever drew in it first. */
    fun renew() {
        surface.visibility = GONE
        post { surface.visibility = VISIBLE }
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (current !== holder.surface) {
            current = holder.surface
            if (Build.VERSION.SDK_INT >= 30) runCatching { holder.surface.setFrameRate(if (smooth) 120f else 60f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE) }
            onSurface(holder.surface)
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        // After a swap the new view's surface may already be in use, so only let go of our own.
        if (current === holder.surface) {
            current = null
            onSurface(null)
        }
    }

    private companion object { var current: Surface? = null }
}
