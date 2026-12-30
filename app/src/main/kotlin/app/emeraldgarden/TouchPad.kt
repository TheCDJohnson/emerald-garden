package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

enum class TouchKey(val label: String, val color: Int) {
    JUMP("Jump", Ui.accent), ATTACK("B", Ui.red), TRICK("R", Color.WHITE), START("Start", Color.WHITE), A("A", Ui.safe), B("B", Ui.red), X("X", Color.WHITE), Y("Y", Color.WHITE)
}

/** What the fingers hold. [x] and [y] are the stick, right and down, and [turn] and [tilt] the camera, all from -1 to 1. */
data class Touched(val keys: Set<TouchKey> = emptySet(), val x: Float = 0f, val y: Float = 0f, val turn: Float = 0f, val tilt: Float = 0f) {
    val left get() = x < 0 && abs(x) > abs(y) * 0.5f
    val right get() = x > 0 && abs(x) > abs(y) * 0.5f
    // Later than the sides, because Down while Sonic runs makes him roll.
    val up get() = y < 0 && abs(y) > abs(x) * 0.9f
    val down get() = y > 0 && abs(y) > abs(x) * 0.9f
}

/** Buttons on the glass, over the game. A level has a D-pad and one button to jump, with [three] also those of the Sonic Advance games, the garden a stick, four buttons and the camera everywhere else. */
@SuppressLint("ViewConstructor")
class TouchPad(context: Context, private val garden: Boolean, private val three: Boolean, private val onTouched: (Touched) -> Unit) : View(context) {
    private class Spot(val key: TouchKey, val x: Float, val y: Float, val r: Float)
    private enum class Role { STICK, KEYS, CAMERA }
    private class Finger(val role: Role, val fromX: Float, val fromY: Float, var x: Float, var y: Float)

