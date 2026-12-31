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

/** Feeding time, waking up, animal parts, how fast children grow up, and what the levels drop. */
@SuppressLint("ViewConstructor")
class ChaoPage(context: Context, private val actions: GardenActions, close: () -> Unit) : LinearLayout(context) {
    private val told = Ui.text(context, "", 14f, Ui.safe).apply { minLines = 2 }
    private val speeds: List<Pair<Int, TextView>> = ChaoGrowth.CHOICES.map { times -> times to Ui.button(context, if (times == 1) "Normal" else "${times}x") { tell(null); actions.grow(times); light() } }
    private val traits: List<Pair<String?, TextView>> = (listOf<String?>(null) + actions.traits).map { t -> t to Ui.button(context, t ?: "Any") { actions.dropsFor = t; light(); tell(if (t == null) "The levels drop everything equally often again." else "From the next level on, most enemies drop animals and chaos drives that raise ${t.replaceFirstChar(Char::uppercase)}.") } }
    /** The chao on the card before this page. */
    private var chao: Chao? = null
    private val one = Ui.button(context, "") { chao?.let { ask(it.id) } }
    private val all = Ui.button(context, "All chao") { ask("") }
    /** The chao whose parts go when the player presses the same button again, empty for all, or null. */
    private var asked: String? = null

    init {
        orientation = VERTICAL
        below(Ui.slab(context, Ui.accent) { below(Ui.text(context, "Chao settings", 22f, Ui.accent, true), 0) }, 0)
        val content = LinearLayout(context).apply {
            orientation = VERTICAL
            below(Ui.row(context, Ui.button(context, "Make all hungry") { calm(); actions.care(Care.HUNGRY) }, Ui.button(context, "Wake all") { calm(); actions.care(Care.AWAKE) }), 0)
            fun group(name: String, color: Int, vararg views: View) = below(Ui.slab(context, color) {
                below(Ui.text(context, name, 16f, Ui.accent, true), 0)
                below(Ui.row(context, *views), 4)
            }, 8)
            group("Remove animal parts", Ui.red, one, all)
            if (traits.size > 1) group("Drops in the levels", Ui.purple, *traits.map { it.second.apply { textSize = 13f; setPadding(Ui.dp(context, 2), paddingTop, Ui.dp(context, 4), paddingBottom) } }.toTypedArray())
            group("Growing up (for testing)", Ui.green, *speeds.map { it.second }.toTypedArray())
        }
        addView(ScrollView(context).apply { addView(content) }, LayoutParams(FULL, 0, 1f).apply { topMargin = Ui.dp(context, 8) })
        below(Ui.slab(context, Ui.blue) { below(told, 0) }, 8)
        tell(null)
        below(Ui.button(context, "Back", true, close), 8)
    }

    /** [chao] is the one whose parts the player may take off alone. */
    fun show(chao: Chao?) {
        this.chao = chao
        one.text = chao?.name?.ifEmpty { "This chao" } ?: "This chao"
        one.isEnabled = chao != null
        one.alpha = if (chao != null) 1f else 0.4f
        calm()
        light()
    }

    private fun light() {
        speeds.forEach { (times, view) -> Ui.choose(view, times == actions.growth) }
        traits.forEach { (t, view) -> Ui.choose(view, t == actions.dropsFor) }
    }

    private fun ask(id: String) {
        if (asked == id) { calm(); actions.undress(id); return }
        asked = id
        for ((button, on) in listOf(one to id.isNotEmpty(), all to id.isEmpty())) Ui.choose(button, on)
        tell("This takes every animal part off ${if (id.isEmpty()) "all your chao" else one.text}. Stats stay as they are. You cannot undo it. Press the same button again to do it.", false)
    }
    private fun calm() { asked = null; for (b in listOf(one, all)) { Ui.paint(b, Ui.card); b.setTextColor(Ui.ink) } }

    /** What came of the last press, or null for what the buttons do. */
    fun tell(text: String?, good: Boolean = true) {
        told.text = text ?: "Animal parts come off without any change of stats. Pick a trait, and the levels drop more of what raises it. Faster growing up is for children only."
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
    private val reset = Ui.button(context, "Reset") { set(graphics.reset()) }.apply { contentDescription = "Reset preset" }

    init {
        orientation = VERTICAL
        below(Ui.slab(context, Ui.red) { below(Ui.spread(context, Ui.text(context, "Graphics", 22f, Ui.accent, true), speed), 0) }, 0)
        val presets = Preset.entries.map { p -> p to Ui.button(context, p.title) { set(graphics.with(p)) } }
        lights += { presets.forEach { (p, view) -> Ui.pick(view, p == graphics.preset) } }
        val options = Ui.slab(context, Ui.accent) {}
        options.below(Ui.setting(context, "Preset", presets.map { it.second } + reset, 4), 0)
        options.option("Resolution", Look.RESOLUTIONS, { if (it == 1) "Native" else "${it}x" }, { it.resolution }) { copy(resolution = it) }
        options.option("Anti-aliasing", Smoothing.entries, { it.title }, { it.smoothing }) { copy(smoothing = it) }
        options.option("Shadows", Look.SHADOWS, { if (it == 1) "Native" else "${it}x" }, { it.shadows }) { copy(shadows = it) }
        options.option("Depth of field", Blur.entries, { it.title }, { it.blur }) { copy(blur = it) }
        addView(ScrollView(context).apply { addView(options) }, LayoutParams(FULL, 0, 1f).apply { topMargin = Ui.dp(context, 8) })
        below(Ui.button(context, "Back", true, close), 8)
        light()
    }

    private fun <T> LinearLayout.option(name: String, values: List<T>, title: (T) -> String, now: (Look) -> T, with: Look.(T) -> Look) {
        val buttons = values.map { v ->
            v to Ui.button(context, title(v)) { set(graphics.with(graphics.look.with(v))) }.apply { contentDescription = "$name ${title(v)}" }
        }
        lights += { buttons.forEach { (v, view) -> Ui.pick(view, v == now(graphics.look)) } }
        below(Ui.setting(context, name, buttons.map { it.second }, 4), 3)
    }

    fun show(graphics: GardenGraphics) { this.graphics = graphics; light() }

    fun speed(text: String, color: Int) { speed.text = text; speed.setTextColor(color) }

    private fun set(graphics: GardenGraphics) { show(graphics); change(graphics) }

    private fun light() {
        lights.forEach { it() }
        Ui.pick(reset, false)
        reset.isEnabled = graphics.custom
        reset.alpha = if (graphics.custom) 1f else 0.45f
    }
}
