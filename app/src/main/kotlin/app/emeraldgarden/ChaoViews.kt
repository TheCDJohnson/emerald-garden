package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import app.emeraldgarden.Ui.below
import app.emeraldgarden.haul.Item

/** One chao with its five stats. The arrows turn to the next one, and picking up a chao in the garden turns to that one. */
@SuppressLint("ViewConstructor")
class ChaoCard(context: Context, /** Asks for a new name for the chao Sonic holds. */ private val onName: (Chao) -> Unit) : SlantLayout(context) {
    private val focus = ChaoFocus()
    private var news: ChaoList? = null
    private val name = Ui.text(context, "", 20f, Ui.ink, true).apply { maxLines = 1 }
    private val where = Ui.text(context, "", 14f, Ui.dim).apply { maxLines = 1 }
    private val face = ImageView(context).apply { setImageResource(R.drawable.chao) }
    private val stats = StatsView(context)
    private val rename = Ui.button(context, "Name", true) { focus.current?.let(onName) }
    private val before = turn("\u25C0", "Previous chao", -1)
    private val after = turn("\u25B6", "Next chao", 1)

    init {
        val pad = Ui.dp(context, 10)
        setPadding(pad + pad / 2, pad, pad + pad / 2, pad)
        Ui.paint(this, Ui.background, Ui.accent)
        val words = LinearLayout(context).apply { orientation = VERTICAL; below(name, 0); below(where, 0) }
        below(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(face, LayoutParams(Ui.dp(context, 40), Ui.dp(context, 40)))
            addView(words, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(context, 10) })
            addView(rename, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = Ui.dp(context, 6) })
            for (v in listOf(before, after)) addView(v, LayoutParams(Ui.dp(context, 52), Ui.dp(context, 48)).apply { marginStart = Ui.dp(context, 6) })
        }, 0)
        addView(stats, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 6) })
        draw()
    }

    private fun turn(sign: String, says: String, by: Int) = Ui.button(context, sign) { focus.turn(by); draw() }.apply {
        contentDescription = says
        setPadding(0, 0, Ui.dp(context, 3), Ui.dp(context, 3))
        Ui.paint(this, Ui.card)
    }

    fun show(news: ChaoList) {
        if (news === this.news) return
        this.news = news
        focus.update(news)
        draw()
    }

    private fun draw() {
        val chao = focus.current
        val several = if (focus.count > 1) View.VISIBLE else View.GONE
        before.visibility = several
        after.visibility = several
        rename.visibility = if (chao != null && focus.holding) View.VISIBLE else View.GONE
        stats.visibility = if (chao != null) View.VISIBLE else View.INVISIBLE
        val n = news
        name.text = if (chao != null) chao.name.ifEmpty { "No name yet" } else if (n?.known == false) "Could not read your chao" else if (n == null) "Your chao" else "No chao yet"
        where.text = when {
            chao == null -> if (n?.known == false) "Please share the results." else if (n == null) "Its stats show here in the garden." else "Hatch an egg to see its stats here."
            focus.holding -> "Sonic holds it"
            else -> listOfNotNull(GARDENS.getOrNull(chao.place - 1), if (focus.count > 1) "${focus.index + 1} of ${focus.count}" else null).joinToString(", ")
        }
        if (chao != null) stats.show(chao, ChaoStat.entries.associateWith(focus::gained))
    }

    private companion object { val GARDENS = listOf("Neutral garden", "Hero garden", "Dark garden") }
}

/** Five lines: a stat's sign and name, its grade, its level as a bar, and its points with what this visit added. */
@SuppressLint("ViewConstructor")
class StatsView(context: Context) : View(context), Leaning {
    private val d = resources.displayMetrics.density
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private var chao: Chao? = null
    private var gained = emptyMap<ChaoStat, Int>()

    fun show(chao: Chao, gained: Map<ChaoStat, Int>) {
        if (chao == this.chao && gained == this.gained) return
        this.chao = chao; this.gained = gained
        contentDescription = chao.stats.entries.joinToString { (stat, v) -> "${stat.label} level ${v.level}, ${v.points} points, grade ${v.letter}" }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val now = chao ?: return
        val row = height / 5f
        val size = minOf(row * 0.62f, 18 * d)
        text.textSize = size
        val middle = (text.ascent() + text.descent()) / 2
        val say = { s: String, x: Float, y: Float, color: Int, bold: Boolean, align: Paint.Align ->
            text.color = color; text.textAlign = align; text.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            c.drawText(s, x, y - middle, text)
        }
        text.typeface = Typeface.DEFAULT_BOLD
        val names = size * 1.5f
        val grade = names + ChaoStat.entries.maxOf { text.measureText(it.label) } + size * 0.9f
        val level = grade + size * 2.3f
        // Each line stands along the slant of the card.
        val lean = row * Slab.SLANT
        val pointsEnd = width - lean * 5
        val left = level + size * 0.5f
        val right = pointsEnd - text.measureText("0,000 +000") - size * 0.6f
        ChaoStat.entries.forEachIndexed { i, stat ->
            val v = now.stats.getValue(stat)
            val y = row * (i + 0.5f)
            c.save()
            c.translate(lean * (5 - i), 0f)
            ItemArt.stat(c, stat, size * 0.55f, y, size * 1.05f)
            say(stat.label, names, y, Ui.ink, true, Paint.Align.LEFT)
            say(v.letter, grade, y, Ui.dim, true, Paint.Align.CENTER)
            say("${v.level}", level, y, Ui.ink, true, Paint.Align.RIGHT)
            val h = size * 0.27f
            bar.color = Ui.card
            c.drawRoundRect(left, y - h, right, y + h, h, h, bar)
            // Each level is one part of 99, and the way to the next one a part of that.
            val part = ((v.level + v.progress / 100f) / 99f).coerceIn(0f, 1f)
            bar.color = ItemArt.color(stat)
            if (part > 0) c.drawRoundRect(left, y - h, left + maxOf(2 * h, (right - left) * part), y + h, h, h, bar)
            val more = gained[stat] ?: 0
            val points = "%,d".format(v.points)
            if (more > 0) say("+$more", pointsEnd, y, Ui.accent, true, Paint.Align.RIGHT)
            say(points, if (more > 0) pointsEnd - text.measureText("+$more ") else pointsEnd, y, Ui.dim, false, Paint.Align.RIGHT)
            c.restore()
        }
    }
}

val ChaoStat.label get() = name.lowercase().replaceFirstChar(Char::uppercase)

/** Small pictures of items in a row. */
@SuppressLint("ViewConstructor")
class ItemRow(context: Context) : View(context) {
    private var items = emptyList<Item>()
    private val size = Ui.dp(context, 34)

    fun show(items: List<Item>) {
        if (items == this.items) return
        this.items = items
        contentDescription = items.joinToString { ItemArt.name(it) }
        visibility = if (items.isEmpty()) GONE else VISIBLE
        invalidate()
    }

    init { visibility = GONE }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) = setMeasuredDimension(MeasureSpec.getSize(widthSpec), size)

    override fun onDraw(c: Canvas) {
        if (items.isEmpty()) return
        val step = minOf(size.toFloat(), width.toFloat() / items.size)
        items.forEachIndexed { i, item ->
            ItemArt.draw(c, item, step * (i + 0.5f), height / 2f, step * 0.86f)
            // They stand still here, to leave the device to the garden.
            if (ItemArt.sparkles(item)) ItemArt.twinkle(c, step * (i + 0.5f), height / 2f, step * 0.86f, 0)
        }
    }
}
