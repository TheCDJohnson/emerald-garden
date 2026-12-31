package app.emeraldgarden

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator

/** Four corners that lean to the right, like "/". */
internal fun Path.lean(left: Float, top: Float, right: Float, bottom: Float, by: Float): Path {
    rewind()
    moveTo(left + by, top); lineTo(right, top); lineTo(right - by, bottom); lineTo(left, bottom)
    close()
    return this
}

/**
 * The shape everything in the app is made of: a flat, straight slab with a hard shadow. [edge] is a strip of color at its
 * left. It lights up under a finger, and gets a line around it when a gamepad selects it.
 */
class Slab(context: Context, private val color: Int, private val edge: Int = 0, private val shadow: Boolean = true) : Drawable() {
    private val d = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3 * d; color = Color.WHITE; strokeJoin = Paint.Join.MITER }
    private val path = Path()
    /** How much of it is filled with [filling], from the left, 0 to 1. */
    var filled = 0f
        set(value) { field = value; invalidateSelf() }
    var filling = 0
    private var pressed = false
    private var focused = false

    override fun isStateful() = true
    override fun onStateChange(state: IntArray): Boolean {
        val p = android.R.attr.state_pressed in state
        val f = android.R.attr.state_focused in state
        if (p == pressed && f == focused) return false
        pressed = p; focused = f
        invalidateSelf()
        return true
    }

    override fun draw(c: Canvas) {
        val b = bounds
        val drop = if (shadow) 3 * d else 0f
        val right = b.right - drop
        val bottom = b.bottom - drop
        val by = (bottom - b.top) * SLANT
        if (shadow) { paint.color = SHADOW; c.drawPath(path.lean(b.left + drop, b.top + drop, b.right.toFloat(), b.bottom.toFloat(), by), paint) }
        paint.color = if (pressed) Ui.mix(color, Color.WHITE, 0.35f) else color
        c.drawPath(path.lean(b.left.toFloat(), b.top.toFloat(), right, bottom, by), paint)
        if (filled > 0) {
            c.save()
            c.clipPath(path)
            paint.color = filling
            c.drawPath(path.lean(b.left - by, b.top.toFloat(), b.left - by + (right - b.left + 2 * by) * filled, bottom, by), paint)
            c.restore()
        }
        if (edge != 0) { paint.color = edge; c.drawPath(path.lean(b.left.toFloat(), b.top.toFloat(), b.left + by + 5 * d, bottom, by), paint) }
        if (focused) {
            val i = 1.5f * d
            path.lean(b.left + i, b.top + i, right - i, bottom - i, by)
            // White alone gets lost on yellow.
            line.color = Ui.background
            line.strokeWidth = 9 * d
            c.drawPath(path, line)
            line.color = Color.WHITE
            line.strokeWidth = 4 * d
            c.drawPath(path, line)
        }
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        private val SHADOW = Color.argb(120, 0, 0, 0)
        /** How far everything in the app leans to the right for each step up. Nothing does since 0.56: all of it stands straight. It was 0.24. */
        const val SLANT = 0f
    }
}

/** What lies behind a page: a strong flat color with stripes that drift, and a large broken ring that turns. */
@SuppressLint("ViewConstructor")
class Backdrop(context: Context, private var color: Int, /** False keeps it still, for when a game needs all of the device. */ private val moves: Boolean = true) : View(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val box = RectF()
    private var before = color
    private var since = 0L

    /** The new color sweeps over the old one. */
    fun turnTo(color: Int) {
        if (color == this.color) return
        before = this.color
        this.color = color
        since = SystemClock.uptimeMillis()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val sweep = if (Ui.moving) ((now - since) / SWEEP_MS).coerceIn(0f, 1f) else 1f
        val clock = if (moves && Ui.moving) now % 3_600_000 / 1000f else 0f
        if (sweep < 1) scene(c, before, clock)
        c.save()
        if (sweep < 1) c.clipPath(path.lean(-height.toFloat(), 0f, -height + (width + 2f * height) * sweep, height.toFloat(), height * Slab.SLANT))
        scene(c, color, clock)
        c.restore()
        if (sweep < 1 || (moves && Ui.moving)) postInvalidateOnAnimation()
    }

    private fun scene(c: Canvas, color: Int, clock: Float) {
        val h = height.toFloat()
        c.drawColor(color)
        val step = 120 * d
        paint.color = Ui.mix(color, Color.WHITE, 0.11f)
        var x = -h - step + clock * 14 * d % step
        while (x < width) { c.drawPath(path.lean(x, 0f, x + step / 2 + h * Slab.SLANT, h, h * Slab.SLANT), paint); x += step }
        val r = h * 0.52f
        ring.color = Ui.mix(color, Color.BLACK, 0.13f)
        ring.strokeWidth = r * 0.2f
        val cx = width - r * 0.55f
        val cy = h - r * 0.45f
        box.set(cx - r, cy - r, cx + r, cy + r)
        for (i in 0 until 8) c.drawArc(box, clock * 9 + i * 45f, 31f, false, ring)
        ring.strokeWidth = r * 0.07f
        box.inset(r * 0.28f, r * 0.28f)
        for (i in 0 until 3) c.drawArc(box, -clock * 16 + i * 120f, 84f, false, ring)
        // A dark corner at the top left and one at the bottom right.
        paint.color = Ui.mix(color, Color.BLACK, 0.22f)
        path.rewind(); path.moveTo(0f, 0f); path.lineTo(h * Slab.SLANT, 0f); path.lineTo(0f, h); path.close()
        c.drawPath(path, paint)
    }

    private companion object { const val SWEEP_MS = 420f }
}

