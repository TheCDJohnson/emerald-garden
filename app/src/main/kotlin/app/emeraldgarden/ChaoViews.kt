package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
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
    /** The squares of the stats take its color. */
    var hero: Hero
        get() = stats.hero
        set(value) { stats.hero = value }
    /** The one it shows. */
    val current get() = focus.current
    private val name = Ui.text(context, "", 20f, Ui.ink, true).apply { maxLines = 1 }
    private val where = Ui.text(context, "", 14f, Ui.dim).apply { maxLines = 1 }
    private val face = ImageView(context).apply { setImageResource(R.drawable.sprout) }
    private val words = LinearLayout(context).apply { orientation = VERTICAL; below(name, 0); below(where, 0) }
    private val life = LifeBar(context)
    private val stats = StatsView(context)
    private val more = LifeView(context)
    private val animals = AnimalsView(context)
    private enum class Tab { STATS, LIFE, ANIMALS }
    private var tab = Tab.STATS
    private val tabs = Tab.entries.associateWith { t ->
        Ui.button(context, t.name.lowercase().replaceFirstChar(Char::uppercase)) { tab = t; draw() }.apply {
            textSize = 13f
            maxLines = 1
            minWidth = Ui.dp(context, 48)
            val side = Ui.dp(context, 7)
            setPadding(side, paddingTop, side + Ui.dp(context, 2), paddingBottom)
        }
    }
    private val rename = Ui.button(context, "Name") { focus.current?.let(onName) }.apply { textSize = 13f; Ui.paint(this, Ui.card); val side = Ui.dp(context, 8); setPadding(side, paddingTop, side + Ui.dp(context, 2), paddingBottom) }
    private val before = turn("\u25C0", "Previous chao", -1)
    private val after = turn("\u25B6", "Next chao", 1)

    init {
        val pad = Ui.dp(context, 10)
        setPadding(pad + pad / 2, pad, pad + pad / 2, pad)
        Ui.paint(this, Ui.background, Ui.accent)
        below(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(face, LayoutParams(Ui.dp(context, 40), Ui.dp(context, 40)))
            addView(words, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(context, 10) })
            addView(rename, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = Ui.dp(context, 6) })
            // The tabs stand together, apart from the rest.
            tabs.values.forEachIndexed { i, v -> addView(v, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = Ui.dp(context, if (i == 0) 6 else 1) }) }
            for (v in listOf(before, after)) addView(v, LayoutParams(Ui.dp(context, 48), Ui.dp(context, 48)).apply { marginStart = Ui.dp(context, 6) })
        }, 0)
        below(life, 4)
        for (v in listOf(stats, more, animals)) addView(v, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 6) })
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
        // The name button needs the room. One arrow still goes round to all of them.
        if (rename.visibility == View.VISIBLE) before.visibility = View.GONE
        val known = chao?.life
        val got = chao?.animals
        val there = mapOf(Tab.STATS to (known != null || got != null), Tab.LIFE to (known != null), Tab.ANIMALS to (got != null))
        // A narrow card needs the room of the face for the tabs.
        face.visibility = if (rename.visibility == View.VISIBLE || there.getValue(Tab.STATS) && resources.displayMetrics.run { widthPixels / density } < WIDE) View.GONE else View.VISIBLE
        val open = tab.takeIf(there::getValue) ?: Tab.STATS
        for ((t, v) in tabs) { v.visibility = if (there.getValue(t)) View.VISIBLE else View.GONE; Ui.choose(v, t == open); v.isSelected = t == open }
        life.visibility = if (known != null && open != Tab.ANIMALS) View.VISIBLE else View.GONE
        stats.visibility = if (open != Tab.STATS) View.GONE else if (chao != null) View.VISIBLE else View.INVISIBLE
        // Without the face the name stands on the line of everything below it.
        (words.layoutParams as LayoutParams).marginStart = if (face.visibility == View.GONE) 0 else Ui.dp(context, 10)
        more.visibility = if (open == Tab.LIFE) View.VISIBLE else View.GONE
        animals.visibility = if (open == Tab.ANIMALS) View.VISIBLE else View.GONE
        val n = news
        name.text = if (chao != null) chao.name.ifEmpty { "No name yet" } else if (n?.known == false) "Could not read your chao" else if (n == null) "Your chao" else "No chao yet"
        where.text = when {
            chao == null -> if (n?.known == false) "Please share the results." else if (n == null) "Its stats show here in the garden." else "Hatch an egg to see its stats here."
            focus.holding -> "With you"
            else -> GARDENS.getOrNull(chao.place - 1).let { garden -> if (focus.count > 1) listOfNotNull(garden, "${focus.index + 1} of ${focus.count}").joinToString(", ") else garden?.let { "$it garden" }.orEmpty() }
        }
        if (known != null && n != null) {
            life.show(known, if (chao.place == n.area) known.left?.let { if (it == 0) "" else "about ${Life.time(it * n.minutes)} left" }.orEmpty() else "waits for you")
            more.show(known)
        }
        if (got != null) animals.show(got)
        if (chao != null) stats.show(chao, ChaoStat.entries.associateWith(focus::gained))
    }

    private companion object {
        val GARDENS = listOf("Neutral", "Hero", "Dark")
        /** In dp, how wide a screen has to be for the face beside the tabs. */
        const val WIDE = 640
    }
}

