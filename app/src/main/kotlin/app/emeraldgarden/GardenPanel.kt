package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import app.emeraldgarden.Ui.below
import app.emeraldgarden.haul.Item

/** What the second screen shows during a garden visit. [food] is what the chao can still take, or what the player is [bringing] and has not dropped yet. [items] says what came in, for the log. [chao] is null until it was read. */
class GardenStatus(
    val phase: GardenPhase, val fps: Float, val speed: Float, val food: List<Item>, val bringing: Boolean, val chao: ChaoList?,
    val items: String, val rings: Int, val saving: Boolean, val saved: Boolean, val onDisk: Boolean, val problem: String?, val events: List<String>,
    /** The game is on its way to the garden and must not be disturbed. */
    val loading: Boolean = false,
)

/** Whose stats, words and menus show over the garden: the app's own, those of the GameCube game, or none at all. */
enum class Overlay(val title: String) {
    APP("New"), GAME("GameCube"), OFF("Off");
    companion object { fun of(name: String?) = entries.firstOrNull { it.name == name } ?: APP }
}

interface GardenActions {
    /** Saves if there is something to save, and goes to the home screen. */
    fun quit()
    /** Null when there is only one screen. */
    val swapScreens: (() -> Unit)?
    /** Puts the panel away. Null when it has its own screen. */
    val resume: (() -> Unit)? get() = null
    fun shareResults()
    /** There are buttons on the glass, over the game. */
    var touch: Boolean
        get() = false
        set(_) = Unit
    /** Gives chao [id] the name [name]. */
    fun rename(id: String, name: String)
    /** The answer comes to [GardenPanel.cared]. */
    fun care(care: Care)
    /** Takes the animal parts off chao [id], or off all when it is empty. The answer comes like that of [care]. */
    fun undress(id: String) = Unit
    /** The trait that the drops in the levels are for, or null for all, and the ones there are. */
    var dropsFor: String?
        get() = null
        set(_) = Unit
    val traits: List<String> get() = emptyList()
    /** What lies over the garden. */
    var overlay: Overlay
        get() = Overlay.APP
        set(_) = Unit
    /** How many times as fast children grow up. */
    val growth: Int
    fun grow(times: Int)
    /** The number of the chosen song, or null for the garden's own music. */
    val song: Int?
    fun play(song: Int?)
    val graphics: GardenGraphics
    /** Draws the garden like this from now on. */
    fun draw(graphics: GardenGraphics)
    /** Who is in the garden now, and who comes next time. */
    val hero: Hero
    val chosenHero: Hero
    fun choose(hero: Hero)
    /** Saves, and comes back as [chosenHero]. */
    fun changeNow()
    /** The way to the tiny garden that runs beside this one. Without Sonic Advance it is closed and says so. */
    val tiny: TinyDoor? get() = null
}