/** Leaning bands that rush over the whole screen and hide a change of page. */
@SuppressLint("ViewConstructor")
class Wipe(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    /** 0 is open, 1 is covered, and 2 open again on the other side. */
    private var at = 0f
    private var bands = BANDS
    private var running: Animator? = null
    /** The screen is or will be covered. */
    val busy get() = running != null

    init { visibility = GONE }

    /** Covers the screen, does [change], and opens it again unless [stay]. With a [color], all bands are of it. */
    fun over(stay: Boolean = false, color: Int? = null, change: () -> Unit) {
        if (busy) return
        bands = color?.let { listOf(mix(it, Color.WHITE, 0.45f), mix(it, Color.BLACK, 0.35f), it) } ?: BANDS
        if (!Ui.moving || width == 0) return change()
        go(0f, 1f) {
            change()
            if (!stay) go(1f, 2f) { visibility = GONE }
        }
    }

    /** Opens a screen that stayed covered. */
    fun open() {
        if (visibility != VISIBLE || at < 1f || busy) return
        go(1f, 2f) { visibility = GONE }
    }

    private fun go(from: Float, to: Float, then: () -> Unit) {
        visibility = VISIBLE
        running = ValueAnimator.ofFloat(from, to).apply {
            duration = HALF_MS
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { this@Wipe.at = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) { running = null; this@Wipe.at = to; invalidate(); then() }
            })
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val h = height.toFloat()
        val by = h * Slab.SLANT
        val way = width + by
        bands.forEachIndexed { i, color ->
            // The bands come one after the other and leave the same way, the dark one covering all of it.
            val late = i * 0.14f
            val front = ((at - late) / (1 - BANDS.lastIndex * 0.14f)).coerceIn(0f, 1f)
            val back = ((at - 1 - (BANDS.lastIndex - i) * 0.14f) / (1 - BANDS.lastIndex * 0.14f)).coerceIn(0f, 1f)
            if (front <= back) return@forEachIndexed
            paint.color = color
            c.drawPath(path.lean(-by + way * back, 0f, way * front, h, by), paint)
        }
    }

    /** Nothing under it can be pressed twice. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) = true

    private fun mix(a: Int, b: Int, part: Float): Int {
        fun one(shift: Int) = (a shr shift and 255) + (((b shr shift and 255) - (a shr shift and 255)) * part).toInt()
        return Color.rgb(one(16), one(8), one(0))
    }

    private companion object {
        const val HALF_MS = 260L
        val BANDS = listOf(Ui.accent, Ui.red, Ui.background)
    }
}

/** A row of leaning blocks that light up one after the other while the player waits. */
class Waiting(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onMeasure(widthSpec: Int, heightSpec: Int) = setMeasuredDimension((COUNT * 26 * d).toInt(), (16 * d).toInt())

    override fun onDraw(c: Canvas) {
        val lit = (SystemClock.uptimeMillis() / 130 % (COUNT + 2)).toInt()
        for (i in 0 until COUNT) {
            paint.color = if (i == lit) Ui.accent else if (i == lit - 1) Ui.accentShade else Ui.card
            c.drawPath(path.lean(i * 26 * d, 0f, i * 26 * d + 24 * d, height.toFloat(), height * Slab.SLANT), paint)
        }
        if (Ui.moving && isShown) postInvalidateDelayed(65)
    }

    private companion object { const val COUNT = 6 }
}

object Fly {
    /** Lets [views] rush in from the side one after the other and bounce into place. */
    fun into(views: List<View>, fromRight: Boolean = false, after: Long = 0) {
        if (!Ui.moving) return
        views.forEachIndexed { i, v ->
            v.animate().cancel()
            val far = v.resources.displayMetrics.widthPixels * 0.7f
            v.translationX = if (fromRight) far else -far
            v.alpha = 0f
            v.animate().translationX(0f).alpha(1f).setStartDelay(after + i * 55L).setDuration(380).setInterpolator(OvershootInterpolator(0.9f)).withLayer().start()
        }
    }

    /** Slams [v] down from large to its own size. */
    fun slam(v: View, after: Long = 0) {
        if (!Ui.moving) return
        v.animate().cancel()
        v.scaleX = 1.9f; v.scaleY = 1.9f; v.alpha = 0f
        v.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(after).setDuration(240).setInterpolator(OvershootInterpolator(1.6f)).start()
    }

    /** Blinks [v] a few times, as an answer to a choice, and then does [then]. */
    fun blink(v: View, then: () -> Unit) {
        if (!Ui.moving) return then()
        ValueAnimator.ofInt(0, 5).apply {
            duration = 260
            addUpdateListener { v.alpha = if (it.animatedValue as Int % 2 == 0) 1f else 0.35f }
            addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(animation: Animator) { v.alpha = 1f; then() } })
            start()
        }
    }

    /** Shakes its head: not now. */
    fun no(v: View) {
        if (!Ui.moving) return
        val far = 7 * v.resources.displayMetrics.density
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 280
            addUpdateListener { val t = it.animatedValue as Float; v.translationX = far * (1 - t) * kotlin.math.sin(t * 6 * Math.PI).toFloat() }
            start()
        }
    }
}
