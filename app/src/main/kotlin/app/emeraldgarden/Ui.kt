package app.emeraldgarden

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** The colors and the view helpers that all screens share. */
object Ui {
    /** False when the player turned animations off in Android's settings. */
    val moving get() = ValueAnimator.areAnimatorsEnabled()
    /** The dark of the slabs, and of the words on bright ones. */
    val background = Color.rgb(17, 17, 28)
    /** On top of [background]. */
    val card = Color.rgb(48, 49, 72)
    val ink = Color.WHITE
    val dim = Color.rgb(196, 199, 218)
    val accent = Color.rgb(255, 206, 0)
    /** Dark enough to see beside [accent], light enough for the dark text on it. */
    val accentShade = Color.rgb(214, 148, 0)
    val warn = Color.rgb(255, 128, 48)
    /** Items that are safe, and what went up. */
    val safe = Color.rgb(74, 222, 128)
    val red = Color.rgb(232, 42, 62)
    val blue = Color.rgb(36, 112, 228)
    val green = Color.rgb(30, 158, 92)
    val purple = Color.rgb(128, 66, 206)
    /** Behind the home screen. */
    val sun = Color.rgb(244, 170, 16)

    internal val heavy = Typeface.create("sans-serif-black", Typeface.NORMAL)

    /** How wide the names of the settings are, in dp. */
    private const val LABEL = 106

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun mix(a: Int, b: Int, much: Float): Int {
        val part = { x: Int, y: Int -> (x + (y - x) * much).toInt() }
        return Color.argb(255, part(Color.red(a), Color.red(b)), part(Color.green(a), Color.green(b)), part(Color.blue(a), Color.blue(b)))
    }

    /** [bold] text is heavy and in capitals. The view keeps the words as they are, for screen readers. */
    fun text(c: Context, s: String, sp: Float, color: Int = ink, bold: Boolean = false) = TextView(c).apply {
        if (bold) { typeface = heavy; isAllCaps = true }
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
    }

    fun button(c: Context, label: String, primary: Boolean = false, onClick: () -> Unit) =
        text(c, label, 15f, if (primary) background else ink, true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(c, 50)
            setPadding(dp(c, 12), dp(c, 6), dp(c, 14), dp(c, 9))
            paint(this, if (primary) accent else Ui.background)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    /** One setting: its name at the left, and at the right its choices, in [columns] of the same width, so that all lines of a page stand in the same ones. */
    fun setting(c: Context, name: String, choices: List<TextView>, columns: Int = 3) = LinearLayout(c).apply {
        isBaselineAligned = false
        gravity = Gravity.CENTER_VERTICAL
        addView(text(c, name, 13f, ink, true), LinearLayout.LayoutParams(dp(c, LABEL), LinearLayout.LayoutParams.WRAP_CONTENT))
        choices.forEachIndexed { i, v ->
            v.textSize = 12f
            v.maxLines = 1
            v.minHeight = dp(c, 48)
            v.setPadding(dp(c, 1), dp(c, 3), dp(c, 1), dp(c, 3))
            if (v.contentDescription == null) v.contentDescription = "$name: ${v.text}"
            addView(v, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = dp(c, 3) })
        }
        repeat(columns - choices.size) { addView(View(c), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = dp(c, 3) }) }
    }

    /** Lights up a choice of [setting]. It lies flat, so that the lines end at the same edge. */
    fun pick(view: TextView, on: Boolean) {
        view.background = Slab(view.context, if (on) accent else card, shadow = false)
        view.defaultFocusHighlightEnabled = false
        view.setTextColor(if (on) background else ink)
    }

    /** Shows a button as switched on or off. */
    fun choose(view: TextView, on: Boolean) {
        paint(view, if (on) accent else card)
        view.setTextColor(if (on) background else ink)
    }

    fun paint(v: View, color: Int, edge: Int = 0) {
        v.background = Slab(v.context, color, edge)
        // Android would lay its own upright box over a slab that a gamepad selects.
        v.defaultFocusHighlightEnabled = false
    }

    /** Gives a primary button a darker part that grows from the left. The result sets how far, from 0 to 1. */
    fun fill(v: View): (Float) -> Unit {
        val slab = Slab(v.context, accent).apply { filling = accentShade }
        v.background = slab
        return { slab.filled = it }
    }

    /** A dark slab for words to stand on, over the bright backdrop. */
    fun slab(c: Context, edge: Int = 0, content: LinearLayout.() -> Unit): LinearLayout = SlantLayout(c).apply {
        background = Slab(c, Ui.background, edge, shadow = false)
        setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8))
        content()
    }

    /** [text] with its check marks in green. */
    fun checks(text: CharSequence): CharSequence = android.text.SpannableString(text).apply {
        text.forEachIndexed { i, c -> if (c == '\u2713' && getSpans(i, i + 1, ShineSpan::class.java).isEmpty()) setSpan(android.text.style.ForegroundColorSpan(safe), i, i + 1, 0) }
    }

    /** The screen is clearly wider than 4:3. */
    fun wide(c: Context) = c.resources.displayMetrics.run { widthPixels > heightPixels * 1.45f }

    fun row(c: Context, vararg views: View) = LinearLayout(c).apply {
        isBaselineAligned = false
        views.forEachIndexed { i, v ->
            addView(v, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = dp(c, 4) })
        }
    }

    /** [first] takes the room that [last] leaves. */
    fun spread(c: Context, first: View, vararg last: View) = LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(first, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        for (v in last) addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(c, 10) })
    }

    fun LinearLayout.below(v: View, gap: Int) =
        addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(context, gap) })
}