/** The second screen during a garden visit: a chao's stats, what the player brings, and the ways out. */
@SuppressLint("ViewConstructor")
class GardenPanel(context: Context, private val emblems: Int, private val actions: GardenActions) : FrameLayout(context), Menu {
    private val steering = Steering(this)
    private val resume = actions.resume?.let { Ui.button(context, "Resume", true, it) }
    private val tally = Tally(context)
    private val phase = Ui.text(context, "Getting Dolphin ready", 18f, Ui.accent, true)
    private val problem = Ui.text(context, "", 14f, Ui.warn).apply { visibility = GONE }
    private val chao = ChaoCard(context) { naming.open(it); turn(naming) }
    private val row = ItemRow(context)
    private val rowSays = Ui.text(context, "", 14f, Ui.dim, true)
    private val items = Ui.text(context, "", 14f, Ui.ink)
    private val quit = Ui.button(context, "Quit", actions.resume == null) { actions.quit() }
    private val more = Ui.button(context, "Settings") { turn(settings) }
    private val tiny = actions.tiny?.let { door -> TinyPanel.button(context) { door.closed?.let { tell -> android.widget.Toast.makeText(context, tell, android.widget.Toast.LENGTH_LONG).show() } ?: turn(tinyPage) } }
    private val tinyPanel = TinyPanel(context, true, TINY, "Back") { turn(visit) }
    private val touch = Ui.button(context, "") { actions.touch = !actions.touch; showTouch() }
    private val overlays = Overlay.entries.map { o -> o to Ui.button(context, o.title) { actions.overlay = o; showTouch() } }
    private val speed = Ui.text(context, "", 18f, Ui.ink, true)
    private val saved = Ui.text(context, "", 16f, Ui.dim)
    private val events = Ui.text(context, "", 13f, Ui.dim).apply { typeface = Typeface.MONOSPACE }
    // It stands still, so the garden has the whole device.
    private val backdrop = Backdrop(context, actions.chosenHero.color, moves = false).also { addView(it) }
    private val visit = page()
    private val details = page()
    private val naming: NamePage = NamePage(context, actions::rename) { turn(visit) }.also(::fit)
    private val settings = page()
    private val chaoPage: ChaoPage = ChaoPage(context, actions) { turn(settings) }.also(::fit)
    private val jukebox: JukeboxPage = JukeboxPage(context, actions::play) { turn(settings) }.also(::fit)
    private val heroes: HeroPage = HeroPage(context, ::choose, actions::changeNow) { turn(settings) }.also(::fit)
    private val graphics: GraphicsPage = GraphicsPage(context, actions::draw) { turn(settings) }.also(::fit)
    private val tinyPage = page().apply { val pad = Ui.dp(context, 8); setPadding(pad, pad, pad, pad); addView(tinyPanel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)) }
    private var linked = false
    private val wipe = Wipe(context).also { addView(it) }
    private val head = Ui.slab(context, Ui.red) { below(Ui.spread(context, phase, tally), 0); below(problem, 2) }

    private var news: View = visit
    /** Nothing here can be pressed while the garden loads. Back on the device still leaves. */
    private var locked = false

    init {
        // The game has the buttons while the panel has its own screen.
        if (resume == null) descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        val gap = Ui.dp(context, 8)
        val news = Ui.slab(context, Ui.accent) {
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(rowSays)
                addView(row, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = gap })
            })
        }.also { this.news = it }
        visit.apply {
            below(head, 0)
            addView(chao, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = gap })
            below(news, 8)
            addView(LinearLayout(context).apply {
                // Words of different sizes would push the buttons up and down.
                isBaselineAligned = false
                val buttons = listOfNotNull(quit to 1.45f, if (resume == null) tiny?.let { it to 1.65f } else null, more to if (resume == null && tiny != null) 1.1f else 1.2f, resume?.let { it to 1.2f })
                buttons.forEachIndexed { i, (view, weight) ->
                    addView(view, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight).apply { if (i > 0) marginStart = gap })
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = gap })
            if (actions.resume != null) below(SelectHint(context), 3)
        }
        settings.apply {
            below(Ui.slab(context, Ui.red) { below(Ui.spread(context, Ui.text(context, "Settings", 26f, Ui.accent, true), Ui.button(context, "Visit details") { turn(details) }.also { Ui.paint(it, Ui.card) }), 0) }, 0)
            listOfNotNull(
                Ui.button(context, "Graphics") { graphics.show(actions.graphics); turn(graphics) }, if (resume != null) tiny else null,
                Ui.button(context, "Character") { heroes.show(actions.hero, actions.chosenHero); turn(heroes) }, Ui.button(context, "Jukebox") { jukebox.show(actions.song); turn(jukebox) },
                Ui.button(context, "Chao settings") { chaoPage.show(chao.current); chaoPage.tell(null); turn(chaoPage) }, if (Platform.COMPUTER) null else touch,
                actions.swapScreens?.let { Ui.button(context, "Swap screens", onClick = it) },
            ).chunked(2).forEach { below(Ui.row(context, *it.toTypedArray()), 10) }
            below(Ui.slab(context, Ui.accent) { below(Ui.setting(context, if (resume == null) "Top screen" else "Garden UI", overlays.map { it.second }), 0) }, 10)
            addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            below(Ui.button(context, "Back to the garden", true) { turn(visit) }, 10)
            below(SelectHint(context), 3)
        }
        details.apply {
            below(Ui.slab(context, Ui.red) { below(speed, 0); below(saved, 2) }, 0)
            addView(Ui.slab(context) { addView(Scroller(context).apply { addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; below(items, 0); below(events, 8) }) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = gap })
            below(Ui.row(context, Ui.button(context, "Back", true) { turn(settings) }, Ui.button(context, "Share results", onClick = actions::shareResults)), 8)
        }
        show(visit)
        lock(true)
        showTouch()
    }

    private fun showTouch() {
        touch.text = if (actions.touch) "Touch controls: on" else "Touch controls: off"
        Ui.choose(touch, actions.touch)
        overlays.forEach { (o, view) -> Ui.pick(view, o == actions.overlay) }
    }

    private fun lock(on: Boolean) {
        locked = on
        for (button in listOfNotNull(quit, more, tiny)) { button.isEnabled = !on; button.alpha = if (on) 0.4f else 1f }
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) letGo()
        return locked || super.onInterceptTouchEvent(event)
    }
    @SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(event: MotionEvent) = locked || super.onTouchEvent(event)

    private fun page() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; fit(this) }

    private fun fit(page: View) {
        val pad = Ui.dp(context, 14)
        page.setPadding(pad, pad, pad, pad)
        addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /** From the visit to the settings, and from any page back to it. Not while the garden loads. */
    override fun flipOptions() { if (!locked) turn(if (visit.visibility == VISIBLE) settings else visit) }

    /** Changes the page behind the bands. */
    private fun turn(page: View): Unit = wipe.over { show(page); if (page === visit) Fly.into(listOf(head, chao, news)) }

    private val pages get() = listOf(visit, details, naming, settings, chaoPage, jukebox, heroes, graphics, tinyPage)
    private fun show(page: View) {
        pages.firstOrNull { it.visibility == VISIBLE && it !== page }?.let(steering::leave)
        for (p in pages) p.visibility = if (p === page) View.VISIBLE else View.GONE
        if (page === tinyPage) actions.tiny?.open(listOf(tinyPanel.view)) else actions.tiny?.close()
        arrive(page)
    }
    private fun arrive(page: View) {
        // The tiny garden takes the buttons itself.
        if (page === tinyPage && resume == null) findFocus()?.clearFocus() else steering.arrive(page, if (page === visit) resume ?: more else null)
    }

    /** On its own screen: the D-pad has something selected here, so A and B are for this panel too. */
    val steered get() = resume == null && steering.on

    /** The D-pad was pressed, toward [way]. The first time it only shows where it is. */
    fun move(way: Int) {
        if (locked || wipe.busy) return
        val page = pages.firstOrNull { it.visibility == VISIBLE } ?: return
        if (steered) { if (!inTiny) steering.move(page, way); return }
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        steering.on = true
        steering.forget()
        arrive(page)
    }

    /** A while [steered]. */
    fun choose() { if (!locked && !wipe.busy) findFocus()?.performClick() }

    /** The game has all buttons again. */
    fun letGo() {
        if (!steered) return
        steering.on = false
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        findFocus()?.clearFocus()
    }

    override fun opened() {
        steering.on = SelectHint.controller()
        steering.forget()
        show(visit)
    }

    override fun steer() {
        steering.on = true
        pages.firstOrNull { it.visibility == VISIBLE }?.let(::arrive)
    }

    override fun back(): Boolean {
        if (visit.visibility == VISIBLE) return false
        turn(if (settings.visibility == VISIBLE || naming.visibility == VISIBLE || inTiny) visit else settings)
        return true
    }

    /** The chao as they are now. While one takes something this comes many times a second. */
    fun watch(news: ChaoList) { chao.hero = actions.hero; chao.show(news) }

    private fun choose(hero: Hero) {
        actions.choose(hero)
        backdrop.turnTo(hero.color)
    }

    val inTiny get() = tinyPage.visibility == VISIBLE
    /** The garden's machine reaches the tiny garden, or lets go of it. On its own screen the panel turns to it by itself. */
    fun link(on: Boolean) {
        if (on == linked) return
        linked = on
        tinyPanel.tell(if (on) "Connected. Pick what to send or take in the big garden." else null)
        if (on && resume == null && !locked && visit.visibility == VISIBLE) turn(tinyPage)
    }

    /** The player chose "Save & Exit" in the tiny garden. */
    fun leaveTiny() { if (inTiny) turn(visit) }

    /** What came of [GardenActions.care]. */
    fun cared(text: String, good: Boolean) = chaoPage.tell(text, good)

    fun show(s: GardenStatus) {
        tally.show(emblems, s.rings)
        val here = s.phase == GardenPhase.CHAO_WORLD
        phase.text = if (s.saving) "Saving your garden" else s.phase.text
        quit.text = if (s.saving) "Saving" else if (here) "Save and quit" else "Quit"
        lock(s.loading)
        if (s.saving) { quit.isEnabled = false; quit.alpha = 0.4f }
        problem.text = s.problem
        problem.visibility = if (s.problem != null) VISIBLE else GONE
        s.chao?.let(::watch)
        row.show(s.food)
        rowSays.text = if (s.bringing) "Bringing" else "Not used yet"
        items.text = s.items
        items.visibility = if (s.items.isEmpty()) GONE else VISIBLE
        news.visibility = if (s.food.isEmpty()) GONE else VISIBLE
        speed.text = "%.0f fps, %.0f%% speed".format(s.fps, s.speed)
        val pace = if (here && s.speed < 97) Ui.warn else Ui.ink
        speed.setTextColor(pace)
        graphics.speed(if (here) "%.0f%% speed".format(s.speed) else "", pace)
        saved.text = when {
            s.onDisk -> "The garden was saved."
            s.saved -> "Saving your garden"
            here -> "Not saved yet"
            else -> ""
        }
        events.text = s.events.takeLast(60).reversed().joinToString("\n")
    }

    private companion object {
        const val TINY = "To move a chao, stand on the Chao machine in the big garden's lobby."
    }
}
