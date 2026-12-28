package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.animation.BounceInterpolator
import android.view.animation.OvershootInterpolator
import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.Slot
import app.emeraldgarden.haul.nextOut

/** The way from the start to the signpost, with a mark for each checkpoint. */
@SuppressLint("ViewConstructor")
class ProgressTrack(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var act: Act? = null
    private var progress = 0f
    private var reached = 0
    /** Where the marker is drawn. It glides to [progress], which comes a few times a second. */
    private var drawn = 0f
    private var lastDraw = 0L
    private var lit = -LIT_MS.toLong()

    fun show(act: Act, progress: Float, reached: Int) {
        if (act === this.act && progress == this.progress && reached == this.reached) return
        if (act !== this.act || !Ui.moving) drawn = progress else if (reached > this.reached) lit = SystemClock.uptimeMillis()
        this.act = act; this.progress = progress; this.reached = reached
        contentDescription = "${(progress * 100).toInt()} percent of the way, checkpoint $reached of ${act.checkpoints.size}"
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val a = act ?: return
        val now = SystemClock.uptimeMillis()
        val passed = (now - lastDraw).coerceIn(0, 50) / 50f
        lastDraw = now
        drawn = if (kotlin.math.abs(progress - drawn) < 0.0005f) progress else drawn + (progress - drawn) * 0.35f * passed
        val glow = (now - lit) / LIT_MS
        val d = resources.displayMetrics.density
        val left = 12 * d
        val right = width - 12 * d
        val y = height / 2f
        val at = { p: Float -> left + (right - left) * p }
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 5 * d
        paint.color = Ui.card
        c.drawLine(left, y, right, y, paint)
        paint.color = Ui.safe
        c.drawLine(left, y, at(drawn), y, paint)
        a.checkpoints.forEachIndexed { i, x ->
            paint.color = if (i < reached) Ui.accent else Ui.dim
            c.drawCircle(at(a.progress(x)), y, 6 * d, paint)
            // A checkpoint sends out a ring as it lights up.
            if (i == reached - 1 && glow < 1) { paint.alpha = ((1 - glow) * 140).toInt(); c.drawCircle(at(a.progress(x)), y, (6 + 12 * glow) * d, paint) }
            if (i >= reached) { paint.color = Ui.background; c.drawCircle(at(a.progress(x)), y, 3.5f * d, paint) }
        }
        paint.color = Ui.ink
        c.drawCircle(at(drawn), y, 10 * d, paint)
        if (drawn != progress || glow < 1) postInvalidateOnAnimation()
    }

    private companion object { const val LIT_MS = 600f }
}

/** What changed between two looks at the slots, so the view can show how. */
class SlotChange(before: List<Slot>, now: List<Slot>) {
    /** Slots with a new drop. */
    val landed: Set<Int> = now.indices.filter { i -> !now[i].banked && before.none { it.serial == now[i].serial } }.toSet()
    /** Slots where a drop took the place of another item. */
    val bumped: Set<Int> = landed.filter { it < before.size }.toSet()
    /** Slots whose item a death took. */
    val lost: List<Int> = before.indices.filter { i -> i !in bumped && now.none { it.serial == before[i].serial } }
    /** Slots a checkpoint just made safe. */
    val secured: Set<Int> = now.indices.filter { i -> now[i].banked && before.getOrNull(i)?.let { it.serial == now[i].serial && !it.banked } == true }.toSet()
}

