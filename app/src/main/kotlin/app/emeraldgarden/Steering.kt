package app.emeraldgarden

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

    /** Buttons take no focus after a touch, and one from a controller does not end that, unless they say for a moment that they do. */
    private fun select(v: View) {
        val was = v.isFocusableInTouchMode
        v.isFocusableInTouchMode = true
        v.requestFocus()
        v.isFocusableInTouchMode = was
    }
}
