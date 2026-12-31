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
    private val tip = Ui.text(context, "", 16f, Ui.ink).apply { gravity = Gravity.CENTER; setShadowLayer(4f, 1f, 1f, Color.BLACK) }
    private val tips = Ui.slab(context) { below(tip, 0) }
    private var at = (Math.random() * TIPS.size).toInt()
    private val turn = Runnable { nextTip() }
    private var shown: String? = null

    init {
        addView(backdrop)
        addView(band, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        // Above the options on one screen, and never as wide as a wide screen.
        addView(tips, LayoutParams(minOf(resources.displayMetrics.widthPixels - Ui.dp(context, 32), Ui.dp(context, 620)), LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = Ui.dp(context, 28) })
        visibility = GONE
    }

    /** Another one each time, and again after a while. */
    private fun nextTip() {
        removeCallbacks(turn)
        val busy = shown != null && this.busy.visibility == View.VISIBLE
        tips.visibility = if (busy) View.VISIBLE else View.GONE
        if (!busy) return
        tip.text = TIPS[at++ % TIPS.size]
        postDelayed(turn, TIP_MS)
    }

    /** Puts the color of [hero] behind the words. */
    fun with(hero: Hero) = apply { backdrop.turnTo(hero.color) }

    /** Shows [text], or uncovers the game when it is null. */
    fun show(text: String?, working: Boolean = true, color: String? = null) {
        busy.visibility = if (working) View.VISIBLE else View.GONE
        if (text == shown) { if (working != (tips.visibility == View.VISIBLE) && text != null) nextTip(); return }
        val covered = shown != null
        shown = text
        animate().cancel()
        nextTip()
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

    private companion object {
        const val TIP_MS = 7000L
        val TIPS = listOf(
            "Did you know? You can change the graphics options in the main menu, under Settings.",
            "Want every level right away? Turn on \"Unlock all levels\" under Settings, General, Cheats.",
            "Have you tried the Tiny Chao Garden yet? Your rings are shared between the two gardens.",
            "Want the real box art on your game cards? Link an IGDB account under Settings, General, Game art.",
        )
    }
}
