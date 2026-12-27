package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import app.emeraldgarden.Ui.below

/** Something the player does for all chao at once. */
enum class Care { HUNGRY, AWAKE }

private const val FULL = LinearLayout.LayoutParams.MATCH_PARENT

/** Feeding time and waking up. */
@SuppressLint("ViewConstructor")
class ChaoPage(context: Context, care: (Care) -> Unit, close: () -> Unit) : LinearLayout(context) {
    private val told = Ui.text(context, "", 16f, Ui.safe).apply { minLines = 4 }

    init {
        orientation = VERTICAL
        below(Ui.slab(context, Ui.red) { below(Ui.text(context, "Chao settings", 26f, Ui.accent, true), 0) }, 0)
        below(Ui.button(context, "Make all chao hungry") { care(Care.HUNGRY) }, 14)
        below(Ui.button(context, "Wake all chao") { care(Care.AWAKE) }, 10)
        below(Ui.slab(context, Ui.blue) { below(told, 0) }, 14)
        tell(null)
        addView(View(context), LayoutParams(0, 0, 1f))
        below(Ui.button(context, "Back", true, close), 12)
    }

    /** What came of the last press, or null for what the buttons do. */
    fun tell(text: String?, good: Boolean = true) {
        told.text = text ?: "Hungry: every chao gets as hungry as it can be and wants to eat.\nAwake: every chao is fully rested. Those that sleep wake up after a moment."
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
        below(Ui.slab(context, Ui.blue) { below(name, 0); below(about, 2) }, 10)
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
        if (hero.walks) { chosen = hero; choose(hero) }
        draw(hero)
    }

    private fun draw(hero: Hero) {
        portraits.forEach { it.chosen = it.hero == chosen }
        name.text = hero.title
        about.text = when {
            hero.likes == null -> "The game has no way to bring this machine into Chao World. ${chosen.title} stays chosen."
            hero == here -> "In the garden now. Chao grow toward ${hero.likes} with ${hero.title}."
            else -> "Chao grow toward ${hero.likes} with ${hero.title}. ${hero.title} comes the next time you open the garden, or right away if you save and change."
        }
        change.visibility = if (chosen != here) VISIBLE else INVISIBLE
    }

    private companion object { const val COLUMNS = 7 }
}
