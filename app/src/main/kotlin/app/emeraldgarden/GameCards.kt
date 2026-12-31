package app.emeraldgarden

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.emeraldgarden.Ui.below
import kotlin.math.sin

/** A small landscape in the [colors] of a game's zones, our own and different for each. Gray without the game. */
class Landscape(private val colors: List<Int>, private val seed: Int, private val here: Boolean) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    fun draw(c: Canvas, box: RectF, d: Float) {
        val w = box.width()
        val h = box.height()
        c.save()
        c.clipRect(box)
        c.translate(box.left, box.top)
        paint.style = Paint.Style.FILL
        val base = tone(colors[0])
        paint.color = Ui.mix(base, Ui.background, 0.35f)
        c.drawRect(0f, 0f, w, h, paint)
        // Bands of light behind the sun.
        val sun = 0.62f + seed % 5 * 0.06f
        for (i in 3 downTo 1) { paint.color = Ui.mix(base, Color.WHITE, 0.10f * (4 - i)); c.drawCircle(w * sun, h * 0.42f, h * 0.17f * i, paint) }
        for (layer in 0..2) {
            paint.color = Ui.mix(tone(colors[(layer + 1) % colors.size]), Ui.background, 0.45f - layer * 0.2f)
            val top = h * (0.40f + layer * 0.12f)
            path.reset()
            path.moveTo(0f, h)
            var x = 0f
            val each = 4 * d
            while (x <= w + each) {
                val at = x / w * (5f + seed % 3 + layer) + seed * 0.7f + layer * 2.1f
                path.lineTo(x, top + h * 0.09f * (sin(at) + 0.45f * sin(at * 2.3f + seed)))
                x += each
            }
            path.lineTo(w, h)
            path.close()
            c.drawPath(path, paint)
        }
        c.restore()
        if (here) for (i in 0..2) ItemArt.ring(c, box.left + w * (0.13f + i * 0.09f), box.top + h * (0.34f - 0.07f * (i % 2)), minOf(h * 0.09f, 10 * d))
    }

    private fun tone(color: Int) = if (here) color else (Color.red(color) * 30 + Color.green(color) * 59 + Color.blue(color) * 11).div(100).let { g -> Ui.mix(Color.rgb(g, g, g), Ui.card, 0.6f) }
}

/** One game on the page where the player picks one: its landscape, its name and how far they are in it. A game that is not here is gray and asks for its file. */
@SuppressLint("ViewConstructor")
class GameCard(context: Context, val title: String, private val land: Landscape, private val gray: Landscape, onClick: (GameCard) -> Unit) : FrameLayout(context) {
    private val name = Ui.text(context, title, 17f, Ui.ink, true).apply { maxLines = 1; isAllCaps = false; text = title.uppercase() }
    private val says = Ui.text(context, "", 13f, Ui.dim).apply { maxLines = 1 }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val d = resources.displayMetrics.density
    private var part = 0f
    var here = false
        private set

    init {
        setWillNotDraw(false)
        isClickable = true
        isFocusable = true
        defaultFocusHighlightEnabled = false
        setOnClickListener { onClick(this) }
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(214, 17, 17, 28))
            setPadding(Ui.dp(context, 12), Ui.dp(context, 4), Ui.dp(context, 10), Ui.dp(context, 9))
            below(name, 0)
            below(says, 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM).apply { val e = Ui.dp(context, 3); setMargins(e, 0, e, e) })
        setOnFocusChangeListener { v, on -> invalidate(); v.animate().scaleX(if (on) 1.03f else 1f).scaleY(if (on) 1.03f else 1f).setDuration(if (Ui.moving) 120 else 0).start() }
    }

    /** A long name gets smaller letters rather than an end that is missing. */
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val room = MeasureSpec.getSize(widthSpec) - Ui.dp(context, 6 + 22 + 2)
        name.textSize = 17f
        name.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        val wide = name.measuredWidth
        if (room > 0 && wide > room) name.textSize = maxOf(11f, 16.8f * room / wide)
        super.onMeasure(widthSpec, heightSpec)
    }

    /** [mark] is the check mark that may still light up. [part] of the levels are cleared. */
    fun show(here: Boolean, says: String, part: Float, mark: CharSequence) {
        this.here = here
        this.part = part
        name.text = if (here) Ui.checks(android.text.TextUtils.concat(title.uppercase(), mark)) else title.uppercase()
        name.setTextColor(if (here) Ui.ink else Color.rgb(150, 153, 180))
        this.says.text = says
        contentDescription = "$title. $says"
        invalidate()
    }

    /** The landscape for [Zoom], which goes on from here. */
    val scene get() = land

    override fun onDraw(c: Canvas) {
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        paint.color = if (isFocused) Ui.accent else if (here) Ui.safe else Ui.card
        c.drawRect(box, paint)
        val edge = 3 * d
        box.inset(edge, edge)
        (if (here) land else gray).draw(c, box, d)
    }

    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        if (!here) return
        // How much of the game is done, along the lower edge.
        val edge = 3 * d
        paint.color = Ui.card
        c.drawRect(edge, height - 7 * d, width - edge, height - edge, paint)
        paint.color = Ui.accent
        c.drawRect(edge, height - 7 * d, edge + (width - 2 * edge) * part, height - edge, paint)
    }
}

/** The landscape of a chosen game grows from its card until it fills the screen, and then gives way to the game's levels. */
class Zoom(context: Context) : View(context) {
    private val from = RectF()
    private val box = RectF()
    private var at = 0f
    private var land: Landscape? = null
    var busy = false
        private set

    // Not gone, which would leave it without a size.
    init { visibility = INVISIBLE }

    fun over(card: GameCard, change: () -> Unit) {
        if (busy) return
        if (!Ui.moving || width == 0) return change()
        val a = IntArray(2).also(card::getLocationInWindow)
        val b = IntArray(2).also(::getLocationInWindow)
        from.set((a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat(), (a[0] - b[0] + card.width).toFloat(), (a[1] - b[1] + card.height).toFloat())
        land = card.scene
        busy = true
        alpha = 1f
        at = 0f
        visibility = VISIBLE
        run(0f, 1f, 340) {
            change()
            run(1f, 0f, 260, fade = true) { visibility = INVISIBLE; land = null; busy = false }
        }
    }

    private fun run(a: Float, b: Float, ms: Long, fade: Boolean = false, then: () -> Unit) = ValueAnimator.ofFloat(a, b).apply {
        duration = ms
        interpolator = AccelerateDecelerateInterpolator()
        addUpdateListener { val v = it.animatedValue as Float; if (fade) alpha = v else at = v; invalidate() }
        addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(animation: Animator) = then() })
        start()
    }

    override fun onDraw(c: Canvas) {
        val go = { x: Float, y: Float -> x + (y - x) * at }
        box.set(go(from.left, 0f), go(from.top, 0f), go(from.right, width.toFloat()), go(from.bottom, height.toFloat()))
        land?.draw(c, box, resources.displayMetrics.density * (1 + at))
    }

    /** Nothing under it can be pressed twice. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) = true
}
