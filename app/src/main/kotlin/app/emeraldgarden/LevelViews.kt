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

/** The item slots, in one row where they fit at a size a finger can hit, else in two rows. */
@SuppressLint("ViewConstructor")
class SlotsView(context: Context, private val count: Int, private val onSlot: (Int) -> Unit) : View(context) {
    private val density = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * density }
    private val dashed = Paint(solid).apply { pathEffect = DashPathEffect(floatArrayOf(6 * density, 5 * density), 0f) }
    private val box = RectF()
    private var slots = emptyList<Slot>()
    private var choosing = false

    init { minimumHeight = (112 * density).toInt() }

    fun show(slots: List<Slot>, choosing: Boolean) {
        if (slots == this.slots && choosing == this.choosing) return
        this.slots = slots
        this.choosing = choosing
        contentDescription = if (slots.isEmpty()) "No items yet" else slots.joinToString { ItemArt.name(it.item) + if (it.banked) ", safe" else "" }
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
        for (i in 0 until count) {
            place(i)
            box.inset(2 * density, 2 * density)
            val slot = slots.getOrNull(i)
            fill.color = if (slot?.banked == true) Ui.card else Ui.background
            c.drawRoundRect(box, round, round, fill)
            val line = if (slot?.banked == true) solid else dashed
            line.color = if (choosing) Ui.warn else if (slot != null) Ui.accent else Ui.card
            c.drawRoundRect(box, round, round, line)
            slot?.let { ItemArt.draw(c, it.item, box.centerX(), box.centerY(), box.width() * 0.68f) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!choosing) return false
        if (event.action == MotionEvent.ACTION_DOWN) for (i in 0 until count) {
            place(i)
            if (box.contains(event.x, event.y)) onSlot(i)
        }
        return true
    }
}

/** One item, for the "slots are full" line. [left] is the share of its time that remains. */
@SuppressLint("ViewConstructor")
class WaitingItem(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4 * resources.displayMetrics.density; color = Ui.warn }
    private var item: app.emeraldgarden.haul.Item? = null
    private var left = 0f

    fun show(item: app.emeraldgarden.haul.Item?, left: Float) { this.item = item; this.left = left; invalidate() }

    override fun onDraw(c: Canvas) {
        val it = item ?: return
        val inset = paint.strokeWidth
        c.drawArc(inset, inset, width - inset, height - inset, -90f, 360 * left, false, paint)
        ItemArt.draw(c, it, width / 2f, height / 2f, width * 0.6f)
    }
}
