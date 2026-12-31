package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.LinearLayout
import app.emeraldgarden.Ui.below

/** One game on the page where the player picks one: its square picture, and under it its name, what it ran on, and how far they are in it. A game that is not here is gray and asks for its file. */
@SuppressLint("ViewConstructor")
class GameCard(context: Context, val title: String, onClick: (GameCard) -> Unit) : LinearLayout(context) {
    private val info = GameInfo.of(title)
    val art = GameArt(info)
    private val name = Ui.text(context, title, NAME, Ui.ink, true).apply { maxLines = 1; isAllCaps = false; text = title.uppercase() }
    private val about = Ui.text(context, "${info.system}, ${info.year}", 13f, Ui.dim).apply { maxLines = 1 }
    private val says = Ui.text(context, "", 13f, Ui.accent).apply { maxLines = 1 }
    private val edge = Ui.dp(context, 4)
    private var part = 0f
    var here = false
        private set

    val picture = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val box = RectF()
        override fun onDraw(c: Canvas) {
            box.set(0f, 0f, width.toFloat(), height.toFloat())
            art.draw(c, box, here)
            if (!here) return
            // How much of the game is done, along the lower edge.
            val high = 5 * resources.displayMetrics.density
            paint.color = Ui.background
            c.drawRect(0f, height - high, box.right, box.bottom, paint)
            paint.color = Ui.accent
            c.drawRect(0f, height - high + high / 5, box.right * part, box.bottom, paint)
        }
    }
    private val words = LinearLayout(context).apply {
        orientation = VERTICAL
        setBackgroundColor(Ui.background)
        setPadding(Ui.dp(context, 10), Ui.dp(context, 4), Ui.dp(context, 8), Ui.dp(context, 7))
        below(name, 0)
        below(about, 0)
        below(says, 0)
    }

    init {
        orientation = VERTICAL
        isClickable = true
        isFocusable = true
        defaultFocusHighlightEnabled = false
        setPadding(edge, edge, edge, edge)
        setOnClickListener { onClick(this) }
        addView(picture, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(words, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        setOnFocusChangeListener { v, on -> frame(); v.animate().scaleX(if (on) 1.03f else 1f).scaleY(if (on) 1.03f else 1f).setDuration(if (Ui.moving) 120 else 0).start() }
        frame()
    }

    private fun frame() = setBackgroundColor(if (isFocused) Ui.accent else if (here) Ui.safe else Ui.card)

    private var nameSize = NAME
    private var lineSize = LINE
    /** The largest letters with which the name and the lines under it fit into a card of this width. */
    fun sizes(wide: Int): Pair<Float, Float> {
        val room = wide - 2 * edge - words.paddingLeft - words.paddingRight - Ui.dp(context, 2)
        fun size(most: Float, vararg all: android.widget.TextView) = all.minOf { v ->
            v.textSize = most
            v.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
            if (room > 0 && v.measuredWidth > room) maxOf(9.5f, most * 0.985f * room / v.measuredWidth) else most
        }
        return size(NAME, name) to size(LINE, about, says)
    }
    /** The row gives all cards the same letters. */
    fun letters(name: Float, lines: Float) { nameSize = name; lineSize = lines; this.name.textSize = name; about.textSize = lines; says.textSize = lines }

    /** What the words under the picture take, whose lines never break. */
    fun textHeight(): Int { letters(nameSize, lineSize); words.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED); return words.measuredHeight }

    /** [mark] is the check mark that may still light up. [part] of the levels are cleared. */
    fun show(here: Boolean, says: String, part: Float, mark: CharSequence) {
        this.here = here
        this.part = part
        name.text = if (here) Ui.checks(android.text.TextUtils.concat(title.uppercase(), mark)) else title.uppercase()
        name.setTextColor(if (here) Ui.ink else Color.rgb(150, 153, 180))
        this.says.text = says
        this.says.setTextColor(if (here) Ui.accent else Ui.dim)
        contentDescription = "$title. ${about.text}. $says"
        frame()
        picture.invalidate()
    }

    companion object { const val NAME = 18f; const val LINE = 13f }
}
