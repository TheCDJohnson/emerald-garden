package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import app.emeraldgarden.haul.Slot
import app.emeraldgarden.haul.nextOut

/** The way from the start to the signpost, with a mark for each checkpoint. */
@SuppressLint("ViewConstructor")
class ProgressTrack(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var act: Act? = null
    private var progress = 0f
    private var reached = 0

    fun show(act: Act, progress: Float, reached: Int) {
        if (act === this.act && progress == this.progress && reached == this.reached) return
        this.act = act; this.progress = progress; this.reached = reached
        contentDescription = "${(progress * 100).toInt()} percent of the way, checkpoint $reached of ${act.checkpoints.size}"
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val a = act ?: return
        val d = resources.displayMetrics.density
        val left = 12 * d
        val right = width - 12 * d
        val y = height / 2f
        val at = { p: Float -> left + (right - left) * p }
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 5 * d
        paint.color = Ui.card
        c.drawLine(left, y, right, y, paint)
        paint.color = Ui.accent
        c.drawLine(left, y, at(progress), y, paint)
        a.checkpoints.forEachIndexed { i, x ->
            paint.color = if (i < reached) Ui.accent else Ui.dim
            c.drawCircle(at(a.progress(x)), y, 6 * d, paint)
            if (i >= reached) { paint.color = Ui.background; c.drawCircle(at(a.progress(x)), y, 3.5f * d, paint) }
        }
        paint.color = Ui.ink
        c.drawCircle(at(progress), y, 10 * d, paint)
    }
}

/** The item slots. A lock marks a locked one, and orange the one that the next drop replaces. They sit in one row where they fit at a size a finger can hit, else in two rows. */
@SuppressLint("ViewConstructor")
class SlotsView(context: Context, private val count: Int, private val onSlot: ((Int) -> Unit)?) : View(context) {
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * density }
    private val shackle = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Ui.ink }
    private val dashed = Paint(solid).apply { pathEffect = DashPathEffect(floatArrayOf(6 * density, 5 * density), 0f) }
    private val box = RectF()
    private var slots = emptyList<Slot>()

    init { minimumHeight = (112 * density).toInt() }

    fun show(slots: List<Slot>) {
        if (slots == this.slots) return
        this.slots = slots
        contentDescription = if (slots.isEmpty()) "No items yet" else slots.joinToString { ItemArt.name(it.item) + (if (it.banked) ", safe" else "") + if (it.locked) ", locked" else "" }
        invalidate()
    }

    private val columns get() = if (width / count >= 56 * density) count else (count + 1) / 2
    private val rows get() = (count + columns - 1) / columns

    /** The square of slot [i]. */
    private fun place(i: Int) {
        val gap = 6 * density
        val side = minOf(width.toFloat() / columns, height.toFloat() / rows) - gap
        val left = (width - columns * (side + gap)) / 2 + gap / 2
        val top = (height - rows * (side + gap)) / 2 + gap / 2
        val x = left + i % columns * (side + gap)
        val y = top + i / columns * (side + gap)
        box.set(x, y, x + side, y + side)
    }

    override fun onDraw(c: Canvas) {
        val round = 10 * density
        val out = if (onSlot != null) slots.nextOut(count) else null
        for (i in 0 until count) {
            place(i)
            box.inset(2 * density, 2 * density)
            val slot = slots.getOrNull(i)
            fill.color = if (slot?.banked == true) Ui.card else Ui.background
            c.drawRoundRect(box, round, round, fill)
            val line = if (slot?.banked == true || slot?.locked == true) solid else dashed
            line.color = if (i == out) Ui.warn else if (slot?.locked == true) Ui.ink else if (slot != null) Ui.accent else Ui.card
            c.drawRoundRect(box, round, round, line)
            slot?.let { ItemArt.draw(c, it.item, box.centerX(), box.centerY(), box.width() * 0.68f) }
            if (slot?.locked == true) padlock(c, box.right - box.width() * 0.17f, box.top + box.width() * 0.19f, box.width() * 0.13f)
        }
    }

    private fun padlock(c: Canvas, x: Float, y: Float, r: Float) {
        fill.color = Ui.background
        c.drawCircle(x, y, r * 1.55f, fill)
        shackle.strokeWidth = r * 0.36f
        c.drawArc(x - r * 0.55f, y - r * 1.05f, x + r * 0.55f, y + r * 0.35f, 180f, 180f, false, shackle)
        fill.color = Ui.ink
        c.drawRoundRect(x - r * 0.85f, y - r * 0.3f, x + r * 0.85f, y + r * 0.95f, r * 0.25f, r * 0.25f, fill)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val tap = onSlot ?: return false
        if (event.action == MotionEvent.ACTION_DOWN) for (i in slots.indices) {
            place(i)
            if (box.contains(event.x, event.y)) tap(i)
        }
        return true
    }
}
