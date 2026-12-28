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
 * panel that a second screen would show, which comes over the game. On a wide screen it leaves some of the game free.
 */
@SuppressLint("ViewConstructor")
class OneScreen(context: Context, game: View, corner: View?, private val panel: View, private val onOpen: () -> Unit, private val onOutside: () -> Unit) : FrameLayout(context) {
    private val button = Ui.button(context, "Options") { onOpen() }.apply {
        textSize = 13f
        minHeight = Ui.dp(context, 48)
        alpha = 0.85f
        // The game has the buttons.
        isFocusable = false
    }
    private val outside = View(context).apply { setOnClickListener { if (!whole) onOutside() }; background = Slab(context, 0, shadow = false); alpha = 0f; isFocusable = false; defaultFocusHighlightEnabled = false }
    private val corner = corner
    private var whole = false
    /** Buttons lie on the glass in the corners, so this one goes between them. */
    var between = false
        set(value) {
            if (field == value) return
            field = value
            button.layoutParams = (button.layoutParams as LayoutParams).apply { gravity = Gravity.BOTTOM or if (value) Gravity.CENTER_HORIZONTAL else Gravity.END }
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
        if (corner != null) addView(corner, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply { setMargins(gap, gap, gap, gap) })
        addView(button, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply { setMargins(gap, gap, gap, gap) })
        addView(outside, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.END))
        close()
    }

    /** A few words on the button before its name. */
    fun say(words: String?) {
        val text = if (words == null) "Options" else "$words  Options"
        if (button.text.toString() != text) button.text = text
    }

    /** Brings the panel, over the [whole] screen or beside some of the game. */
    fun open(whole: Boolean = false) {
        this.whole = whole
        val was = isOpen
        panel.visibility = VISIBLE
        requestLayout()
        refresh()
        if (!was && Ui.moving && isAttachedToWindow && width > 0) {
            panel.translationX = width * 0.65f
            panel.animate().translationX(0f).setDuration(160).start()
        }
    }

    fun close() {
        panel.animate().cancel()
        panel.translationX = 0f
        panel.visibility = GONE
        refresh()
    }

    private fun refresh() {
        button.visibility = if (ready && !isOpen) VISIBLE else GONE
        corner?.visibility = if (showCorner) VISIBLE else GONE
        outside.visibility = if (isOpen) VISIBLE else GONE
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        // As wide as the Thor's second screen is for its height, which the pages are made for.
        panel.layoutParams.width = if (whole || w <= h * 1.45f) w else h * 1240 / 1080
        super.onMeasure(widthSpec, heightSpec)
    }

    companion object {
        // The size of the Thor's second screen, the smallest that the pages fit on.
        private const val WIDTH = 472
        private const val HEIGHT = 411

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
