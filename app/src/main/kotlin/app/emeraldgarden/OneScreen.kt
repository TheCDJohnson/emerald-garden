package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout

/**
 * Everything on a device with one screen: the game on all of it, a small button in the bottom right corner, and the
 * panel that a second screen would show, which covers the game.
 */
@SuppressLint("ViewConstructor")
class OneScreen(context: Context, game: View, corner: View?, private val bar: View?, private val panel: View, private val held: HeldCards? = null, private val tiny: View? = null, private val onOpen: () -> Unit) : FrameLayout(context) {
    private val button = Ui.button(context, "Options") { onOpen() }.apply {
        textSize = 13f
        minHeight = Ui.dp(context, 48)
        alpha = 0.85f
        // The game has the buttons.
        isFocusable = false
    }
    private val corner = corner
    /** The tiny garden is linked to this one, so its picture lies in the corner. */
    var showTiny = false
        set(value) { field = value; refresh() }
    /** Buttons lie on the glass in the corners, so this one goes between them. */
    var between = false
        set(value) {
            if (field == value) return
            field = value
            button.layoutParams = (button.layoutParams as LayoutParams).apply {
                val gap = Ui.dp(context, 10)
                // The bar has the bottom edge, so with both the button goes beside Start at the top.
                val high = value && bar != null
                gravity = (if (high) Gravity.TOP else Gravity.BOTTOM) or if (value) Gravity.CENTER_HORIZONTAL else Gravity.END
                setMargins(if (high) Ui.dp(context, 84) else gap, if (high) Ui.dp(context, 2) else gap, if (high) 0 else gap, gap)
            }
        }
    val isOpen get() = panel.visibility == VISIBLE
    /** The button can be pressed: there is a game to come back to. */
    var ready = false
        set(value) { field = value; refresh() }
    /** Whether the corner has something to say. */
    var showCorner = false
        set(value) { field = value; refresh() }

    init {
        val gap = Ui.dp(context, 10)
        addView(game, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        if (held != null) {
            addView(held.stats, LayoutParams(0, 0, Gravity.TOP or Gravity.START))
            addView(held.life, LayoutParams(0, 0, Gravity.TOP or Gravity.END))
        }
        if (corner != null) addView(corner, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply { setMargins(gap, gap, gap, gap) })
        if (bar != null) addView(bar, LayoutParams(0, 0, Gravity.BOTTOM or Gravity.START))
        if (tiny != null) addView(tiny, LayoutParams(0, 0, Gravity.TOP or Gravity.END).apply { setMargins(gap, gap, gap, gap) })
        addView(button, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply { setMargins(gap, gap, gap, gap) })
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        close()
    }

    /**
     * Brings the panel, over the whole screen. It is in its place from the first picture on: when it slid in, it could
     * stop halfway for up to a few seconds on a Retroid, over a level and over the garden.
     */
    fun open() {
        panel.visibility = VISIBLE
        refresh()
    }

    fun close() {
        panel.visibility = GONE
        refresh()
    }

    private fun refresh() {
        button.visibility = if (ready && !isOpen) VISIBLE else GONE
        bar?.visibility = if (ready && !isOpen) VISIBLE else GONE
        corner?.visibility = if (showCorner) VISIBLE else GONE
        tiny?.visibility = if (showTiny && !isOpen) VISIBLE else GONE
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        bar?.layoutParams?.let { it as LayoutParams }?.run {
            // Clear of the touch controls, or else of the button and of the lives that the games show at the left.
            val side = if (between) TouchPad.room(context, w, h) else maxOf(Ui.dp(context, 98), w / 5, (h * 0.305f).toInt()).let { it to it }
            width = (w - side.first - side.second).coerceAtLeast(0)
            leftMargin = side.first
            // One row of ten, or two of five where they would get too small to see.
            val one = width / (10 + Slab.SLANT)
            height = if (one >= Ui.dp(context, 26)) minOf(one, Ui.dp(context, 46).toFloat()).toInt() else minOf(width / (5 + 2 * Slab.SLANT), Ui.dp(context, 36).toFloat()).toInt() * 2
            // On one line with the button and with the lives that the games show at the left. Two rows stand on the line's foot.
            val foot = ((h * LIVES).toInt() - Ui.dp(context, 24)).coerceAtLeast(Ui.dp(context, 2))
            bottomMargin = if (one >= Ui.dp(context, 26)) (foot + Ui.dp(context, 25) - height / 2).coerceAtLeast(0) else maxOf(foot, Ui.dp(context, 10))
            if (!between) (button.layoutParams as LayoutParams).bottomMargin = foot
        }
        tiny?.layoutParams?.run { width = (w * 0.3f).toInt(); height = width * 2 / 3 }
        if (held != null) {
            // Between the rings and the button, where the game has its own box, and clear of Sonic in the middle and of the touch controls.
            val scale = minOf(w * 0.365f / HeldCard.WIDE, h * (if (between) 0.42f else 0.55f) / HeldCard.HIGH)
            for (v in listOf(held.stats, held.life)) (v.layoutParams as LayoutParams).run {
                width = (HeldCard.WIDE * scale).toInt()
                height = (HeldCard.HIGH * scale).toInt()
                topMargin = maxOf((h * 0.165f).toInt(), Ui.dp(context, 58)).coerceAtMost(h - height)
                marginStart = Ui.dp(context, 6)
                marginEnd = Ui.dp(context, 6)
            }
        }
        super.onMeasure(widthSpec, heightSpec)
    }

    companion object {
        /** How far up the middle of the lives is in the picture of all three Sonic games. */
        private const val LIVES = 0.071f
        // The size of the Thor's second screen, the smallest that the pages fit on, and a line more for the word about Select.
        private const val WIDTH = 472
        private const val HEIGHT = 431

        /** [host], or on a screen too small for the panel's pages one that draws them smaller. */
        fun panelContext(host: Context): Context {
            val m = host.resources.displayMetrics
            val across = maxOf(m.widthPixels, m.heightPixels)
            val down = minOf(m.widthPixels, m.heightPixels)
            val fits = minOf(across * 160 / WIDTH, down * 160 / HEIGHT)
            if (fits >= m.densityDpi) return host
            return ContextThemeWrapper(host, host.applicationInfo.theme).apply {
                applyOverrideConfiguration(Configuration().apply {
                    densityDpi = fits
                    screenWidthDp = across * 160 / fits
                    screenHeightDp = down * 160 / fits
                })
            }
        }
    }
}
