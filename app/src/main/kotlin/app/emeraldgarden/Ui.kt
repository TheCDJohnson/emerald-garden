package app.emeraldgarden

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** The few view helpers both screens share. */
object Ui {
    /** False when the player turned animations off in Android's settings. */
    val moving get() = ValueAnimator.areAnimatorsEnabled()
    val background = Color.rgb(12, 20, 18)
    val card = Color.rgb(24, 38, 34)
    val ink = Color.rgb(236, 244, 240)
    val dim = Color.rgb(158, 180, 170)
    val accent = Color.rgb(76, 214, 148)
    /** Dark enough to see beside [accent], light enough for the dark text on it. */
    val accentShade = Color.rgb(50, 150, 106)
    val warn = Color.rgb(255, 176, 92)

    fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun text(c: Context, s: String, sp: Float, color: Int = ink, bold: Boolean = false) = TextView(c).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    fun button(c: Context, label: String, primary: Boolean = false, onClick: () -> Unit) =
        text(c, label, 16f, if (primary) background else ink, true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(c, 48)
            setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8))
            paint(this, if (primary) accent else card)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    /** Shows a button as switched on or off. */
    fun choose(view: TextView, on: Boolean) {
        paint(view, if (on) accent else card)
        view.setTextColor(if (on) background else ink)
    }

    fun paint(v: View, color: Int) {
        val shape = GradientDrawable().apply { setColor(color); cornerRadius = dp(v.context, 10).toFloat() }
        v.background = RippleDrawable(ColorStateList.valueOf(Color.argb(70, 255, 255, 255)), shape, null)
        // A line around what a gamepad has selected.
        v.foreground = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), GradientDrawable().apply { setStroke(dp(v.context, 3), ink); cornerRadius = dp(v.context, 10).toFloat() })
        }
    }

    /** Gives a primary button a darker part that grows from the left. The result sets how far, from 0 to 1. */
    fun fill(v: View): (Float) -> Unit {
        val shape = { color: Int -> GradientDrawable().apply { setColor(color); cornerRadius = dp(v.context, 10).toFloat() } }
        val part = ClipDrawable(shape(accentShade), Gravity.LEFT, ClipDrawable.HORIZONTAL)
        v.background = RippleDrawable(ColorStateList.valueOf(Color.argb(70, 255, 255, 255)), LayerDrawable(arrayOf(shape(accent), part)), null)
        return { part.level = (it * 10_000).toInt() }
    }

    /** The screen is clearly wider than 4:3. */
    fun wide(c: Context) = c.resources.displayMetrics.run { widthPixels > heightPixels * 1.45f }

    fun row(c: Context, vararg views: View) = LinearLayout(c).apply {
        views.forEachIndexed { i, v ->
            addView(v, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (i > 0) marginStart = dp(c, 8) })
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
