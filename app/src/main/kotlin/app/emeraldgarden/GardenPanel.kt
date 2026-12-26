package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import app.emeraldgarden.Ui.below
import app.emeraldgarden.haul.Item

/** What the second screen shows during a garden visit. [waiting] is what Sonic has not brought to a garden yet, [chao] is null until it was read. */
class GardenStatus(
    val phase: GardenPhase, val fps: Float, val speed: Float, val waiting: List<Item>, val chao: ChaoList?,
    val items: String, val rings: Int, val saving: Boolean, val saved: Boolean, val onDisk: Boolean, val problem: String?, val events: List<String>,
)

interface GardenActions {
    /** Saves if there is something to save, and goes on to a level. Null when the player has not added a game. */
    val nextLevel: (() -> Unit)?
    /** Saves if there is something to save, and goes to the home screen. */
    fun quit()
    /** Null when there is only one screen. */
    val swapScreens: (() -> Unit)?
    fun shareResults()
}

/** The second screen during a garden visit: a chao's stats, what Sonic brings, and the ways out. */
@SuppressLint("ViewConstructor")
class GardenPanel(context: Context, private val emblems: Int, private val actions: GardenActions) : FrameLayout(context) {
    private val tally = Tally(context)
    private val phase = Ui.text(context, "Getting Dolphin ready", 20f, Ui.accent, true)
    private val problem = Ui.text(context, "", 14f, Ui.warn, true).apply { visibility = GONE }
    private val chao = ChaoCard(context)
    private val row = ItemRow(context)
    private val items = Ui.text(context, "", 14f, Ui.dim)
    private val next = Ui.button(context, SKIP, true) { actions.nextLevel?.invoke() }
    private val quit = Ui.button(context, "Quit") { actions.quit() }
    private val speed = Ui.text(context, "", 18f, Ui.ink, true)
    private val saved = Ui.text(context, "", 16f, Ui.dim)
    private val events = Ui.text(context, "", 13f, Ui.dim).apply { typeface = Typeface.MONOSPACE }
    private val visit = page()
    private val details = page()

    init {
        setBackgroundColor(Ui.background)
        // The game has the buttons.
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        val gap = Ui.dp(context, 8)
        val news = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; below(row, 0); below(items, 2) }
        visit.apply {
            below(Ui.spread(context, phase, tally), 0)
            below(problem, 2)
            // Beside each other on a wide screen, else below each other.
            val wide = actions.swapScreens != null && Ui.wide(context)
            addView(LinearLayout(context).apply {
                orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                val fill = LinearLayout.LayoutParams.MATCH_PARENT
                addView(chao, if (wide) LinearLayout.LayoutParams(0, fill, 3f) else LinearLayout.LayoutParams(fill, 0, 1f))
                addView(news, if (wide) LinearLayout.LayoutParams(0, fill, 2f).apply { marginStart = gap * 2 }
                    else LinearLayout.LayoutParams(fill, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = gap })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = gap })
            addView(LinearLayout(context).apply {
                val buttons = listOfNotNull(
                    if (actions.nextLevel != null) next to 1.25f else null, quit to 1.45f,
                    actions.swapScreens?.let { Ui.button(context, "Swap", onClick = it) to 0.9f },
                    Ui.button(context, "More") { show(details) } to 0.9f,
                )
                buttons.forEachIndexed { i, (view, weight) ->
                    addView(view, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight).apply { if (i > 0) marginStart = gap })
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = gap })
        }
        details.apply {
            below(speed, 0)
            below(saved, 2)
            addView(ScrollView(context).apply { addView(events) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = gap })
            below(Ui.row(context, Ui.button(context, "Back", true) { show(visit) }, Ui.button(context, "Share results", onClick = actions::shareResults)), 8)
        }
        show(visit)
    }

    private fun page() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = Ui.dp(context, 14)
        setPadding(pad, pad, pad, pad)
        this@GardenPanel.addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun show(page: View) { for (p in listOf(visit, details)) p.visibility = if (p === page) View.VISIBLE else View.GONE }

    fun show(s: GardenStatus) {
        tally.show(emblems, s.rings)
        val here = s.phase == GardenPhase.CHAO_WORLD
        phase.text = if (s.saving) "Saving your garden" else s.phase.text
        next.text = if (here || s.saving) "Next level" else SKIP
        quit.text = if (s.saving) "Saving" else if (here) "Save and quit" else "Quit"
        for (button in listOf(next, quit)) { button.isEnabled = !s.saving; button.alpha = if (s.saving) 0.4f else 1f }
        problem.text = s.problem
        problem.visibility = if (s.problem != null) VISIBLE else GONE
        s.chao?.let(chao::show)
        row.show(s.waiting)
        items.text = s.items
        items.visibility = if (s.items.isEmpty()) GONE else VISIBLE
        speed.text = "%.0f fps, %.0f%% speed".format(s.fps, s.speed)
        speed.setTextColor(if (here && s.speed < 97) Ui.warn else Ui.ink)
        saved.text = when {
            s.onDisk -> "The garden was saved."
            s.saved -> "Saving your garden"
            here -> "Not saved yet"
            else -> ""
        }
        events.text = s.events.takeLast(60).reversed().joinToString("\n")
    }

    private companion object { const val SKIP = "Skip garden" }
}
