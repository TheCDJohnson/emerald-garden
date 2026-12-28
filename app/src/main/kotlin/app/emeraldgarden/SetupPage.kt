package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import app.emeraldgarden.Ui.below

/** The files the player adds. */
enum class Part { GAMES, DISC, SAVE, BACKUP }

/** What the app says about one of them. [wrong] when the last file did not fit. */
class PartState(val text: String, val ready: Boolean, val wrong: Boolean = false, val busy: Boolean = false)

/** The shape of the game picture: whether 16:9 [fits] this device, and whether it is [chosen]. */
class ShapeState(val fits: Boolean, val chosen: Boolean)

/** Takes a new player through adding their files, one step at a time. Every step can wait. */
@SuppressLint("ViewConstructor")
class SetupPage(context: Context, private val choose: (Part) -> Unit, private val shape: (Boolean) -> Unit, private val oneScreen: () -> Boolean, private val play: () -> Unit, private val close: () -> Unit) : LinearLayout(context) {
    private class Step(val title: String, val part: Part?, val says: String, val button: String = "", val shape: Boolean = false)
    private val steps = listOf(
        Step("Welcome", Part.BACKUP, "$TWO Then take it all to the Chao Garden.\n\nThe app comes without any games. You add your own copies, and they never leave this device.", "Restore a backup"),
        Step("Your screen", null, "", shape = true),
        Step("Sonic games", Part.GAMES, "Choose the Genesis games you own, as .md, .gen, .bin or ZIP files. One is enough to start, and you can choose several at once.", "Add game file"),
        Step("Chao Garden", Part.DISC, "Choose your copy of Sonic Adventure 2: Battle, the USA version for the GameCube. The app reads the disc where it is, so leave the file in its place.\n\nWithout it you can still play, and everything you catch waits for you.", "Choose disc file"),
        Step("Your chao", Part.SAVE, "Do you already have chao? Then bring them along in your SA2B save.\n\nNo save? Skip this. The app makes a new one for you on your first visit.", "Choose save files"),
        Step("All set", null, ""),
    )
    private var states: Map<Part, PartState> = emptyMap()
    private var picture = ShapeState(fits = true, chosen = true)
    private var at = 0
    private val title = Ui.text(context, "", 26f, Ui.accent, true)
    private val count = Ui.text(context, "", 16f, Ui.dim, true)
    private val says = Ui.text(context, "", 16f, Ui.ink)
    private val found = Ui.text(context, "", 16f, Ui.dim)
    private val foundSlab = Ui.slab(context, Ui.accent) { below(found, 0) }
    private val pick = Ui.button(context, "") { steps[at].part?.let(choose) }
    private val shapes = listOf(true, false).map { wide -> wide to ShapeCard(context, wide) { shape(wide) } }
    private val shapeRow = Ui.row(context, *shapes.map { it.second }.toTypedArray())
    private val back = Ui.button(context, "Back") { if (at == 0) close() else go(at - 1) }
    private val next = Ui.button(context, "Next", true) { if (at < steps.size - 1) go(at + 1) else if (states[Part.GAMES]?.ready == true) play() else close() }
    private val head = Ui.slab(context, Ui.red) { below(Ui.spread(context, title, count), 0) }
    private val middle = Ui.slab(context) { below(says, 0) }

    init {
        orientation = VERTICAL
        clipChildren = false
        below(head, 0)
        below(middle, 10)
        below(shapeRow, 10)
        below(foundSlab, 10)
        below(pick, 10)
        addView(View(context), LayoutParams(0, 0, 1f))
        below(Ui.row(context, back, next), 12)
        show()
    }

    fun start() { at = 0; show() }

    private fun go(to: Int) {
        at = to
        show()
        Fly.into(listOf(head, middle), fromRight = true)
        next.requestFocus()
    }

    fun show(states: Map<Part, PartState>, picture: ShapeState) { this.states = states; this.picture = picture; show() }

    /** The back button of the device. False when there is no step before this one. */
    fun back(): Boolean = (at > 0).also { if (it) go(at - 1) }

    private fun show() {
        val step = steps[at]
        val state = states[step.part]
        val last = at == steps.size - 1
        title.text = step.title
        count.text = "${at + 1} / ${steps.size}"
        count.gravity = Gravity.END
        says.text = Ui.checks(if (last) summary() else if (step.shape) shapeText() else if (at == 0 && oneScreen()) step.says.replace(TWO, ONE) else step.says)
        shapeRow.visibility = if (step.shape) VISIBLE else GONE
        for ((wide, card) in shapes) card.show(chosen = wide == picture.chosen, fits = wide == picture.fits)
        foundSlab.visibility = if (state != null) VISIBLE else GONE
        found.text = Ui.checks(state?.text.orEmpty())
        foundSlab.background = Slab(context, Ui.background, if (state?.ready == true) Ui.safe else Ui.accent, shadow = false)
        found.setTextColor(if (state?.wrong == true) Ui.warn else if (state?.ready == true) Ui.safe else Ui.dim)
        pick.visibility = if (step.part != null) VISIBLE else GONE
        pick.text = step.button
        pick.isEnabled = state?.busy != true
        next.isEnabled = state?.busy != true
        back.text = if (at == 0) "Later" else "Back"
        next.text = when {
            at == 0 -> "Start"
            last -> if (states[Part.GAMES]?.ready == true) "Play" else "Main menu"
            step.shape || state?.ready == true -> "Next"
            else -> "Skip for now"
        }
    }

    private fun shapeText() = "Your screen looks like ${if (picture.fits) "16:9" else "4:3"}. " +
        (if (picture.fits == picture.chosen) "Is that right? Then tap Next." else "You chose ${if (picture.chosen) "16:9" else "4:3"}, so there will be black bars.") +
        "\n\nYou can change this at any time under Files and settings."

    private fun summary() = listOf(Part.GAMES to "Sonic games", Part.DISC to "Chao Garden", Part.SAVE to "Your chao").joinToString("\n") { (part, name) ->
        if (states[part]?.ready == true) "\u2713  $name" else "\u2013  $name: " + if (part == Part.SAVE) "a new save on your first visit" else "not yet"
    } + "\n\n" + (if (states[Part.GAMES]?.ready == true) (if (oneScreen()) "Open Options during a level and tap an item to lock it. Clear" else "Tap an item on the second screen to lock it, and clear") + " the act to take everything to the garden." else "Without a Sonic game there is nothing to play yet.") +
        " You can add or change your files at any time under Files and settings."

    private companion object {
        const val TWO = "Play Sonic on one screen and catch what the badniks drop on the other."
        const val ONE = "Play Sonic and catch what the badniks drop."
    }
}
