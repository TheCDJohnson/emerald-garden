package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.View

/** The emblem of the app, a sprout on an emerald as in res/drawable/sprout.xml, in any color. */
@SuppressLint("ViewConstructor")
class Emblem(context: Context, private var color: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL_AND_STROKE; strokeWidth = 13f; strokeJoin = Paint.Join.ROUND }
    private var before = color
    private var since = 0L

    /** Turns into the new color, together with a [Backdrop]. */
    fun turnTo(color: Int) {
        if (color == this.color) return
        before = this.color
        this.color = color
        since = SystemClock.uptimeMillis()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val part = if (Ui.moving) ((SystemClock.uptimeMillis() - since) / TURN_MS).coerceIn(0f, 1f) else 1f
        val now = Ui.mix(before, color, part)
        val scale = minOf(width, height) / SIZE
        c.save()
        c.translate(width / 2f, height / 2f)
        c.scale(scale, scale)
        for (p in listOf(GEM, RIGHT, LEFT)) c.drawPath(p, edge)
        // Darker than what lies behind it, so that it stands out from a background in the same color.
        paint.color = Ui.mix(now, Color.BLACK, 0.3f)
        for (p in listOf(GEM, RIGHT, LEFT)) c.drawPath(p, paint)
        paint.color = Ui.mix(now, Color.WHITE, 0.62f)
        c.drawPath(TOP, paint)
        paint.color = Ui.mix(now, Color.WHITE, 0.22f)
        c.drawPath(SIDE, paint)
        paint.color = Color.WHITE
        c.drawPath(SHINE, paint)
        c.restore()
        if (part < 1) postInvalidateOnAnimation()
    }

    private companion object {
        const val SIZE = 212f
        const val TURN_MS = 420f
        private fun corners(vararg at: Float) = Path().apply { moveTo(at[0], at[1]); for (i in 2 until at.size step 2) lineTo(at[i], at[i + 1]); close() }
        val GEM = corners(-48f, -26f, 48f, -26f, 88f, 18f, 0f, 98f, -88f, 18f)
        val TOP = corners(-48f, -26f, 48f, -26f, 30f, 18f, -30f, 18f)
        val SIDE = corners(-88f, 18f, -48f, -26f, -30f, 18f)
        val SHINE = corners(-62f, 30f, -34f, 30f, -14f, 74f)
        val RIGHT = Path().apply { moveTo(3f, -34f); cubicTo(2f, -76f, 36f, -100f, 84f, -96f); cubicTo(84f, -58f, 50f, -30f, 3f, -34f); close() }
        val LEFT = Path().apply { moveTo(-3f, -34f); cubicTo(-4f, -66f, -30f, -86f, -70f, -84f); cubicTo(-68f, -52f, -40f, -30f, -3f, -34f); close() }
    }
}