/** The item slots. A lock marks a locked one, and orange the one that the next drop replaces. They sit in one row or in two, whichever makes them larger. New drops fall in from the top, and a death scatters what was not safe. As a small [bar] over the game they have finer lines, and new drops pop up from below. */
@SuppressLint("ViewConstructor")
class SlotsView(context: Context, private val count: Int, private val bar: Boolean = false, private val onSlot: ((Int) -> Unit)?) : View(context) {
    private val density = resources.displayMetrics.density * if (bar) 0.55f else 1f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * density }
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shackle = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Ui.ink }
    private val dashed = Paint(solid).apply { pathEffect = DashPathEffect(floatArrayOf(6 * density, 5 * density), 0f) }
    private val box = RectF()
    private val path = Path()
    private var slots = emptyList<Slot>()
    private class Flying(val item: Item, val slot: Int, val start: Long, val scatter: Boolean)
    private val flying = ArrayList<Flying>()
    private val landing = HashMap<Int, Long>()
    private val secured = HashMap<Int, Long>()
    private val bounce = if (bar) OvershootInterpolator(2.5f) else BounceInterpolator()

    /** The slot that a controller has selected. */
    private var cursor = 0

    init {
        minimumHeight = (112 * density).toInt()
        isFocusable = onSlot != null
        defaultFocusHighlightEnabled = false
    }

    override fun onFocusChanged(gained: Boolean, direction: Int, from: android.graphics.Rect?) {
        super.onFocusChanged(gained, direction, from)
        invalidate()
    }

    /** Moves over the slots, and out of them at the edges. A locks. */
    override fun onKeyDown(code: Int, event: KeyEvent): Boolean {
        val tap = onSlot ?: return super.onKeyDown(code, event)
        val across = columns
        val to = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (cursor % across > 0) cursor - 1 else return false
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (cursor % across < across - 1 && cursor + 1 < count) cursor + 1 else return false
            KeyEvent.KEYCODE_DPAD_UP -> if (cursor >= across) cursor - across else return false
            KeyEvent.KEYCODE_DPAD_DOWN -> if (cursor + across < count) cursor + across else return false
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { if (event.repeatCount == 0 && cursor in slots.indices) tap(cursor); return true }
            else -> return super.onKeyDown(code, event)
        }
        cursor = to
        invalidate()
        return true
    }

    /** With [animate], shows how the slots got from what they were to this. */
    fun show(slots: List<Slot>, animate: Boolean = false) {
        if (slots == this.slots) return
        if (animate && Ui.moving) {
            val now = SystemClock.uptimeMillis()
            val change = SlotChange(this.slots, slots)
            if (change.lost.isNotEmpty()) { landing.clear(); secured.clear() }
            for (i in change.landed) landing[i] = now
            for (i in change.bumped) flying += Flying(this.slots[i].item, i, now, false)
            for (i in change.lost) flying += Flying(this.slots[i].item, i, now, true)
            for (i in change.secured) secured[i] = now
        } else { landing.clear(); secured.clear(); flying.clear() }
        this.slots = slots
        contentDescription = if (slots.isEmpty()) "No items yet" else slots.joinToString { ItemArt.name(it.item) + (if (it.banked) ", safe" else "") + if (it.locked) ", locked" else "" }
        invalidate()
    }

    /** From one slot to the next. The rows stand along the slant, which takes some width. */
    private fun side(columns: Int): Float {
        val rows = (count + columns - 1) / columns
        return minOf(width / (columns + rows * Slab.SLANT), height.toFloat() / rows)
    }
    private val columns get() = listOf(count, (count + 1) / 2).maxBy(::side)
    private val rows get() = (count + columns - 1) / columns

    /** The upright square in the middle of slot [i]. Its sides lean over the edge of it. */
    private fun place(i: Int) {
        val gap = 6 * density
        val side = minOf(side(columns), LARGEST * density) - gap
        val step = side + gap
        val left = (width - columns * step - rows * step * Slab.SLANT) / 2 + gap / 2 + (rows - i / columns - 0.5f) * step * Slab.SLANT
        val top = (height - rows * (side + gap)) / 2 + gap / 2
        val x = left + i % columns * (side + gap)
        val y = top + i / columns * (side + gap)
        box.set(x, y, x + side, y + side)
    }

    private fun shape(): Path = path.lean(box.left - box.height() * Slab.SLANT / 2, box.top, box.right + box.height() * Slab.SLANT / 2, box.bottom, box.height() * Slab.SLANT)

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val out = if (onSlot != null || bar) slots.nextOut(count) else null
        for (i in 0 until count) {
            place(i)
            box.inset(2 * density, 2 * density)
            val slot = slots.getOrNull(i)
            fill.color = if (slot?.banked == true) Ui.card else Ui.background
            c.drawPath(shape(), fill)
            val line = if (slot?.banked == true || slot?.locked == true) solid else dashed
            line.color = if (i == out) Ui.warn else if (slot?.locked == true) Ui.ink else if (slot != null) Ui.safe else Ui.dim
            c.drawPath(path, line)
            val safe = secured[i]?.let { (now - it) / SECURE_MS } ?: 1f
            if (safe < 1) { line.color = Ui.ink; line.alpha = ((1 - safe) * 255).toInt(); c.drawPath(path, line) } else secured.remove(i)
            if (i in landing) continue
            slot?.let {
                ItemArt.draw(c, it.item, box.centerX(), box.centerY(), box.width() * 0.64f)
                if (ItemArt.sparkles(it.item)) ItemArt.twinkle(c, box.centerX(), box.centerY(), box.width() * 0.7f, if (Ui.moving) now else 0)
            }
            if (slot?.locked == true) padlock(c, box.right - box.width() * 0.12f, box.top + box.width() * 0.19f, box.width() * 0.13f)
        }
        if (isFocused && onSlot != null) {
            place(cursor)
            for ((color, width) in listOf(Ui.background to 8f, Ui.accent to 4f)) { mark.color = color; mark.strokeWidth = width * density; c.drawPath(shape(), mark) }
        }
        // The moving items come last, so they pass in front of the slots.
        flying.removeAll { now - it.start >= FLY_MS }
        for (f in flying) {
            place(f.slot)
            val t = (now - f.start) / FLY_MS
            val aside = if (f.scatter) (if (f.slot % 2 == 0) -1 else 1) * (0.5f + f.slot % 3 * 0.4f) * t * box.width() else 0f
            val down = (if (f.scatter) 3.2f * t * t - 1.4f * t else 0.6f * t) * box.height()
            c.saveLayerAlpha(null, ((1 - t) * 255).toInt())
            c.rotate(if (f.scatter) aside / box.width() * 120 else 0f, box.centerX() + aside, box.centerY() + down)
            ItemArt.draw(c, f.item, box.centerX() + aside, box.centerY() + down, box.width() * 0.64f)
            c.restore()
        }
        for ((i, start) in landing.toMap()) {
            val t = (now - start) / LAND_MS
            if (t >= 1) { landing.remove(i); invalidate() }
            val slot = slots.getOrNull(i) ?: continue
            place(i)
            val goal = box.centerY()
            val from = if (bar) box.height() * 1.6f else -(top + goal + box.height())
            ItemArt.draw(c, slot.item, box.centerX(), goal + from * (1 - bounce.getInterpolation(t.coerceIn(0f, 1f))), box.width() * 0.64f)
        }
        if (landing.isNotEmpty() || flying.isNotEmpty() || secured.isNotEmpty()) postInvalidateOnAnimation()
        else if (Ui.moving && isShown && slots.any { ItemArt.sparkles(it.item) }) postInvalidateDelayed(ItemArt.TWINKLE_EVERY)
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
            if (box.contains(event.x + (event.y - box.centerY()) * Slab.SLANT, event.y)) tap(i)
        }
        return true
    }

    private companion object {
        /** In dp. Larger slots would only be larger. */
        const val LARGEST = 132
        const val LAND_MS = 450f
        const val FLY_MS = 650f
        const val SECURE_MS = 700f
    }
}
