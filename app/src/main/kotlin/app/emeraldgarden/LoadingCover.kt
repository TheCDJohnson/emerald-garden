package app.emeraldgarden

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.emeraldgarden.Ui.below

/** Covers the game picture while the app walks through the menus, and after a level. The words rush in like a level's title. */
class LoadingCover(context: Context) : FrameLayout(context) {
    private val backdrop = Backdrop(context, Ui.green)
    private val title = Ui.text(context, "", 34f, Ui.ink, true)
    private val busy = Waiting(context)
    private val band = Ui.slab(context, Ui.accent) {
        setPadding(Ui.dp(context, 28), Ui.dp(context, 16), Ui.dp(context, 28), Ui.dp(context, 20))
        // As wide as its words, which makes the band as wide.
        addView(title, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(busy, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(context, 10) })
    }
    private var shown: String? = null

    init {
        addView(backdrop)
        addView(band, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        visibility = GONE
    }

    /** Puts the color of [hero] behind the words. */
    fun with(hero: Hero) = apply { backdrop.turnTo(hero.color) }

    /** Shows [text], or uncovers the game when it is null. */
    fun show(text: String?, working: Boolean = true, color: String? = null) {
        busy.visibility = if (working) View.VISIBLE else View.GONE
        if (text == shown) return
        val covered = shown != null
        shown = text
        animate().cancel()
        if (text == null) {
            if (Ui.moving && isAttachedToWindow) animate().alpha(0f).setDuration(220).withEndAction { visibility = GONE }.start() else visibility = GONE
            return
        }
        alpha = 1f
        visibility = VISIBLE
        title.text = text
        color?.let { backdrop.turnTo(Color.parseColor(it)) }
        if (!covered || !working) Fly.into(listOf(band))
    }
}
