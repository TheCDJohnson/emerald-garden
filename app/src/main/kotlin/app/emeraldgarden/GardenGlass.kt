package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.emeraldgarden.Ui.below

/**
 * What lies over the garden in place of the game's own windows, a little see-through and in the color of [hero]: the stats of the chao in
 * hand on a device with two screens, the pause menu, and the window that says the garden is being saved.
 * The game's own ones are never drawn, or end up under [picture], the last look of the garden without them.
 */
@SuppressLint("ViewConstructor")
class GardenGlass(context: Context, private val shape: Float, private val stats: View?, private val choose: (Choice) -> Unit) : FrameLayout(context) {
    enum class Choice { CONTINUE, LEAVE }

    private val picture = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    private val shade = View(context).apply { setBackgroundColor(Color.argb(70, 0, 0, 0)) }
    private val title = Ui.text(context, "", 24f, Ui.ink, true).apply { gravity = Gravity.CENTER }
    private val words = Ui.text(context, "", 15f, Ui.ink).apply { gravity = Gravity.CENTER }
    private val busy = Waiting(context)
    private val rows = Choice.entries.map { choice -> Ui.button(context, "") { choose(choice) }.apply { isFocusable = false } }
    private val window = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(title.apply { val p = Ui.dp(context, 9); setPadding(p, p, p, p) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val p = Ui.dp(context, 14)
            setPadding(p, p, p, p)
            below(words, 0)
            addView(busy, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = Ui.dp(context, 10) })
            rows.forEachIndexed { i, row -> below(row, if (i == 0) 0 else 8) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        // A touch beside the buttons must not go to the game.
        isClickable = true
        isFocusable = false
    }
    private var hero: Hero? = null
    var at = Choice.CONTINUE
        private set

    init {
        isFocusable = false
        for (v in listOf(picture, shade)) addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        if (stats != null) addView(stats, LayoutParams(0, 0))
        addView(window, LayoutParams(0, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        clear()
    }

    fun wear(hero: Hero) {
        if (hero == this.hero) return
        this.hero = hero
        window.background = Slab(context, GLASS, 0, shadow = false)
        title.background = Slab(context, hero.color, 0, shadow = false)
        mark()
    }

    /** The pause menu. [race] is on, which the player can leave but not save in. */
    fun menu(under: Bitmap?, race: Boolean) {
        if (window.visibility != VISIBLE || rows[0].visibility != VISIBLE) { at = Choice.CONTINUE; mark() }
        under(under, false)
        title.text = "Paused"
        rows[0].text = "Continue"
        rows[1].text = if (race) "Leave the race" else "Save and quit"
        for (v in listOf(words, busy)) v.visibility = GONE
        for (v in rows) v.visibility = VISIBLE
    }

    /** Says what goes on, in the same window. */
    fun busy(under: Bitmap?, head: String, text: String, working: Boolean) {
        under(under, true)
        title.text = head
        words.text = text
        words.visibility = VISIBLE
        busy.visibility = if (working) VISIBLE else GONE
        for (v in rows) v.visibility = GONE
    }

    fun clear() {
        for (v in listOf(picture, shade, window)) v.visibility = GONE
        picture.setImageDrawable(null)
    }

    /** [hide] is whether the game may be showing something of its own right now. */
    private fun under(under: Bitmap?, hide: Boolean) {
        picture.setImageBitmap(under)
        picture.setBackgroundColor(if (under != null) Color.BLACK else if (hide) Ui.mix(hero?.color ?: Ui.green, Color.BLACK, 0.45f) else 0)
        for (v in listOf(picture, shade, window)) v.visibility = VISIBLE
    }

    fun move(down: Boolean) {
        at = Choice.entries[(at.ordinal + if (down) 1 else Choice.entries.size - 1) % Choice.entries.size]
        mark()
    }

    private fun mark() = rows.forEachIndexed { i, row: TextView ->
        val on = i == at.ordinal
        row.background = Slab(context, if (on) hero?.color ?: Ui.green else Color.argb(150, 48, 49, 72), if (on) Ui.accent else 0, shadow = false)
        row.setTextColor(if (on) Ui.ink else Ui.dim)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        val wide = minOf(w.toFloat(), h * shape)
        val high = wide / shape
        // Where the game has its own box, which is at the left of its picture of 640 by 480 whatever the shape.
        (stats?.layoutParams as LayoutParams?)?.run {
            height = (high * 0.52f).toInt()
            width = (height * HeldCard.WIDE / HeldCard.HIGH).toInt()
            leftMargin = (w / 2 - high * 4 / 3 * 0.3125f - width / 2).toInt().coerceAtLeast(((w - wide) / 2).toInt())
            topMargin = ((h - high) / 2 + high * 0.43f - height / 2).toInt()
        }
        window.layoutParams.width = minOf((wide * 0.8f).toInt(), Ui.dp(context, 340))
        super.onMeasure(widthSpec, heightSpec)
    }

    companion object {
        /** The dark of the app's slabs, with the garden shining through a little. */
        val GLASS = Color.argb(178, 17, 17, 28)
    }
}
