package app.emeraldgarden

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import app.emeraldgarden.Ui.below
import kotlin.concurrent.thread

/** One choice of the main menu: a picture on its own color, what it is, and what happens. */
@SuppressLint("ViewConstructor")
private class Tile(context: Context, icon: Int, label: String, color: Int, half: Boolean = false, onClick: (View) -> Unit) : LinearLayout(context) {
    // The icons have the same size and distance from the edge on every tile, so on a small screen all of them step back a little.
    private val small = resources.displayMetrics.run { widthPixels / density } < 600
    // The words of a half one have no room to spare.
    private val narrow = half && resources.displayMetrics.run { widthPixels / density } * (if (Ui.wide(context)) 0.65f else 1f) < 700
    private val name = Ui.text(context, label, if (!half) 21f else if (narrow) 13.5f else 18f, Ui.ink, true)
    private val text = Ui.text(context, "", if (narrow) 12f else if (half) 13f else 14f, Ui.dim)

    init {
        gravity = Gravity.CENTER_VERTICAL
        Ui.paint(this, Ui.background, color)
        setPadding(Ui.dp(context, if (small) 10 else 18), Ui.dp(context, 6), Ui.dp(context, if (narrow) 6 else if (half) 10 else 22), Ui.dp(context, 9))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick(this) }
        addView(ImageView(context).apply {
            setImageResource(icon)
            background = Slab(context, color, shadow = false)
            val pad = Ui.dp(context, 9)
            setPadding(pad + Ui.dp(context, 4), pad, pad + Ui.dp(context, 4), pad)
        }, LayoutParams(Ui.dp(context, if (small) 54 else 62), Ui.dp(context, if (small) 46 else 50)))
        addView(LinearLayout(context).apply { orientation = VERTICAL; below(name, 0); below(text, 0) },
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(context, if (narrow) 8 else if (half) 10 else 14) })
        // What a gamepad selects takes a step forward and shows its color.
        setOnFocusChangeListener { _, on ->
            Ui.paint(this, if (on) color else Ui.background, if (on) Ui.accent else color)
            text.setTextColor(if (on) Ui.ink else Ui.dim)
            animate().translationX(if (on && !half) Ui.dp(context, 14).toFloat() else 0f).setStartDelay(0).setDuration(if (Ui.moving) 120 else 0).start()
        }
    }

    fun show(label: String, says: String, ready: Boolean) {
        name.text = label
        text.text = says
        contentDescription = "$label. $says"
        name.alpha = if (ready) 1f else 0.55f
    }
}

/** One group of settings: a large picture, its name, and how things stand. */
@SuppressLint("ViewConstructor")
private class Bucket(context: Context, icon: Int, private val label: String, color: Int, onClick: (View) -> Unit) : LinearLayout(context) {
    private val text = Ui.text(context, "", 13f, Ui.dim).apply { gravity = Gravity.CENTER; maxLines = 2 }

    init {
        // Three rows of them on a small, nearly square screen leave less room for the picture.
        val short = resources.displayMetrics.run { across(context) == 2 && heightPixels / density < 480 }
        orientation = VERTICAL
        gravity = Gravity.CENTER
        Ui.paint(this, Ui.background)
        setPadding(Ui.dp(context, 9), Ui.dp(context, if (short) 3 else 6), Ui.dp(context, 12), Ui.dp(context, if (short) 6 else 9))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick(this) }
        addView(ImageView(context).apply {
            setImageResource(icon)
            background = Slab(context, color, shadow = false)
            val pad = Ui.dp(context, if (short) 4 else 9)
            setPadding(pad, pad, pad, pad)
        }, LayoutParams(Ui.dp(context, if (short) 76 else 136), Ui.dp(context, if (short) 42 else 86)))
        addView(Ui.text(context, label, if (short) 17f else 22f, Ui.ink, true), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(context, if (short) 0 else 4) })
        addView(text, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        setOnFocusChangeListener { _, on ->
            Ui.paint(this, if (on) color else Ui.background)
            text.setTextColor(if (on) Ui.ink else Ui.dim)
        }
    }

    fun show(says: String) { text.text = says; contentDescription = "$label. $says" }

    companion object {
        /** How many stand beside each other. */
        fun across(c: Context) = c.resources.displayMetrics.run { if (widthPixels / density >= 600) 3 else 2 }
    }
}

/** The main menu, the level select, and the settings. */
class HomeActivity : Activity() {
    private val prefs get() = App.prefs(this)
    private val garden by lazy { GardenFiles(this) }
    private val journal by lazy { App.journal(this) }
    private lateinit var play: Tile
    private lateinit var pick: Tile
    private lateinit var visit: Tile
    private lateinit var tiny: Tile
    private lateinit var settings: Tile
    private lateinit var heading: View
    private lateinit var backdrop: Backdrop
    /** The large emblem beside the tiles, in the color of the chosen character like the background. */
    private val emblem by lazy { Emblem(this, App.runner(this).color) }
    private lateinit var wipe: Wipe
    private val music by lazy { MenuMusic(this) }
    private var here = false
    private var second: SecondScreen? = null
    /** All games the app can play, and the levels of the one that is [open]. */
    private lateinit var cards: List<GameCard>
    private var sorted = emptyList<GameCard>()
    private lateinit var row: CardRow
    private lateinit var shelfText: TextView
    private lateinit var shelfNote: View
    private lateinit var levels: LinearLayout
    private var open: Game? = null
    private var pad = Pad()
    private lateinit var tests: List<PadTest>
    private lateinit var focuses: List<Pair<String?, TextView>>
    private lateinit var pages: Map<Page, View>
    private var page = Page.HOME
    private lateinit var sonicList: GameList
    private lateinit var discText: TextView
    private lateinit var saveText: TextView
    private val covers by lazy { Covers(this) }
    private lateinit var artText: TextView
    /** Where the page about the box art was opened from. */
    private var artFrom = Page.GENERAL
    private lateinit var backupText: TextView
    /** What became of the last backup, and when the player was told that a restored one replaces their progress. */
    private var backupSays: String? = null
    private var warned = 0L
    private lateinit var tally: Tally
    private lateinit var pictures: List<Pair<Boolean?, TextView>>
    private lateinit var shareGarden: TextView
    private lateinit var shareSonic: TextView
    private lateinit var shareBox: View
    private var games: List<Game> = emptyList()
    private val acts get() = games.flatMap { it.profile.acts }
    private val lineup by lazy { App.titles(assets) }
    /** What the disc has is not one of the files under "Sonic games". */
    private val files by lazy { lineup - ONDISC }
    private val parts by lazy { App.parts(assets) }
    /** Who runs, on the main menu. */
    private lateinit var runners: List<Pair<Runner, TextView>>
    private var listed: List<Any>? = null
    private lateinit var unlocks: List<Pair<Boolean, TextView>>
    private lateinit var stage: StageSwitches
    private lateinit var setup: SetupPage
    private lateinit var licenseTitle: TextView
    private lateinit var licenseText: TextView
    /** Why the last file for each part did not fit, and which one is being read. */
    private val problems = HashMap<Part, String>()
    private var reading: Part? = null
    /** When the check mark of a game that was just added lights up, by the first of its titles, or [DISC]. */
    private val shining = HashMap<String, Long>()
    private var shineEnd = 0L
    private var chime: Chime? = null
    private val slabs = HashMap<Part, View>()
    private lateinit var rates: List<Pair<String, TextView>>
    private lateinit var screens: List<Pair<String, TextView>>
    private lateinit var screensText: TextView
    private lateinit var pixels: List<Pair<Boolean, TextView>>
    private lateinit var touches: List<Pair<Boolean, TextView>>
    private lateinit var tunes: List<Pair<Boolean, TextView>>
    private lateinit var update: UpdatePage
    private lateinit var updateText: TextView
    private lateinit var updateButton: TextView
    /** The newer version that was found, and whether the player still has to hear of it. */
    private var newer: Release? = null
    private var offer = false
    private var updating = false
    private lateinit var buckets: Map<Page, Bucket>
    /** The group of settings that was open last. */
    private var bucket = Page.GAMES