/** Five lines: a stat's sign and name, its grade, its level, ten squares for the way to the next one, and its points with what this visit added. */
@SuppressLint("ViewConstructor")
class StatsView(context: Context) : View(context), Leaning {
    private val d = resources.displayMetrics.density
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private var chao: Chao? = null
    private var gained = emptyMap<ChaoStat, Int>()
    private val change = StatChange()
    var hero = Hero.SONIC
        set(value) { if (field != value) { field = value; invalidate() } }

    fun show(chao: Chao, gained: Map<ChaoStat, Int>) {
        if (chao == this.chao && gained == this.gained) return
        change.update(chao, SystemClock.uptimeMillis())
        this.chao = chao; this.gained = gained
        contentDescription = chao.stats.entries.joinToString { (stat, v) -> "${stat.label} level ${v.level}, ${v.points} points, grade ${v.letter}" }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val now = chao ?: return
        val time = SystemClock.uptimeMillis()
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
            change.squares(c, bar, stat, time, left, right, y, size * 0.3f, size * 0.12f, Ui.mix(hero.color, Color.WHITE, 0.25f))
            val just = change.points(stat, time)
            val more = if (just != 0) just else maxOf(0, gained[stat] ?: 0)
            val points = "%,d".format(v.points)
            val says = StatChange.says(more)
            if (more != 0) say(says, pointsEnd, y, if (just > 0) StatChange.MORE else if (just < 0) StatChange.LESS_TEXT else Ui.accent, true, Paint.Align.RIGHT)
            say(points, if (more != 0) pointsEnd - text.measureText("$says ") else pointsEnd, y, Ui.dim, false, Paint.Align.RIGHT)
            c.restore()
        }
        if (change.busy(time)) postInvalidateDelayed(33)
    }
}

