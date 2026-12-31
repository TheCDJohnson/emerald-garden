package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.emeraldgarden.Ui.below

/**
 * Which of a controller's four round buttons stands where. Controllers and handhelds do not agree on that: some call the lower one A, and
 * others the right one. The app goes by the place, so [codes] has what the controller sends for the lower, right, left and upper button.
 */
class Pad(private val codes: List<Int> = PLACES) {
    val usual get() = codes == PLACES
    val swapsAB get() = codes[0] == PLACES[1] && codes[1] == PLACES[0]
    val swapsXY get() = codes[2] == PLACES[3] && codes[3] == PLACES[2]

    /** Where the button with [code] stands, from 0 to 3, or -1. */
    fun place(code: Int) = codes.indexOf(code)

    /** [event] as if it came from a controller that has A below and B at the right. */
    fun fix(event: KeyEvent): KeyEvent {
        val at = place(event.keyCode)
        return if (at < 0 || PLACES[at] == event.keyCode) event else KeyEvent(event.eventTime, event.eventTime, event.action, PLACES[at], event.repeatCount)
    }

    /** With the buttons in the places [a] and [b] the other way round. */
    fun swapped(a: Int, b: Int) = Pad(codes.mapIndexed { i, code -> if (i == a) codes[b] else if (i == b) codes[a] else code })

    override fun toString() = codes.joinToString(",")

    companion object {
        val PLACES = listOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y)
        /** The buttons of the shoulders and in the middle, which nobody means here. */
        private val OTHERS = KeyEvent.KEYCODE_BUTTON_L1..KeyEvent.KEYCODE_BUTTON_MODE

        fun of(saved: String?): Pad = saved?.split(",")?.mapNotNull(String::toIntOrNull)?.takeIf { it.size == 4 && it.distinct().size == 4 }?.let(::Pad) ?: Pad()
        fun isRound(code: Int) = KeyEvent.isGamepadButton(code) && code !in OTHERS

        /** What the controller calls itself, or null when there is none. The tests put their own answer here. */
        var name: () -> String? = {
            InputDevice.getDeviceIds().toList().mapNotNull(InputDevice::getDevice).firstOrNull { !it.isVirtual && it.supportsSource(InputDevice.SOURCE_GAMEPAD) }?.name
        }
    }
}

/** Shows what the controller does, finds out where its buttons stand by asking for them one by one, and swaps them. */
@SuppressLint("ViewConstructor")
class PadTest(context: Context, private var pad: Pad, private val save: (Pad) -> Unit) : LinearLayout(context) {
    private val picture = PadPicture(context)
    private val name = Ui.text(context, "", 16f, Ui.accent, true)
    private val says = Ui.text(context, "", 14f, Ui.dim).apply { minLines = 3 }
    private val detect: TextView = Ui.button(context, DETECT, true) { if (found == null) start() else stop(null) }
    private val swapAB = Ui.button(context, "Swap A/B") { set(pad.swapped(0, 1)) }
    private val swapXY = Ui.button(context, "Swap X/Y") { set(pad.swapped(2, 3)) }
    /** The codes of the buttons that were pressed so far, while it asks for them. */
    private var found: ArrayList<Int>? = null