    private enum class Page(val color: Int) { HOME(Ui.sun), LEVELS(Ui.blue), ACTS(Ui.blue), SETTINGS(Ui.purple), GAMES(Ui.green), GENERAL(Ui.red), GRAPHICS(Ui.blue), INPUT(Ui.purple), ART(Ui.red), HELP(Ui.sun), ABOUT(TEAL), PAD(Ui.purple), SETUP(Ui.green), CREDITS(Ui.blue), LICENSE(Ui.blue), UPDATE(Ui.green) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DiscIcons.load(this)
        play = Tile(this, R.drawable.shuffle, "Random level", Ui.red) { if (games.isNotEmpty()) leave(it) { App.play(this) } else setUp(it) }
        pick = Tile(this, R.drawable.levels, "Level select", Ui.blue) { go(Page.LEVELS, it) }
        visit = Tile(this, R.drawable.sprout, "Chao Garden", Ui.green, half = true) { if (App.disc(this) != null) leave(it) { App.garden(this) } else setUp(it) }
        tiny = Tile(this, R.drawable.tiny, "Tiny Chao Garden", TEAL, half = true) { if (hasTiny()) leave(it) { App.tiny(this) } else setUp(it) }
        settings = Tile(this, R.drawable.settings, "Settings", Ui.purple) { bucket = if (newer != null) Page.ABOUT else Page.GAMES; go(Page.SETTINGS, it) }
        tally = Tally(this)
        levels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val shelf = shelf()
        val wideEnough = resources.displayMetrics.run { widthPixels / density }
        // Two boxes in a line, or one below the other on a small screen.
        val boxesAcross = if (wideEnough >= 600) 2 else 1
        sonicList = GameList(this, if (wideEnough / boxesAcross >= 400) 3 else 2)
        discText = Ui.text(this, "", 14f, Ui.dim)
        saveText = Ui.text(this, "", 14f, Ui.dim)
        backupText = Ui.text(this, "", 14f, Ui.dim)
        pictures = listOf(null to "Automatic", true to "16:9", false to "4:3").map { (wide, name) ->
            wide to Ui.button(this, name) { prefs.edit().apply { if (wide == null) remove("wide") else putBoolean("wide", wide) }.apply(); refresh() }
        }
        rates = listOf("original" to "Original", "60" to "60", "120" to "120").map { (rate, name) ->
            rate to Ui.button(this, name) { prefs.edit().putString("rate", rate).apply(); refresh() }
        }
        screens = listOf("auto" to "Automatic", "dual" to "Dual", "single" to "Single").map { (how, name) ->
            how to Ui.button(this, name) { prefs.edit().putString("screens", how).apply(); beside(); refresh() }
        }
        runners = Runner.entries.map { runner -> runner to Ui.button(this, runner.label) { chooseRunner(runner) }.apply { setPadding(Ui.dp(context, 3), Ui.dp(context, 5), Ui.dp(context, 6), Ui.dp(context, 8)) } }
        pixels = listOf(true to "Sharp", false to "Smooth").map { (on, name) ->
            on to Ui.button(this, name) { App.sharp(this, on); refresh() }
        }
        touches = listOf(true to "On", false to "Off").map { (on, name) ->
            on to Ui.button(this, name) { App.touch(this, on); refresh() }
        }
        unlocks = listOf(true to "On", false to "Off").map { (on, name) ->
            on to Ui.button(this, name) { prefs.edit().putBoolean("allLevels", on).apply(); refresh() }
        }
        tunes = listOf(true to "On", false to "Off").map { (on, name) ->
            on to Ui.button(this, name) { prefs.edit().putBoolean("music", on).apply(); if (on) music.play() else music.pause(); refresh() }
        }
        focuses = (listOf<String?>(null) + App.config(assets).traits.keys).map { trait ->
            trait to Ui.button(this, trait ?: "Any") { App.focus(this, trait); refresh() }.apply { textSize = 13f; setPadding(Ui.dp(context, 2), paddingTop, Ui.dp(context, 4), paddingBottom) }
        }
        pad = App.pad(this)
        tests = List(2) { PadTest(this, pad) { new -> pad = new; App.pad(this, new); tests.forEach { t -> t.wear(new) } } }
        stage = StageSwitches(this, { App.stage(this) }) { App.stage(this, it) }
        shareSonic = Ui.button(this, "Last level") { share(Report.SONIC) }
        shareGarden = Ui.button(this, "Last garden visit") { share(Report.GARDEN) }

