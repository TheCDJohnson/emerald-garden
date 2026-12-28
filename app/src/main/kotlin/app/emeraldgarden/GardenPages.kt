package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import app.emeraldgarden.Ui.below

/** Something the player does for all chao at once. */
enum class Care { HUNGRY, AWAKE }

private const val FULL = LinearLayout.LayoutParams.MATCH_PARENT
private const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

/** Feeding time, waking up, and how fast children grow up. */
@SuppressLint("ViewConstructor")
class ChaoPage(context: Context, care: (Care) -> Unit, private val grow: (Int) -> Unit, close: () -> Unit) : LinearLayout(context) {
    private val told = Ui.text(context, "", 14f, Ui.safe).apply { minLines = 4 }
    private val speeds: List<Pair<Int, TextView>> = ChaoGrowth.CHOICES.map { times -> times to Ui.button(context, if (times == 1) "Normal" else "${times}x") { show(times); tell(null); grow(times) } }

    init {
        orientation = VERTICAL
        below(Ui.slab(context, Ui.accent) { below(Ui.text(context, "Chao settings", 26f, Ui.accent, true), 0) }, 0)
        below(Ui.row(context, Ui.button(context, "Make all hungry") { care(Care.HUNGRY) }, Ui.button(context, "Wake all") { care(Care.AWAKE) }), 10)
        below(Ui.slab(context, Ui.green) {
            below(Ui.text(context, "Growing up (for testing)", 16f, Ui.accent, true), 0)
            below(Ui.row(context, *speeds.map { it.second }.toTypedArray()), 4)
        }, 10)
        below(Ui.slab(context, Ui.blue) { below(told, 0) }, 10)
        tell(null)
        addView(View(context), LayoutParams(0, 0, 1f))
        below(Ui.button(context, "Back", true, close), 12)
    }

    fun show(times: Int) { speeds.forEach { (one, view) -> Ui.choose(view, one == times) } }

    /** What came of the last press, or null for what the buttons do. */
    fun tell(text: String?, good: Boolean = true) {
        told.text = text ?: "Hungry: every chao wants to eat. Awake: every chao is rested.\nGrowing up: children evolve 5 or 20 times as fast. Adults live as long as ever. What has grown stays when you turn it off."
        told.setTextColor(if (text == null) Ui.dim else if (good) Ui.safe else Ui.warn)
    }
}

/** All songs of the game, in groups. */
@SuppressLint("ViewConstructor")
class JukeboxPage(context: Context, private val play: (Int?) -> Unit, close: () -> Unit) : LinearLayout(context) {
    private var song: Int? = null
    private var group = 0
    private val now = Ui.text(context, "", 16f).apply { maxLines = 1 }
    private val tabs = Songs.groups.mapIndexed { i, (name, _) -> Ui.button(context, name) { group = i; list(); scroll.scrollTo(0, 0) }.apply { textSize = 13f } }
    private val rows = LinearLayout(context).apply { orientation = VERTICAL }
    private val scroll: ScrollView = ScrollView(context).apply { addView(rows) }
    private val own = Ui.button(context, "Garden music") { choose(null) }
    private var shown = emptyMap<Int, TextView>()

    init {
        orientation = VERTICAL
        below(Ui.slab(context, Ui.red) { below(Ui.spread(context, Ui.text(context, "Jukebox", 26f, Ui.accent, true)), 0); below(now, 2) }, 0)
        // One line where there is room for it.
        val perLine = if (Ui.wide(context)) tabs.size else (tabs.size + 1) / 2
        tabs.chunked(perLine).forEach { line -> below(Ui.row(context, *line.toTypedArray(), *Array(perLine - line.size) { Space(context) }), 6) }
        addView(scroll, LayoutParams(FULL, 0, 1f).apply { topMargin = Ui.dp(context, 8) })
        below(Ui.row(context, own, Ui.button(context, "Back", true, close)), 8)
        list()
    }

    private fun list() {
        tabs.forEachIndexed { i, tab -> Ui.choose(tab, i == group) }
        rows.removeAllViews()
        val columns = if (Ui.wide(context)) 3 else 2
        shown = Songs.groups[group].second.associate { s -> s.number to Ui.button(context, s.title) { choose(s.number) }.apply { isAllCaps = false; textSize = 14f } }
        shown.values.chunked(columns).forEach { line -> rows.below(Ui.row(context, *line.toTypedArray(), *Array(columns - line.size) { Space(context) }), 4) }
        light()
    }

    private fun choose(number: Int?) { show(number); play(number) }

    fun show(number: Int?) { song = number; light() }

    private fun light() {
        now.text = "Playing: ${Songs.title(song) ?: "the garden's own music"}"
        shown.forEach { (number, view) -> Ui.choose(view, number == song) }
        Ui.choose(own, song == null)
    }
}

/** Everyone's picture, and what choosing one means. */
@SuppressLint("ViewConstructor")
class HeroPage(context: Context, private val choose: (Hero) -> Unit, private val again: () -> Unit, close: () -> Unit) : LinearLayout(context) {
    /** The one in the garden now, and the one the player chose. */
    private var here = Hero.SONIC
    private var chosen = Hero.SONIC
    private val name = Ui.text(context, "", 24f, Ui.accent, true).apply { maxLines = 1 }
    private val about = Ui.text(context, "", 15f, Ui.dim).apply { minLines = 3 }
    private val portraits = Hero.entries.map { hero -> Portrait(context, hero) { tap(hero) } }
    private val change = Ui.button(context, "Save and change", true) { again() }

