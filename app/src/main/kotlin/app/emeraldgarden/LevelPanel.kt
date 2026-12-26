package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.emeraldgarden.Ui.below
import app.emeraldgarden.haul.SpecialItems

/** What the player can do on the second screen during and after a level. */
interface LevelActions {
    var invincible: Boolean
    fun swapItem(slot: Int)
    /** Null when there is only one screen. */
    val swapScreens: (() -> Unit)?
    fun home()
}

/**
 * The page after a level: what to say, and the choices, the first one on A and the second on B. With [countdown] the
 * first choice happens by itself after a while. [reel] is the special item machine, after a cleared level.
 */
class EndPage(
    val title: String, val text: String, val choices: List<Pair<String, () -> Unit>>, val countdown: Boolean = false, val reel: Reel? = null,
)

/** The second screen during a level: how far the player has come and what they carry, plus a cheats menu. */
@SuppressLint("ViewConstructor")
class LevelPanel(context: Context, private val slotCount: Int, private val actions: LevelActions) : FrameLayout(context) {
    private val name = Ui.text(context, "", 22f, Ui.ink, true)
    private val numbers = Ui.text(context, "", 16f, Ui.dim)
    private val track = ProgressTrack(context)
    private val count = Ui.text(context, "", 16f, Ui.dim)
    private val cheating = Ui.text(context, "Invincible", 16f, Ui.warn, true)
    private val slots = SlotsView(context, slotCount, actions::swapItem)
    private val waiting = WaitingItem(context)
    private val waitingText = Ui.text(context, "", 16f, Ui.warn, true)
    private val waitingRow = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        val size = Ui.dp(context, 48)
        addView(waiting, LinearLayout.LayoutParams(size, size))
        addView(waitingText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(context, 10) })
        visibility = View.INVISIBLE
    }
    /** Gives way to [waitingRow] while an item waits, so the slots never move under a finger. */
    private val facts = Ui.spread(context, count, numbers)
    private val invincible = Ui.button(context, "") { actions.invincible = !actions.invincible; refresh() }
    private val level = page()
    private val cheats = page()
    private val end = page()
    private val endTitle = Ui.text(context, "", 26f, Ui.accent, true)
    private val endText = Ui.text(context, "", 17f, Ui.dim)
    private val endSlots = SlotsView(context, slotCount) {}
    private val machine = MachineWindow(context, ::prize)
    private val prizeText = Ui.text(context, "", 13f, Ui.ink, true).apply { gravity = Gravity.CENTER; setLines(2) }
    private val special = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        below(Ui.text(context, "Special items", 14f, Ui.accent, true).apply { gravity = Gravity.CENTER }, 0)
        addView(machine, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 2) })
        below(prizeText, 2)
    }
    private val tallies = List(2) { EmblemTally(context) }
    private var reel: Reel? = null
    private var emblems = 0
    private var counting: Pair<TextView, (Float) -> Unit>? = null
    private var countingLabel = ""
    private val endChoices = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    init {
        setBackgroundColor(Ui.background)
        level.apply {
            below(Ui.spread(context, name, cheating, tallies[0]), 0)
            addView(track, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(context, 36)).apply { topMargin = Ui.dp(context, 4) })
            addView(FrameLayout(context).apply { addView(facts); addView(waitingRow) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(context, 48)).apply { topMargin = Ui.dp(context, 4) })
            addView(slots, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 4) })
            below(Ui.row(context, *listOfNotNull(
                Ui.button(context, "Cheats") { show(cheats) }, actions.swapScreens?.let { Ui.button(context, "Swap screens", onClick = it) },
                Ui.button(context, "Quit", onClick = actions::home),
            ).toTypedArray()), 6)
        }
        cheats.apply {
            below(Ui.text(context, "Cheats", 26f, Ui.accent, true), 0)
            below(invincible, 14)
            below(Ui.text(context, "Nothing hurts Sonic, and a fall puts him back where he last stood. Items still drop.", 16f, Ui.dim), 8)
            addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            below(Ui.button(context, "Back to the level", true) { show(level) }, 12)
        }
        end.apply {
            below(Ui.spread(context, endTitle, tallies[1]), 0)
            below(endText, 4)
            addView(LinearLayout(context).apply {
                addView(endSlots, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
                addView(special, LinearLayout.LayoutParams(Ui.dp(context, 128), LinearLayout.LayoutParams.MATCH_PARENT).apply { marginStart = Ui.dp(context, 8) })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 6) })
            below(endChoices, 8)
        }
        show(level)
        refresh()
    }

    private fun page() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = Ui.dp(context, 14)
        setPadding(pad, pad, pad, pad)
        this@LevelPanel.addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun show(page: View) { for (p in listOf(level, cheats, end)) p.visibility = if (p === page) View.VISIBLE else View.GONE }

    private fun refresh() {
        val on = actions.invincible
        invincible.text = if (on) "Invincible Sonic: on" else "Invincible Sonic: off"
        Ui.choose(invincible, on)
        cheating.visibility = if (on) View.VISIBLE else View.GONE
    }

    fun show(s: LevelStatus) {
        name.text = s.act.name
        numbers.text = if (s.phase == LevelPhase.STARTING) "Loading" else "%d:%02d   Rings %d   Lives %d".format(s.minutes, s.seconds, s.rings, s.lives)
        track.show(s.act, if (s.phase == LevelPhase.STARTING) 0f else s.progress, s.checkpoints)
        val safe = s.slots.count { it.banked }
        count.text = "Items ${s.slots.size} of $slotCount" + if (safe > 0) ", $safe safe" else ""
        slots.show(s.slots, s.waiting != null)
        waiting.show(s.waiting, s.waitingLeft)
        waitingRow.visibility = if (s.waiting != null) View.VISIBLE else View.INVISIBLE
        facts.visibility = if (s.waiting != null) View.INVISIBLE else View.VISIBLE
        s.waiting?.let { waitingText.text = "Your slots are full. Tap an item to trade it for this ${ItemArt.name(it).lowercase()}." }
        endSlots.show(s.slots, false)
    }

    /** Shows on the first choice how much of its time has passed. */
    fun countdown(progress: Float, secondsLeft: Long) {
        val (button, fill) = counting ?: return
        fill(progress)
        val text = "$countingLabel in $secondsLeft  (A)"
        if (button.text != text) button.text = text
    }

    /** The number of emblems, for the corner. One that the machine is about to show counts only when its reel stops. */
    fun emblems(count: Int) { emblems = count; tally() }

    private fun tally() {
        val coming = reel?.let { it.prize == SpecialItems.EMBLEM && !it.done(SystemClock.uptimeMillis()) } == true
        tallies.forEach { it.show(emblems - if (coming) 1 else 0) }
    }

    /** The reel has stopped. */
    private fun prize() {
        val r = reel ?: return
        prizeText.text = listOfNotNull(r.rarity?.replaceFirstChar(Char::uppercase), ItemArt.name(r.prize)).joinToString("\n")
        prizeText.setTextColor(MachineWindow.color(r.rarity))
        tally()
    }

    /** Shows the page after a level, or the level again when [page] is null. */
    fun end(page: EndPage?) {
        reel = page?.reel
        machine.show(reel)
        special.visibility = if (reel != null) View.VISIBLE else View.GONE
        prizeText.text = ""
        tally()
        if (page == null) return show(level)
        endTitle.text = page.title
        endText.text = page.text
        endChoices.removeAllViews()
        val buttons = page.choices.mapIndexed { i, (label, action) -> Ui.button(context, if (i < 2) "$label  (${"AB"[i]})" else label, i == 0, action) }
        countingLabel = page.choices.first().first
        counting = if (page.countdown) buttons.first().let { it to Ui.fill(it) } else null
        endChoices.below(buttons.first(), 0)
        if (buttons.size > 1) endChoices.below(Ui.row(context, *buttons.drop(1).toTypedArray()), 8)
        show(end)
    }
}
