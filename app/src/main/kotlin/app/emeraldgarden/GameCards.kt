package app.emeraldgarden

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.LinearLayout
import app.emeraldgarden.Ui.below

/** One game on the page where the player picks one: its square picture, and under it its name, what it ran on, and how far they are in it. A game that is not here is gray and asks for its file. */
@SuppressLint("ViewConstructor")
class GameCard(context: Context, val title: String, onClick: (GameCard) -> Unit) : LinearLayout(context) {
    private val info = GameInfo.of(title)
    val art = GameArt(info)
    private val name = Ui.text(context, title, NAME, Ui.ink, true).apply { maxLines = 1; isAllCaps = false; text = title.uppercase() }
    private val about = Ui.text(context, "${info.system}, ${info.year}", 13f, Ui.dim).apply { maxLines = 1 }
    private val says = Ui.text(context, "", 13f, Ui.accent).apply { maxLines = 1 }
    private val edge = Ui.dp(context, 4)
    private var part = 0f
    var here = false
        private set

    val picture = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val box = RectF()
        override fun onDraw(c: Canvas) {
            box.set(0f, 0f, width.toFloat(), height.toFloat())
            art.draw(c, box, here)
            if (!here) return
            // How much of the game is done, along the lower edge.
            val high = 5 * resources.displayMetrics.density
            paint.color = Ui.background
            c.drawRect(0f, height - high, box.right, box.bottom, paint)
            paint.color = Ui.accent
            c.drawRect(0f, height - high + high / 5, box.right * part, box.bottom, paint)
        }
    }
    private val words = LinearLayout(context).apply {
        orientation = VERTICAL
        setBackgroundColor(Ui.background)
        setPadding(Ui.dp(context, 10), Ui.dp(context, 4), Ui.dp(context, 8), Ui.dp(context, 7))
        below(name, 0)
        below(about, 0)
        below(says, 0)
    }

    init {
        orientation = VERTICAL
        isClickable = true
        isFocusable = true
        defaultFocusHighlightEnabled = false
        setPadding(edge, edge, edge, edge)
        setOnClickListener { onClick(this) }
        addView(picture, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(words, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        setOnFocusChangeListener { v, on -> frame(); v.animate().scaleX(if (on) 1.03f else 1f).scaleY(if (on) 1.03f else 1f).setDuration(if (Ui.moving) 120 else 0).start() }
        frame()
    }

    private fun frame() = setBackgroundColor(if (isFocused) Ui.accent else if (here) Ui.safe else Ui.card)

    /** What the words under the picture take, whose lines never break. */
    fun textHeight(): Int { name.textSize = NAME; words.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED); return words.measuredHeight }

    /** A long name gets smaller letters rather than an end that is missing. */
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val room = MeasureSpec.getSize(widthSpec) - 2 * edge - words.paddingLeft - words.paddingRight - Ui.dp(context, 2)
        for ((view, size) in listOf(name to NAME, about to 13f, says to 13f)) {
            view.textSize = size
            view.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
            val wide = view.measuredWidth
            if (room > 0 && wide > room) view.textSize = maxOf(9.5f, size * 0.985f * room / wide)
        }
        super.onMeasure(widthSpec, heightSpec)
    }

    /** [mark] is the check mark that may still light up. [part] of the levels are cleared. */
    fun show(here: Boolean, says: String, part: Float, mark: CharSequence) {
        this.here = here
        this.part = part
        name.text = if (here) Ui.checks(android.text.TextUtils.concat(title.uppercase(), mark)) else title.uppercase()
        name.setTextColor(if (here) Ui.ink else Color.rgb(150, 153, 180))
        this.says.text = says
        this.says.setTextColor(if (here) Ui.accent else Ui.dim)
        contentDescription = "$title. ${about.text}. $says"
        frame()
        picture.invalidate()
    }

    private companion object { const val NAME = 18f }
}

/** The pattern of a chosen game grows from its card until it fills the screen, and then gives way to the game's levels. */
class Zoom(context: Context) : View(context) {
    private val from = RectF()
    private val box = RectF()
    private var at = 0f
    private var art: GameArt? = null
    var busy = false
        private set

    // Not gone, which would leave it without a size.
    init { visibility = INVISIBLE }

    fun over(card: GameCard, change: () -> Unit) {
        if (busy) return
        if (!Ui.moving || width == 0) return change()
        val a = IntArray(2).also(card.picture::getLocationInWindow)
        val b = IntArray(2).also(::getLocationInWindow)
        from.set((a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat(), (a[0] - b[0] + card.picture.width).toFloat(), (a[1] - b[1] + card.picture.height).toFloat())
        art = card.art
        busy = true
        alpha = 1f
        at = 0f
        visibility = VISIBLE
        run(0f, 1f, 340) {
            change()
            run(1f, 0f, 260, fade = true) { visibility = INVISIBLE; art = null; busy = false }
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
        art?.draw(c, box, here = true, plain = true)
    }

    /** Nothing under it can be pressed twice. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) = true
}
