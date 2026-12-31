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

/** How the letters stand on a controller's four round buttons: [letters] has them for the lower, right, left and upper one. */
enum class PadLayout(val label: String, val letters: String) { XBOX("Xbox", "ABXY"), NINTENDO("Nintendo", "BAYX") }

/**
 * The controller the player has. The app goes by the letters on it: A jumps and chooses, B goes back. [codes] has what the controller
 * sends for A, B, X and Y, because some send another letter than the one that is printed on the button.
 */
class Pad(val layout: PadLayout = PadLayout.XBOX, private val codes: List<Int> = SENT) {
    val usual get() = codes == SENT

    /** Which letter the button with [code] has, from 0 for A to 3 for Y, or -1. */
    fun letter(code: Int) = codes.indexOf(code)

    /** Where the button with [code] stands: 0 below, 1 right, 2 left, 3 above, or -1. */
    fun place(code: Int) = letter(code).let { if (it < 0) -1 else layout.letters.indexOf(LETTERS[it]) }

    /** [event] as if the controller sent the letter that is printed on the button. */
    fun fix(event: KeyEvent): KeyEvent {
        val at = letter(event.keyCode)
        return if (at < 0 || SENT[at] == event.keyCode) event else KeyEvent(event.eventTime, event.eventTime, event.action, SENT[at], event.repeatCount)
    }

    override fun toString() = "${layout.name}:${codes.joinToString(",")}"

    companion object {
        const val LETTERS = "ABXY"
        private val SENT = listOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y)
        /** The buttons of the shoulders and in the middle, which nobody means here. */
        private val OTHERS = KeyEvent.KEYCODE_BUTTON_L1..KeyEvent.KEYCODE_BUTTON_MODE

        fun of(saved: String?): Pad {
            val layout = PadLayout.entries.firstOrNull { it.name == saved?.substringBefore(':') } ?: return Pad()
            return Pad(layout, saved!!.substringAfter(':').split(",").mapNotNull(String::toIntOrNull).takeIf { it.size == 4 && it.distinct().size == 4 } ?: SENT)
        }
        /** A controller of this kind that sends what is usual. */
        fun of(layout: PadLayout) = if (layout == PadLayout.NINTENDO && Platform.COMPUTER) Pad(layout, SENT.let { (a, b, x, y) -> listOf(b, a, y, x) }) else Pad(layout)
        fun isRound(code: Int) = KeyEvent.isGamepadButton(code) && code !in OTHERS

        /** What the controller calls itself, or null when there is none. The tests put their own answer here. */
        var name: () -> String? = {
            InputDevice.getDeviceIds().toList().mapNotNull(InputDevice::getDevice).firstOrNull { !it.isVirtual && it.supportsSource(InputDevice.SOURCE_GAMEPAD) }?.name
        }
    }
}

/** Lets the player say which kind of controller they have, shows what they press on it, and can learn its buttons one by one. */
@SuppressLint("ViewConstructor")
class PadTest(context: Context, private var pad: Pad, private val save: (Pad) -> Unit) : LinearLayout(context) {
    private val picture = PadPicture(context)
    private val name = Ui.text(context, "", 16f, Ui.accent, true)
    private val says = Ui.text(context, "", 14f, Ui.dim).apply { minLines = 3 }
    private val detect: TextView = Ui.button(context, DETECT) { if (found == null) start() else stop(null) }.apply { Ui.paint(this, Ui.card) }
    private val layouts = PadLayout.entries.map { layout -> layout to Ui.button(context, layout.label) { if (found != null) stop(null); set(Pad.of(layout)) } }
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
        val buttons = layouts.map { it.second } + detect
        below(Ui.row(context, *buttons.toTypedArray()).also { for (b in buttons) { b.textSize = 13f; b.setPadding(Ui.dp(context, 4), b.paddingTop, Ui.dp(context, 6), b.paddingBottom) } }, 8)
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
            if (all.size < 4) ask() else Pad(pad.layout, all.toList()).let { new -> stop(null); set(new, "The app knows your buttons now. Press them to try them.") }
            return true
        }
        val at = pad.place(event.keyCode)
        val letter = pad.letter(event.keyCode)
        val way = WAYS.indexOf(event.keyCode)
        if (at < 0 && way < 0) return false
        picture.press(if (at >= 0) at else 4 + way, down)
        if (letter >= 0 && down && event.repeatCount == 0) tell("You pressed ${Pad.LETTERS[letter]}. ${if (letter == 0) "It jumps and chooses." else if (letter == 1) "It goes back, but not on this page." else ""}\nDoes another button light up? Then tap Learn buttons.")
        // A still chooses and the D-pad still moves here. B only lights up, so that it can be tried.
        return letter > 0
    }

    private fun start() { found = ArrayList(); ask() }
    private fun ask(first: String = "") {
        val at = found!!.size
        val place = pad.layout.letters.indexOf(Pad.LETTERS[at])
        picture.want = place
        tell("${first}Press ${Pad.LETTERS[at]}, the ${ASK[place]}. (${at + 1} of 4)")
        detect.text = "Cancel"
    }
    private fun tell(text: String) { says.text = text; says.setTextColor(Ui.ink) }
    private fun stop(text: String?) { found = null; picture.want = -1; show(text) }

    /** The player chose another kind somewhere else. */
    fun wear(new: Pad) { if (new.toString() != pad.toString()) { pad = new; show(null) } }

    private fun set(new: Pad, text: String? = null) { pad = new; save(new); show(text) }

    private fun show(text: String?) {
        val controller = Pad.name()
        name.text = controller ?: "No controller found"
        detect.text = DETECT
        picture.layout = pad.layout
        says.setTextColor(if (text != null) Ui.safe else Ui.dim)
        says.text = text ?: if (controller == null) "Connect one, and it works by itself. Then try its buttons here." else
            "Choose the picture that looks like your controller. Then press a button, and it lights up."
        for ((layout, view) in layouts) {
            Ui.choose(view, layout == pad.layout)
            view.contentDescription = "${layout.label} buttons${if (layout == pad.layout) ", chosen" else ""}"
        }
    }

    private companion object {
        const val DETECT = "Learn buttons"
        val ASK = listOf("lower", "right", "left", "upper").map { "$it button" }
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

    var layout = PadLayout.XBOX
        set(value) { field = value; invalidate() }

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
            // Dark buttons with bright letters on the one, and bright buttons with white letters on the other. What is held turns around.
            val letter = layout.letters[i]
            val color = (if (layout == PadLayout.XBOX) XBOX else NINTENDO)[Pad.LETTERS.indexOf(letter)]
            val dull = want >= 0 && want != i
            val filled = layout == PadLayout.NINTENDO || on
            paint.color = if (dull) Ui.card else if (filled) color else Color.rgb(44, 45, 52)
            c.drawCircle(mid + dx * far, y + dy * far, r, paint)
            paint.color = if (dull) Ui.dim else if (filled) Color.WHITE else color
            c.drawText(letter.toString(), mid + dx * far, y + dy * far + 5.5f * d, paint)
        }
    }

    /** For A, B, X and Y. */
    private companion object {
        val XBOX = listOf(Color.rgb(122, 200, 72), Color.rgb(232, 62, 70), Color.rgb(64, 150, 236), Color.rgb(226, 206, 52))
        val NINTENDO = listOf(Color.rgb(206, 32, 44), Color.rgb(240, 172, 12), Color.rgb(36, 56, 150), Color.rgb(26, 118, 74))
    }
}
