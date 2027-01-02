package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.emeraldgarden.Ui.below

/** What the player can do on the second screen during and after a level. */
interface LevelActions {
    var invincible: Boolean
    /** Locks the item in a slot, or lets it go again. */
    fun lockItem(slot: Int)
    /** Gives up this level for another random one. */
    fun reroll()
    val canReroll: Boolean
    /** There is something to lose in this level. */
    val playing: Boolean
    /** The frame rate stands in the corner of the game. */
    var showRate: Boolean
    /** The console has a faster processor. Counts from the next start of a game. */
    var fast: Boolean
    /** There are buttons on the glass, over the game. */
    var touch: Boolean
        get() = false
        set(_) = Unit
    /** A 2D game, whose picture the app can change. */
    val pixels: Boolean get() = true
    /** How Dolphin draws the stage, or null for a 2D game. */
    val graphics: GardenGraphics? get() = null
    /** Counts at once. */
    fun draw(graphics: GardenGraphics) = Unit
    /** The game's pixels keep their edges. Counts at once. */
    var sharp: Boolean
    /** How the picture is drawn. Counts at once. */
    var stage: Stage
    /** Null when there is only one screen. */
    val swapScreens: (() -> Unit)?
    /** Puts the panel away and goes on with the game. Null when it has its own screen. */
    val resume: (() -> Unit)? get() = null
    fun home()
    /** Leaving keeps the level as it is, to go on later. */
    val keeps: Boolean get() = false
}

/**
 * The page after a level: what to say, and the choices, the first one on A and the second on B. With [countdown] the
 * first choice happens by itself after a while. [reel] is the special item machine, after a cleared level.
 */
class EndPage(
    val title: String, val text: String, val choices: List<Pair<String, () -> Unit>>, val countdown: Boolean = false, val reel: Reel? = null,
)