/** The way from the egg to the cocoon at the end: the child's part, the adult's part, and how far this chao is. */
@SuppressLint("ViewConstructor")
class LifeBar(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private var life: Life? = null
    private var time = ""

    fun show(life: Life, time: String) {
        if (life == this.life && time == this.time) return
        this.life = life; this.time = time
        contentDescription = "${says(life)}. $time"
        invalidate()
    }

    private fun says(life: Life): String {
        // It never says 100 before the time has come.
        val percent = (life.progress * 100).toInt()
        return when (life.stage) {
            Stages.CHILD -> if (life.left == 0) "Ready to evolve" else "Child, $percent% of the way to evolving"
            Stages.ADULT -> if (life.left == 0) "Ready for its last cocoon" else "Adult, $percent% of its life"
            Stages.FOREVER -> "Chaos chao, lives forever"
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) = setMeasuredDimension(MeasureSpec.getSize(widthSpec), (34 * d).toInt())

    override fun onDraw(c: Canvas) {
        val now = life ?: return
        val lean = height * Slab.SLANT
        val end = width - lean
        text.textSize = 13 * d
        text.typeface = Typeface.DEFAULT_BOLD
        text.color = Ui.ink
        text.textAlign = Paint.Align.LEFT
        c.drawText(says(now), lean, 12 * d, text)
        text.typeface = Typeface.DEFAULT
        text.color = Ui.dim
        text.textAlign = Paint.Align.RIGHT
        c.drawText(if (now.left == 0) "when it stands still" else time, width.toFloat(), 12 * d, text)
        val top = 18 * d
        val bottom = height.toFloat()
        val middle = end * CHILD
        val child = now.stage == Stages.CHILD
        part(c, 0f, middle - 2 * d, top, bottom, if (child) now.progress else 1f, Ui.accent, "Child")
        part(c, middle + 2 * d, end, top, bottom, if (child) 0f else now.progress, Ui.safe, if (now.stage == Stages.FOREVER) "Forever" else "Adult")
    }

    private fun part(c: Canvas, left: Float, right: Float, top: Float, bottom: Float, done: Float, color: Int, name: String) {
        val lean = (bottom - top) * Slab.SLANT
        fun slab(to: Float, paint: Int) {
            fill.color = paint
            c.drawPath(android.graphics.Path().apply { moveTo(left + lean, top); lineTo(to + lean, top); lineTo(to, bottom); lineTo(left, bottom); close() }, fill)
        }
        slab(right, Ui.card)
        val to = left + (right - left) * done
        if (done > 0) slab(to, color)
        text.textSize = 11 * d
        text.typeface = Typeface.DEFAULT_BOLD
        text.textAlign = Paint.Align.LEFT
        val at = left + lean + 5 * d
        val y = (top + bottom) / 2 - (text.ascent() + text.descent()) / 2
        text.color = Ui.ink
        c.drawText(name, at, y, text)
        // Dark letters where the bright part lies below them.
        c.save()
        c.clipRect(left, top, to, bottom)
        text.color = if (done > 0) Ui.background else Ui.ink
        c.drawText(name, at, y, text)
        c.restore()
    }

    private companion object { const val CHILD = 0.36f }
}

/** How a chao feels, which side it leans to, and what becomes of it. */
@SuppressLint("ViewConstructor")
class LifeView(context: Context) : View(context), Leaning {
    private val d = resources.displayMetrics.density
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private var life: Life? = null

    fun show(life: Life) {
        if (life == this.life) return
        this.life = life
        contentDescription = "Happiness ${life.happiness}, belly ${(life.belly * 100).toInt()}%, energy ${(life.energy * 100).toInt()}%, health ${(life.health * 100).toInt()}%. ${future(life)}. ${past(life)}"
        invalidate()
    }

    private fun future(life: Life) = if (life.stage == Stages.CHILD) "Would evolve into ${life.formName}" else "${life.formName} chao"
    private fun past(life: Life) = "Age ${life.years}, reborn ${life.rebirths}x. " + when {
        life.stage == Stages.FOREVER -> "It stays with you."
        life.comesBack -> "Happy enough to be reborn."
        else -> "Not happy enough to be reborn."
    }

    override fun onDraw(c: Canvas) {
        val now = life ?: return
        val row = height / 5f
        val size = minOf(row * 0.62f, 16 * d)
        val lean = row * Slab.SLANT
        val wide = width - lean * 5
        text.textSize = size
        val middle = (text.ascent() + text.descent()) / 2
        val h = size * 0.27f
        fun say(s: String, x: Float, y: Float, color: Int, bold: Boolean = true, align: Paint.Align = Paint.Align.LEFT) {
            text.color = color; text.textAlign = align; text.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            c.drawText(s, x, y - middle, text)
        }
        text.typeface = Typeface.DEFAULT_BOLD
        val names = text.measureText("Happiness") + size * 0.6f
        fun gauge(name: String, part: Float, color: Int, left: Float, right: Float, y: Float) {
            say(name, left, y, Ui.ink)
            bar.color = Ui.card
            c.drawRoundRect(left + names, y - h, right, y + h, h, h, bar)
            bar.color = color
            if (part > 0.01f) c.drawRoundRect(left + names, y - h, left + names + maxOf(2 * h, (right - left - names) * part), y + h, h, h, bar)
        }
        fun line(i: Int, draw: (Float) -> Unit) {
            c.save()
            c.translate(lean * (5 - i), 0f)
            draw(row * (i + 0.5f))
            c.restore()
        }
        val half = wide / 2
        val gap = size
        line(0) { y ->
            gauge("Happiness", ((now.happiness + 100) / 200f).coerceIn(0f, 1f), Color.rgb(255, 120, 170), 0f, half - gap, y)
            gauge("Belly", now.belly, Color.rgb(255, 160, 60), half, wide, y)
        }
        line(1) { y ->
            gauge("Energy", now.energy, Ui.accent, 0f, half - gap, y)
            gauge("Health", now.health, Ui.safe, half, wide, y)
        }
        line(2) { y ->
            say("Dark", 0f, y, SHADE)
            say("Hero", wide, y, SKY, align = Paint.Align.RIGHT)
            val left = names
            val right = wide - text.measureText("Hero") - size * 0.6f
            bar.color = Ui.card
            c.drawRoundRect(left, y - h, right, y + h, h, h, bar)
            val center = (left + right) / 2
            val at = center + (right - left) / 2 * now.side
            bar.color = if (now.side < 0) SHADE else SKY
            c.drawRect(minOf(center, at), y - h, maxOf(center, at), y + h, bar)
            bar.color = Ui.ink
            c.drawCircle(at.coerceIn(left + h, right - h), y, h * 1.6f, bar)
        }
        line(3) { y -> say(future(now), 0f, y, Ui.ink) }
        line(4) { y -> say(past(now), 0f, y, Ui.dim, bold = false) }
    }

    companion object { val SHADE = Color.rgb(196, 120, 255); val SKY = Color.rgb(110, 200, 255) }
}

/** A box for every animal there is, with a green check once the chao got one. */
@SuppressLint("ViewConstructor")
class AnimalsView(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.SQUARE }
    private val check = android.graphics.Path()
    private var got = emptyMap<Item, Boolean>()

    fun show(got: Map<Item, Boolean>) {
        if (got == this.got) return
        this.got = got
        val (yes, no) = got.entries.partition { it.value }
        contentDescription = "${yes.size} of ${got.size} animals. " + listOf("Has" to yes, "Still needs" to no).filter { it.second.isNotEmpty() }.joinToString(". ") { (says, which) -> "$says: " + which.joinToString { it.key.name } }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        if (got.isEmpty()) return
        val foot = minOf(height * 0.17f, 22 * d)
        val rows = (got.size + ACROSS - 1) / ACROSS
        val w = width / ACROSS.toFloat()
        val h = (height - foot) / rows
        val box = minOf(h * 0.5f, 20 * d)
        val picture = minOf(h * 0.8f, w - box - 8 * d, 34 * d)
        val names = w > 96 * d
        text.textAlign = Paint.Align.LEFT
        text.typeface = Typeface.DEFAULT_BOLD
        // All names in one size, and those of two words on two lines.
        text.textSize = 12 * d
        val size = text.textSize * minOf(1f, (w - box - picture - 14 * d) / got.keys.maxOf { a -> ItemArt.name(a).split(' ').maxOf(text::measureText) })
        got.entries.forEachIndexed { i, (animal, has) ->
            val x = i % ACROSS * w
            val y = (i / ACROSS + 0.5f) * h
            box(c, x, y, box, has)
            val at = x + box + 4 * d
            ItemArt.draw(c, animal, at + picture / 2, y, picture)
            if (names) {
                val left = at + picture + 4 * d
                text.textSize = size
                text.color = if (has) Ui.ink else Ui.dim
                val words = ItemArt.name(animal).split(' ')
                words.forEachIndexed { n, word -> c.drawText(word, left, y + (n - (words.size - 1) / 2f) * size * 1.15f - (text.ascent() + text.descent()) / 2, text) }
            }
        }
        val y = height - foot / 2
        val count = "${got.values.count { it }} of ${got.size}"
        text.textSize = minOf(foot * 0.72f, 14 * d)
        text.color = if (got.values.all { it }) Ui.safe else Ui.ink
        c.drawText(count, 0f, y - (text.ascent() + text.descent()) / 2, text)
        val from = text.measureText(count) + 10 * d
        text.typeface = Typeface.DEFAULT
        text.color = Ui.dim
        text.textSize *= minOf(1f, (width - from) / text.measureText(SAYS))
        c.drawText(SAYS, from, y - (text.ascent() + text.descent()) / 2, text)
    }

    private fun box(c: Canvas, x: Float, y: Float, size: Float, has: Boolean) {
        val edge = maxOf(1.5f * d, size * 0.1f)
        val top = y - size / 2
        if (has) {
            fill.color = Ui.safe
            c.drawRect(x, top, x + size, top + size, fill)
            check.rewind()
            check.moveTo(x + size * 0.25f, top + size * 0.52f)
            check.lineTo(x + size * 0.43f, top + size * 0.7f)
            check.lineTo(x + size * 0.76f, top + size * 0.32f)
            line.color = Ui.background
            line.strokeWidth = size * 0.15f
            c.drawPath(check, line)
        } else {
            line.color = Ui.dim
            line.strokeWidth = edge
            c.drawRect(x + edge / 2, top + edge / 2, x + size - edge / 2, top + size - edge / 2, line)
        }
    }

    private companion object {
        const val ACROSS = 7
        const val SAYS = "A chaos chao needs all of them. Being reborn starts them over."
    }
}

