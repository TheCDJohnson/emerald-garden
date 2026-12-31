package app.emeraldgarden

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView

/** A panel that a controller can use while it lies over the game. */
interface Menu {
    /** It came over the game: starts at its first page. */
    fun opened()
    /** Selects something on the page, for a player who takes up the controller. */
    fun steer()
    /** Goes back to the page before. False on the first one. */
    fun back(): Boolean
    /** Turns to the options, or back, when it has its own screen. */
    fun flipOptions()
}

/** Keeps something selected on every page of a panel, so that a controller always has a place to start from. */
class Steering(private val panel: ViewGroup) {
    var on = false
    private val last = HashMap<View, View>()

    /** Remembers the place on a page, for when the player comes back to it. */
    fun leave(page: View) { panel.findFocus()?.let { last[page] = it } }
    fun forget() = last.clear()

    fun arrive(page: View, first: View? = null) {
        if (!on) return
        val all = ArrayList<View>().also { page.addFocusables(it, View.FOCUS_DOWN, View.FOCUSABLES_ALL) }.filter { it !is ScrollView }
        (last[page]?.takeIf { it in all } ?: first?.takeIf { it in all } ?: all.firstOrNull())?.let(::select)
    }

    /**
     * Goes to the nearest button on [page] in the direction [way], or scrolls where there is none. Android finds the next one only in the window that has the
     * controls, and after a touch not even there, so a panel on the second screen looks for itself.
     */
    fun move(page: View, way: Int) {
        val now = panel.findFocus() ?: return arrive(page)
        val from = place(now)
        val upright = way == View.FOCUS_UP || way == View.FOCUS_DOWN
        val ahead = way == View.FOCUS_DOWN || way == View.FOCUS_RIGHT
        val next = focusables(page).filter { it !== now }.mapNotNull { v ->
            val to = place(v)
            // Turned so that every way is a way down.
            val (gap, beside) = if (upright) (if (ahead) to.top - from.bottom else from.top - to.bottom) to apart(from.left, from.right, to.left, to.right)
                else (if (ahead) to.left - from.right else from.left - to.right) to apart(from.top, from.bottom, to.top, to.bottom)
            val off = if (upright) from.centerX() - to.centerX() else from.centerY() - to.centerY()
            val half = (if (upright) from.height() else from.width()) / 2
            // To the side only within the same line.
            if (gap < -half || !upright && beside > 0) null else v to maxOf(gap, 0) * 4 + beside * 8 + Math.abs(off)
        }.minByOrNull { it.second }?.first
        if (next != null) select(next) else if (upright) scroll(page, if (ahead) 1 else -1)
    }

    private fun focusables(page: View) = ArrayList<View>().also { page.addFocusables(it, View.FOCUS_DOWN, View.FOCUSABLES_ALL) }.filter { it !is ScrollView && it.isShown }
    private fun place(v: View) = IntArray(2).also(v::getLocationInWindow).let { (x, y) -> Rect(x, y, x + v.width, y + v.height) }
    /** How far two stretches are from each other, 0 when they share something. */
    private fun apart(a: Int, b: Int, c: Int, d: Int) = maxOf(0, c - b, a - d)
    private fun scroll(v: View, way: Int): Boolean {
        if (v.visibility != View.VISIBLE) return false
        if (v is ScrollView && v.canScrollVertically(way)) { v.scrollBy(0, way * v.height / 2); return true }
        return v is ViewGroup && (0 until v.childCount).any { scroll(v.getChildAt(it), way) }
    }

    /** Buttons take no focus after a touch, and one from a controller does not end that, unless they say for a moment that they do. */
    private fun select(v: View) {
        val was = v.isFocusableInTouchMode
        v.isFocusableInTouchMode = true
        v.requestFocus()
        v.isFocusableInTouchMode = was
    }
}
