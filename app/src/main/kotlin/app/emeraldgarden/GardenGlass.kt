package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.emeraldgarden.Ui.below

/**
 * What lies over the garden in place of the game's own windows, a little see-through and in the color of [hero]: the stats of the chao in
 * hand on a device with two screens, what the B button does, the pause menu, and the window that says the garden is being saved.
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
    private val prompt = PromptView(context).apply { visibility = GONE }
    private var hero: Hero? = null
    var at = Choice.CONTINUE
        private set

    init {
        isFocusable = false
        for (v in listOf(picture, shade)) addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        if (stats != null) addView(stats, LayoutParams(0, 0))
        addView(prompt, LayoutParams(LayoutParams.WRAP_CONTENT, 0, Gravity.TOP or Gravity.END))
        addView(window, LayoutParams(0, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        clear()
    }

    fun wear(hero: Hero) {
        if (hero == this.hero) return
        this.hero = hero
        prompt.color = hero.color
        window.background = Slab(context, GLASS, 0, shadow = false)
        title.background = Slab(context, hero.color, 0, shadow = false)
        mark()
    }

    /** What the B button does right now, or null. */
    fun prompt(word: String?) {
        if (word != null) prompt.word = word
        prompt.visibility = if (word != null) VISIBLE else GONE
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
        // Also where the game has its own: at the right, below the edge.
        (prompt.layoutParams as LayoutParams).run {
            height = (high * 0.085f).toInt()
            rightMargin = (w / 2 - high * 4 / 3 * 0.475f).toInt().coerceAtLeast(((w - wide) / 2).toInt())
            topMargin = ((h - high) / 2 + high * 0.08f).toInt()
        }
        window.layoutParams.width = minOf((wide * 0.8f).toInt(), Ui.dp(context, 340))
        super.onMeasure(widthSpec, heightSpec)
    }

    /** The word on the dark of the app's windows, and the button in the color of the character. */
    private class PromptView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
        var color = 0
            set(value) { field = value; invalidate() }
        var word = ""
            set(value) { if (field != value) { field = value; contentDescription = "B: $value"; requestLayout(); invalidate() } }

        override fun onMeasure(widthSpec: Int, heightSpec: Int) {
            val high = MeasureSpec.getSize(heightSpec)
            letters.textSize = high * 0.5f
            setMeasuredDimension((letters.measureText(word) + high * 1.75f).toInt(), high)
        }

        override fun onDraw(c: Canvas) {
            val h = height.toFloat()
            paint.color = GLASS
            c.drawRect(0f, h * 0.1f, width - h * 0.5f, h * 0.9f, paint)
            val middle = h / 2 - (letters.ascent() + letters.descent()) / 2
            letters.color = Color.WHITE
            letters.textAlign = Paint.Align.LEFT
            c.drawText(word, h * 0.4f, middle, letters)
            paint.color = Color.WHITE
            c.drawCircle(width - h / 2, h / 2, h / 2, paint)
            paint.color = color
            c.drawCircle(width - h / 2, h / 2, h * 0.43f, paint)
            letters.textAlign = Paint.Align.CENTER
            c.drawText("B", width - h / 2, middle, letters)
        }
    }

    companion object {
        /** The dark of the app's slabs, with the garden shining through a little. */
        val GLASS = Color.argb(178, 17, 17, 28)
    }
}