val ChaoStat.label get() = name.lowercase().replaceFirstChar(Char::uppercase)

/** Small pictures of items in a row, each kind once, with how many there are. */
@SuppressLint("ViewConstructor")
class ItemRow(context: Context) : View(context) {
    private var items = emptyList<Item>()
    private var kinds = emptyList<Pair<Item, Int>>()
    private val size = Ui.dp(context, 34)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.RIGHT }

    fun show(items: List<Item>) {
        if (items == this.items) return
        this.items = items
        kinds = items.groupingBy { it }.eachCount().toList()
        contentDescription = kinds.joinToString { (item, n) -> ItemArt.name(item) + if (n > 1) " x$n" else "" }
        visibility = if (items.isEmpty()) GONE else VISIBLE
        invalidate()
    }

    init { visibility = GONE }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) = setMeasuredDimension(MeasureSpec.getSize(widthSpec), size)

    override fun onDraw(c: Canvas) {
        if (items.isEmpty()) return
        val step = minOf(size.toFloat(), width.toFloat() / kinds.size)
        kinds.forEachIndexed { i, (item, n) ->
            ItemArt.draw(c, item, step * (i + 0.5f), height / 2f, step * 0.86f)
            // They stand still here, to leave the device to the garden.
            if (ItemArt.sparkles(item)) ItemArt.twinkle(c, step * (i + 0.5f), height / 2f, step * 0.86f, 0)
            if (n > 1) {
                text.textSize = step * 0.4f
                for ((color, width) in listOf(Ui.background to step * 0.12f, Ui.ink to 0f)) {
                    text.color = color; text.strokeWidth = width; text.style = if (width > 0) Paint.Style.FILL_AND_STROKE else Paint.Style.FILL
                    c.drawText("$n", step * (i + 1), height / 2f + step * 0.45f, text)
                }
            }
        }
    }
}
