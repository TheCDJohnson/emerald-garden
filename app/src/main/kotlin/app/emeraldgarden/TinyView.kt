package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.text.SpannableString
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.emeraldgarden.Ui.below
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/**
 * The picture of the Tiny Chao Garden. A finger on it is the garden's hand. With [buttons] there are also a D-pad, A, B,
 * the shop and the menu, beside the picture or below it. Every [part] but the console's own picture fills the view, with the
 * buttons on it.
 */
@SuppressLint("ViewConstructor")
class TinyView(context: Context, private val buttons: Boolean, val part: TinyPart = TinyPart.CONSOLE) : View(context) {
    private class Key(val bit: Int, val label: String, val color: Int, val box: RectF, val round: Boolean)
    private enum class Role { HAND, PAD, KEYS }

    /** What the fingers hold: the buttons, and the place on the picture as x * 256 + y or -1. */
    var onInput: ((Int, Int) -> Unit)? = null
    private val d = resources.displayMetrics.density
    private var picture: Bitmap? = null
    private var says: String? = null
    private val fills = part != TinyPart.CONSOLE
    private var spot: TinySpot? = null
    /** Three pictures for the garden and three for its games, each made when it is needed for the size of the view. */
    private val pages = arrayOfNulls<Bitmap>(6)
    private var turn = 0
    private val to = RectF()
    private val at = RectF()
    private var keys = emptyList<Key>()
    private var padX = 0f
    private var padY = 0f
    private var padR = 0f
    private val roles = HashMap<Int, Role>()
    private var held = 0
    private var touch = Tiny.NO_TOUCH
    private val sharp = Paint().apply { isFilterBitmap = false }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.heavy; textAlign = Paint.Align.CENTER }
    private val cross = Path()

    init {
        isFocusable = false
        defaultFocusHighlightEnabled = false
        contentDescription = "Tiny Chao Garden"
    }

    fun show(picture: Bitmap) { this.picture = picture; says = null; invalidate() }

    /** The picture to draw on next, on the thread of the garden, or null while the view has no size. */
    fun next(game: Boolean): Bitmap? {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return null
        val size = part.size(w, h, game)
        turn = (turn + 1) % 3
        val i = turn + if (game) 3 else 0
        return pages[i]?.takeIf { it.width == size.w && it.height == size.h } ?: Bitmap.createBitmap(size.w, size.h, Bitmap.Config.ARGB_8888).also { pages[i] = it }
    }

    fun show(picture: Bitmap, spot: TinySpot) { this.spot = spot; sheet = null; show(picture) }

    @Volatile private var sheet: TinySheet? = null
    val hasSheet get() = sheet != null
    /** The page in fine letters, in place of a picture of it. */
    fun show(sheet: TinySheet) { this.sheet = sheet; says = null; picture = null; invalidate() }

    /** Words in place of the picture. */
    fun say(text: String) { says = text; sheet = null; picture = null; invalidate() }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) = lay(w.toFloat(), h.toFloat())

    private fun lay(w: Float, h: Float) {
        if (fills) return fill(w, h)
        val gap = 6 * d
        val edge = 3 * d
        // The picture is as large as it can be, and the buttons take the side that costs it less.
        val beside = buttons && w - SIDE * 2 * d > (h - BELOW * d) * 1.5f
        val roomW = w - 2 * edge - if (beside) SIDE * 2 * d else 0f
        val roomH = h - 2 * edge - if (buttons && !beside) BELOW * d else 0f
        val fits = minOf(roomW / Tiny.WIDTH, roomH / Tiny.HEIGHT)
        // Whole pixels, unless that would make it much smaller.
        val scale = fits.toInt().toFloat().takeIf { it >= fits * 0.86f } ?: fits
        val pw = Tiny.WIDTH * scale
        val ph = Tiny.HEIGHT * scale
        val left = ((w - pw) / 2).toInt().toFloat()
        val top = if (buttons && !beside) edge + (roomH - ph) / 2 else (h - ph) / 2
        at.set(left, top.toInt().toFloat(), left + pw, top.toInt() + ph)
        if (!buttons) return
        if (beside) {
            val side = left - gap
            padR = minOf(side / 2 - gap, 62 * d)
            padX = side / 2
            padY = h * 0.62f
            val x = w - side / 2
            val r = padR * 0.52f
            keys = listOf(Key(Tiny.A, "A", Ui.safe, dot(x + r * 0.75f, padY - r * 0.4f, r), true), Key(Tiny.B, "B", Ui.red, dot(x - r * 0.95f, padY + r * 0.95f, r * 0.85f), true),
                Key(Tiny.L, "Shop", Ui.accent, pill(padX, h * 0.18f, minOf(side - gap, 84 * d)), false), Key(Tiny.START, "Menu", Color.WHITE, pill(x, h * 0.18f, minOf(side - gap, 84 * d)), false))
        } else {
            val y = h - BELOW * d / 2 + gap / 2
            padR = BELOW * d / 2 - gap
            padX = maxOf(gap + padR, w * 0.17f)
            padY = y
            val r = padR * 0.56f
            val x = minOf(w - gap - r * 2.6f, w * 0.83f)
            keys = listOf(Key(Tiny.A, "A", Ui.safe, dot(x + r * 1.1f, y - r * 0.55f, r), true), Key(Tiny.B, "B", Ui.red, dot(x - r * 1.05f, y + r * 0.6f, r * 0.85f), true),
                Key(Tiny.L, "Shop", Ui.accent, pill(w / 2, y - 26 * d, 92 * d), false), Key(Tiny.START, "Menu", Color.WHITE, pill(w / 2, y + 24 * d, 92 * d), false))
        }
        finish()
    }

    private fun pill(x: Float, y: Float, wide: Float) = RectF(x - wide / 2, y - 20 * d, x + wide / 2, y + 20 * d)
    private fun dot(x: Float, y: Float, r: Float) = RectF(x - r, y - r, x + r, y + r)

    /** All of the view for the picture, with the buttons on it, away from the page. */
    private fun fill(w: Float, h: Float) {
        at.set(0f, 0f, w, h)
        if (!buttons) return
        val right = if (part == TinyPart.WHOLE) w - PAGE_W * part.size(w.toInt(), h.toInt(), false).scale else w
        val gap = 12 * d
        padR = minOf(58 * d, h * 0.2f)
        padX = gap + padR
        padY = h - gap - padR
        val r = padR * 0.5f
        val x = right - gap - r
        keys = listOf(Key(Tiny.A, "A", Ui.safe, dot(x, padY - r * 0.4f, r), true), Key(Tiny.B, "B", Ui.red, dot(x - r * 1.9f, padY + r * 0.95f, r * 0.85f), true),
            Key(Tiny.L, "Shop", Ui.accent, pill(gap + 38 * d, gap + 20 * d, 76 * d), false), Key(Tiny.START, "Menu", Color.WHITE, pill(right - gap - 38 * d, gap + 20 * d, 76 * d), false))
        finish()
    }

    private fun finish() {
        val arm = padR * 0.34f
        cross.reset()
        cross.addRoundRect(padX - padR, padY - arm, padX + padR, padY + arm, arm / 2, arm / 2, Path.Direction.CW)
        cross.op(Path().apply { addRoundRect(padX - arm, padY - padR, padX + arm, padY + padR, arm / 2, arm / 2, Path.Direction.CW) }, Path.Op.UNION)
        letGo()
    }

    fun letGo() { roles.clear(); tell(0, Tiny.NO_TOUCH) }

    private fun key(x: Float, y: Float) = keys.firstOrNull { x > it.box.left - 8 * d && x < it.box.right + 8 * d && y > it.box.top - 5 * d && y < it.box.bottom + 5 * d }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val i = event.actionIndex
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) roles.clear()
                val x = event.getX(i)
                val y = event.getY(i)
                roles[event.getPointerId(i)] = when {
                    fills && buttons && hypot(x - padX, y - padY) < padR * 1.1f -> Role.PAD
                    fills && key(x, y) != null -> Role.KEYS
                    at.contains(x, y) && Role.HAND !in roles.values -> Role.HAND
                    buttons && key(x, y) == null && hypot(x - padX, y - padY) < padR * 1.4f -> Role.PAD
                    else -> Role.KEYS
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { letGo(); return true }
        }
        val gone = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP) event.getPointerId(i).also(roles::remove) else -1
        var bits = 0
        var hand = Tiny.NO_TOUCH
        for (n in 0 until event.pointerCount) if (event.getPointerId(n) != gone) {
            val x = event.getX(n)
            val y = event.getY(n)
            when (roles[event.getPointerId(n)]) {
                Role.HAND -> hand = place(x, y)
                Role.PAD -> bits = bits or way(x - padX, y - padY)
                Role.KEYS -> key(x, y)?.let { bits = bits or it.bit }
                null -> Unit
            }
        }
        tell(bits, hand)
        return true
    }

    /** A place on the view as one on the garden's own picture. */
    private fun place(x: Float, y: Float): Int {
        if (fills) {
            val on = spot ?: return Tiny.NO_TOUCH
            val shown = picture ?: return Tiny.NO_TOUCH
            whole(shown)
            if (part == TinyPart.PAGE) return Tiny.NO_TOUCH
            val gx = floor((x - to.left) / to.width() * shown.width).toInt() - on.x
            val gy = floor((y - to.top) / to.height() * shown.height).toInt() - on.y
            // On the land around the garden the hand goes as far as it can.
            return gx.coerceIn(0, (if (on.garden) GARDEN_W else Tiny.WIDTH) - 1) shl 8 or gy.coerceIn(0, Tiny.HEIGHT - 1)
        }
        val px = ((x - at.left) / at.width() * Tiny.WIDTH).toInt().coerceIn(0, Tiny.WIDTH - 1)
        val py = ((y - at.top) / at.height() * Tiny.HEIGHT).toInt().coerceIn(0, Tiny.HEIGHT - 1)
        return px shl 8 or py
    }

    /** The picture covers the view, as large in one way as in the other. What is left of its last dots lies outside. */
    private fun whole(shown: Bitmap) {
        val scale = part.size(width, height, spot?.garden == false).scale
        val left = ((width - shown.width * scale) / 2).toInt().toFloat()
        val top = ((height - shown.height * scale) / 2).toInt().toFloat()
        to.set(left, top, left + shown.width * scale, top + shown.height * scale)
    }

    private fun way(x: Float, y: Float): Int {
        if (hypot(x, y) < padR * 0.2f) return 0
        return (if (abs(x) > abs(y) * 0.45f) (if (x < 0) Tiny.LEFT else Tiny.RIGHT) else 0) or (if (abs(y) > abs(x) * 0.45f) (if (y < 0) Tiny.UP else Tiny.DOWN) else 0)
    }

    private fun tell(bits: Int, hand: Int) {
        if (bits == held && hand == touch) return
        if (bits and held.inv() != 0) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        held = bits
        touch = hand
        onInput?.invoke(bits, hand)
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        sheet?.let {
            it.draw(c, width.toFloat(), height.toFloat(), if (Ui.moving) SystemClock.uptimeMillis() % SPIN_MS / SPIN_MS.toFloat() else 0f)
            if (Ui.moving) postInvalidateDelayed(33)
            return
        }
        val edge = 3 * d
        paint.style = Paint.Style.FILL
        paint.color = Ui.background
        c.drawRect(at.left - edge, at.top - edge, at.right + edge, at.bottom + edge, paint)
        picture?.let { if (fills) whole(it); c.drawBitmap(it, null, if (fills) to else at, sharp) }
        says?.let { words(c, it) }
        if (!buttons) return
        paint.color = shade(Ui.background, 190)
        c.drawPath(cross, paint)
        for ((bit, x, y) in listOf(Triple(Tiny.LEFT, -1, 0), Triple(Tiny.RIGHT, 1, 0), Triple(Tiny.UP, 0, -1), Triple(Tiny.DOWN, 0, 1))) {
            paint.color = shade(Color.WHITE, if (held and bit != 0) 255 else 140)
            c.drawCircle(padX + x * padR * 0.68f, padY + y * padR * 0.68f, padR * if (held and bit != 0) 0.2f else 0.12f, paint)
        }
        for (k in keys) {
            val on = held and k.bit != 0
            val r = k.box.height() / 2
            paint.style = Paint.Style.FILL
            paint.color = if (on) k.color else shade(Ui.background, 190)
            c.drawRoundRect(k.box, r, r, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2 * d
            paint.color = k.color
            c.drawRoundRect(k.box, r, r, paint)
            letters.textSize = if (k.round) r * 0.9f else 14 * d
            letters.color = if (on) Ui.background else Color.WHITE
            c.drawText(k.label.uppercase(), k.box.centerX(), k.box.centerY() - (letters.ascent() + letters.descent()) / 2, letters)
        }
        paint.style = Paint.Style.FILL
    }

    private fun words(c: Canvas, text: String) {
        letters.textSize = 15 * d
        letters.color = Color.WHITE
        val lines = ArrayList<String>()
        for (word in text.split(' ')) {
            val more = if (lines.isEmpty()) word else lines.last() + " " + word
            if (lines.isEmpty() || letters.measureText(more) > at.width() * 0.88f) lines += word else lines[lines.size - 1] = more
        }
        lines.forEachIndexed { i, line -> c.drawText(line, at.centerX(), at.centerY() + (i - (lines.size - 1) / 2f) * 21 * d - (letters.ascent() + letters.descent()) / 2, letters) }
    }

    private fun shade(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private companion object {
        /** How much room the buttons take at each side of the picture, or below it, in dp. */
        const val SIDE = 104
        const val BELOW = 124
        /** The ring on the page shows its face once in this time. */
        const val SPIN_MS = 1100L
        /** The page with the numbers, and the part of the console's picture beside it, in its dots. */
        const val PAGE_W = 66
        const val GARDEN_W = 174
    }
}

/** The garden with what there is to know about it and the way out. */
@SuppressLint("ViewConstructor")
class TinyPanel(context: Context, buttons: Boolean, hint: String, out: String, onOut: () -> Unit) : LinearLayout(context) {
    val view = TinyView(context, buttons)
    private val text = Ui.text(context, hint, 15f, Ui.ink)
    private val usual = hint

    init {
        orientation = VERTICAL
        addView(view, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        val exit = Ui.button(context, out, true, onOut)
        below(LinearLayout(context).apply {
            isBaselineAligned = false
            // As tall as the button without its shadow, with the words in the middle.
            addView(text.apply {
                gravity = Gravity.CENTER_VERTICAL
                background = Slab(context, Ui.background, 0, shadow = false)
                val side = Ui.dp(context, 12)
                setPadding(side, Ui.dp(context, 6), side, Ui.dp(context, 6))
            }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { bottomMargin = Ui.dp(context, 3) })
            addView(exit, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT).apply { marginStart = Ui.dp(context, 8) })
        }, 6)
    }

    /** Something to say in place of the hint, or null. */
    fun tell(news: String?) { text.text = news ?: usual }

    /** A picture before a word, at the middle of its capitals. It leaves the line as tall as the word, so that the word stands where it does on other buttons. */
    private class Icon(private val picture: android.graphics.drawable.Drawable, private val tall: Int, private val gap: Int) : android.text.style.ReplacementSpan() {
        private val wide = tall * 46 / 31
        override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int { fm?.let(paint::getFontMetricsInt); return wide + gap }
        override fun draw(c: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
            val capital = android.graphics.Rect().also { paint.getTextBounds("T", 0, 1, it) }
            val up = y + capital.exactCenterY().toInt() - tall / 2
            picture.setBounds(x.toInt(), up, x.toInt() + wide, up + tall)
            picture.draw(c)
        }
    }

    companion object {
        const val HINT = "Tap to move the hand, pet or carry. The two icons at the top right are games."
        /** The button that leads here, with its little picture. */
        fun button(context: Context, onClick: () -> Unit) = Ui.button(context, "", onClick = onClick).apply {
            isAllCaps = false
            text = SpannableString(" TINY GARDEN").apply { setSpan(Icon(context.getDrawable(R.drawable.tiny)!!, Ui.dp(context, 20), Ui.dp(context, 8)), 0, 1, 0) }
            contentDescription = "Tiny garden"
            maxLines = 1
        }
    }
}

/** The page with the numbers on a screen of its own, and the way out in the corner that it leaves empty. */
@SuppressLint("ViewConstructor")
class TinyPage(context: Context, onOut: () -> Unit) : FrameLayout(context) {
    val view = TinyView(context, false, TinyPart.PAGE)
    private val out = Ui.button(context, "Save and quit", true, onOut)

    init {
        setBackgroundColor(Ui.background)
        addView(view)
        addView(out, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.START))
    }

    /** Below the left column, and inside the border. */
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec).toFloat()
        val h = MeasureSpec.getSize(heightSpec).toFloat()
        (out.layoutParams as LayoutParams).setMargins(TinySheet.left(w, h).toInt(), 0, 0, (TinySheet.unit(w, h) * 7).toInt())
        super.onMeasure(widthSpec, heightSpec)
    }
}
