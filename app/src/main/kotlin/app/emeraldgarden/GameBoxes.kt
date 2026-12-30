package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.text.SpannableStringBuilder
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import app.emeraldgarden.Ui.below

/**
 * Boxes of one size, [across] in a line. Each line has half the height of the screen, so that they are alike on every page,
 * or its share when there are more. If that is too little, all are as tall as the one that needs the most.
 */
@SuppressLint("ViewConstructor")
class EvenGrid(context: Context, private val across: Int) : ViewGroup(context) {
    private val gap = Ui.dp(context, 8)
    private val shown get() = (0 until childCount).map(::getChildAt).filter { it.visibility != GONE }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        val each = MeasureSpec.makeMeasureSpec((width - gap * (across - 1)) / across, MeasureSpec.EXACTLY)
        val all = shown
        val lines = (all.size + across - 1) / across
        val share = if (across > 1) maxOf(2, lines) else lines
        all.forEach { it.measure(each, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)) }
        val fixed = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
        // One below the other, a few boxes would only be tall and empty.
        val given = if (fixed && across > 1) (MeasureSpec.getSize(heightSpec) - gap * (share - 1)) / share else 0
        val tall = maxOf(given, all.maxOfOrNull { it.measuredHeight } ?: 0)
        all.forEach { it.measure(each, MeasureSpec.makeMeasureSpec(tall, MeasureSpec.EXACTLY)) }
        setMeasuredDimension(width, if (fixed) MeasureSpec.getSize(heightSpec) else tall * lines + gap * (lines - 1))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        shown.forEachIndexed { i, v -> v.run {
            val x = i % across * (measuredWidth + gap)
            val y = i / across * (measuredHeight + gap)
            layout(x, y, x + measuredWidth, y + measuredHeight)
        } }
    }

    override fun shouldDelayChildPressedState() = false
}

/** One game in the list. [title] is the part of it that is here, or its full name. */
class GameLine(val title: CharSequence, val here: Boolean)

/** All games the app can play, [across] in a line, over a [note] about them. */
@SuppressLint("ViewConstructor")
class GameList(context: Context, private val across: Int) : LinearLayout(context) {
    private val names = ArrayList<TextView>()
    private val grid = LinearLayout(context).apply { clipChildren = false }
    val note = Ui.text(context, "", 13f, Ui.dim)

    init {
        orientation = VERTICAL
        // The light around a check mark may reach over the edge.
        clipChildren = false
        below(grid, 0)
        below(note, 4)
    }

    fun show(lines: List<GameLine>, missing: Int) {
        if (names.size != lines.size) {
            grid.removeAllViews()
            names.clear()
            // Down first, as in a list. The first columns are one longer when it does not come out even.
            val left = lines.toMutableList()
            for (part in (0 until across).map { i -> List(lines.size / across + if (i < lines.size % across) 1 else 0) { left.removeAt(0) } }) grid.addView(LinearLayout(context).apply {
                orientation = VERTICAL
                clipChildren = false
                part.forEach { _ -> below(Ui.text(context, "", 13f).apply { setSingleLine(); setShadowLayer(Ui.dp(context, 14).toFloat(), 0f, 0f, 0x00FFFFFF); setPadding(0, Ui.dp(context, 1), 0, Ui.dp(context, 1)) }.also { names += it }, 0) }
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        names.zip(lines) { view, line ->
            view.text = Ui.checks(if (line.here) SpannableStringBuilder(line.title) else line.title)
            view.setTextColor(if (line.here) Ui.ink else missing)
            view.contentDescription = if (line.here) null else "${line.title}, not added yet"
        }
    }

    /** Draws the check marks again. */
    fun again() = names.forEach(View::invalidate)
}