    init {
        orientation = VERTICAL
        below(Ui.slab(context, Ui.red) { below(Ui.text(context, "Character", 26f, Ui.accent, true), 0) }, 0)
        portraits.chunked(COLUMNS).forEach { line -> below(LinearLayout(context).apply { line.forEach { addView(it, LayoutParams(0, 0, 1f)) } }, 8) }
        below(Ui.slab(context, Ui.accent) { below(name, 0); below(about, 2) }, 10)
        addView(View(context), LayoutParams(0, 0, 1f))
        below(Ui.row(context, change, Ui.button(context, "Back", onClick = close)), 8)
    }

    /** Makes the pictures about square. They lean into each other's corners, so the gap between them stays thin. */
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val height = minOf((MeasureSpec.getSize(widthSpec) - paddingLeft - paddingRight) * 11 / 10 / COLUMNS, MeasureSpec.getSize(heightSpec) / 6)
        val lap = Ui.dp(context, 4) - (height * Slab.SLANT).toInt()
        portraits.forEachIndexed { i, p ->
            (p.layoutParams as LayoutParams).let { it.height = height; it.marginStart = if (i % COLUMNS > 0) lap else 0 }
        }
        super.onMeasure(widthSpec, heightSpec)
    }

    fun show(here: Hero, chosen: Hero) { this.here = here; this.chosen = chosen; draw(chosen) }

    private fun tap(hero: Hero) {
        chosen = hero
        choose(hero)
        draw(hero)
    }

    private fun draw(hero: Hero) {
        portraits.forEach { it.chosen = it.hero == chosen }
        name.text = hero.title
        about.text = when {
            hero == here -> "In the garden now. Chao grow toward ${hero.likes} with ${hero.title}."
            else -> "Chao grow toward ${hero.likes} with ${hero.title}. ${hero.title} comes the next time you open the garden, or right away if you save and change."
        }
        change.visibility = if (chosen != here) VISIBLE else INVISIBLE
    }

    private companion object { const val COLUMNS = 5 }
}

/** Low, Medium and High, and what each of them is made of. */
@SuppressLint("ViewConstructor")
class GraphicsPage(context: Context, private val change: (GardenGraphics) -> Unit, close: () -> Unit) : LinearLayout(context) {
    private var graphics = GardenGraphics()
    private val speed = Ui.text(context, "", 15f, Ui.ink, true).apply { maxLines = 1 }
    private val lights = ArrayList<() -> Unit>()
    private val reset = Ui.button(context, "Reset preset") { set(graphics.reset()) }

    init {
        orientation = VERTICAL
        below(Ui.slab(context, Ui.red) { below(Ui.spread(context, Ui.text(context, "Graphics", 26f, Ui.accent, true), speed), 0) }, 0)
        val presets = Preset.entries.map { p -> p to Ui.button(context, p.title) { set(graphics.with(p)) } }
        lights += { presets.forEach { (p, view) -> Ui.choose(view, p == graphics.preset) } }
        below(Ui.row(context, *presets.map { it.second }.toTypedArray()), 8)
        val options = LinearLayout(context).apply { orientation = VERTICAL }
        options.option("Resolution", Look.RESOLUTIONS, { if (it == 1) "1x native" else "${it}x" }, { it.resolution }) { copy(resolution = it) }
        options.option("Anti-aliasing", Smoothing.entries, { it.title }, { it.smoothing }) { copy(smoothing = it) }
        options.option("Shadows", Look.SHADOWS, { if (it == 1) "1x native" else "${it}x" }, { it.shadows }) { copy(shadows = it) }
        options.option("Depth of field", Blur.entries, { it.title }, { it.blur }) { copy(blur = it) }
        addView(ScrollView(context).apply { addView(options) }, LayoutParams(FULL, 0, 1f).apply { topMargin = Ui.dp(context, 4) })
        below(Ui.row(context, Ui.button(context, "Back", true, close), reset), 8)
        light()
    }

    private fun <T> LinearLayout.option(name: String, values: List<T>, title: (T) -> String, now: (Look) -> T, with: Look.(T) -> Look) {
        val buttons = values.map { v ->
            v to Ui.button(context, title(v)) { set(graphics.with(graphics.look.with(v))) }.apply {
                textSize = 12f
                minHeight = Ui.dp(context, 48)
                maxLines = 1
                setPadding(Ui.dp(context, 2), Ui.dp(context, 3), Ui.dp(context, 4), Ui.dp(context, 5))
                contentDescription = "$name ${title(v)}"
            }
        }
        lights += { buttons.forEach { (v, view) -> Ui.choose(view, v == now(graphics.look)) } }
        val line = Ui.row(context, *buttons.map { it.second }.toTypedArray())
        line.addView(Ui.text(context, name, 13f, Ui.ink, true), 0, LinearLayout.LayoutParams(Ui.dp(context, 104), WRAP).apply { gravity = Gravity.CENTER_VERTICAL })
        below(line, 4)
    }

    fun show(graphics: GardenGraphics) { this.graphics = graphics; light() }

    fun speed(text: String, color: Int) { speed.text = text; speed.setTextColor(color) }

    private fun set(graphics: GardenGraphics) { show(graphics); change(graphics) }

    private fun light() {
        lights.forEach { it() }
        reset.visibility = if (graphics.custom) VISIBLE else INVISIBLE
    }
}
