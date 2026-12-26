package app.emeraldgarden.phase0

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

/** The game picture, 4:3, as large as fits. [cover] lies over it. */
@SuppressLint("ViewConstructor")
class GameView(context: Context, private val onSurface: (Surface?) -> Unit, cover: View? = null) : FrameLayout(context), SurfaceHolder.Callback {
    private val surface = SurfaceView(context)

    init {
        setBackgroundColor(Color.BLACK)
        surface.holder.addCallback(this)
        addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER))
        if (cover != null) addView(cover, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        val fit = minOf(w, h * 4 / 3)
        surface.layoutParams = (surface.layoutParams as LayoutParams).apply { width = fit; height = fit * 3 / 4 }
        super.onMeasure(widthSpec, heightSpec)
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (current !== holder.surface) {
            current = holder.surface
            if (Build.VERSION.SDK_INT >= 30) runCatching { holder.surface.setFrameRate(60f, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE) }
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