        heading = Ui.slab(this, Ui.red) {
            // Capitals made by the view would lose the second color.
            val name = Ui.text(context, "", 25f, Ui.ink, true).apply { isAllCaps = false; text = SpannableString("EMERALD GARDEN").apply { setSpan(ForegroundColorSpan(Ui.accent), 8, length, 0) } }
            below(Ui.spread(context, name, tally), 0)
        }
        val home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            below(heading, 0)
            val across = Ui.wide(context)
            val column = SlantLayout(context).apply {
                clipChildren = false
                // The same room above, between and below them, whatever the screen's height.
                fun room() = addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
                room()
                // The two gardens share a line, each with half of it.
                val gardens = LinearLayout(context).apply {
                    clipChildren = false
                    listOf(visit, tiny).forEachIndexed { i, tile -> addView(tile, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { if (i > 0) marginStart = Ui.dp(context, 6) }) }
                }
                listOf(play, pick, gardens, settings).forEachIndexed { i, line -> below(line, if (i == 0) 0 else 3); room() }
            }
            clipChildren = false
            val links = links()
            addView(LinearLayout(context).apply {
                clipChildren = false
                gravity = Gravity.CENTER_VERTICAL
                addView(column, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 3f))
                if (across) addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.END
                    addView(emblem, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.6f).apply { marginStart = Ui.dp(context, 24) })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 3) })
            // The characters and the links stand in one line, the characters as wide as the tiles above them where there is room.
            addView(LinearLayout(context).apply {
                clipChildren = false
                gravity = Gravity.CENTER_VERTICAL
                addView(Ui.row(context, *runners.map { it.second }.toTypedArray()).apply {
                    // The longest name gets the most room where there is little.
                    if (!across) runners.forEach { (runner, view) -> view.textSize = 13f; (view.layoutParams as LinearLayout.LayoutParams).weight = 1f + runner.label.length }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, if (across) 3f else 1f))
                addView(LinearLayout(context).apply { clipChildren = false; gravity = Gravity.END; addView(links) },
                    LinearLayout.LayoutParams(if (across) 0 else LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, if (across) 1.6f else 0f).apply { marginStart = Ui.dp(context, if (across) 24 else 12) })
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(context, 3) })
        }
        fun says(text: String) = Ui.text(this, text, 14f, Ui.dim)
        fun choose(label: String, part: Part) = Ui.button(this, label) { pick(part) }.apply { Ui.paint(this, Ui.card) }
        fun gray(vararg all: TextView) = Ui.row(this, *all.onEach { Ui.paint(it, Ui.card); if (boxesAcross == 2 && !Ui.wide(this)) { it.textSize = 13f; it.setPadding(Ui.dp(this, 4), it.paddingTop, Ui.dp(this, 6), it.paddingBottom) } })
        fun <T> options(all: List<Pair<T, TextView>>) = Ui.row(this, *all.map { it.second }.toTypedArray())
        // The buttons stand at the bottom, all at one height.
        fun box(name: String, says: View, controls: View?) = Ui.slab(this, Ui.accent) {
            below(Ui.text(context, name, 17f, Ui.accent, true), 0)
            below(says, 2)
            addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            if (controls != null) below(controls, 6)
        }
        // Every group of settings is made of boxes of one size.
        fun group(name: String, vararg boxes: View, across: Int = boxesAcross) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            below(title(name, to = Page.SETTINGS), 0)
            addView(EvenGrid(context, across).apply { boxes.forEach(::addView) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 8) })
        }
        slabs[Part.GAMES] = box("Sonic games", sonicList, choose("Add game file", Part.GAMES))
        slabs[Part.DISC] = box("SA2B disc", discText, choose("Choose disc file", Part.DISC))
        slabs[Part.SAVE] = box("SA2B save", saveText, choose("Choose save files", Part.SAVE))
        slabs[Part.BACKUP] = box("Backup", backupText, gray(Ui.button(this, "Back up") { makeBackup() }, choose("Restore", Part.BACKUP)))
        val gamesPage = group("Games", *listOf(Part.GAMES, Part.DISC, Part.SAVE, Part.BACKUP).map(slabs::getValue).toTypedArray())
        artText = says("")
        val generalPage = group("General",
            box("Menu music", says("The tune in the menus of the app. The games keep their own sound."), options(tunes)),
            box("Cheats", says("Unlock all levels: play any level from the level select. A level still counts as cleared only once you clear it."), options(unlocks)),
            box("Drops for your chao", says("Pick a trait to raise, and most enemies drop the animals and chaos drives for it. Any keeps everything equally likely. It counts from the next level on."), options(focuses)),
            box("Game art", artText, gray(Ui.button(this, "Link IGDB or ScreenScraper") { artFrom = Page.GENERAL; go(Page.ART) })))
        fun list(name: String, says: View, vararg lines: View) = Ui.slab(this, Ui.accent) {
            below(Ui.text(context, name, 17f, Ui.accent, true), 0)
            lines.forEachIndexed { i, line -> below(line, if (i == 0) 6 else 3) }
            addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            below(says, 6)
        }
        fun small(text: String) = Ui.text(this, text, 13f, Ui.dim)
        fun <T> line(name: String, all: List<Pair<T, TextView>>) = Ui.setting(this, name, all.map { it.second })
        screensText = small("")
        val graphicsLists = listOf(list("All games", screensText, *listOfNotNull(if (Platform.COMPUTER) null else line("Screens", screens), line("Aspect ratio", pictures), line("Frame rate", rates)).toTypedArray()),
            list("Sonic games", small("The 2.5D look is an experiment and changes only the picture. The Chao Garden and the Sonic Adventure 2 stages have their own, which you change while you play."), line("Picture", pixels), stage))
        // The choices need the width, so on a small screen the two stand one below the other, each as tall as it needs.
        val graphicsPage = if (Ui.wide(this)) group("Graphics", *graphicsLists.toTypedArray()) else LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            below(title("Graphics", to = Page.SETTINGS), 0)
            graphicsLists.forEach { below(it, 8) }
        }
        val inputPage = group("Input",
            if (Platform.COMPUTER) box("Keyboard", says(Platform.KEYS), null) else box("Touch controls", says("Buttons on the screen, over the Sonic games and the Chao Garden. In the garden, drag on a free place to turn the camera."), options(touches)),
            box("Controller", says("Works by itself, ${if (Platform.COMPUTER) "as soon as you connect it" else "built in or connected"}. Select opens the options in a level and in the garden. ${if (Platform.COMPUTER) "There" else "With one screen"}, the D-pad moves through them, A chooses and B goes back. In the garden, the right stick turns the camera."), gray(Ui.button(this, "Xbox or Nintendo buttons") { go(Page.PAD) })))
        shareBox = box("Share results", says("Sends the report of your last level or garden visit to another app, for example a chat."), gray(shareSonic, shareGarden))
        val helpPage = group("Help",
            box("Setup guide", says("Goes through ${if (Platform.COMPUTER) "" else "your screen, "}the controls and your files, one step at a time."), gray(Ui.button(this, "Open the guide") { setup.start(); go(Page.SETUP) })),
            box("Bug report", says("Opens a new issue on GitHub with your last report. You see it before you send it. No account there? Copy the report and paste it into the Discord."), gray(Ui.button(this, "Report a bug", onClick = ::reportBug), Ui.button(this, "Copy report", onClick = ::copyReport))),
            shareBox)
        updateText = says("You have version ${Updates.installed(this)}. The app looks for a new one on GitHub each time it starts.")
        updateButton = Ui.button(this, "Check for updates") { lookForUpdate(asked = true) }.apply { Ui.paint(this, Ui.card) }
        val aboutPage = group("About",
            box("Updates", updateText, updateButton),
            box("Emerald Garden", says("Free and open source, by CD's Retro Corner. Based on PokeDaisy by Lidor Itzhari."), gray(Ui.button(this, "Credits and licenses") { go(Page.CREDITS) })),
            box("Links", says("Videos, the Discord, and two ways to support the app."), links()))
        buckets = listOf(Triple(Page.GAMES, R.drawable.set_games, "Games"), Triple(Page.GENERAL, R.drawable.set_general, "General"), Triple(Page.GRAPHICS, R.drawable.set_graphics, "Graphics"),
            Triple(Page.INPUT, R.drawable.set_input, "Input"), Triple(Page.HELP, R.drawable.set_help, "Help"), Triple(Page.ABOUT, R.drawable.set_about, "About"))
            .associate { (to, icon, name) -> to to Bucket(this, icon, name, to.color) { bucket = to; go(to, it) } }
        val overview = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            below(title("Settings"), 0)
            buckets.values.chunked(Bucket.across(context)).forEach { line ->
                addView(LinearLayout(context).apply {
                    line.forEachIndexed { i, b -> addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { if (i > 0) marginStart = Ui.dp(context, 8) }) }
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 8) })
            }
        }
        update = UpdatePage(this, title("Update"), ::takeUpdate, { newer?.let { visit(it.page) } }, { go(Page.HOME) }) {
            newer?.let { prefs.edit().putString("skipped", it.version).apply() }
            go(Page.HOME)
        }
        setup = SetupPage(this, ::pick, ::shape, { App.touch(this, it); refresh() }, { SecondScreen.wanted(this) == null }, tests[1], { artFrom = Page.SETUP; go(Page.ART) }, { setupDone(); leave(setup) { App.play(this) } }, { setupDone(); go(Page.HOME) })
        val padPage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            below(title("Controller", to = Page.INPUT), 0)
            below(tests[0], 8)
            below(Ui.slab(context) { below(says("The app goes by the letters: A jumps and chooses, and B goes back. On this page B only lights up."), 0) }, 8)
        }
        val credits = CreditsPage(this, title("Credits and licenses", to = Page.ABOUT), { visit(SOURCE) }) { credit ->
            licenseTitle.text = credit.name
            licenseText.text = credit.text(assets)
            (pages.getValue(Page.LICENSE) as ScrollView).scrollTo(0, 0)
            go(Page.LICENSE)
        }
        licenseTitle = Ui.text(this, "", 20f, Ui.accent, true)
        licenseText = Ui.text(this, "", 13f, Ui.ink)
        val license = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            below(title("License", to = Page.CREDITS), 0)
            // Without the edge and the shadow of a slab, for a long text.
            below(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Ui.background)
                val pad = Ui.dp(context, 14)
                setPadding(pad, pad, pad, pad)
                below(licenseTitle, 0)
                below(licenseText, 6)
            }, 8)
        }
        val art = ArtPage(this, title("Game art") { artFrom }, covers, ::visit, { task -> thread { task() } }) { if (!isDestroyed) { dress(); refresh() } }
        backdrop = Backdrop(this, App.runner(this).color)
        wipe = Wipe(this)
        pages = mapOf(Page.HOME to sheet(home, 1100), Page.LEVELS to sheet(shelf, 1100), Page.ACTS to sheet(levels, 1100), Page.PAD to sheet(padPage, 760), Page.SETTINGS to sheet(overview, 1100),
            *listOf(Page.GAMES to gamesPage, Page.GENERAL to generalPage, Page.GRAPHICS to graphicsPage, Page.INPUT to inputPage, Page.HELP to helpPage, Page.ABOUT to aboutPage).map { (to, view) -> to to sheet(view, if (Ui.wide(this) || to != Page.GRAPHICS) 1100 else 560) }.toTypedArray(),
            Page.SETUP to sheet(setup, 620), Page.CREDITS to sheet(credits, 1100), Page.LICENSE to sheet(license, 760), Page.UPDATE to sheet(update, 680), Page.ART to sheet(art, 760))
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Ui.background)
            addView(backdrop)
            pages.values.forEach { addView(it) }
            addView(wipe)
            setOnApplyWindowInsetsListener { _, insets ->
                if (android.os.Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars()).let { pages.values.forEach { p -> p.setPadding(it.left, it.top, it.right, it.bottom) } }
                insets
            }
        })
        show(Page.entries.firstOrNull { it.name == savedInstanceState?.getString("page") && it != Page.UPDATE && it != Page.ART && it != Page.ACTS } ?: if (App.hasGame(this) || prefs.getBoolean("setupDone", false)) Page.HOME else Page.SETUP)
        refresh()
        if (App.hasGame(this)) work(Part.GAMES, "Could not read the saved games.") { games = App.games(this) }
        dress()
        readDisc()
        if (!Updates.looked) lookForUpdate(asked = false)
    }

    /** Without being [asked], it only speaks up when there is something new that the player has not skipped. */
    private fun lookForUpdate(asked: Boolean) {
        Updates.looked = true
        val installed = Updates.installed(this)
        if (asked) { updateText.text = "Looking on GitHub"; updateButton.isEnabled = false }
        thread {
            val found = runCatching { Updates.latest() }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                updateButton.isEnabled = true
                val release = found.getOrNull()
                newer = release?.takeIf { it.newerThan(installed) } ?: newer
                if (asked) updateText.text = when {
                    newer != null -> "Version ${newer!!.version} is out. You have $installed."
                    found.isFailure -> "Could not find out. Check your internet connection and try again."
                    release == null -> "There is no version to download on GitHub right now."
                    else -> "You have the newest version, $installed."
                }
                newer?.let { if (!updating) update.show(it, installed) }
                if (asked) { if (newer != null) go(Page.UPDATE) }
                else { offer = newer != null && newer?.version != prefs.getString("skipped", null); offerUpdate() }
                refresh()
            }
        }
    }

    /** Once, and only on the main menu, so that it never gets in the way of something else. */
    private fun offerUpdate() {
        if (!offer || !here || page != Page.HOME || turning) return
        offer = false
        go(Page.UPDATE)
    }

    private fun takeUpdate() {
        val release = newer ?: return
        if (Platform.COMPUTER) { visit(release.page); return }
        if (updating) return
        updating = true
        update.say("Downloading", busy = true)
        val done = { what: String -> runOnUiThread { updating = false; if (!isDestroyed) update.say(what, busy = false) } }
        thread {
            try {
                val apk = release.download(cacheDir) { runOnUiThread { update.say("Downloading: $it%", busy = true) } }
                // An update ends every part of the app, and a level or the garden would lose what is not saved yet.
                atRest()
                runOnUiThread { update.say(Platform.WAIT, busy = true) }
                Platform.install(this, apk) { done(it) }
            } catch (e: IllegalArgumentException) { done(e.message ?: "Could not install it.") }
            catch (e: Exception) { done("That did not work. ${e.message?.takeIf { it.endsWith(".") } ?: "Check your internet connection and try again."}") }
        }
    }

    override fun onStart() {
        super.onStart()
        beside()
    }

    /** Puts the chao on the second screen, if there is one to use. */
    private fun beside() {
        second?.dismiss()
        second = null
        val other = SecondScreen.wanted(this) ?: return
        second = SecondScreen(this, other) { ChaoScreen(it).apply { enter() } }.also {
            try { it.show() } catch (_: android.view.WindowManager.InvalidDisplayException) { second = null }
        }
    }

    /** The game or the garden has taken over both screens by now. */
    override fun onStop() {
        super.onStop()
        second?.dismiss()
        second = null
    }

    override fun onResume() {
        super.onResume()
        here = true
        refresh()
        SecondScreen.fullScreen(window)
        wipe.open()
        if (prefs.getBoolean("music", true)) music.play()
        if (page == Page.HOME) enter()
        // After the menu has flown in.
        if (offer) heading.postDelayed(::offerUpdate, 1200)
    }

    override fun onPause() {
        super.onPause()
        here = false
        music.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        music.release()
        chime?.release()
        chime = null
    }

    /** The main menu comes flying in. */
    private fun enter() {
        Fly.into(listOf(heading), fromRight = true)
        Fly.into(listOf(play, pick, visit, tiny, settings), after = 90)
    }

    /** The chosen tile blinks, the bands close over the screen, and [start] opens a game. The screen opens again when the player is back. */
    private fun leave(chosen: View, start: () -> Unit) {
        if (turning) return
        Fly.blink(chosen) {
            if (!here) return@blink
            music.fade()
            // The player comes back to the main menu, also from the level select.
            wipe.over(stay = true) { if (here) { start(); show(Page.HOME) } }
        }
    }

    /** The buttons by the letters on them, as in the games. While one of the [tests] is there, it sees them first. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (tests.firstOrNull { it.isShown }?.key(event) == true) return true
        val fixed = pad.fix(event)
        if (fixed === event) return super.dispatchKeyEvent(event)
        // Android turns A and B into choosing and going back by what the controller sent, so the app does it here.
        when (fixed.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> super.dispatchKeyEvent(KeyEvent(event.action, KeyEvent.KEYCODE_DPAD_CENTER))
            KeyEvent.KEYCODE_BUTTON_B -> if (event.action == KeyEvent.ACTION_UP) @Suppress("DEPRECATION") onBackPressed()
        }
        return true
    }

    /** Something is missing for what the player chose. */
    private fun setUp(chosen: View) { setup.start(); go(Page.SETUP, chosen) }

    private val turning get() = wipe.busy

    private fun go(to: Page, chosen: View? = null) {
        if (turning) return
        val change = { wipe.over { show(to); if (to == Page.HOME) enter() else flyIn(to) } }
        if (chosen != null) Fly.blink(chosen, change) else change()
    }

    private fun flyIn(to: Page) = Fly.into(((pages.getValue(to) as ViewGroup).getChildAt(0) as ViewGroup).getChildAt(0).let { it as LinearLayout }.children().take(6), fromRight = true, after = 120)

    private fun LinearLayout.children() = (0 until childCount).map(::getChildAt)

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("page", page.name)
    }

    /** [content] in the middle, at most [most] dp wide, scrolling when it is too tall. */
    private fun sheet(content: View, most: Int) = Scroller(this).apply {
        isFillViewport = true
        defaultFocusHighlightEnabled = false
        clipChildren = false
        val pad = Ui.dp(context, 14)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            setPadding(pad, pad, pad, pad)
            addView(content, LinearLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels - 2 * pad, Ui.dp(context, most)), LinearLayout.LayoutParams.MATCH_PARENT))
        })
    }

    /** The creator's own pages. */
    private fun links() = LinearLayout(this).apply {
        Link.entries.filter { it.address != null }.forEachIndexed { i, link ->
            addView(ImageView(context).apply {
                setImageResource(link.icon)
                contentDescription = link.title
                Ui.paint(this, link.color)
                val pad = Ui.dp(context, 11)
                // In the middle of the slab itself, which leaves room for its shadow at the right and below.
                val shadow = Ui.dp(context, 3)
                setPadding(pad, pad - shadow / 2, pad + shadow, pad + shadow - shadow / 2)
                isClickable = true
                isFocusable = true
                setOnClickListener { visit(link.address!!) }
                setOnFocusChangeListener { v, on -> v.animate().scaleX(if (on) 1.15f else 1f).scaleY(if (on) 1.15f else 1f).setDuration(if (Ui.moving) 120 else 0).start() }
            }, LinearLayout.LayoutParams(Ui.dp(context, 54), Ui.dp(context, 50)).apply { if (i > 0) marginStart = Ui.dp(context, 6) })
        }
    }

    private fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private fun visit(address: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address))) } catch (_: ActivityNotFoundException) { say("There is no browser to open this link.") }
    }

    private fun reportBug() {
        val last = Report.latest(this)?.let(::whole)
        val bug = BugReport(packageManager.getPackageInfo(packageName, 0).versionName ?: "", last)
        if (bug.cut) {
            copy(last!!)
            say("The report is too long for the link. All of it is copied, so you can paste it into the issue.")
        }
        visit(bug.address)
    }

    private fun title(text: String, vararg last: View, to: Page = Page.HOME) = title(text, *last) { to }
    private fun title(text: String, vararg last: View, to: () -> Page) = Ui.slab(this, if (text == "General") Ui.accent else Ui.red) {
        setPadding(Ui.dp(context, 12), Ui.dp(context, 4), Ui.dp(context, 12), Ui.dp(context, 4))
        below(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(Ui.button(context, "Back") { go(to()) }.apply { Ui.paint(this, Ui.card) })
            addView(Ui.spread(context, Ui.text(context, text, 23f, Ui.ink, true), *last), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(context, 14) })
        }, 0)
    }

    private fun show(to: Page) {
        page = to
        backdrop.turnTo(if (to == Page.HOME) App.runner(this).color else to.color)
        pages.forEach { (p, view) -> view.visibility = if (p == to) View.VISIBLE else View.GONE }
        // For players who use the pad here. A touch screen shows no selection.
        if (to in buckets) bucket = to
        if (to == Page.HOME) play.requestFocus() else if (to == Page.LEVELS) (cards.firstOrNull { it.title == open?.profile?.title } ?: cards.firstOrNull { it.here } ?: cards.first()).let { row.show(it); it.requestFocus() } else if (to == Page.SETTINGS) buckets.getValue(bucket).requestFocus() else pages.getValue(to).requestFocus()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = when (page) {
        Page.HOME -> @Suppress("DEPRECATION") super.onBackPressed()
        Page.SETUP -> if (setup.back()) Unit else { setupDone(); go(Page.HOME) }
        Page.CREDITS -> go(Page.ABOUT)
        Page.ACTS -> go(Page.LEVELS)
        Page.PAD -> go(Page.INPUT)
        Page.ART -> go(artFrom)
        in buckets -> go(Page.SETTINGS)
        Page.LICENSE -> go(Page.CREDITS)
        else -> go(Page.HOME)
    }

    /** From now on the app opens on the main menu. */
    /** From the guide. What fits the screen anyway stays with the app, so it also fits after the screens were swapped. */
    private fun shape(wide: Boolean) {
        prefs.edit().apply { if (wide == SecondScreen.wide(this@HomeActivity)) remove("wide") else putBoolean("wide", wide) }.apply()
        refresh()
    }

    private fun hasTiny() = games.any { it.profile.tiny != null }

    /** Whether [runner] is in one of the added games. */
    private fun has(runner: Runner) = games.any { g -> g.profile.acts.any { runner in g.profile.runners(it) } }

    private fun chooseRunner(runner: Runner) {
        if (has(runner) || games.isEmpty()) { App.runner(this, runner); return refresh() }
        Fly.no(runners.first { it.first == runner }.second)
        say(when (runner) {
            Runner.SONIC -> "Sonic needs one of his own games. Add one in the settings."
            Runner.TAILS -> "Tails needs Sonic 2 or Sonic 3. Add one in the settings."
            Runner.KNUCKLES -> "Knuckles needs Sonic & Knuckles, alone or with Sonic 2 or 3 on it. Add it in the settings."
        })
    }

    private fun setupDone() = prefs.edit().putBoolean("setupDone", true).apply()

    /** The first page of the level select: every game the app can play, side by side. */
    private fun shelf() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        below(title("Choose a game"), 0)
        cards = lineup.map { GameCard(context, it, ::chooseGame) }
        shelfText = Ui.text(context, "", 14f, Ui.dim)
        shelfNote = Ui.slab(context) { below(shelfText, 0) }.also { below(it, 8) }
        row = CardRow(context)
        addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(context, 8) })
        clipChildren = false
    }

    /** The games that are here come first. */
    private fun sortCards() {
        val now = cards.sortedBy { !it.here }
        if (now == sorted) return
        val focused = now.firstOrNull { it.isFocused }
        row.removeAllViews()
        sorted = now
        now.forEach(row::addView)
        focused?.requestFocus()
    }

    /** Puts the box art on the cards that have some. */
    private fun dress() = thread {
        fun wear() {
            val all = cards.map { it to covers.picture(GameInfo.of(it.title)) }
            runOnUiThread { for ((card, cover) in all) { card.art.cover = cover; card.picture.invalidate(); card.requestLayout() }; row.requestLayout() }
        }
        wear()
        if (covers.renew()) wear()
    }

    private var reads = false
    /** Gets the icons of the animals and chaos drives from the player's disc, once. */
    private fun readDisc() {
        if (reads || !DiscIcons.wanted(this)) return
        reads = true
        refresh()
        val app = applicationContext
        val said = Toast.makeText(this, "Reading the animal, Chaos Drive and character icons from your SA2B disc", Toast.LENGTH_LONG).apply { show() }
        val since = android.os.SystemClock.uptimeMillis()
        thread {
            DiscIcons.fetch(app)
            // Long enough to read what it says.
            Thread.sleep((2500 - (android.os.SystemClock.uptimeMillis() - since)).coerceIn(0, 2500))
            runOnUiThread {
                reads = false
                DiscIcons.load(app)
                said.cancel()
                if (isDestroyed) return@runOnUiThread
                say(if (DiscIcons.problem(app) == null) "Done. The icons from your disc are in place." else "Could not read all of the disc's icons. The reason is under Settings, Games.")
                refresh()
            }
        }
    }

    private fun showShelf(cleared: Set<String>) {
        val now = here()
        for (card in cards) {
            val acts = games.firstOrNull { it.profile.title == card.title }?.profile?.acts
            // A game that is in another one here has its levels there.
            val whole = parts.entries.firstOrNull { (whole, part) -> part == card.title && whole in now }?.key
            val done = acts?.count { it.key in cleared } ?: 0
            card.show(acts != null || whole != null && card.title in now, when {
                acts != null -> "$done of ${acts.size} levels cleared"
                whole != null && card.title in now -> "In $whole"
                card.title in parts && parts[card.title] in now -> "Add Sonic 3 to get it"
                card.title == ONDISC -> "Choose your SA2B disc"
                else -> "Choose your game file"
            }, if (acts == null) 0f else done / acts.size.toFloat(), mark(card.title))
        }
        sortCards()
        val problem = problems[Part.GAMES]
        shelfText.text = if (reading == Part.GAMES) "Reading" else problem ?: ""
        shelfText.setTextColor(if (problem != null) Ui.warn else Ui.dim)
        shelfNote.visibility = if (problem == null && reading != Part.GAMES) View.GONE else View.VISIBLE
    }

    private fun chooseGame(card: GameCard) {
        if (turning || reading == Part.GAMES) return
        val game = games.firstOrNull { it.profile.title == card.title } ?: games.firstOrNull { parts[it.profile.title] == card.title } ?: return pick(if (card.title == ONDISC) Part.DISC else Part.GAMES)
        open = game
        listed = null
        refresh()
        wipe.over(color = App.runner(this).color) { (pages.getValue(Page.ACTS) as ScrollView).scrollTo(0, 0); show(Page.ACTS); flyIn(Page.ACTS) }
    }

    /** Every level of the game that is [open], by zone. The ones in [cleared] can be played again, and the others wait. The ones in [out] are off the random list. */
    private fun listLevels(cleared: Set<String>, out: Set<String>) {
        levels.removeAllViews()
        val p = open?.profile ?: return
        levels.below(title(p.title, count(p.acts, cleared, 19f), to = Page.LEVELS), 0)
        val runner = App.runner(this)
        val kept = open?.let { Kept.peek(this, it) }
        val next = kept?.let { k -> p.acts.first { it.key == k.getString("act") } } ?: App.inOrder(this, p)
        val first = p.inOrder(runner).first()
        levels.below(Ui.slab(this, Ui.accent) {
            val go = Ui.button(context, if (kept != null) "Resume game" else "Play in order", true) { leave(this) { App.play(this@HomeActivity, next.key, order = true) } }
            val over = if (next == first && kept == null) null else Ui.button(context, "From the start") { Kept.drop(this@HomeActivity, p.game); App.inOrder(this@HomeActivity, p, first); leave(this) { App.play(this@HomeActivity, first.key, order = true) } }
            for (b in listOfNotNull(go, over)) { b.minWidth = Ui.dp(context, 150); if (b !== go) Ui.paint(b, Ui.card) }
            below(Ui.spread(context, LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                below(Ui.text(context, next.name, 17f, Ui.accent, true), 0)
                below(Ui.text(context, if (kept != null) "Saved in the middle of the level." else if (next == first) "All levels of the game, one after the other." else "The next one, where you left off.", 14f, Ui.dim), 0)
            }, *listOfNotNull(over, go).toTypedArray()), 0)
            val own = p.acts.flatMap(p::runners).distinct()
            if (runner !in own) below(Ui.text(context, "${App.list(own.map { it.label }, "or")} plays here. ${runner.label} is not in this game.", 14f, Ui.dim), 4)
        }, 8)
        listZones(p, cleared, out)
        levels.below(Ui.slab(this) { below(Ui.text(context, "Clear a level to open it here, and the next one too. Random level leaves out the ones with a \u2713 until you have done them all.", 14f, Ui.dim), 0) }, 8)
    }

    private fun count(acts: List<Act>, cleared: Set<String>, size: Float) = acts.count { it.key in cleared }.let { n ->
        Ui.text(this, "$n / ${acts.size}", size, Ui.accent, true).apply { contentDescription = "$n of ${acts.size} levels cleared" }
    }

    private fun listZones(p: Profile, cleared: Set<String>, out: Set<String>) {
        val zones = p.acts.groupBy { it.zoneName }.map { (zone, acts) ->
            val color = Color.parseColor(acts.first().color)
            val open = acts.any { open(p, it, cleared) }
            Ui.slab(this, if (open) color else Ui.card) {
                setPadding(Ui.dp(context, 11), Ui.dp(context, 6), Ui.dp(context, 7), Ui.dp(context, 8))
                below(Ui.text(context, zone, 16f, if (open) Ui.ink else LOCKED, true).apply { maxLines = 1 }, 0)
                below(Ui.row(context, *acts.map { act -> levelButton(p, act, if (acts.size == 1) "Play" else act.actName, open(p, act, cleared), act.key in out, color) }.toTypedArray()), 4)
            }
        }
        val across = if (Ui.wide(this)) 3 else 2
        zones.chunked(across).forEach { some ->
            levels.below(Ui.row(this, *(some + List(across - some.size) { Space(this) }).toTypedArray()), 6)
        }
    }

    private fun open(p: Profile, act: Act, cleared: Set<String>) = App.allLevels(this) || p.open(act, cleared)

    private fun levelButton(p: Profile, act: Act, label: String, open: Boolean, out: Boolean, color: Int) = Ui.button(this, if (open && out) "$label ✓" else label) {}.apply {
        textSize = 14f
        setPadding(Ui.dp(context, 4), paddingTop, Ui.dp(context, 6), paddingBottom)
        Ui.paint(this, if (open) color else Ui.card)
        contentDescription = act.name + if (!open) ", locked" else if (out) ", done" else ""
        if (open) return@apply setOnClickListener { leave(this) { App.play(this@HomeActivity, act.key) } }
        setTextColor(LOCKED)
        text = SpannableString("${label.uppercase()}  ").apply {
            val lock = getDrawable(R.drawable.lock)!!.apply { setBounds(0, 0, Ui.dp(this@HomeActivity, 13), Ui.dp(this@HomeActivity, 13)) }
            setSpan(ImageSpan(lock, ImageSpan.ALIGN_BASELINE), length - 1, length, 0)
        }
        isAllCaps = false
        setOnClickListener {
            Fly.no(this)
            Toast.makeText(context, p.before(act).let { it[App.runner(context)] ?: it.values.firstOrNull() }?.let { "Clear ${it.name} to open it." } ?: "Use Play in order to start with ${act.name}.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun makeBackup() = try {
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE, "emerald-garden-$day.zip"), MAKE)
    } catch (_: ActivityNotFoundException) { say("This device has no file picker.") }

    /** Neither a level nor a visit may write to the files while they are copied. */
    private fun atRest() = require(!App.levelRuns(this) && !App.gardenRuns(this) && !App.tinyRuns(this)) { "A level or the garden is still open. Leave it and try again." }

    /** True once the player knows that a restored backup takes the place of what they have. */
    private fun mayReplace(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if ((journal.lastCleared == null && garden.describe() == null) || now - warned < 10_000) return true
        warned = now
        say("This replaces the progress and chao in the app. Tap again to go on.")
        return false
    }

    private fun pick(part: Part) = if (part == Part.BACKUP && !mayReplace()) Unit else try {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, part == Part.GAMES || part == Part.SAVE).putExtra(PART, part.name), PICK + part.ordinal)
    } catch (_: ActivityNotFoundException) { say("This device has no file picker.") }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != RESULT_OK || data == null) return
        val uris = data.clipData?.let { c -> (0 until c.itemCount).map { c.getItemAt(it).uri } } ?: listOfNotNull(data.data)
        val uri = uris.firstOrNull() ?: return
        if (requestCode == MAKE) return work(Part.BACKUP, "Could not write the backup.") {
            atRest()
            val made = Backup.of(this, packageManager.getPackageInfo(packageName, 0).versionName ?: "")
            contentResolver.openOutputStream(uri, "wt")!!.use(made::write)
            check(contentResolver.openInputStream(uri)!!.use { Backup.read(it, cacheDir) } == made)
            backupSays = "Backed up to ${name(uri)} \u2713"
        }
        val part = Part.entries.getOrNull(requestCode - PICK) ?: return
        val discId by lazy { GardenProfile(App.asset(assets, GardenActivity.PROFILE)).discId }
        when (part) {
            Part.GAMES -> work(part, "Could not read that file.") {
                val before = here()
                val added = HashSet<String>()
                // One wrong file must not keep the others out.
                val wrong = uris.mapNotNull { file -> runCatching { contentResolver.openInputStream(file)!!.use { input -> App.add(this, input).mapTo(added) { it.title } } }.exceptionOrNull()?.let {
                    "\"${name(file)}\": ${(it as? IllegalArgumentException)?.message ?: "Could not read that file."}"
                } }
                games = App.games(this)
                // Two cartridges can make a third game.
                val fresh = here().let { now -> lineup.filter { it in now && (it in added || it !in before) } }
                runOnUiThread { shine(fresh) }
                require(wrong.isEmpty()) { wrong.joinToString("\n") }
            }
            // A disc is too big to copy, so keep the right to read it where it is.
            Part.DISC -> work(part, "Could not open that file. Is it on this device, and not only in the cloud?") {
                contentResolver.openInputStream(uri)!!.use { Disc.problem(it, name(uri), discId) }?.let { throw IllegalArgumentException(it) }
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                prefs.edit().putString("disc", uri.toString()).putString("discName", name(uri)).apply()
                games = App.games(this)
                runOnUiThread { shine(listOf(DISC, ONDISC)); readDisc() }
            }
            Part.SAVE -> work(part, "Could not read those files.") {
                val files = uris.map { SaveFile(name(it), readSave(it)) }
                SaveFile.problem(files, discId)?.let { throw IllegalArgumentException(it) }
                garden.import(files)
            }
            Part.BACKUP -> work(part, "Could not read that backup.") {
                atRest()
                contentResolver.openInputStream(uri)!!.use { Backup.read(it, cacheDir) }.restore(this)
                warned = 0
                backupSays = "Restored \u2713" + if (games.isEmpty() || App.disc(this) == null) " Now add your games and disc." else ""
            }
        }
    }

    private fun readSave(uri: Uri): ByteArray = contentResolver.openInputStream(uri)!!.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(65536)
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            out.write(chunk, 0, n)
            require(out.size() <= SaveFile.MAX_SIZE) { "\"${name(uri)}\" is too big to be a save." }
        }
        out.toByteArray()
    }

    private fun name(uri: Uri): String = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "chosen file"

    /** Runs [task] off the main thread, then shows the result, or why it failed, wherever [part] stands. */
    private fun work(part: Part, failed: String, task: () -> Unit) {
        problems -= part
        reading = part
        refresh()
        thread {
            val error = runCatching(task).exceptionOrNull()
            runOnUiThread {
                reading = null
                if (error != null) problems[part] = (error as? IllegalArgumentException)?.message ?: failed
                refresh()
            }
        }
    }

    /** The check marks of [added] light up one after the other, each with a sound. */
    private fun shine(added: List<String>) {
        if (added.isEmpty() || isDestroyed) return
        val bells = chime ?: Chime(this).also { chime = it }
        // The screen comes back from the file picker first, and the sound loads.
        val first = android.os.SystemClock.uptimeMillis() + SHINE_WAIT
        added.forEachIndexed { i, name ->
            shining[name] = first + i * SHINE_NEXT
            heading.postDelayed({ if (chime === bells) bells.play(i) }, SHINE_WAIT + i * SHINE_NEXT)
        }
        shineEnd = first + (added.size - 1) * SHINE_NEXT + ShineSpan.LENGTH
        heading.removeCallbacks(shineTurn)
        heading.postOnAnimation(shineTurn)
    }

    /** Not an animator, because that does nothing where animations are off, and this one tells the player something. */
    private val shineTurn = object : Runnable {
        override fun run() {
            if (isDestroyed) return
            if (android.os.SystemClock.uptimeMillis() > shineEnd) { shining.clear(); refresh(); return }
            sonicList.again(); cards.forEach { it.invalidate() }; discText.invalidate(); setup.again()
            heading.postOnAnimation(this)
        }
    }

    /** The check mark behind [name], which lights up if that was just added. */
    private fun mark(name: String) = SpannableString(" \u2713").apply { shining[name]?.let { setSpan(ShineSpan(it), 1, 2, 0) } }

    private fun refresh() {
        // If the last visit ended in a crash, find out now whether its items arrived.
        if (journal.visiting && !App.gardenRuns(this)) journal.visitEnded(garden.mark())
        val disc = App.disc(this)
        val acts = acts
        val ready = acts.isNotEmpty()
        val missing = "Add your Sonic games to play."
        val runner = App.runner(this)
        val pool = Runner.acts(games.map { it.profile }, runner)
        // As the only one there is, Sonic goes without saying.
        val whom = if (Runner.entries.count(::has) > 1 && pool.any { a -> games.any { a in it.profile.acts && runner in it.profile.runners(a) } }) " for ${runner.label}" else ""
        val waiting = journal.pending.size
        val special = journal.special.size
        tally.show(journal.emblems, journal.ringTotal)
        val rings = journal.rings
        val firstDone = journal.lastCleared != null
        play.show(if (firstDone || !ready) "Random level" else "Play", when {
            !ready -> missing
            !firstDone -> "Your first level is ${games.first().profile.firstAct.name}."
            else -> when (val left = LevelPicker.left(pool, journal.knockedOut).size) {
                0 -> "You did them all$whom. The list starts over."
                1 -> "One level left on the list$whom."
                else -> "One of the $left levels left$whom."
            }
        }, ready)
        val cleared = journal.cleared
        pick.show("Level select", if (!ready) missing else "${acts.count { it.key in cleared }} of ${acts.size} levels cleared.", ready)
        visit.show("Chao Garden", when {
            disc == null -> "Add your SA2B disc to visit."
            waiting == 0 && rings <= 0 && special == 0 -> "Nothing to bring. Just hang out."
            else -> "${App.haul(waiting, rings, special)}."
        }, disc != null)
        tiny.show("Tiny Chao Garden", if (hasTiny()) "The one on Sonic Advance." else "Add Sonic Advance to visit.", hasTiny())
        val out = journal.knockedOut
        val show = listOf(games, cleared, out, App.allLevels(this), runner, open?.let { App.inOrder(this, it.profile).key }.orEmpty(), open?.let { Kept.peek(this, it)?.toString() }.orEmpty())
        if (listed != show) { listed = show; open = games.firstOrNull { it.profile.game == open?.profile?.game }; listLevels(cleared, out) }
        showShelf(cleared)
        val states = mapOf(
            Part.GAMES to state(Part.GAMES, games.any { !it.profile.onSa2b }, gameList(), gameList().toString().lines().joinToString("\n") { if (it in missingGames()) "$it, not added yet" else it }),
            Part.DISC to state(Part.DISC, disc != null, if (disc != null) android.text.TextUtils.concat(prefs.getString("discName", ""), mark(DISC), if (reads) "\nReading its item icons" else DiscIcons.problem(this)?.let { "\nThe app keeps some of its own icons: $it." } ?: if (DiscIcons.ready) "\nAnimals, chaos drives and characters show the icons from this disc." else "") else "None yet. Use your own USA GameCube copy, as .iso, .gcm, .rvz, .gcz or .ciso."),
            Part.SAVE to state(Part.SAVE, garden.describe() != null, garden.describe()?.lines()?.let { (if (it.size == 1) it[0] else "${it.size} save files") + " \u2713" }
            ?: "None yet. ${Platform.SAVES} The app works on copies."),
            Part.BACKUP to state(Part.BACKUP, backupSays != null, backupSays ?: "Your chao, progress and settings in one file, for a new device or a new version of the app. Your games and disc are not in it."),
        )
        for ((part, view) in listOf(Part.GAMES to sonicList.note, Part.DISC to discText, Part.SAVE to saveText, Part.BACKUP to backupText)) states.getValue(part).let {
            view.text = if (part == Part.GAMES && !it.busy && !it.wrong) gamesNote() else Ui.checks(it.text)
            view.setTextColor(if (it.wrong) Ui.warn else Ui.dim)
            // Yellow asks for files, green has them.
            slabs.getValue(part).background = Slab(this, Ui.background, if (it.ready) Ui.safe else Ui.accent, shadow = false)
        }
        sonicList.show(here().let { now -> files.map { GameLine(if (it in now) android.text.TextUtils.concat(it, mark(it)) else it, it in now) } }, MISSING)
        setup.show(states, SecondScreen.wide(this).let { ShapeState(it, App.wide(this) ?: it) }, App.touch(this), covers.count() > 0)
        artText.text = covers.linked?.let { "Linked with ${it.label}. ${covers.count()} of ${GameInfo.entries.size} games have their official box art." } ?: "Puts the official box art on your game cards. Link a free account of your own, and the app gets the art from there."
        pixels.forEach { (on, view) -> Ui.pick(view, on == App.sharp(this)) }
        touches.forEach { (on, view) -> Ui.choose(view, on == App.touch(this)) }
        stage.show()
        pictures.forEach { (wide, view) -> Ui.pick(view, wide == App.wide(this)) }
        screens.forEach { (how, view) -> Ui.pick(view, how == App.screens(this)) }
        val two = SecondScreen.find(this) != null
        screensText.text = if (Platform.COMPUTER) "Automatic follows the shape of the window. F11 switches to full screen. 120 is for the Sonic games. The Chao Garden stays at 60." else "This device has ${if (two) "two screens" else "one screen"}." + (if (App.screens(this) == "dual" && !two) " The app uses a second one as soon as there is one." else "") +
            " 120 is for the Sonic games. The Chao Garden stays at 60."
        rates.forEach { (rate, view) -> Ui.pick(view, rate == App.rate(this)) }
        unlocks.forEach { (on, view) -> Ui.choose(view, on == App.allLevels(this)) }
        focuses.forEach { (trait, view) -> Ui.choose(view, trait == App.focus(this)) }
        val fresh = newer?.let { "Version ${it.version} is out." }
        settings.show("Settings", fresh?.let { "$it Get it under About." } ?: "Your games, graphics, controls and more.", true)
        val have = listOfNotNull(if (ready) "${here().size} of ${lineup.size} games" else null, if (disc != null) "SA2B" else null)
        val asks = if (!ready) "Add your Sonic games" else if (disc == null) "Add your SA2B disc" else null
        for ((to, says) in listOf(Page.GAMES to (asks ?: have.joinToString(", ")), Page.GENERAL to "Music, cheats, game art",
            Page.GRAPHICS to if (Platform.COMPUTER) "Picture, FPS" else "Screens, picture, FPS",
            Page.INPUT to if (Platform.COMPUTER) "Keyboard, controller" else "Touch controls ${if (App.touch(this)) "on" else "off"}", Page.HELP to "Guide, bug report", Page.ABOUT to (fresh ?: "Version ${Updates.installed(this)}"))) buckets.getValue(to).show(says)
        if (page == Page.HOME) backdrop.turnTo(runner.color)
        emblem.turnTo(runner.color)
        runners.forEach { (who, view) ->
            // Each in the character's own color. The chosen one has the color of the background, so a yellow edge shows it too.
            // A small screen has no room for the check mark.
            val room = resources.displayMetrics.run { widthPixels / density } >= 600
            Ui.paint(view, if (who == runner) who.color else Ui.mix(who.color, Ui.background, 0.28f), if (who == runner) Ui.accent else 0)
            if (!room) { view.textSize = 12f; view.setPadding(Ui.dp(this, 7), view.paddingTop, Ui.dp(this, 5), view.paddingBottom) }
            view.text = who.label + if (who == runner && room) " \u2713" else ""
            view.alpha = if (games.isEmpty() || has(who)) 1f else 0.45f
            view.contentDescription = "Play as ${who.label}" + if (who == runner) ", chosen" else ""
        }
        tunes.forEach { (on, view) -> Ui.choose(view, on == prefs.getBoolean("music", true)) }
        shareGarden.visibility = if (Report.last(this, Report.GARDEN) != null) View.VISIBLE else View.GONE
        shareSonic.visibility = if (Report.last(this, Report.SONIC) != null) View.VISIBLE else View.GONE
        shareBox.visibility = if (Report.latest(this) != null) View.VISIBLE else View.GONE
    }

    /** The games the app can play that are not here, by their full names. */
    private fun missingGames() = files - here()

    /** The titles that are here, with the game that another one has in it. */
    private fun here() = games.flatMap { listOfNotNull(it.profile.title, parts[it.profile.title]) }.toSet()

    /** The whole that is still missing something, when only its part is here. */
    private fun unfinished() = here().let { now -> parts.entries.firstOrNull { (whole, part) -> part in now && whole !in now }?.key }

    /** What to know about the list of games. */
    private fun gamesNote() = unfinished()?.let { "Add Sonic 3 to get $it." }
        ?: if (missingGames().isEmpty()) "" else "Use your own copies. Sonic Advance and Sonic CD: USA only."

    /** Every game the app can play. The ones that are not here yet are gray. */
    private fun gameList(): CharSequence = android.text.SpannableStringBuilder().apply {
        val now = here()
        for (title in files) {
            append(title, ForegroundColorSpan(if (title in now) Ui.ink else MISSING), 0)
            if (title in now) append(mark(title))
            if (title in now && unfinished()?.let(parts::get) == title) append("  Add Sonic 3 to get ${unfinished()}.")
            append("\n")
        }
        delete(length - 1, length)
    }

    private fun state(part: Part, ready: Boolean, text: CharSequence, said: String? = null) = when {
        reading == part -> PartState("Reading", ready, busy = true)
        part in problems -> PartState(problems.getValue(part), ready, wrong = true)
        else -> PartState(text, ready, said = said)
    }

    private fun whole(report: String): String? = Report.last(this, report)?.let { if (report == Report.SONIC) it + Crash.describe(this) + Crash.earlier(this, it) else it }
    private fun share(report: String) { whole(report)?.let { Report.share(this, it) } }
    private fun copy(text: String) = getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Emerald Garden report", text))
    private fun copyReport() {
        val last = Report.latest(this)?.let(::whole) ?: return say("There is no report yet. Play a level or visit the garden first.")
        copy(last)
        say("The report of your last ${if (Report.latest(this) == Report.SONIC) "level" else "garden visit"} is copied. Paste it wherever you like.")
    }

    private companion object {
        val TEAL = Color.rgb(14, 146, 160)
        /** Clearly darker than the other texts, and still easy to read. */
        /** The game on the disc of the garden. */
        private const val ONDISC = "Sonic Adventure 2"
        val MISSING = Color.rgb(112, 115, 142)
        val LOCKED = Color.rgb(169, 172, 196)
        const val DISC = "disc"
        const val SHINE_WAIT = 450L
        const val SHINE_NEXT = 320L
        const val PICK = 1
        const val MAKE = 50
    }
}