    init {
        orientation = VERTICAL
        background = Slab(context, Ui.background, Ui.accent, shadow = false)
        setPadding(Ui.dp(context, 12), Ui.dp(context, 8), Ui.dp(context, 12), Ui.dp(context, 8))
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(picture, LayoutParams(Ui.dp(context, 168), Ui.dp(context, 92)))
            addView(LinearLayout(context).apply { orientation = VERTICAL; below(name, 0); below(says, 2) }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(context, 14) })
        })
        below(Ui.row(context, detect, swapAB, swapXY).also { row -> for (b in listOf(detect, swapAB, swapXY)) { b.textSize = 13f; b.setPadding(Ui.dp(context, 4), b.paddingTop, Ui.dp(context, 6), b.paddingBottom) } }, 8)
        show(null)
    }

    /** One may have been connected since. */
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) show(null) else found = null
    }

    /** What the controller sent, before [Pad.fix]. True when nothing else may have it. */
    fun key(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        found?.let { all ->
            if (event.keyCode == KeyEvent.KEYCODE_BACK) { if (!down) stop(null); return true }
            if (!Pad.isRound(event.keyCode)) return KeyEvent.isGamepadButton(event.keyCode)
            if (!down || event.repeatCount != 0) return true
            if (event.keyCode in all) { ask("That was the same button. "); return true }
            all += event.keyCode
            if (all.size < 4) ask() else Pad(all.toList()).let { new -> stop(result(new)); set(new, result(new)) }
            return true
        }
        val at = pad.place(event.keyCode)
        val way = WAYS.indexOf(event.keyCode)
        if (at < 0 && way < 0) return false
        picture.press(if (at >= 0) at else 4 + way, down)
        // A still chooses and the D-pad still moves here. B only lights up, so that it can be tried.
        return at > 0
    }

    private fun result(new: Pad) = when {
        new.usual -> "All four are where the app expects them. Nothing to swap."
        new.swapsAB && new.swapsXY -> "A and B, and X and Y, were the other way round. They are swapped now. Try them."
        new.swapsAB -> "A and B were the other way round. They are swapped now. Try them."
        new.swapsXY -> "X and Y were the other way round. They are swapped now. Try them."
        else -> "The buttons stood in other places. The app knows them now. Try them."
    }

    private fun start() { found = ArrayList(); ask() }
    private fun ask(first: String = "") {
        val at = found!!.size
        picture.want = at
        says.text = "${first}Press the ${ASK[at]} of the four round buttons. (${at + 1} of 4)"
        says.setTextColor(Ui.ink)
        detect.text = "Cancel"
    }
    private fun stop(text: String?) { found = null; picture.want = -1; show(text) }

    /** The buttons were swapped somewhere else. */
    fun wear(new: Pad) { if (new.toString() != pad.toString()) { pad = new; show(null) } }

    private fun set(new: Pad, text: String? = null) { pad = new; save(new); show(text) }

    private fun show(text: String?) {
        val controller = Pad.name()
        name.text = controller ?: "No controller found"
        detect.text = DETECT
        says.setTextColor(if (text != null) Ui.safe else Ui.dim)
        says.text = text ?: if (controller == null) "Connect one, and it works by itself. Then try its buttons here." else
            "Press any button, and it lights up. A should be the lower one. If not, let the app detect the buttons, or swap them yourself."
        Ui.choose(swapAB, pad.swapsAB)
        Ui.choose(swapXY, pad.swapsXY)
        swapAB.contentDescription = "Swap A and B, ${if (pad.swapsAB) "on" else "off"}"
        swapXY.contentDescription = "Swap X and Y, ${if (pad.swapsXY) "on" else "off"}"
    }

    private companion object {
        const val DETECT = "Detect buttons"
        val ASK = listOf("lower", "right", "left", "upper").map { "$it one" }
        val WAYS = listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)
    }
}

/** A D-pad and the four round buttons. What is held lights up, and [want] is the button to press. */
private class PadPicture(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val held = BooleanArray(8)
    var want = -1
        set(value) { field = value; held.fill(false); invalidate() }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun press(at: Int, down: Boolean) { held[at] = down; invalidate() }

    override fun onDraw(c: Canvas) {
        val y = height / 2f
        paint.style = Paint.Style.FILL
        val x = width * 0.25f
        val arm = 11 * d
        paint.color = Ui.card
        c.drawRect(x - 3 * arm, y - arm, x + 3 * arm, y + arm, paint)
        c.drawRect(x - arm, y - 3 * arm, x + arm, y + 3 * arm, paint)
        paint.color = Ui.accent
        for (i in 0..3) if (held[4 + i]) {
            val (dx, dy) = listOf(0 to -2, 0 to 2, -2 to 0, 2 to 0)[i]
            c.drawRect(x + (dx - 1) * arm, y + (dy - 1) * arm, x + (dx + 1) * arm, y + (dy + 1) * arm, paint)
        }
        val r = 14 * d
        val far = 27 * d
        val mid = width * 0.75f
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Ui.heavy
        paint.textSize = 15 * d
        for (i in 0..3) {
            val (dx, dy) = listOf(0 to 1, 1 to 0, -1 to 0, 0 to -1)[i]
            val on = held[i] || want == i
            if (on) { paint.color = Color.WHITE; c.drawCircle(mid + dx * far, y + dy * far, r + 3 * d, paint) }
            paint.color = if (want >= 0 && want != i) Ui.card else COLORS[i]
            c.drawCircle(mid + dx * far, y + dy * far, r, paint)
            paint.color = Color.WHITE
            c.drawText("ABXY".substring(i, i + 1), mid + dx * far, y + dy * far + 5.5f * d, paint)
        }
    }

    private companion object { val COLORS = listOf(Ui.green, Ui.red, Ui.blue, Color.rgb(214, 140, 0)) }
}
