package app.emeraldgarden.phase0

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.ScrollView
import app.emeraldgarden.phase0.Ui.below

/** The second screen: what the app reads from the game, and how long each frame takes. */
@SuppressLint("ViewConstructor")
class StatsPanel(
    context: Context, warning: String?,
    onSpeedTest: () -> Unit, onReset: () -> Unit, onSwap: (() -> Unit)?, onShare: () -> Unit, onQuit: () -> Unit,
) : ScrollView(context) {
    private val kills = Ui.text(context, "0", 44f, Ui.accent, true)
    private val place = Ui.text(context, "Waiting for a level", 18f, Ui.ink, true)
    private val game = Ui.text(context, "", 16f, Ui.dim)
    private val speed = Ui.text(context, "Measuring speed", 18f, Ui.ink, true)
    private val timing = Ui.text(context, "", 14f, Ui.dim)
    private val events = Ui.text(context, "", 13f, Ui.dim).apply { typeface = Typeface.MONOSPACE }

    init {
        setBackgroundColor(Ui.background)
        isFillViewport = true
        val pad = Ui.dp(context, 14)
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            warning?.let { below(Ui.text(context, it, 15f, Ui.warn, true), 0) }
            below(place, 0)
            below(kills, 0)
            below(game, 0)
            below(speed, 10)
            below(timing, 2)
            below(Ui.row(context, Ui.button(context, "Speed test", true) { speed.text = "Running speed test"; onSpeedTest() },
                Ui.button(context, "Reset timing", onClick = onReset)), 12)
            val last = listOfNotNull(
                onSwap?.let { Ui.button(context, "Swap screens", onClick = it) },
                Ui.button(context, "Share results", onClick = onShare), Ui.button(context, "Quit", onClick = onQuit),
            )
            below(Ui.row(context, *last.toTypedArray()), 8)
            below(events, 12)
        })
    }

    fun show(s: Status) {
        val t = s.timing
        place.text = when {
            !s.inLevel -> "Waiting for a level"
            s.act != null -> s.act.name
            else -> "Zone %02X act %d (no enemy list yet)".format(s.zone, s.actNumber + 1)
        }
        kills.text = if (s.act != null) "${s.found} of ${s.act.enemyCount} enemies" else "${s.found} enemies"
        val progress = s.act?.let { a -> ((s.playerX - a.startX) * 100 / (a.endX - a.startX)).coerceIn(0, 100) }
        game.text = if (!s.inLevel) "" else
            "Rings ${s.rings}   Lives ${s.lives}   Time %d:%02d   Checkpoint ${s.checkpoint}".format(s.minutes, s.seconds) +
                (progress?.let { "   $it% through" } ?: "") + "\nRepeats ${s.repeats}   Not on the list ${s.unlisted}"
        val fits = t.p99 <= t.budgetMs
        speed.text = if (t.frames == 0) "Measuring speed" else "%.1f fps, %.1f ms of %.1f ms used".format(t.shownFps, t.p99, t.budgetMs)
        speed.setTextColor(if (fits) Ui.ink else Ui.warn)
        timing.text = "Mean %.2f ms, longest %.2f ms, late frames %d of %d\nMemory check %.3f ms, drawing %.2f ms, sound gaps %s".format(
            t.mean, t.max, t.late, t.frames, t.memoryMean, t.drawMean, if (t.underruns < 0) "no sound" else t.underruns.toString(),
        ) + (s.speedTest?.let { "\nSpeed test: $it" } ?: "")
        events.text = s.events.takeLast(8).reversed().joinToString("\n")
    }
}
