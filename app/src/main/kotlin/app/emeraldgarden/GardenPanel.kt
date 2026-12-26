package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.ScrollView
import app.emeraldgarden.Ui.below

/** What the second screen shows during a garden visit. */
class GardenStatus(
    val phase: GardenPhase, val fps: Float, val speed: Float,
    val items: String, val rings: Int, val saving: Boolean, val saved: Boolean, val onDisk: Boolean, val problem: String?, val events: List<String>,
)

@SuppressLint("ViewConstructor")
class GardenPanel(context: Context, private val emblems: Int, onSwap: (() -> Unit)?, onShare: () -> Unit, onQuit: () -> Unit) : ScrollView(context) {
    private val tally = Tally(context)
    private val phase = Ui.text(context, "Getting Dolphin ready", 26f, Ui.accent, true)
    private val problem = Ui.text(context, "", 15f, Ui.warn, true).apply { visibility = GONE }
    private val speed = Ui.text(context, "", 18f, Ui.ink, true)
    private val quit = Ui.button(context, "Quit", onClick = onQuit)
    private val facts = Ui.text(context, "", 16f, Ui.dim)
    private val events = Ui.text(context, "", 13f, Ui.dim).apply { typeface = Typeface.MONOSPACE }

    init {
        setBackgroundColor(Ui.background)
        isFillViewport = true
        val pad = Ui.dp(context, 14)
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            below(Ui.spread(context, phase, tally), 0)
            below(problem, 6)
            below(speed, 10)
            below(facts, 2)
            below(Ui.row(context, *listOfNotNull(
                onSwap?.let { Ui.button(context, "Swap screens", onClick = it) },
                Ui.button(context, "Share results", onClick = onShare), quit,
            ).toTypedArray()), 12)
            below(events, 12)
        })
    }

    fun show(s: GardenStatus) {
        tally.show(emblems, s.rings)
        phase.text = if (s.saving) "Saving your garden" else s.phase.text
        quit.text = when {
            s.saving -> "Saving"
            s.phase == GardenPhase.CHAO_WORLD -> "Save and quit"
            else -> "Quit"
        }
        quit.isEnabled = !s.saving
        quit.alpha = if (s.saving) 0.4f else 1f
        problem.text = s.problem
        problem.visibility = if (s.problem != null) VISIBLE else GONE
        speed.text = "%.0f fps, %.0f%% speed".format(s.fps, s.speed)
        speed.setTextColor(if (s.phase == GardenPhase.CHAO_WORLD && s.speed < 97) Ui.warn else Ui.ink)
        facts.text = listOfNotNull(
            s.items.ifEmpty { null },
            when {
                s.onDisk -> "The garden was saved."
                s.saved -> "Saving your garden"
                s.phase == GardenPhase.CHAO_WORLD -> "Not saved yet"
                else -> null
            },
        ).joinToString("\n")
        events.text = s.events.takeLast(10).reversed().joinToString("\n")
    }
}