/** The second screen during a level: how far the player has come and what they carry, plus menus for cheats and options. */
@SuppressLint("ViewConstructor")
class LevelPanel(context: Context, private val slotCount: Int, private val actions: LevelActions) : FrameLayout(context), Menu {
    private val steering = Steering(this)
    private var resume: View? = null
    private val name = Ui.text(context, "", 17f, Ui.ink, true)
    private val numbers = Ui.text(context, "", 15f, Ui.dim)
    private val track = ProgressTrack(context)
    private val count = Ui.text(context, "", 15f, Ui.dim)
    private val cheating = Ui.text(context, "\u2605", 20f, Ui.warn, true).apply { contentDescription = "Invincible" }
    private val slots = SlotsView(context, slotCount, onSlot = actions::lockItem)
    private val hint = Ui.text(context, "", 14f, Ui.dim)
    private val invincible = Ui.button(context, "") { actions.invincible = !actions.invincible; refresh() }
    private val sharp = Ui.button(context, "") { actions.sharp = !actions.sharp; refresh() }
    private val showRate = Ui.button(context, "") { actions.showRate = !actions.showRate; refresh() }
    private val touch = Ui.button(context, "") { actions.touch = !actions.touch; refresh() }
    private val fast = Ui.button(context, "") { actions.fast = !actions.fast; refresh() }
    private val reroll = Ui.button(context, REROLL, onClick = ::askReroll)
    private val calmDown = Runnable { sure(false) }
    private var sure = false
    private var actName = ""
    private var actColor = Ui.green
    private val backdrop = Backdrop(context, Ui.green).also { addView(it) }
    private val level = page()
    private val cheats = page()
    private val options = page()
    private val look = page()
    private val garden = if (actions.graphics != null) GraphicsPage(context, actions::draw) { turn(options) }.also(::fit) else null
    private val leave = page()
    private val stay = Ui.button(context, "Keep playing", true) { turn(level) }
    private val end = page()
    private val wipe = Wipe(context).also { addView(it) }
    private val endTitle = Ui.text(context, "", 24f, Ui.accent, true)
    private val endText = Ui.text(context, "", 14f, Ui.dim)
    private val endSlots = SlotsView(context, slotCount, onSlot = null)
    private val machine = MachineWindow(context, ::prize)
    private val prizeText = Ui.text(context, "", 12f, Ui.ink).apply { gravity = Gravity.CENTER; setLines(3) }
    private lateinit var prizeSlab: View
    private val special = SlantLayout(context).apply {
        val piece = { v: View -> Ui.slab(context) { setPadding(Ui.dp(context, 4), Ui.dp(context, 3), Ui.dp(context, 4), Ui.dp(context, 4)); below(v, 0) } }
        below(piece(Ui.text(context, "Special items", 12f, Ui.accent, true).apply { gravity = Gravity.CENTER }), 0)
        addView(machine, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 3) })
        below(piece(prizeText).also { prizeSlab = it }, 3)
    }
    private val tallies = List(2) { Tally(context) }
    private val levelTitle = Ui.slab(context, Ui.red) { below(Ui.spread(context, name, cheating, tallies[0]), 0) }
    private lateinit var hud: View
    private val levelButtons = Ui.row(context, *listOfNotNull(
        Ui.button(context, "Cheats") { turn(cheats) }, if (actions.canReroll) reroll else null,
        Ui.button(context, "Options") { turn(options) },
        Ui.button(context, if (actions.keeps) "Save and exit" else "Quit") { turn(leave) },
    ).toTypedArray())
    private val endHead = Ui.slab(context, Ui.red) { below(Ui.spread(context, endTitle, tallies[1]), 0); below(endText, 2) }
    private val endMiddle = LinearLayout(context).apply {
        addView(endSlots, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        addView(special, LinearLayout.LayoutParams(Ui.dp(context, if (resources.configuration.screenWidthDp >= 560) 176 else 140), LinearLayout.LayoutParams.MATCH_PARENT).apply { marginStart = Ui.dp(context, 8) })
    }
    private var reel: Reel? = null
    private var counting: Pair<TextView, (Float) -> Unit>? = null
    private var countingLabel = ""
    private val endChoices = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    init {
        // The game has the buttons while the panel has its own screen.
        if (actions.resume == null) descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        // Drops fall in from the top edge of the screen, past everything above the slots.
        level.clipChildren = false
        level.apply {
            below(levelTitle, 0)
            below(Ui.slab(context, Ui.accent) {
                addView(track, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(context, 28)))
                below(Ui.spread(context, count, numbers), 0)
                below(hint, 0)
            }.also { hud = it }, 5)
            addView(slots, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 4) })
            below(levelButtons, 6)
            actions.resume?.let { below(Ui.button(context, "Resume", true, it).also { b -> resume = b }, 4); below(SelectHint(context), 3) }
        }
        cheats.apply {
            below(Ui.slab(context, Ui.red) { below(Ui.text(context, "Cheats", 26f, Ui.accent, true), 0) }, 0)
            below(invincible, 10)
            below(Ui.slab(context) { below(Ui.text(context, if (actions.pixels) "Nothing hurts Sonic, and a fall puts him back where he last stood. Items still drop." else "Enemies cannot hurt you. A fall still counts. Items still drop.", 16f, Ui.dim), 0) }, 10)
            addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            below(Ui.button(context, "Back to the level", true) { turn(level) }, 12)
        }
        options.apply {
            below(Ui.slab(context, Ui.red) { below(Ui.text(context, "Options", 26f, Ui.accent, true), 0) }, 0)
            below(Ui.row(context, *listOfNotNull(actions.swapScreens?.let { Ui.button(context, "Swap screens", onClick = it) }, Ui.button(context, if (garden != null) "Graphics" else "2.5D graphics") { garden?.show(actions.graphics!!); turn(garden ?: look) }).toTypedArray()), 7)
            val feel = if (Platform.COMPUTER) null else touch
            val rows = if (actions.pixels) listOf(listOf(sharp, showRate), listOfNotNull(feel, fast)) else listOf(listOfNotNull(showRate, feel))
            for (row in rows) below(Ui.row(context, *row.toTypedArray()), 7)
            below(Ui.slab(context) { below(Ui.text(context, if (!actions.pixels) "The stages and the Chao Garden share their graphics settings. Change them here or there." else "No slowdown gives the Genesis a faster processor for busy moments. The game speed stays the same. A change counts the next time you open a level.", 14f, Ui.dim), 0) }, 7)
            addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            below(Ui.button(context, "Back to the level", true) { turn(level) }, 7)
            below(SelectHint(context), 3)
        }
        look.apply {
            below(Ui.slab(context, Ui.red) { below(Ui.text(context, "2.5D graphics", 26f, Ui.accent, true), 0); below(Ui.text(context, "An experiment. It changes only the picture.", 14f, Ui.dim), 0) }, 0)
            below(Ui.slab(context, Ui.accent) { below(StageSwitches(context, actions::stage) { actions.stage = it }, 0) }, 8)
            addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            below(Ui.row(context, Ui.button(context, "Options") { turn(options) }, Ui.button(context, "Back to the level", true) { turn(level) }), 8)
        }
        leave.apply {
            below(Ui.slab(context, Ui.red) { below(Ui.text(context, if (actions.keeps) "Save and exit?" else "Are you sure?", 26f, Ui.accent, true), 0) }, 0)
            below(Ui.slab(context) { below(Ui.text(context, if (actions.keeps) "Takes you to the main menu. The level stays just as it is now, items and all. Resume game on the level select brings you back to this spot." else "Items from your last checkpoint are safe for your next try at this act. Everything after it is lost.", 16f, Ui.dim), 0) }, 10)
            addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            below(Ui.row(context, Ui.button(context, if (actions.keeps) "Save and exit" else "Quit level", onClick = actions::home), stay), 12)
        }
        end.apply {
            below(endHead, 0)
            addView(endMiddle, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 6) })
            below(endChoices, 6)
        }
        show(level)
        refresh()
    }

    private fun page() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }.also(::fit)

    private fun fit(page: View) {
        val pad = Ui.dp(context, 14)
        page.setPadding(pad, pad, pad, pad)
        addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private val pages get() = listOfNotNull(level, cheats, options, look, garden, leave, end)

    /** How fast the stage runs, in percent, for who tries out its graphics. */
    fun speed(percent: Float) { garden?.speed("%.0f%% speed".format(percent), if (percent < 97) Ui.warn else Ui.ink) }

    private fun show(page: View) {
        val all = pages
        all.firstOrNull { it.visibility == VISIBLE && it !== page }?.let(steering::leave)
        for (p in all) p.visibility = if (p === page) View.VISIBLE else View.GONE
        arrive(page)
    }

    private fun arrive(page: View) = steering.arrive(page, if (page === level) resume else if (page === end) endChoices.getChildAt(0) else if (page === leave) stay else null)

    override fun opened() {
        steering.on = SelectHint.controller()
        steering.forget()
        if (end.visibility == VISIBLE) arrive(end) else show(level)
    }

    override fun steer() {
        steering.on = true
        pages.firstOrNull { it.visibility == VISIBLE }?.let(::arrive)
    }

    override fun back(): Boolean {
        turn(if (look.visibility == VISIBLE || garden?.visibility == VISIBLE) options else if (listOf(options, cheats, leave).any { it.visibility == VISIBLE }) level else return false)
        return true
    }

    /** From the level to its options, and from any of its pages back to it. Not after the level. */
    override fun flipOptions() { if (end.visibility != VISIBLE) turn(if (level.visibility == VISIBLE) options else level) }

    /** Changes the page behind the bands. */
    private fun turn(page: View) = wipe.over { show(page); if (page === level) enter() }

    /** The page of the level comes flying in, its name first. */
    private fun enter() {
        Fly.into(listOf(levelTitle, hud))
        Fly.into(listOf(levelButtons), fromRight = true, after = 110)
    }

    private fun refresh() {
        val on = actions.invincible
        val who = if (actions.pixels) "Invincible Sonic" else "Invincible"
        invincible.text = if (on) "$who: on" else "$who: off"
        Ui.choose(invincible, on)
        sharp.text = if (actions.sharp) "Picture: sharp" else "Picture: smooth"
        Ui.choose(sharp, actions.sharp)
        showRate.text = if (actions.showRate) "FPS counter: on" else "FPS counter: off"
        Ui.choose(showRate, actions.showRate)
        touch.text = if (actions.touch) "Touch controls: on" else "Touch controls: off"
        Ui.choose(touch, actions.touch)
        fast.text = if (actions.fast) "No slowdown: on" else "No slowdown: off"
        Ui.choose(fast, actions.fast)
        cheating.visibility = if (on) View.VISIBLE else View.GONE
    }

    /** One tap at the start of a level, and a second one to confirm when there is something to lose. */
    private fun askReroll() {
        if (actions.playing && !sure) return sure(true)
        sure(false)
        actions.reroll()
    }

    private fun sure(on: Boolean) {
        sure = on
        reroll.text = if (on) "Sure?" else REROLL
        Ui.paint(reroll, if (on) Ui.accent else Ui.background)
        reroll.setTextColor(if (on) Ui.background else Ui.ink)
        removeCallbacks(calmDown)
        if (on) postDelayed(calmDown, SURE_MS)
    }

    fun show(s: LevelStatus) {
        // A tap meant for one level must not give up the next.
        val same = s.act.name == actName && s.phase == LevelPhase.PLAYING
        if (s.act.name != actName) {
            actName = s.act.name
            sure(false)
            actColor = Color.parseColor(s.act.color)
            if (end.visibility != VISIBLE) backdrop.turnTo(actColor)
            if (level.visibility == VISIBLE) enter()
        }
        reroll.isEnabled = s.phase == LevelPhase.PLAYING
        reroll.alpha = if (reroll.isEnabled) 1f else 0.4f
        name.text = s.act.name
        numbers.text = if (s.phase == LevelPhase.STARTING) "Loading" else "%d:%02d   Rings %d   Lives %d".format(s.minutes, s.seconds, s.rings, s.lives)
        track.visibility = if (s.act.tracked) VISIBLE else GONE
        track.show(s.act, if (s.phase == LevelPhase.STARTING) 0f else s.progress, s.checkpoints)
        val safe = s.slots.count { it.banked }
        val locked = s.slots.count { it.locked }
        count.text = "Items ${s.slots.size} of $slotCount" + (if (safe > 0) ", $safe safe" else "") + if (locked > 0) ", $locked locked" else ""
        slots.show(s.slots, animate = same)
        hint.text = when {
            s.slots.size < slotCount -> "Tap an item to lock it."
            locked == slotCount -> "Every item is locked, so new drops are lost. Tap one to unlock it."
            else -> "Full. The next drop replaces the orange slot. Tap to lock one."
        }
        endSlots.show(s.slots)
    }

    /** Shows on the first choice how much of its time has passed. */
    fun countdown(progress: Float, secondsLeft: Long) {
        val (button, fill) = counting ?: return
        fill(progress)
        val text = "$countingLabel in $secondsLeft  (A)"
        if (button.text != text) button.text = text
    }

    /** The counters for the corner. */
    fun tally(emblems: Int, rings: Int) = tallies.forEach { it.show(emblems, rings) }

    /** The reel has stopped. */
    private fun prize() {
        val r = reel ?: return
        prizeText.text = r.rarity.replaceFirstChar(Char::uppercase) + "\n" + ItemArt.name(r.prize)
        prizeSlab.visibility = VISIBLE
        Fly.slam(prizeSlab)
        prizeText.setTextColor(MachineWindow.color(r.rarity))
    }

    /** Shows the page after a level, or the level again when [page] is null. */
    fun end(page: EndPage?) {
        reel = page?.reel
        machine.show(reel)
        special.visibility = if (reel != null) View.VISIBLE else View.GONE
        prizeText.text = ""
        prizeSlab.visibility = INVISIBLE
        if (page == null) {
            show(level)
            backdrop.turnTo(actColor)
            return enter()
        }
        endTitle.text = page.title
        endText.text = page.text
        endChoices.removeAllViews()
        val buttons = page.choices.mapIndexed { i, (label, action) -> Ui.button(context, if (i < 2) "$label  (${"AB"[i]})" else label, i == 0, action) }
        countingLabel = page.choices.first().first
        counting = if (page.countdown) buttons.first().let { it to Ui.fill(it) } else null
        endChoices.below(buttons.first(), 0)
        if (buttons.size > 1) endChoices.below(Ui.row(context, *buttons.drop(1).toTypedArray()), 4)
        show(end)
        backdrop.turnTo(if (page.reel != null) Ui.sun else Ui.red)
        Fly.into(listOf(endHead))
        Fly.slam(endTitle, 200)
        Fly.into(listOf(endMiddle), fromRight = true, after = 160)
        Fly.into((0 until endChoices.childCount).map(endChoices::getChildAt), after = 260)
    }

    private companion object {
        const val REROLL = "Reroll"
        const val SURE_MS = 3000L
    }
}
