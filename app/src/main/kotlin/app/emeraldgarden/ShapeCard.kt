package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** One of the two shapes for the game picture, to choose with a tap: a little screen of that shape and its name. */
@SuppressLint("ViewConstructor")
class ShapeCard(context: Context, private val wide: Boolean, onClick: () -> Unit) : LinearLayout(context) {
    private val name = Ui.text(context, if (wide) "16:9" else "4:3", 20f, Ui.ink, true)
    private val says = Ui.text(context, "", 13f, Ui.dim)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        val pad = Ui.dp(context, 8)
        setPadding(pad, pad, pad, pad + Ui.dp(context, 3))
        addView(LittleScreen(context, wide), LayoutParams(Ui.dp(context, if (wide) 100 else 75), Ui.dp(context, 56)))
        for (text in listOf(name, says)) { text.gravity = Gravity.CENTER; addView(text, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)) }
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        show(chosen = false, fits = false)
    }

    /** [fits] marks the shape that the app found this device to have. */
    fun show(chosen: Boolean, fits: Boolean) {
        Ui.paint(this, if (chosen) Ui.accent else Ui.card)
        name.setTextColor(if (chosen) Ui.background else Ui.ink)
        says.setTextColor(if (chosen) Ui.background else Ui.dim)
        says.text = if (fits) "Fits your screen" else if (wide) "Wider view" else "Classic view"
        isSelected = chosen
        contentDescription = "${name.text}. ${says.text}." + if (chosen) " Chosen." else ""
    }

    /** A screen with a hill, a cloud and a ring on it. */
    private class LittleScreen(context: Context, private val wide: Boolean) : View(context) {
        private val d = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val box = RectF()
        private val path = Path()

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            paint.style = Paint.Style.FILL
            paint.color = Ui.background
            box.set(0f, 0f, w, h)
            c.drawRoundRect(box, 6 * d, 6 * d, paint)
            box.inset(4 * d, 4 * d)
            c.save()
            path.reset()
            path.addRoundRect(box, 3 * d, 3 * d, Path.Direction.CW)
            c.clipPath(path)
            c.drawColor(Color.rgb(64, 156, 255))
            paint.color = Color.WHITE
            val x = w * if (wide) 0.24f else 0.3f
            c.drawCircle(x, h * 0.33f, h * 0.09f, paint)
            c.drawCircle(x + h * 0.12f, h * 0.29f, h * 0.12f, paint)
            c.drawCircle(x + h * 0.25f, h * 0.34f, h * 0.08f, paint)
            paint.color = Color.rgb(40, 168, 84)
            c.drawOval(-w * 0.2f, h * 0.62f, w * 0.75f, h * 1.6f, paint)
            paint.color = Ui.green
            c.drawOval(w * 0.4f, h * 0.7f, w * 1.3f, h * 1.6f, paint)
            c.restore()
            ItemArt.ring(c, w * 0.7f, h * 0.46f, h * 0.13f)
        }
    }
}
