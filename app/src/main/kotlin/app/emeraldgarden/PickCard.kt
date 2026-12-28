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

/** One of two ways to have something, to choose with a tap: a little picture and its name. */
@SuppressLint("ViewConstructor")
class PickCard(context: Context, private val label: String, picture: LittlePicture, onClick: () -> Unit) : LinearLayout(context) {
    private val name = Ui.text(context, label, 20f, Ui.ink, true)
    private val says = Ui.text(context, "", 13f, Ui.dim)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        val pad = Ui.dp(context, 8)
        setPadding(pad, pad, pad, pad + Ui.dp(context, 3))
        addView(picture, LayoutParams(Ui.dp(context, picture.across), Ui.dp(context, 56)))
        for (text in listOf(name, says)) { text.gravity = Gravity.CENTER; addView(text, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)) }
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
        show(false, "")
    }

    fun show(chosen: Boolean, text: String) {
        Ui.paint(this, if (chosen) Ui.accent else Ui.card)
        name.setTextColor(if (chosen) Ui.background else Ui.ink)
        says.setTextColor(if (chosen) Ui.background else Ui.dim)
        says.text = text
        isSelected = chosen
        contentDescription = "$label. $text." + if (chosen) " Chosen." else ""
    }
}

/** A console's screen, [across] wide, with a hill, a cloud and a ring on it, and what [Kind] adds. */
@SuppressLint("ViewConstructor")
class LittlePicture(context: Context, private val kind: Kind) : View(context) {
    enum class Kind { WIDE, CLASSIC, BUTTONS, TOUCH }

    val across = when (kind) { Kind.CLASSIC -> 75; Kind.BUTTONS -> 128; else -> 100 }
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
        // The buttons stand beside the screen, or on it.
        val grip = if (kind == Kind.BUTTONS) 26 * d else 0f
        box.inset(4 * d + grip, 4 * d)
        c.save()
        path.reset()
        path.addRoundRect(box, 3 * d, 3 * d, Path.Direction.CW)
        c.clipPath(path)
        c.drawColor(Color.rgb(64, 156, 255))
        val at = { part: Float -> box.left + box.width() * part }
        paint.color = Color.WHITE
        val x = at(if (kind == Kind.CLASSIC) 0.3f else 0.24f)
        c.drawCircle(x, h * 0.33f, h * 0.09f, paint)
        c.drawCircle(x + h * 0.12f, h * 0.29f, h * 0.12f, paint)
        c.drawCircle(x + h * 0.25f, h * 0.34f, h * 0.08f, paint)
        paint.color = Color.rgb(40, 168, 84)
        c.drawOval(at(-0.2f), h * 0.62f, at(0.75f), h * 1.6f, paint)
        paint.color = Ui.green
        c.drawOval(at(0.4f), h * 0.7f, at(1.3f), h * 1.6f, paint)
        c.restore()
        ItemArt.ring(c, at(0.7f), h * if (kind == Kind.TOUCH) 0.3f else 0.46f, h * 0.13f)
        if (kind == Kind.BUTTONS) { cross(c, 16 * d, h * 0.5f, 9 * d); button(c, w - 20 * d, h * 0.62f, 6 * d, Ui.red); button(c, w - 11 * d, h * 0.36f, 6 * d, Ui.accent) }
        if (kind == Kind.TOUCH) { cross(c, 21 * d, h - 20 * d, 11 * d); button(c, w - 21 * d, h - 20 * d, 10 * d, Ui.accent) }
    }

    private fun cross(c: Canvas, x: Float, y: Float, r: Float) {
        paint.color = Color.WHITE
        c.drawRect(x - r, y - r / 3, x + r, y + r / 3, paint)
        c.drawRect(x - r / 3, y - r, x + r / 3, y + r, paint)
    }

    private fun button(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        paint.color = Color.WHITE
        c.drawCircle(x, y, r, paint)
        paint.color = color
        c.drawCircle(x, y, r - 1.5f * d, paint)
    }
}
