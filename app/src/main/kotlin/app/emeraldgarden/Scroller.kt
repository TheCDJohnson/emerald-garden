package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.animation.ValueAnimator
import android.widget.ScrollView

/** A see-through bar that shows where one is and how much more there is. It stays for as long as there is more. */
class ScrollMark(context: Context) {
    private val d = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    /** How wide the bar is with its dark edge. */
    val wide = 7 * d

    /** In a line of [size] from [x] and [y]: [at] of [range] is scrolled away, and [seen] fits at once. */
    fun draw(c: Canvas, x: Float, y: Float, size: Float, down: Boolean, at: Float, range: Float, seen: Float) {
        if (range <= 0) return
        val long = maxOf(size * seen / (seen + range), 28 * d).coerceAtMost(size)
        val from = (size - long) * (at / range).coerceIn(0f, 1f)
        fun bar(from: Float, long: Float, edge: Float, color: Int) {
            paint.color = color
            if (down) c.drawRect(x + edge, y + from + edge, x + wide - edge, y + from + long - edge, paint) else c.drawRect(x + from + edge, y + edge, x + from + long - edge, y + wide - edge, paint)
        }
        bar(0f, size, 0f, Color.argb(70, 0, 0, 0))
        bar(from, long, d, Color.argb(190, 255, 255, 255))
    }
}

/** A page or list that scrolls, with a [ScrollMark] at its right edge. All menus use this one. */
class Scroller(context: Context) : ScrollView(context) {
    private val mark = ScrollMark(context)
    init { isVerticalScrollBarEnabled = false }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val room = height - paddingTop - paddingBottom
        val more = (if (childCount == 0) 0 else getChildAt(0).height) - room
        val edge = 3 * resources.displayMetrics.density
        mark.draw(canvas, width - paddingRight - mark.wide - edge, scrollY + paddingTop + edge, room - 2 * edge, true, scrollY.toFloat(), more.toFloat(), room.toFloat())
    }
}

/** The games side by side: as large as the height allows, dragged from side to side, with a [ScrollMark] underneath. */
@SuppressLint("ViewConstructor")
class CardRow(context: Context) : ViewGroup(context) {
    private val mark = ScrollMark(context)
    private val gap = Ui.dp(context, 14)
    /** The room for the bar. */
    private val under = Ui.dp(context, 20)
    private val slop = Ui.dp(context, 8)
    private var wide = 0
    private val range get() = maxOf(0, wide - width)
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastAt = 0L
    private var speed = 0f
    private var dragging = false
    private var onBar = false
    private var glide: ValueAnimator? = null
    /** Selected before there was a layout. */
    private var waiting: View? = null

    init { clipChildren = false; setWillNotDraw(false) }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        val cards = (0 until childCount).map { getChildAt(it) as GameCard }
        // Without a height of its own it takes the least that still looks good, and the page scrolls when even that is too much.
        val given = if (MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED) 0 else MeasureSpec.getSize(heightSpec)
        // Our own pictures are square, until boxes stand next to them.
        val usual = if (cards.any { it.art.cover != null }) GameArt.BOX else 1f
        val edges = Ui.dp(context, 8)
        fun wide(card: GameCard, side: Int) = Math.round((side - edges) * (card.art.shape ?: usual)) + edges
        var text = 0
        var side = 0
        fun lay() {
            text = cards.maxOfOrNull { it.textHeight() } ?: 0
            side = (given - text - under).coerceIn(Ui.dp(context, 132), Ui.dp(context, 330).coerceAtMost(maxOf(width * 3 / 4, Ui.dp(context, 132))))
        }
        for (card in cards) card.letters(GameCard.NAME, GameCard.LINE)
        lay()
        // The longest name decides for all, and what smaller letters leave goes to the pictures.
        val sizes = cards.map { it.sizes(wide(it, side)) }
        if (sizes.isNotEmpty()) for (card in cards) card.letters(sizes.minOf { it.first }, sizes.minOf { it.second })
        lay()
        for (card in cards) card.measure(MeasureSpec.makeMeasureSpec(wide(card, side), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(side + text, MeasureSpec.EXACTLY))
        wide = cards.sumOf { it.measuredWidth + gap } - gap
        setMeasuredDimension(width, maxOf(given, side + text + under))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var x = maxOf(0, (r - l - wide) / 2)
        for (i in 0 until childCount) getChildAt(i).run {
            val y = maxOf(0, (b - t - under - measuredHeight) / 2)
            layout(x, y, x + measuredWidth, y + measuredHeight)
            x += measuredWidth + gap
        }
        moveTo(scrollX)
        waiting?.let { waiting = null; moveTo(middle(it)) }
    }