    private val d = resources.displayMetrics.density
    private val fingers = HashMap<Int, Finger>()
    private var spots = emptyList<Spot>()
    private var stickX = 0f
    private var stickY = 0f
    private var stickR = 1f
    private var now = Touched()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.heavy; textAlign = Paint.Align.CENTER }
    private val cross = Path()
    private val box = RectF()

    init {
        isFocusable = false
        defaultFocusHighlightEnabled = false
        contentDescription = "Touch controls"
    }

    /** Lets go of everything as it hides. */
    fun show(on: Boolean) {
        visibility = if (on) VISIBLE else GONE
        if (!on) release()
    }

    fun release() { fingers.clear(); tell() }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        val r = size(d, w, h)
        val gap = GAP * d
        stickR = r
        stickX = gap + r
        stickY = h - gap - r
        val start = Spot(TouchKey.START, w / 2f, 24 * d, 20 * d)
        spots = if (garden) {
            val x = w - gap - r * 1.22f
            val y = h - gap - r
            listOf(Spot(TouchKey.A, x, y, r * 0.5f), Spot(TouchKey.B, x - r * 0.85f, y + r * 0.55f, r * 0.34f), Spot(TouchKey.X, x + r * 0.88f, y - r * 0.1f, r * 0.34f), Spot(TouchKey.Y, x, y - r * 0.9f, r * 0.34f), start)
        } else {
            val x = w - gap - r * 0.75f
            val y = h - gap - r * 0.85f
            listOf(Spot(TouchKey.JUMP, x, y, r * 0.68f), start) + if (three) listOf(Spot(TouchKey.ATTACK, x, y - r * 1.2f, r * 0.38f), Spot(TouchKey.TRICK, x, y - r * 2.15f, r * 0.38f)) else emptyList()
        }
        val arm = r * 0.34f
        cross.reset()
        cross.addRoundRect(stickX - r, stickY - arm, stickX + r, stickY + arm, arm / 2, arm / 2, Path.Direction.CW)
        cross.op(Path().apply { addRoundRect(stickX - arm, stickY - r, stickX + arm, stickY + r, arm / 2, arm / 2, Path.Direction.CW) }, Path.Op.UNION)
        release()
    }

    /** The button under a finger, with some room around it. */
    private fun spot(x: Float, y: Float) = spots.map { it to hypot(x - it.x, y - it.y) / it.r }.filter { (s, far) -> far < if (s.key == TouchKey.JUMP) 1.7f else 1.3f }.minByOrNull { it.second }?.first

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val i = event.actionIndex
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) fingers.clear()
                val x = event.getX(i)
                val y = event.getY(i)
                val role = when {
                    spot(x, y) != null -> Role.KEYS
                    hypot(x - stickX, y - stickY) < stickR * 1.5f && fingers.values.none { it.role == Role.STICK } -> Role.STICK
                    garden && fingers.values.none { it.role == Role.CAMERA } -> Role.CAMERA
                    else -> Role.KEYS
                }
                fingers[event.getPointerId(i)] = Finger(role, x, y, x, y)
            }
            MotionEvent.ACTION_MOVE -> for (n in 0 until event.pointerCount) fingers[event.getPointerId(n)]?.let { it.x = event.getX(n); it.y = event.getY(n) }
            MotionEvent.ACTION_POINTER_UP -> fingers.remove(event.getPointerId(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> fingers.clear()
        }
        tell()
        return true
    }

    private fun tell() {
        val keys = fingers.values.filter { it.role == Role.KEYS }.mapNotNull { spot(it.x, it.y)?.key }.toSet()
        val (x, y) = fingers.values.firstOrNull { it.role == Role.STICK }?.let { push(it.x - stickX, it.y - stickY, stickR * 0.8f) } ?: REST
        val (turn, tilt) = fingers.values.firstOrNull { it.role == Role.CAMERA }?.let { push(it.x - it.fromX, it.y - it.fromY, 60 * d) } ?: REST
        val next = Touched(keys, x, y, turn, tilt)
        if (next == now) return
        if ((keys - now.keys).isNotEmpty()) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        now = next
        onTouched(next)
        invalidate()
    }

    /** How far a finger pushes, never more than 1 in all, and nothing near the middle. */
    private fun push(x: Float, y: Float, full: Float): Pair<Float, Float> {
        val far = hypot(x, y)
        if (far < full * 0.2f) return REST
        val part = min(1f, far / full) / far
        return x * part to y * part
    }

    override fun onDraw(c: Canvas) {
        if (garden) {
            circle(c, stickX, stickY, stickR, Color.WHITE, false)
            circle(c, stickX + now.x * stickR * 0.5f, stickY + now.y * stickR * 0.5f, stickR * 0.45f, Color.WHITE, now.x != 0f || now.y != 0f)
        } else {
            paint.style = Paint.Style.FILL
            paint.color = shade(Ui.background, 110)
            c.drawPath(cross, paint)
            outline(Color.WHITE)
            c.drawPath(cross, paint)
            for ((on, x, y) in listOf(Triple(now.left, -1, 0), Triple(now.right, 1, 0), Triple(now.up, 0, -1), Triple(now.down, 0, 1))) {
                paint.style = Paint.Style.FILL
                paint.color = shade(Color.WHITE, if (on) 230 else 110)
                c.drawCircle(stickX + x * stickR * 0.68f, stickY + y * stickR * 0.68f, stickR * if (on) 0.2f else 0.11f, paint)
            }
        }
        for (s in spots) {
            val on = s.key in now.keys
            if (s.key == TouchKey.START) {
                box.set(s.x - 34 * d, s.y - 14 * d, s.x + 34 * d, s.y + 14 * d)
                paint.style = Paint.Style.FILL
                paint.color = shade(if (on) Color.WHITE else Ui.background, if (on) 200 else 110)
                c.drawRoundRect(box, 14 * d, 14 * d, paint)
                outline(Color.WHITE)
                c.drawRoundRect(box, 14 * d, 14 * d, paint)
            } else circle(c, s.x, s.y, s.r, s.key.color, on)
            letters.textSize = when (s.key) { TouchKey.START -> 13 * d; TouchKey.JUMP -> s.r * 0.46f; else -> s.r * 0.9f }
            letters.color = if (on) Ui.background else shade(Color.WHITE, 220)
            c.drawText(s.key.label.uppercase(), s.x, s.y - (letters.ascent() + letters.descent()) / 2, letters)
        }
    }

    private fun circle(c: Canvas, x: Float, y: Float, r: Float, color: Int, on: Boolean) {
        paint.style = Paint.Style.FILL
        paint.color = shade(if (on) color else Ui.background, if (on) 210 else 110)
        c.drawCircle(x, y, r, paint)
        outline(color)
        c.drawCircle(x, y, r, paint)
    }

    private fun outline(color: Int) { paint.style = Paint.Style.STROKE; paint.strokeWidth = 2 * d; paint.color = shade(color, 170) }
    private fun shade(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    companion object {
        private val REST = 0f to 0f
        private const val GAP = 14
        private fun size(d: Float, w: Int, h: Int) = minOf(72 * d, h * 0.2f, w * 0.15f)

        /** How much of the bottom edge the controls of a level take, at the left and at the right. */
        fun room(c: Context, w: Int, h: Int): Pair<Int, Int> {
            val d = c.resources.displayMetrics.density
            val r = size(d, w, h)
            return ((GAP + 6) * d + r * 2).toInt() to ((GAP + 6) * d + r * 1.43f).toInt()
        }
    }
}
