package app.emeraldgarden

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

/** Something that leans by itself, like a [Slab], and so may reach into the slanted sides of what holds it. */
interface Leaning

/**
 * A column whose sides lean like every [Slab]. Each child stands as far to the right as the slant has come at its height,
 * so a panel of any height keeps the one angle and nothing in it sticks out.
 */
open class SlantLayout(context: Context) : LinearLayout(context) {
    init { orientation = VERTICAL }

    private val shown get() = (0 until childCount).map(::getChildAt).filter { it.visibility != GONE }
    private val View.params get() = layoutParams as LayoutParams
    private fun slope(height: Int) = (height * Slab.SLANT + 0.5f).toInt()

    private fun leans(v: View): Boolean = v is Leaning || v.background is Slab ||
        (v is ViewGroup && v !is SlantLayout && v.childCount > 0 && (0 until v.childCount).all { leans(v.getChildAt(it)) })

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val most = MeasureSpec.getSize(widthSpec)
        val sides = paddingLeft + paddingRight
        val fixed = if (MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(heightSpec) else null
        val full = if (MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY) most else {
            // As wide as the widest child and the slant need.
            val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            shown.forEach { it.measure(free, free) }
            val tall = shown.sumOf { it.measuredHeight + it.params.topMargin } + paddingTop + paddingBottom
            val need = sides + slope(tall) + (shown.maxOfOrNull { it.measuredWidth + slope(it.measuredHeight) } ?: 0) + 2
            if (MeasureSpec.getMode(widthSpec) == MeasureSpec.AT_MOST) minOf(most, need) else need
        }
        // The slant takes width, less width can make words wrap, and that makes the slant longer. It settles quickly.
        var height = fixed ?: 0
        repeat(if (fixed == null) 4 else 1) {
            val inner = full - sides - slope(height)
            val used = shown.filter { it.params.weight == 0f }.sumOf { measure(it, inner, null); it.measuredHeight + it.params.topMargin } + paddingTop + paddingBottom
            val heavy = shown.filter { it.params.weight > 0 }
            val left = maxOf(0, height - used - heavy.sumOf { it.params.topMargin })
            val weights = heavy.sumOf { it.params.weight.toDouble() }
            heavy.forEach { measure(it, inner, (left * it.params.weight / weights).toInt()) }
            if (fixed == null) height = used
        }
        setMeasuredDimension(full, height)
    }

    private fun measure(v: View, inner: Int, tall: Int?) {
        val leaning = leans(v)
        var h = tall ?: v.params.height.takeIf { it > 0 } ?: 0
        repeat(2) {
            val w = maxOf(0, if (leaning) inner + slope(h) else inner - slope(h))
            v.measure(
                MeasureSpec.makeMeasureSpec(w, if (v.params.width == LayoutParams.WRAP_CONTENT) MeasureSpec.AT_MOST else MeasureSpec.EXACTLY),
                if (h > 0 && (tall != null || v.params.height > 0)) MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY) else if (tall != null) MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY) else MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            )
            h = v.measuredHeight
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val height = b - t
        var y = paddingTop
        for (v in shown) {
            y += v.params.topMargin
            val x = paddingLeft + slope(height - if (leans(v)) y + v.measuredHeight else y)
            v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
            y += v.measuredHeight
        }
    }
}
