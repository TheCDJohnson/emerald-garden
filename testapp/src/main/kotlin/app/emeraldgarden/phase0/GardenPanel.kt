package app.emeraldgarden.phase0

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.ScrollView
import app.emeraldgarden.phase0.Ui.below

/** What the garden test shows: where it is, how fast it runs, and what the app sees in the game. */
class GardenStatus(
    val phase: GardenPhase, val fps: Float, val speed: Float, val secondsToGarden: Float?,
    val stock: Int, val saving: Boolean, val saved: Boolean, val onDisk: Boolean, val problem: String?, val events: List<String>,
)

@SuppressLint("ViewConstructor")
class GardenPanel(context: Context, onSwap: (() -> Unit)?, onShare: () -> Unit, onQuit: () -> Unit) : ScrollView(context) {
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
            below(phase, 0)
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
        phase.text = if (s.saving) "Saving your garden" else s.phase.text
        quit.text = when {
            s.saving -> "Saving"
            s.phase == GardenPhase.GARDEN -> "Save and quit"
            else -> "Quit"
        }
        quit.isEnabled = !s.saving
        quit.alpha = if (s.saving) 0.4f else 1f
        problem.text = s.problem
        problem.visibility = if (s.problem != null) VISIBLE else GONE
        speed.text = "%.0f fps, %.0f%% speed".format(s.fps, s.speed)
        speed.setTextColor(if (s.phase == GardenPhase.GARDEN && s.speed < 97) Ui.warn else Ui.ink)
        facts.text = listOfNotNull(
            s.secondsToGarden?.let { "Reached the garden in %.1f seconds".format(it) },
            "Items Sonic carries: ${s.stock}",
            when {
                s.onDisk -> "The garden was saved."
                s.saved -> "Saving your garden"
                s.phase == GardenPhase.GARDEN -> "Not saved yet"
                else -> null
            },
        ).joinToString("\n")
        events.text = s.events.takeLast(10).reversed().joinToString("\n")
    }
}