    private fun moveTo(x: Int) = scrollTo(x.coerceIn(0, range), 0)
    private fun middle(v: View) = v.left + v.width / 2 - width / 2

    private fun glide(to: Int) {
        glide?.cancel()
        val goal = to.coerceIn(0, range)
        if (!Ui.moving || goal == scrollX) return moveTo(goal)
        glide = ValueAnimator.ofInt(scrollX, goal).apply {
            duration = 260
            interpolator = DecelerateInterpolator()
            addUpdateListener { moveTo(it.animatedValue as Int) }
            start()
        }
    }

    /** Brings [card] into the middle at once. */
    fun show(card: View) { glide?.cancel(); if (isLayoutRequested) waiting = card; if (card.width > 0) moveTo(middle(card)) }

    /** What a controller selects comes to the middle. */
    override fun requestChildFocus(child: View, focused: View?) {
        super.requestChildFocus(child, focused)
        if (isLayoutRequested) waiting = child
        if (child.width > 0 && !isInTouchMode) glide(middle(child))
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> begin(e)
            MotionEvent.ACTION_MOVE -> if (!dragging && range > 0 && kotlin.math.abs(e.x - downX) > slop && kotlin.math.abs(e.x - downX) > kotlin.math.abs(e.y - downY)) take(e)
        }
        return dragging
    }

    private fun begin(e: MotionEvent) {
        glide?.cancel()
        downX = e.x; downY = e.y; lastX = e.x; lastAt = e.eventTime; speed = 0f
        dragging = false
        onBar = range > 0 && e.y > height - under
    }
    private fun take(e: MotionEvent) { dragging = true; lastX = e.x; parent?.requestDisallowInterceptTouchEvent(true) }

    @SuppressLint("ClickableViewAccessibility") // The cards are what one can click.
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (range == 0) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { begin(e); if (onBar) { take(e); toBar(e.x) } }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && kotlin.math.abs(e.x - downX) > slop) take(e)
                if (dragging && onBar) toBar(e.x) else if (dragging) {
                    val by = lastX - e.x
                    speed = speed * 0.5f + by / maxOf(1, e.eventTime - lastAt) * 0.5f
                    lastX = e.x
                    lastAt = e.eventTime
                    moveTo(scrollX + Math.round(by))
                }
            }
            MotionEvent.ACTION_UP -> { if (dragging && !onBar && kotlin.math.abs(speed) > 0.2f) glide(scrollX + (speed * 300).toInt()); dragging = false }
            MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    private fun toBar(x: Float) { val seen = width.toFloat() / wide; moveTo(((x / width - seen / 2) / (1 - seen) * range).toInt()) }

    /** The wheel of a mouse. */
    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.action != MotionEvent.ACTION_SCROLL || range == 0) return super.onGenericMotionEvent(e)
        glide(scrollX - (e.getAxisValue(MotionEvent.AXIS_VSCROLL) * width / 4).toInt())
        return true
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        mark.draw(canvas, scrollX.toFloat(), height - mark.wide - resources.displayMetrics.density, width.toFloat(), false, scrollX.toFloat(), range.toFloat(), width.toFloat())
    }

    override fun generateDefaultLayoutParams() = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
}
