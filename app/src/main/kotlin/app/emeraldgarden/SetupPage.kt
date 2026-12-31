package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import app.emeraldgarden.Ui.below

/** The files the player adds. */
enum class Part { GAMES, DISC, SAVE, BACKUP }

/** Tells the file picker of the computer version which [Part] it is for. Android's takes no notice. */
const val PART = "app.emeraldgarden.part"

/** What the app says about one of them. [wrong] when the last file did not fit. */
class PartState(val text: CharSequence, val ready: Boolean, val wrong: Boolean = false, val busy: Boolean = false, /** What a screen reader says, where colors tell something. */ val said: String? = null)

/** The shape of the game picture: whether 16:9 [fits] this device, and whether it is [chosen]. */
class ShapeState(val fits: Boolean, val chosen: Boolean)

/** Takes a new player through adding their files, one step at a time. Every step can wait. */
@SuppressLint("ViewConstructor")
class SetupPage(context: Context, private val choose: (Part) -> Unit, private val shape: (Boolean) -> Unit, private val touch: (Boolean) -> Unit, private val oneScreen: () -> Boolean, private val test: PadTest, private val art: () -> Unit, private val play: () -> Unit, private val close: () -> Unit) : LinearLayout(context) {
    private class Step(val title: String, val part: Part?, val says: String, val button: String = "", val shape: Boolean = false, val touch: Boolean = false, val buttons: Boolean = false, val art: Boolean = false)
    private val steps = listOfNotNull(
        Step("Welcome", Part.BACKUP, "$TWO Then take it all to the Chao Garden.\n\nThe app comes without any games. You add your own copies, and they never leave this device.", "Restore a backup"),
        // A window has any shape, and Automatic follows it.
        if (Platform.COMPUTER) null else Step("Your screen", null, "", shape = true),
        if (Platform.COMPUTER) Step("Controls", null, "A controller works as soon as you connect it. With a keyboard:\n\n" + Platform.KEYS, buttons = true) else Step("Controls", null, "How do you want to play? Touch controls put a D-pad and buttons on the game itself. Most handhelds do not need them.\n\nYou can switch at any time, also in the middle of a level or in the garden.", touch = true, buttons = true),
        Step("Sonic games", Part.GAMES, "Choose the games you own: Genesis games as .md, .gen or .bin files, the USA versions of Sonic Advance as .gba, also in a ZIP, and Sonic CD (USA) as a .chd. One is enough to start, and you can choose several at once.", "Add game file"),
        Step("Game art", null, ART, "Link an account", art = true),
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
    private val pick = Ui.button(context, "") { steps[at].run { if (art) this@SetupPage.art() else part?.let(choose) } }
    private val shapes = listOf(true, false).map { wide -> wide to PickCard(context, if (wide) "16:9" else "4:3", LittlePicture(context, if (wide) LittlePicture.Kind.WIDE else LittlePicture.Kind.CLASSIC)) { shape(wide) } }
    private var touching = false
    private var hasArt = false
    private val ways = listOf(false, true).map { on -> on to PickCard(context, if (on) "Touch" else "Buttons", LittlePicture(context, if (on) LittlePicture.Kind.TOUCH else LittlePicture.Kind.BUTTONS)) { touch(on) } }
    private val wayRow = Ui.row(context, *ways.map { it.second }.toTypedArray())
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
        below(wayRow, 10)
        below(test, 10)
        below(foundSlab, 10)
        below(pick, 10)
        addView(View(context), LayoutParams(0, 0, 1f))
        below(Ui.row(context, back, next), 12)
        show()
    }

    /** Draws the check marks again. */
    fun again() = found.invalidate()

    fun start() { at = 0; show() }

    private fun go(to: Int) {
        at = to
        show()
        Fly.into(listOf(head, middle), fromRight = true)
        next.requestFocus()
    }

    fun show(states: Map<Part, PartState>, picture: ShapeState, touching: Boolean, hasArt: Boolean) { this.hasArt = hasArt; this.states = states; this.touching = touching; this.picture = picture; show() }

    /** The back button of the device. False when there is no step before this one. */
    fun back(): Boolean = (at > 0).also { if (it) go(at - 1) }

    private fun show() {
        val step = steps[at]
        val state = states[step.part]
        val last = at == steps.size - 1
        title.text = step.title
        count.text = "${at + 1} / ${steps.size}"
        count.gravity = Gravity.END
        says.text = Ui.checks(if (last) summary() else if (step.shape) shapeText() else if (at == 0 && oneScreen()) step.says.replace(TWO, ONE) else if (step.art && hasArt) "$ART\n\n\u2713  Your account is linked." else step.says)
        shapeRow.visibility = if (step.shape) VISIBLE else GONE
        for ((wide, card) in shapes) card.show(wide == picture.chosen, if (wide == picture.fits) "Fits your screen" else if (wide) "Wider view" else "Classic view")
        wayRow.visibility = if (step.touch) VISIBLE else GONE
        for ((on, card) in ways) card.show(on == touching, if (on) "On the screen" else "On the device")
        test.visibility = if (step.buttons) VISIBLE else GONE
        foundSlab.visibility = if (state != null) VISIBLE else GONE
        found.text = Ui.checks(state?.text ?: "")
        found.contentDescription = state?.said
        foundSlab.background = Slab(context, Ui.background, if (state?.ready == true) Ui.safe else Ui.accent, shadow = false)
        found.setTextColor(if (state?.wrong == true) Ui.warn else if (state?.ready == true) Ui.safe else Ui.dim)
        pick.visibility = if (step.part != null || step.art) VISIBLE else GONE
        pick.text = step.button
        pick.isEnabled = state?.busy != true
        next.isEnabled = state?.busy != true
        back.text = if (at == 0) "Later" else "Back"
        next.text = when {
            at == 0 -> "Start"
            last -> if (states[Part.GAMES]?.ready == true) "Play" else "Main menu"
            step.art && !hasArt -> "Skip for now"
            step.part == null || state?.ready == true -> "Next"
            else -> "Skip for now"
        }
    }

    private fun shapeText() = "Your screen looks like ${if (picture.fits) "16:9" else "4:3"}. " +
        (if (picture.fits == picture.chosen) "Is that right? Then tap Next." else "You chose ${if (picture.chosen) "16:9" else "4:3"}, so there will be black bars.") +
        "\n\nYou can change this at any time under Settings."

    private fun summary() = listOf(Part.GAMES to "Sonic games", Part.DISC to "Chao Garden", Part.SAVE to "Your chao").joinToString("\n") { (part, name) ->
        if (states[part]?.ready == true) "\u2713  $name" else "\u2013  $name: " + if (part == Part.SAVE) "a new save on your first visit" else "not yet"
    } + "\n\n" + (if (states[Part.GAMES]?.ready == true) (if (oneScreen()) "Open Options during a level and tap an item to lock it. Clear" else "Tap an item on the second screen to lock it, and clear") + " the act to take everything to the garden." else "Without a Sonic game there is nothing to play yet.") +
        " You can add or change your files at any time under Settings."

    private companion object {
        const val ART = "Do you want the official box art on your game cards? Link a free account of your own with IGDB, or with ScreenScraper once that is open for this app, and the app gets the art from there.\n\nWithout it, every game has a drawing in the colors of its box. You can do this later under Settings, General, Game art."
        const val TWO = "Play Sonic on one screen and catch what the badniks drop on the other."
        const val ONE = "Play Sonic and catch what the badniks drop."
    }
}
