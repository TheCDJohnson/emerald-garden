package app.emeraldgarden

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.emeraldgarden.haul.Haul
import app.emeraldgarden.haul.HaulConfig
import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.ItemType
import app.emeraldgarden.haul.Slot
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws the app's screens at the size of the Thor's two screens and of a 4:3 one, and checks that every word fits and
 * every button is large enough for a finger. The pictures are in app/build/screens. Densities are the usual ones for these sizes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreensTest {
    private class Size(val name: String, val width: Int, val height: Int, val density: Float)
    private val bottom = Size("bottom", 1240, 1080, 2.625f)
    private val sizes = listOf(bottom, Size("4x3", 1280, 960, 2.0f), Size("16x9", 1920, 1080, 2.25f))
    private val config = HaulConfig(File("../config/haul.json").readText())
    private val profile = Profile(File("../profiles/sonic2-genesis-rev00.json").readText())

    @org.junit.Before fun aController() { SelectHint.controller = { true } }

    private fun screen(size: Size, name: String, settle: Boolean = true, make: (Activity) -> View) {
        RuntimeEnvironment.setQualifiers("w${(size.width / size.density).toInt()}dp-h${(size.height / size.density).toInt()}dp-${(size.density * 160).toInt()}dpi")
        val host = Robolectric.buildActivity(Activity::class.java).setup().get()
        check(host, size, name, make(host), settle)
    }

    private fun check(host: Activity, size: Size, name: String, view: View, settle: Boolean = true) {
        if (view.parent == null) host.setContentView(view)
        // Lets everything finish flying in.
        if (settle) org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1500))
        val exact = { v: Int -> View.MeasureSpec.makeMeasureSpec(v, View.MeasureSpec.EXACTLY) }
        view.measure(exact(size.width), exact(size.height))
        view.layout(0, 0, size.width, size.height)
        val picture = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(picture))
        File("build/screens").mkdirs()
        File("build/screens/$name-${size.name}.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 90, it) }
        val problems = ArrayList<String>()
        inspect(view, size, problems)
        assertEquals("$name on ${size.name}", emptyList<String>(), problems)
    }

    private fun inspect(v: View, size: Size, problems: MutableList<String>) {
        if (v.visibility != View.VISIBLE) return
        val what = (v as? TextView)?.text ?: v.contentDescription ?: v.javaClass.simpleName
        val at = IntArray(2).also(v::getLocationInWindow)
        if (v.hasOnClickListeners() && v.resources.displayMetrics.density.let { v.height < 47 * it || v.width < 47 * it || it < size.density * 0.7f }) problems += "too small to tap: $what ${v.width}x${v.height}"
        // Everything to press leans, and Android adds no upright box when a gamepad selects it.
        if (v.hasOnClickListeners() && (v.background !is Slab && v !is GameCard || v.defaultFocusHighlightEnabled)) problems += "does not lean: $what"
        if (v.hasOnClickListeners() && generateSequence(v.parent) { it.parent }.none { it is android.widget.ScrollView || it is CardRow } &&
            (at[0] < 0 || at[1] < 0 || at[0] + v.width > size.width || at[1] + v.height > size.height)) problems += "off the screen: $what"
        if (v is TextView && v.hasOnClickListeners() && (0 until (v.layout?.lineCount ?: 1) - 1).any { v.text[v.layout.getLineEnd(it) - 1] != ' ' }) problems += "splits a word: $what"
        if (v is TextView && v.text.isNotEmpty()) {
            val l = v.layout
            if (l == null || l.height > v.height - v.paddingTop - v.paddingBottom + 1) problems += "cut off: $what"
            else if ((0 until l.lineCount).any { l.getLineMax(it) > l.width + 1 }) problems += "too wide: $what"
        }
        // The games lie in a row that goes on to the side.
        if ((at[0] < 0 || at[0] + v.width > size.width) && generateSequence(v.parent) { it.parent }.none { it is CardRow }) problems += "past the edge: $what"
        if (v is ViewGroup) for (i in 0 until v.childCount) inspect(v.getChildAt(i), size, problems)
    }

    private val actions = object : LevelActions {
        override var invincible = true
        override fun lockItem(slot: Int) = Unit
        override fun reroll() = Unit
        override val canReroll = true
        override val playing = true
        override var showRate = true
        override var fast = true
        override var sharp = true
        override var stage = Stage(on = true)
        override val swapScreens = {}
        override fun home() = Unit
    }

    /** Stands in for the player's cartridge. The colors are made up. */
    private class TinyStand(override val closed: String? = null) : TinyDoor {
        override fun open(views: List<TinyView>) = views.forEach { it.show(picture()) }
        override fun close() = Unit
        companion object {
            fun picture(): Bitmap = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888).also { b ->
                for (y in 0 until 160) for (x in 0 until 240) b.setPixel(x, y, if ((x / 16 + y / 16) % 2 == 0) 0xFF70C848.toInt() else 0xFF88D860.toInt())
            }
        }
    }

    @Test fun tinyGarden() = sizes.forEach { size ->
        val inside = { c: Activity, one: Boolean -> GardenPanel(c, 250, object : GardenActions by Doors() { override val tiny = TinyStand(); override val resume: (() -> Unit)? = if (one) { {} } else null; override val swapScreens: (() -> Unit)? = if (one) null else { {} } }).apply {
            show(garden(GardenPhase.CHAO_WORLD, slots().map(Slot::item), ChaoList(listOf(chao("a", "Momo", 1000)), "a", area = 1), "")) } }
        screen(size, "tiny-garden-button") { c -> inside(c, false) }
        screen(size, "tiny-garden") { c -> inside(c, false).apply { press(this, "Tiny garden") } }
        screen(size, "tiny-garden-linked") { c -> inside(c, false).apply {
            link(true); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); assertTrue("turns to it by itself", inTiny)
            link(false); link(true); assertTrue(inTiny) } }
        screen(size, "tiny-garden-left") { c -> inside(c, false).apply { press(this, "Tiny garden"); assertTrue(inTiny); leaveTiny(); assertFalse("save and exit closes it", inTiny) } }
        screen(size, "tiny-garden-one") { c -> inside(c, true).apply { link(true); assertFalse(inTiny); press(this, "Settings") } }
        // From the main menu: the garden fills the first screen, and the page the second one. On one screen both are side by side.
        for ((part, buttons) in listOf(TinyPart.SCENE to false, TinyPart.WHOLE to true)) screen(size, "tiny-fills-${part.name.lowercase()}") { c -> TinyView(c, buttons, part).apply {
            val s = part.size(size.width, size.height, false)
            show(Bitmap.createScaledBitmap(TinyStand.picture(), s.w, s.h, false), TinySpot(1 shl 24 or (256 shl 8))) } }
        screen(size, "tiny-page") { c -> TinyPage(c) {}.apply { val s = TinyPart.PAGE.size(size.width, size.height, false)
            view.show(Bitmap.createBitmap(s.w, s.h, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(247, 239, 189)) }, TinySpot(1 shl 24)) } }
        screen(size, "tiny-opening") { c -> TinyView(c, true, TinyPart.WHOLE).apply { say("The save of the tiny garden is still in use, or this device is full. Try again.") } }
    }

    /** What a chao takes shows in green and dark red squares, on the bottom screen and over the game. */
    @Test fun feeding() = sizes.forEach { size ->
        val before = chao("a", "Momo", 1000).let { it.copy(stats = it.stats.mapValues { (_, v) -> v.copy(level = 4, progress = 42) }) }
        val after = before.copy(stats = before.stats.mapValues { (stat, v) -> when (stat) { ChaoStat.SWIM -> v.copy(progress = 78, points = v.points + 36); ChaoStat.RUN -> v.copy(progress = 15, points = v.points - 27); else -> v } })
        val list = { one: Chao -> ChaoList(listOf(one), "a", area = 1) }
        screen(size, "feeding-panel") { c -> GardenPanel(c, 250, Doors()).apply { show(garden(GardenPhase.CHAO_WORLD, emptyList(), list(before), "")); watch(list(after)) } }
        screen(size, "feeding-card") { c -> HeldCards(c).run { wear(Hero.SHADOW); show(list(before), true); show(list(after), true); android.widget.FrameLayout(c).apply { addView(stats, android.widget.FrameLayout.LayoutParams(size.height * 196 / 244, size.height)) } } }
    }

    private fun slots() = (config.animals.take(4).map { Item(ItemType.ANIMAL, it) } + config.crystals.map { Item(ItemType.CRYSTAL, it) } + Item(ItemType.ANIMAL, "peacock") + Item(ItemType.ANIMAL, "unicorn"))
        .mapIndexed { i, item -> Slot(item, i < 5, i == 1 || i == 6, i + 1) }

    private fun level(slots: List<Slot>, phase: LevelPhase = LevelPhase.PLAYING) = LevelStatus(
        phase, profile.acts.first { it.name == "Chemical Plant Act 1" }, 1, 48, 152, 3, 0.62f, 2, slots, 12,
        Timing(0, 16.7, 0.0, 0.0, 0.0, 0, 0.0, 0), emptyList(),
    )

    /** Large ones, and below them the size they have in a level's slots. */
    @Test fun animals() {
        val all = config.animals + config.rareAnimals
        assertEquals(all.map { "animal:$it" }.toSet(), Sprite.names.filter { it.startsWith("animal:") }.toSet())
        val picture = Bitmap.createBitmap(1250, 1400, Bitmap.Config.ARGB_8888)
        val c = Canvas(picture).apply { drawColor(Ui.card) }
        all.forEachIndexed { i, name ->
            ItemArt.draw(c, Item(ItemType.ANIMAL, name), 125f + i % 5 * 250, 125f + i / 5 * 250, 230f)
            ItemArt.draw(c, Item(ItemType.ANIMAL, name), 40f + i * 58, 1320f, 54f)
            if (name in config.rareAnimals) ItemArt.twinkle(c, 125f + i % 5 * 250, 125f + i / 5 * 250, 230f, 300L)
        }
        File("build/screens").mkdirs()
        File("build/screens/animals.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    /** The crystals and everything the machine can give. */
    @Test fun items() {
        val all = config.crystals.map { Item(ItemType.CRYSTAL, it) } + config.special.all
        assertEquals(emptyList<Item>(), all.filterNot(ItemArt::knows))
        for (name in Picture.names) assertNotNull(name, Picture.of(name))
        for (name in Sprite.names) assertNotNull(name, Sprite.of(name))
        val picture = Bitmap.createBitmap(1500, 1300, Bitmap.Config.ARGB_8888)
        val c = Canvas(picture).apply { drawColor(Ui.card) }
        all.forEachIndexed { i, item -> ItemArt.draw(c, item, 75f + i % 10 * 150, 75f + i / 10 * 150, 128f) }
        all.forEachIndexed { i, item -> ItemArt.draw(c, item, 32f + i % 25 * 60, 1085f + i / 25 * 70, 52f) }
        File("build/screens/items.png").apply { parentFile.mkdirs() }.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun level() = sizes.forEach { size ->
        screen(size, "level") { c -> LevelPanel(c, config.slots, actions).apply { tally(250, 99_999); show(level(slots())) } }
        screen(size, "level-few") { c -> LevelPanel(c, config.slots, actions).apply { tally(3, 120); show(level(slots().take(3))) } }
    }

    @Test fun afterALevel() = sizes.forEach { size ->
        var panel: LevelPanel? = null
        screen(size, "end") { c ->
            LevelPanel(c, config.slots, actions).apply {
                tally(250, 99_999)
                show(level(slots(), LevelPhase.CLEARED))
                val prize = Item(ItemType.EGG, "shiny sky blue egg")
                end(EndPage("Chemical Plant Act 1 cleared", "You got 10 items and 152 rings, and an emblem for clearing it. With the levels before: 20 items and 1,304 rings.",
                    listOf("Go to the Chao Garden" to {}, "Next level" to {}, "Home screen" to {}), countdown = true, reel = Reel.of(prize, config.special, 0)))
                countdown(0.4f, 6)
                panel = this
            }
        }
        // The machine has stopped and says what it gave.
        repeat(3) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(4))
            check(panel!!.context as Activity, size, "end-prize", panel!!)
        }
        val said = ArrayList<View>().also { panel!!.findViewsWithText(it, "shiny sky blue egg", View.FIND_VIEWS_WITH_TEXT) }
        assertTrue("the prize has its name", said.any { it.isShown })
    }

    private fun garden(phase: GardenPhase, waiting: List<Item>, chao: ChaoList?, text: String, problem: String? = null) =
        GardenStatus(phase, 60f, 100f, waiting, phase != GardenPhase.CHAO_WORLD, chao, text, 1352, false, false, false, problem, listOf("   1.0  mode 22"))

    private val sa2b = GardenProfile(java.io.File("../profiles/${GardenActivity.PROFILE}").readText())
    private fun chao(id: String, name: String, points: Int) = Chao(id, name, false, 1, ChaoStat.entries.associateWith { StatValue(12 + it.ordinal * 9, 40, points + it.ordinal * 311, it.ordinal + 1) },
        Life(Stages.CHILD, 0.62f, 23, 38, 0, 2, 64, 0.35f, 0.8f, 1f, 0.45f, 15, true),
        (0..20).associate { sa2b.itemOf.getValue(it) to (it % 3 != 1) })

    @Test fun garden() = sizes.forEach { size ->
        screen(size, "garden") { c ->
            val doors = object : GardenActions {
                override fun quit() = Unit
                override val swapScreens = {}
                override fun shareResults() = Unit; override fun rename(id: String, name: String) = Unit
                override fun care(care: Care) = Unit; override val growth = 5; override fun grow(times: Int) = Unit; override val song = null; override fun play(song: Int?) = Unit
                override val graphics = GardenGraphics(); override fun draw(graphics: GardenGraphics) = Unit
                override val hero = Hero.SONIC; override val chosenHero = Hero.SONIC; override fun choose(hero: Hero) = Unit; override fun changeNow() = Unit
            }
            GardenPanel(c, 250, doors).apply {
                show(garden(GardenPhase.CHAO_WORLD, emptyList(), ChaoList(listOf(chao("a", "Momo", 1000), chao("b", "Bo", 90)), null, area = 1), ""))
                val fed = chao("a", "Momo", 1000).let { it.copy(stats = it.stats + (ChaoStat.RUN to it.stats.getValue(ChaoStat.RUN).copy(points = 1660))) }
                show(garden(GardenPhase.CHAO_WORLD, slots().map(Slot::item) + Item(ItemType.EGG, "gold egg") + Item(ItemType.HAT, "red beanie"), ChaoList(listOf(fed, chao("b", "Bo", 90)), "a", area = 1),
                    "Pick a garden. Your 10 items will drop in the first one you enter.\nRings to spend at the black market: 1,352"))
            }
        }
        for ((name, life) in listOf("child" to chao("a", "Momo", 1).life!!, "adult" to Life(Stages.ADULT, 0.4f, 150, 130, 0, 0, -20, 0.9f, 0.3f, 0.5f, -0.8f, 13, false))) screen(size, "garden-life-$name") { c ->
            GardenPanel(c, 250, Doors()).apply {
                show(garden(GardenPhase.CHAO_WORLD, slots().map(Slot::item) + slots().map(Slot::item) + Item(ItemType.FRUIT, "heart fruit"), ChaoList(listOf(chao("a", "Mommmmo", 1000).copy(life = life), chao("b", "Bo", 90)), "a", area = 1), "Sonic brought: rabbit."))
                press(this, "Life")
            }
        }
        for ((name, held) in listOf("" to "a", "-free" to null)) screen(size, "garden-animals$name") { c ->
            GardenPanel(c, 250, Doors()).apply {
                show(garden(GardenPhase.CHAO_WORLD, slots().map(Slot::item), ChaoList(listOf(chao("a", "Mommmmo", 1000), chao("b", "Bo", 90)), held, area = 1), "Sonic brought: rabbit."))
                press(this, "Animals")
            }
        }
        screen(size, "garden-loading") { c ->
            GardenPanel(c, 0, Doors())
                .apply { show(garden(GardenPhase.CHOOSE_FILE, slots().take(4).map(Slot::item), null, "Sonic is bringing 4 items")) }
        }
    }

    @Test fun selectTurnsToTheOptions() = screen(bottom, "select") { c ->
        fun shown(panel: ViewGroup, text: String) = ArrayList<View>().also { panel.findViewsWithText(it, text, View.FIND_VIEWS_WITH_TEXT) }.any { v -> generateSequence(v) { it.parent as? View }.takeWhile { it !== panel }.all { it.visibility == View.VISIBLE } }
        val garden = GardenPanel(c, 0, Doors())
        garden.flipOptions()
        assertFalse("not while it loads", shown(garden, "Jukebox"))
        garden.show(garden(GardenPhase.CHAO_WORLD, emptyList(), null, ""))
        garden.flipOptions()
        assertTrue(shown(garden, "Jukebox") && shown(garden, "Press Select"))
        garden.flipOptions()
        assertFalse(shown(garden, "Jukebox"))
        SelectHint.controller = { false }
        assertEquals("nothing without a controller", "", SelectHint(c).text.toString())
        val level = LevelPanel(c, config.slots, actions).apply { show(level(slots())) }
        level.flipOptions()
        assertTrue(shown(level, "No slowdown:"))
        level.flipOptions()
        assertFalse(shown(level, "No slowdown:"))
        level.end(EndPage("Game over", "", listOf("Try again" to {})))
        level.flipOptions()
        assertTrue("not after the level", shown(level, "Try again"))
        level
    }

    @Test fun quitAsksFirst() = screen(bottom, "quit") { c ->
        var left = 0
        val level = LevelPanel(c, config.slots, object : LevelActions by actions { override fun home() { left++ } }).apply { show(level(slots())) }
        fun asks() = ArrayList<View>().also { level.findViewsWithText(it, "Are you sure?", View.FIND_VIEWS_WITH_TEXT) }.any { v -> generateSequence(v) { it.parent as? View }.takeWhile { it !== level }.all { it.visibility == View.VISIBLE } }
        press(level, "Quit")
        assertTrue("asks", asks() && left == 0)
        press(level, "Keep playing")
        assertTrue("goes on", !asks() && left == 0)
        press(level, "Quit")
        assertTrue("back is no", level.back() && !asks() && left == 0)
        press(level, "Quit")
        press(level, "Quit level")
        assertEquals(1, left)
        press(level, "Keep playing")
        press(level, "Quit")
        level
    }

    /** For a player who takes the levels in order. Nothing is lost, and the button says so. */
    @Test fun savesWhenYouLeaveInOrder() = sizes.forEach { size ->
        var left = 0
        screen(size, "level-keeps") { c -> LevelPanel(c, config.slots, object : LevelActions by actions { override val keeps = true; override val canReroll = false; override fun home() { left++ } }).apply {
            tally(3, 120); show(level(slots())); press(this, "Save and exit")
            assertEquals("asks first", 0, left)
        } }
    }

    /** A stage of SA2B has no 2.5D look and no pixels to keep sharp. */
    @Test fun optionsInAStage() = sizes.forEach { size ->
        var now = GardenGraphics()
        val inStage = object : LevelActions by actions { override val pixels = false; override val graphics get() = now; override fun draw(graphics: GardenGraphics) { now = graphics } }
        screen(size, "stage-options") { c -> LevelPanel(c, config.slots, inStage).apply {
            tally(3, 120); show(level(slots())); press(this, "Options")
            val found = ArrayList<View>().also { findViewsWithText(it, "2.5D graphics", View.FIND_VIEWS_WITH_TEXT) }
            assertTrue(found.isEmpty())
        } }
        screen(size, "stage-graphics") { c -> LevelPanel(c, config.slots, inStage).apply {
            tally(3, 120); show(level(slots())); press(this, "Options"); press(this, "Graphics")
            speed(99.6f)
            press(this, "High")
            assertEquals(Preset.HIGH, now.preset)
            assertTrue("back to the options", back())
            press(this, "Graphics")
        } }
        screen(size, "stage-cheats") { c -> LevelPanel(c, config.slots, inStage).apply { tally(3, 120); show(level(slots())); press(this, "Cheats") } }
    }

    /** With pictures like the disc's for the characters. These are only plain faces of our own. */
    @Test fun charactersFromTheDisc() {
        DiscIcons.wear(Hero.entries.associate { hero ->
            val wide = if (hero == Hero.EGGMAN) 64 else 32
            "portrait:" + hero.id to Pixels(wide, 32, IntArray(wide * 32) { i ->
                val x = (i % wide - wide / 2 + 0.5f) / (wide / 2 - 2); val y = (i / wide - 15.5f) / 13
                val eye = Math.abs(Math.abs(x) - 0.35f) < 0.14f && Math.abs(y + 0.1f) < 0.25f
                if (x * x + y * y > 1) 0 else if (eye) android.graphics.Color.WHITE else hero.color
            })
        })
        try {
            screen(bottom, "disc-heroes") { c -> GardenPanel(c, 0, Doors()).apply { show(garden(GardenPhase.CHAO_WORLD, emptyList(), null, "")); press(this, "Settings"); press(this, "Character") } }
        } finally { DiscIcons.wear(emptyMap()) }
    }

    /** While the garden loads, a touch must not reach anything on the second screen. */
    @Test fun gardenLocksWhileItLoads() = screen(bottom, "garden-locked", settle = false) { c ->
        GardenPanel(c, 0, Doors()).apply {
            val exact = { v: Int -> View.MeasureSpec.makeMeasureSpec(v, View.MeasureSpec.EXACTLY) }
            val buttons = { listOf("Settings", "Quit").mapNotNull { text -> button(this, text) } }
            fun touch(): Boolean {
                measure(exact(1240), exact(1080)); layout(0, 0, 1240, 1080)
                val down = android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN, 900f, 1000f, 0)
                return onInterceptTouchEvent(down).also { down.recycle() }
            }
            assertTrue("before Dolphin runs", touch() && buttons().none { it.isEnabled })
            val at = { phase: GardenPhase, loading: Boolean -> GardenStatus(phase, 60f, 100f, emptyList(), true, null, "", 0, false, false, false, null, emptyList(), loading) }
            show(at(GardenPhase.CHOOSE_FILE, false))
            assertTrue("the player is needed", !touch() && buttons().all { it.isEnabled })
            show(at(GardenPhase.LOADING_CHAO_WORLD, true))
            assertTrue("on the way", touch() && buttons().size == 2 && buttons().none { it.isEnabled })
        }
    }

    private fun button(root: View, text: String): View? = ArrayList<View>().also { root.findViewsWithText(it, text, View.FIND_VIEWS_WITH_TEXT) }.firstOrNull { it.hasOnClickListeners() }

    @Test fun shapeOfTheScreen() {
        for ((w, h) in listOf(1920 to 1080, 1080 to 1920, 1280 to 800, 2400 to 1080)) assertTrue("$w x $h", App.fitsWide(w, h))
        for ((w, h) in listOf(1280 to 960, 640 to 480, 1240 to 1080, 720 to 720, 1440 to 960)) assertFalse("$w x $h", App.fitsWide(w, h))
        val c = RuntimeEnvironment.getApplication()
        assertEquals("nothing chosen", null, App.wide(c))
        App.prefs(c).edit().putBoolean("wide", false).commit()
        assertEquals(false, App.wide(c))
    }

    /** Devices with one screen, from a large 16:9 one to small ones that need the pages drawn smaller. */
    private val single = listOf(Size("one-16x9", 1920, 1080, 2.25f), Size("one-16x9-dense", 1920, 1080, 3f), Size("one-4x3", 1280, 960, 2f), Size("one-4x3-small", 640, 480, 1.5f), Size("one-square", 720, 720, 2f))

    @Test fun oneScreen() = single.forEach { size ->
        class Alone(val done: () -> Unit) : LevelActions by actions { override val swapScreens = null; override val resume = done }
        class AloneInside(val done: () -> Unit) : GardenActions by Doors() { override val swapScreens = null; override val resume = done }
        fun one(name: String, corner: (Activity) -> View?, panel: (android.content.Context, () -> Unit) -> View, then: (OneScreen) -> Unit) = screen(size, name) { c ->
            lateinit var all: OneScreen
            all = OneScreen(c, View(c).apply { setBackgroundColor(Ui.blue) }, corner(c), if (name.startsWith("one-level")) SlotsView(c, config.slots, bar = true, onSlot = null).apply { show(slots().take(8)) } else null, panel(OneScreen.panelContext(c)) { all.close() }) { all.open() }
            all.also { it.ready = true; it.showCorner = true; then(it) }
        }
        val tally = { c: Activity -> Ui.slab(c) { addView(Tally(c).apply { show(250, 99_999) }) } }
        val sonic = { c: android.content.Context, done: () -> Unit -> LevelPanel(c, config.slots, Alone(done)).apply { tally(250, 99_999); show(level(slots())) } }
        val chao = { c: android.content.Context, done: () -> Unit -> GardenPanel(c, 250, AloneInside(done)).apply {
            show(garden(GardenPhase.CHAO_WORLD, slots().map(Slot::item), ChaoList(listOf(chao("a", "Momo", 1000), chao("b", "Bo", 90)), "a", area = 1), "Sonic brought: rabbit.")) } }
        one("one-level", { null }, sonic) { assertFalse(it.isOpen) }
        one("one-level-menu", { null }, sonic) { press(it, "Options"); assertTrue(it.isOpen); assertEquals("in place at once", 0f, it.getChildAt(it.childCount - 1).translationX); press(it, "Resume"); assertFalse(it.isOpen); it.open() }
        one("one-level-options", { null }, sonic) { it.open(); press(it.getChildAt(it.childCount - 1), "Options") }
        one("one-level-look", { null }, sonic) { it.open(); it.getChildAt(it.childCount - 1).let { p -> press(p, "Options"); press(p, "2.5D graphics") } }
        one("one-level-end", { null }, { c, done -> sonic(c, done).apply { end(EndPage("Chemical Plant Act 1 cleared", "You got 10 items and 152 rings, and an emblem for clearing it.",
            listOf("Go to the Chao Garden" to {}, "Next level" to {}, "Home screen" to {}), countdown = true, reel = Reel.of(Item(ItemType.EGG, "gold egg"), config.special, 0))) } }) { it.open() }
        one("one-garden", tally, chao) {}
        // Two screens: our own box where the game has its own, the pause menu and the saving window, all over the garden.
        fun glass(c: Activity, hero: Hero, does: (GardenGlass, HeldCards, Bitmap) -> Unit): View {
            val lawn = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).run {
                drawColor(0xFF58B040.toInt()); val p = android.graphics.Paint()
                p.color = 0xFF78A8F0.toInt(); drawRect(0f, 0f, 960f, 150f, p); p.color = 0xFF70C850.toInt(); for (i in 0 until 12 step 2) drawRect(i * 80f, 150f, i * 80f + 80, 540f, p)
            } }
            val cards = HeldCards(c)
            val g = GardenGlass(c, 16f / 9, cards.stats) {}
            g.wear(hero); cards.wear(hero)
            does(g, cards, lawn)
            return android.widget.FrameLayout(c).apply { setBackgroundColor(android.graphics.Color.BLACK); addView(android.widget.ImageView(c).apply { setImageBitmap(lawn) }); addView(g) }
        }
        val holds = ChaoList(listOf(chao("a", "Lichi", 1000)), "a", area = 1)
        for (hero in listOf(Hero.SHADOW, Hero.TAILS)) screen(size, "glass-held-${hero.id}") { c -> glass(c, hero) { _, cards, _ -> cards.show(holds, true); assertEquals(View.VISIBLE, cards.stats.visibility) } }
        for ((hero, word) in listOf(Hero.SONIC to "Pick", Hero.METAL to "Put down")) screen(size, "glass-prompt-${hero.id.replace(' ', '-')}") { c -> glass(c, hero) { g, _, _ -> g.prompt(word) } }
        screen(size, "glass-pause") { c -> glass(c, Hero.SHADOW) { g, _, lawn -> g.menu(lawn, false); g.move(true); assertEquals(GardenGlass.Choice.LEAVE, g.at); g.menu(lawn, false); assertEquals("stays there", GardenGlass.Choice.LEAVE, g.at); g.move(true) } }
        screen(size, "glass-race") { c -> glass(c, Hero.SONIC) { g, _, lawn -> g.menu(lawn, true) } }
        screen(size, "glass-saving") { c -> glass(c, Hero.SHADOW) { g, _, lawn -> g.busy(lawn, "Saving your garden", "Keep the app open for a moment.", true) } }
        screen(size, "one-garden-held") { c ->
            val cards = HeldCards(c)
            val list = { points: Int -> ChaoList(listOf(chao("a", "Momo", points), chao("b", "Bo", 90)), "a", area = 1) }
            OneScreen(c, View(c).apply { setBackgroundColor(Ui.blue) }, tally(c), null, View(c), cards) {}.apply {
                ready = true; showCorner = true
                cards.show(list(1000), false)
                assertEquals("only while Sonic holds it", View.GONE, cards.stats.visibility)
                cards.show(list(1000), true); cards.show(list(1040), true)
                assertTrue(cards.stats.visibility == View.VISIBLE && cards.life.visibility == View.VISIBLE)
                measure(View.MeasureSpec.makeMeasureSpec(size.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size.height, View.MeasureSpec.EXACTLY))
                assertTrue("Sonic can be seen", cards.stats.measuredWidth + cards.life.measuredWidth < size.width * 0.76f)
            }
        }
        one("one-garden-menu", tally, chao) { it.open() }
        one("one-garden-graphics", tally, chao) { it.open(); it.getChildAt(it.childCount - 1).let { p -> press(p, "Settings"); press(p, "Graphics") } }
        one("one-garden-heroes", tally, chao) { it.open(); it.getChildAt(it.childCount - 1).let { p -> press(p, "Settings"); press(p, "Character") } }
    }

    /** Everything in the menu by controller: what A and the D-pad reach, and B's way back. */
    @Test fun aControllerDrivesTheMenu() {
        val locked = ArrayList<Int>()
        var resumed = 0
        class Alone : LevelActions by actions { override val swapScreens = null; override val resume = { resumed++; Unit }; override fun lockItem(slot: Int) { locked += slot } }
        // After a touch and without one.
        for (touched in listOf(true, false)) for (size in single) {
            org.robolectric.shadows.ShadowInstrumentation.getInstrumentation().setInTouchMode(touched)
            screen(size, "steer-level") { c ->
            val panel = LevelPanel(OneScreen.panelContext(c), config.slots, Alone()).apply { show(level(slots())) }
            val all = OneScreen(c, View(c), null, null, panel) {}
            c.setContentView(all)
            val exact = { v: Int -> View.MeasureSpec.makeMeasureSpec(v, View.MeasureSpec.EXACTLY) }
            fun lay() { all.measure(exact(size.width), exact(size.height)); all.layout(0, 0, size.width, size.height) }
            fun key(code: Int) { for (action in 0..1) all.dispatchKeyEvent(android.view.KeyEvent(action, code)) }
            fun says() = (all.findFocus() as? TextView)?.text?.toString()
            fun page(text: String) { press(panel, text); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); lay() }
            assertEquals("the game has the buttons", null, all.findFocus())
            all.open(); panel.opened(); lay()
            assertEquals("Resume", says())
            resumed = 0
            key(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals(1, resumed)
            assertEquals(touched, all.isInTouchMode)
            // Android moves nowhere before the first press on the D-pad ends the touch mode.
            var v = all.findFocus()
            repeat(6) { if (v !is SlotsView && !touched) v = v?.focusSearch(View.FOCUS_UP) }
            assertTrue("the slots can be reached", touched || v is SlotsView)
            if (touched) v = generateSequence(listOf<View>(panel)) { all -> all.flatMap { p -> (p as? ViewGroup)?.let { g -> (0 until g.childCount).map(g::getChildAt) }.orEmpty() }.ifEmpty { null } }.flatten().first { it is SlotsView }
            v!!.isFocusableInTouchMode = true; v!!.requestFocus()
            locked.clear()
            key(android.view.KeyEvent.KEYCODE_DPAD_RIGHT); key(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals(listOf(1), locked)
            page("Options")
            val first = says()
            assertTrue("something is selected: $first", first != null && first != "Resume")
            page("2.5D graphics")
            assertTrue(all.findFocus() != null && says() != first)
            assertTrue(panel.back()); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); lay()
            assertTrue("back in the options, where it was", all.findFocus() != null)
            assertTrue(panel.back()); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)); lay()
            assertFalse("then B closes it", panel.back())
            panel.end(EndPage("Cleared", "", listOf("Go to the Chao Garden" to {}, "Next level" to {}, "Home screen" to {}))); panel.opened(); lay()
            assertEquals("Go to the Chao Garden  (A)", says())
            if (!touched) assertEquals("Home screen", (all.findFocus().focusSearch(View.FOCUS_DOWN).let { it.focusSearch(View.FOCUS_RIGHT) ?: it } as TextView).text.toString())
            panel.end(null); panel.opened(); lay()
            all
        } }
        for (size in single) screen(size, "steer-garden") { c ->
            class Inside : GardenActions by Doors() { override val swapScreens = null; override val resume = {} }
            val panel = GardenPanel(OneScreen.panelContext(c), 3, Inside()).apply { show(garden(GardenPhase.CHAO_WORLD, emptyList(), ChaoList(listOf(chao("a", "Momo", 1000)), "a", area = 1), "")) }
            val all = OneScreen(c, View(c), null, null, panel) {}
            c.setContentView(all)
            all.open(); panel.opened()
            assertEquals("Resume", (all.findFocus() as TextView).text.toString())
            for (name in listOf("Graphics", "Character", "Jukebox", "Chao settings", "Visit details")) {
                for (text in listOf("Settings", name)) { press(panel, text); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)) }
                assertTrue("$name has something selected", all.findFocus() != null)
                repeat(2) { assertTrue(panel.back()); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1)) }
                assertFalse(panel.back())
            }
            press(panel, "Settings")
            all
        }
    }

    /** With two screens the D-pad moves through the garden's panel, after a touch and without one. The stick gives the buttons back. */
    @Test fun theDpadMovesThroughTheGardenPanel() {
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        val exact = { v: Int -> View.MeasureSpec.makeMeasureSpec(v, View.MeasureSpec.EXACTLY) }
        for (touched in listOf(true, false)) for (size in sizes) {
            org.robolectric.shadows.ShadowInstrumentation.getInstrumentation().setInTouchMode(touched)
            screen(size, "two-garden-dpad") { c -> GardenPanel(c, 3, Doors()).apply {
                c.setContentView(this)
                show(garden(GardenPhase.CHAO_WORLD, emptyList(), ChaoList(listOf(chao("a", "Momo", 1000)), "a", area = 1), ""))
                fun lay() { looper.idleFor(java.time.Duration.ofSeconds(1)); measure(exact(size.width), exact(size.height)); layout(0, 0, size.width, size.height) }
                fun at() = (findFocus() as? TextView)?.text?.toString()
                lay()
                assertFalse(steered)
                move(View.FOCUS_LEFT)
                assertTrue(steered); assertEquals("not on the way out", "Settings", at())
                move(View.FOCUS_LEFT); assertEquals("Save and quit", at()); move(View.FOCUS_RIGHT); assertEquals("Settings", at())
                choose(); lay()
                assertTrue("something is selected on the next page", at() != null)
                // Every button of the page can be reached.
                val seen = HashSet<String?>()
                repeat(8) { move(View.FOCUS_UP) }
                repeat(8) { seen += at(); move(View.FOCUS_LEFT); seen += at(); repeat(3) { move(View.FOCUS_RIGHT); seen += at() }; move(View.FOCUS_LEFT); move(View.FOCUS_DOWN) }
                val want = listOf("Visit details", "Graphics", "Character", "Jukebox", "Chao settings", "Swap screens", "New", "GameCube", "Off", "Back to the garden")
                assertEquals("on ${size.name}", emptyList<String>(), want.filter { it !in seen })
                repeat(9) { move(View.FOCUS_UP) }
                for (name in listOf("Chao settings", "Jukebox")) {
                    press(this, name); lay()
                    assertTrue(name, findFocus() != null)
                    repeat(60) { move(View.FOCUS_DOWN) }
                    if (at() != "Back") move(View.FOCUS_LEFT)
                    if (at() != "Back") move(View.FOCUS_RIGHT)
                    if (at() != "Back") move(View.FOCUS_RIGHT)
                    assertEquals("the end of $name", "Back", at())
                    assertTrue(back()); lay()
                }
                assertTrue(back()); lay(); assertFalse(back())
                letGo()
                assertFalse(steered); assertEquals(null, findFocus())
                move(View.FOCUS_UP); assertEquals("Settings", at())
            } }
        }
    }

    /** With two screens the panel never takes the controls from the game, also after Select. */
    @Test fun theGameKeepsTheControlsOnTwoScreens() {
        for (touched in listOf(true, false)) {
            org.robolectric.shadows.ShadowInstrumentation.getInstrumentation().setInTouchMode(touched)
            screen(bottom, "two-level") { c -> LevelPanel(c, config.slots, actions).apply { c.setContentView(this); show(level(slots())); requestFocus(); flipOptions(); assertEquals(null, findFocus()); flipOptions(); assertEquals(null, findFocus()) } }
            screen(bottom, "two-garden") { c -> GardenPanel(c, 0, Doors()).apply { c.setContentView(this); show(garden(GardenPhase.CHAO_WORLD, emptyList(), null, "")); flipOptions(); assertEquals(null, findFocus()); flipOptions(); assertEquals(null, findFocus()) } }
        }
    }

    @Test fun screensSetting() {
        val c = RuntimeEnvironment.getApplication()
        assertEquals("auto", App.screens(c))
        App.prefs(c).edit().putBoolean("oneScreen", true).commit()
        assertEquals("from an older version", "single", App.screens(c))
        App.prefs(c).edit().putString("screens", "dual").commit()
        assertEquals("dual", App.screens(c))
    }

    @Test fun touchControls() = (sizes + single).forEach { size ->
        for ((inside, three) in listOf(false to false, false to true, true to false)) screen(size, if (inside) "touch-garden" else if (three) "touch-advance" else "touch-level") { c ->
            val game = android.widget.FrameLayout(c).apply { setBackgroundColor(Ui.blue); addView(TouchPad(c, inside, three) {}) }
            OneScreen(c, game, null, if (inside) null else SlotsView(c, config.slots, bar = true, onSlot = null).apply { show(slots()) }, View(c), if (inside) HeldCards(c).apply { show(ChaoList(listOf(chao("a", "Momo", 1000)), "a", area = 1), true) } else null) {}.apply { between = true; ready = true }
        }
    }

    /** Two thumbs at once, one that slides, and nothing held once the controls hide. */
    @Test fun touching() = screen(Size("touching", 1920, 1080, 2.25f), "touching") { c ->
        var held = Touched()
        fun pad(inside: Boolean, three: Boolean = false) = TouchPad(c, inside, three) { held = it }.apply { layout(0, 0, 1920, 1080) }
        fun send(v: View, action: Int, vararg at: Pair<Float, Float>) {
            val ids = Array(at.size) { android.view.MotionEvent.PointerProperties().apply { id = it } }
            val places = Array(at.size) { android.view.MotionEvent.PointerCoords().apply { x = at[it].first; y = at[it].second; pressure = 1f; this.size = 1f } }
            android.view.MotionEvent.obtain(0, 0, action, at.size, ids, places, 0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0).also(v::onTouchEvent).recycle()
        }
        val second = 1 shl android.view.MotionEvent.ACTION_POINTER_INDEX_SHIFT
        val r = 162f
        val x = 31.5f + r
        val y = 1080 - 31.5f - r
        val level = pad(false)
        send(level, android.view.MotionEvent.ACTION_DOWN, x + r * 0.7f to y + 10)
        assertTrue("runs without rolling", held.right && !held.down && !held.up && !held.left)
        send(level, android.view.MotionEvent.ACTION_POINTER_DOWN or second, x + r * 0.7f to y, 1760f to 900f)
        assertTrue("jumps while running", held.right && held.keys == setOf(TouchKey.JUMP))
        send(level, android.view.MotionEvent.ACTION_MOVE, x to y + r * 2, 1760f to 900f)
        assertTrue("slid down, past the edge", held.down && !held.right && held.y == 1f)
        send(level, android.view.MotionEvent.ACTION_POINTER_UP or second, x to y + r, 1760f to 900f)
        assertTrue(held.down && held.keys.isEmpty())
        val advance = pad(false, three = true)
        for ((up, key) in listOf(0f to TouchKey.JUMP, 1.2f to TouchKey.ATTACK, 2.15f to TouchKey.TRICK)) {
            send(advance, android.view.MotionEvent.ACTION_DOWN, 1920 - 31.5f - r * 0.75f to 1080 - 31.5f - r * 0.85f - r * up)
            assertEquals(setOf(key), held.keys)
        }
        advance.show(false)
        level.show(false)
        assertEquals("nothing stays held", Touched(), held)
        val garden = pad(true)
        send(garden, android.view.MotionEvent.ACTION_DOWN, 1000f to 500f)
        send(garden, android.view.MotionEvent.ACTION_MOVE, 1200f to 500f)
        assertTrue("turns the camera", held.turn == 1f && held.x == 0f && held.keys.isEmpty())
        send(garden, android.view.MotionEvent.ACTION_UP, 1200f to 500f)
        send(garden, android.view.MotionEvent.ACTION_DOWN, 1920 - 31.5f - r * 1.22f to y)
        assertEquals(setOf(TouchKey.A), held.keys)
        send(garden, android.view.MotionEvent.ACTION_CANCEL, 0f to 0f)
        assertEquals(Touched(), held)
        garden
    }

    @Test fun chaoScreen() = sizes.forEach { size -> screen(size, "chao-screen") { c -> ChaoScreen(c).apply { enter() } } }

    /** What a launcher makes of the app's icon, only to look at. */
    @Test fun icon() = screen(Size("large", 1200, 500, 2f), "icon") { c ->
        object : View(c) { override fun onDraw(canvas: Canvas) {
            canvas.drawColor(android.graphics.Color.WHITE)
            val icon = c.getDrawable(R.mipmap.ic_launcher) as android.graphics.drawable.AdaptiveIconDrawable
            for ((x, size, round) in listOf(Triple(40f, 400f, 200f), Triple(480f, 400f, 96f), Triple(920f, 96f, 48f), Triple(1050f, 96f, 23f))) {
                canvas.save(); canvas.translate(x, 50f)
                canvas.clipPath(android.graphics.Path().apply { addRoundRect(0f, 0f, size, size, round, round, android.graphics.Path.Direction.CW) })
                val over = (size / 4).toInt()
                for (layer in listOf(icon.background, icon.foreground)) { layer.setBounds(-over, -over, size.toInt() + over, size.toInt() + over); layer.draw(canvas) }
                canvas.restore()
            }
        } }
    }

    @Test fun naming() = sizes.forEach { size ->
        screen(size, "naming") { c -> NamePage(c, { _, _ -> }, {}).apply { setBackgroundColor(Ui.green); val pad = Ui.dp(c, 14); setPadding(pad, pad, pad, pad); open(chao("a", "Momo", 1)) } }
        screen(size, "loading") { c -> LoadingCover(c).apply { show("Emerald Hill Act 1", color = profile.firstAct.color) } }
    }

    private inner class Doors(override val hero: Hero = Hero.SONIC, override val song: Int? = null) : GardenActions {
        override fun quit() = Unit; override val swapScreens = {}; override fun shareResults() = Unit; override fun rename(id: String, name: String) = Unit
        override fun care(care: Care) = Unit; override val growth = 5; override fun grow(times: Int) = Unit; override fun play(song: Int?) = Unit
        override var graphics = GardenGraphics(); override fun draw(graphics: GardenGraphics) { this.graphics = graphics }
        override var chosenHero = hero; override fun choose(hero: Hero) { chosenHero = hero }; override fun changeNow() = Unit
        override val traits = config.traits.keys.toList(); override var dropsFor: String? = "fly"
    }

    @Test fun gardenSettings() = sizes.forEach { size ->
        fun page(name: String, doors: Doors, then: (GardenPanel) -> Unit) =
            screen(size, name) { c -> GardenPanel(c, 3, doors).apply { show(garden(GardenPhase.CHAO_WORLD, emptyList(), if (name == "garden-chao-parts") ChaoList(listOf(chao("a", "Momo", 1000)), "a", area = 1) else null, "")); press(this, "Settings"); then(this) } }
        page("garden-settings", Doors(Hero.AMY)) {}
        page("garden-chao", Doors(Hero.SHADOW)) { press(it, "Chao settings"); it.cared("Your chao could not be found, so the app changed nothing. Please share the results.", false) }
        page("garden-chao-growth", Doors()) { press(it, "Chao settings"); press(it, "20x") }
        page("garden-chao-parts", Doors()) { press(it, "Chao settings"); press(it, "All chao") }
        page("garden-graphics", Doors(Hero.TAILS)) { press(it, "Graphics") }
        val doors = Doors(Hero.KNUCKLES)
        page("garden-graphics-high", doors) { press(it, "Graphics"); press(it, "High"); press(it, "SSAA 4x") }
        assertEquals("High, changed (3x, SSAA 4x, shadows 4x, depth of field off)", doors.graphics.toString())
        page("garden-heroes", Doors()) { press(it, "Character") }
        for (hero in listOf(Hero.METAL, Hero.AMY)) page("garden-hero-${hero.id.replace(' ', '-')}", Doors(Hero.TIKAL)) { panel ->
            press(panel, "Character")
            val found = ArrayList<View>().also { panel.findViewsWithText(it, hero.title, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION) }
            found.first { it is Portrait }.performClick()
        }
        page("garden-jukebox", Doors(Hero.TAILS, 126)) { press(it, "Jukebox") }
        for (group in Songs.groups) page("garden-songs-${group.first.lowercase().replace(' ', '-')}", Doors(Hero.ROUGE, group.second[1].number)) { press(it, "Jukebox"); press(it, group.first) }
        screen(size, "loading-hero") { c -> LoadingCover(c).apply { with(Hero.ROUGE); show("Opening your garden") } }
    }

    @Test fun faces() = screen(Size("large", 1920, 1080, 2.25f), "faces") { c ->
        object : View(c) { override fun onDraw(canvas: Canvas) {
            canvas.drawColor(Ui.blue)
            Picture.of("sign:emblem")!!.draw(canvas, 300f, 300f, 400f); Picture.of("sign:ring")!!.draw(canvas, 800f, 300f, 400f)
            c.getDrawable(R.drawable.sprout)!!.run { setBounds(1100, 100, 1500, 500); draw(canvas) }
        } }
    }

    @Test fun cheats() = sizes.forEach { size ->
        screen(size, "cheats") { c -> LevelPanel(c, config.slots, actions).apply { tally(3, 120); show(level(slots())); press(this, "Cheats") } }
        screen(size, "options") { c -> LevelPanel(c, config.slots, actions).apply { tally(3, 120); show(level(slots())); press(this, "Options") } }
        screen(size, "options-stage") { c -> LevelPanel(c, config.slots, actions).apply { tally(3, 120); show(level(slots())); press(this, "Options"); press(this, "2.5D graphics") } }
        screen(size, "garden-more") { c ->
            GardenPanel(c, 0, Doors())
                .apply { show(garden(GardenPhase.CHAO_WORLD, emptyList(), null, "")); press(this, "Settings"); press(this, "Visit details") }
        }
    }

    private fun press(root: View, text: String) {
        val found = ArrayList<View>()
        root.findViewsWithText(found, text, View.FIND_VIEWS_WITH_TEXT)
        // The text itself, or the tile it stands on.
        (found.firstOrNull { it.hasOnClickListeners() } ?: generateSequence(found.first()) { it.parent as? View }.first { it.hasOnClickListeners() }).performClick()
    }

    /** One moment of each animation, only to look at. */
    @Test fun motion() = screen(bottom, "motion", settle = false) { c ->
        SlotsView(c, config.slots) {}.apply {
            show(slots().map { it.copy(banked = false) }.take(7))
            show(slots().take(8).mapIndexed { i, s -> s.copy(banked = i < 4, serial = if (i < 4) s.serial else 50 + i) }, animate = true)
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(110))
        }
    }

    /** All games as their cards show them, with and without the game. */
    @Test fun gameArt() = screen(sizes.first { it.name == "16x9" }, "game-art") { c ->
        object : View(c) {
            override fun onDraw(canvas: android.graphics.Canvas) = GameInfo.entries.forEachIndexed { i, game ->
                for (here in listOf(true, false)) (width / 7f).let { u -> val x = i % 5; val y = i / 5 + if (here) 0 else 2; GameArt(game).draw(canvas, android.graphics.RectF(x * u * 1.05f, y * u * 0.97f, x * u * 1.05f + u * 0.95f, y * u * 0.97f + u * 0.95f), here) }
            }
        }
    }

    /** On its way over the screen, for each character. */
    @Test fun wipe() = Runner.entries.forEach { runner ->
        screen(sizes.first { it.name == "4x3" }, "wipe-${runner.id}", settle = false) { c ->
            android.widget.FrameLayout(c).apply { setBackgroundColor(-1); addView(Wipe(c).apply {
                visibility = View.VISIBLE
                layout(0, 0, 100, 100)
                over(color = runner.color) {}
                Wipe::class.java.getDeclaredField("at").run { isAccessible = true; setFloat(this@apply, 0.55f) }
            }) }
        }
    }

    /** With boxes of made-up colors for some of the games. */
    @Test fun boxes() = sizes.forEach { size ->
        screen(size, "home-games-boxes") { c ->
            CardRow(c).apply {
                setBackgroundColor(0xFF2470E6.toInt())
                for (g in GameInfo.entries.sortedByDescending { it.title.length }) addView(GameCard(c, g.title) {}.apply {
                    val here = g != GameInfo.CD
                    show(here, if (here) "12 of 20 levels cleared" else "Choose your game file", 0.6f, if (here) " \u2713" else "")
                    if (g != GameInfo.KNUCKLES2) art.cover = Bitmap.createBitmap(if (g == GameInfo.ADVANCE2) 100 else 75, 100, Bitmap.Config.ARGB_8888).also { b -> for (y in 0 until 100) for (x in 0 until b.width) b.setPixel(x, y, if (x < 4 || y < 4 || x >= b.width - 4 || y >= 96) -1 else 0xFFB02040.toInt() + y * 256) }
                })
            }
        }
    }

    /** A controller goes through all games, and the row goes along until the last one is in sight. */
    @Test fun rowGoesAlong() = sizes.forEach { size ->
        org.robolectric.shadows.ShadowInstrumentation.getInstrumentation().setInTouchMode(false)
        lateinit var row: CardRow
        screen(size, "home-games-row") { c ->
            row = CardRow(c).apply { for (g in GameInfo.entries) addView(GameCard(c, g.title) {}.apply { show(true, "0 of 9 levels cleared", 0f, "") }) }
            c.setContentView(row)
            val exact = { v: Int -> View.MeasureSpec.makeMeasureSpec(v, View.MeasureSpec.EXACTLY) }
            row.measure(exact(size.width), exact(size.height)); row.layout(0, 0, size.width, size.height)
            row.getChildAt(0).requestFocus()
            for (i in 1 until row.childCount) {
                val next = row.getChildAt(i - 1).focusSearch(View.FOCUS_RIGHT)
                assertEquals("after ${i - 1}", row.getChildAt(i), next)
                next.requestFocus()
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
                assertTrue("$i is in sight: at ${next.left}..${next.right}, scrolled ${row.scrollX}, ${row.width} wide, touch ${row.isInTouchMode}, asks for a layout ${row.isLayoutRequested}, moving ${Ui.moving}", next.right - row.scrollX <= row.width && next.left >= row.scrollX)
            }
            row
        }
        org.robolectric.shadows.ShadowInstrumentation.getInstrumentation().setInTouchMode(true)
    }

    @Test fun home() = sizes.forEach { size ->
        RuntimeEnvironment.setQualifiers("w${(size.width / size.density).toInt()}dp-h${(size.height / size.density).toInt()}dp-${(size.density * 160).toInt()}dpi")
        // The smallest file the app takes for Sonic 2. There is no game in it.
        val rom = ByteArray(0x400).also { b ->
            "SEGA GENESIS".toByteArray().copyInto(b, 0x100)
            "SONIC THE HEDGEHOG 2".toByteArray().copyInto(b, 0x150)
            profile.headerVersion.toByteArray().copyInto(b, 0x180)
        }
        val app = RuntimeEnvironment.getApplication()
        // Where the app kept its one game up to version 0.20.
        val old = File(app.noBackupFilesDir, "game.md")
        Updates.looked = true // No network here.
        val page = { name: String, open: String?, setUp: () -> Unit ->
            setUp()
            val home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
            // The saved game is read on another thread.
            val until = System.currentTimeMillis() + 5000
            while (App.hasGame(app) && find(home, "Add your Sonic games to play.") != null && System.currentTimeMillis() < until) {
                Thread.sleep(20)
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            }
            // The way there, with > between the pages.
            open?.split(" > ")?.forEach { step ->
                val all = ArrayList<View>().also { home.window.decorView.findViewsWithText(it, step, View.FIND_VIEWS_WITH_TEXT) }
                var v: View? = all.firstOrNull { (it as? TextView)?.text?.toString() == step && it.isShown }
                    ?: ArrayList<View>().also { home.window.decorView.findViewsWithText(it, "$step. ", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION) }.first { (it as? GameCard)?.title == step && it.isShown }
                while (v != null && !v.hasOnClickListeners()) v = v.parent as? View
                v!!.performClick()
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
            }
            check(home, size, name, (home.findViewById<ViewGroup>(android.R.id.content)).getChildAt(0))
            home
        }
        page("setup", null) {}
        page("setup-shape", "Start") {}.let { home ->
            val fits = SecondScreen.wide(home)
            assertEquals("${size.name} was measured", size.name == "16x9", fits)
            assertEquals("nothing chosen yet", null, App.wide(app))
            val card = { wide: Boolean -> ArrayList<View>().also { home.window.decorView.findViewsWithText(it, if (wide) "16:9" else "4:3", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION) }.first { it is PickCard } }
            assertTrue(card(fits).isSelected && !card(!fits).isSelected)
            card(!fits).performClick()
            assertEquals(!fits, App.wide(app))
            check(home, size, "setup-shape-other", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
            card(fits).performClick()
            assertEquals("back to what fits", null, App.wide(app))
            press(home.window.decorView, "Next")
            assertFalse("touch controls are off at first", App.touch(app))
            ArrayList<View>().also { home.window.decorView.findViewsWithText(it, "On the screen", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION) }.first { it is PickCard }.performClick()
            assertTrue(App.touch(app))
            check(home, size, "setup-touch", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
            ArrayList<View>().also { home.window.decorView.findViewsWithText(it, "On the device", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION) }.first { it is PickCard }.performClick()
            assertFalse(App.touch(app))
            press(home.window.decorView, "Next"); check(home, size, "setup-games", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
        }
        page("setup-disc", "Start") {}.let { home -> press(home.window.decorView, "Next"); press(home.window.decorView, "Next"); press(home.window.decorView, "Skip for now"); check(home, size, "setup-art", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)); press(home.window.decorView, "Skip for now"); check(home, size, "setup-disc", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
            press(home.window.decorView, "Skip for now"); check(home, size, "setup-save", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
            press(home.window.decorView, "Skip for now"); check(home, size, "setup-end", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
            press(home.window.decorView, "Main menu") }
        assertTrue("the guide comes by itself only once", App.prefs(app).getBoolean("setupDone", false))
        page("home-empty", null) {}
        page("home-first", null) { old.writeBytes(rom) }
        val journal = App.journal(app)
        journal.actCleared(profile.firstAct.key, slots().map(Slot::item), 152, Item(ItemType.FRUIT, "heart fruit"))
        page("home", null) { App.prefs(app).edit().putString("disc", "content://disc").putString("discName", "game.rvz").commit() }
        for (runner in listOf(Runner.TAILS, Runner.KNUCKLES)) page("home-${runner.id}", null) { App.runner(app, runner) }
        App.runner(app, Runner.SONIC)
        assertEquals("the two gardens share a line, half each", 1, listOf("Chao Garden", "Tiny Chao Garden").map { t -> generateSequence(find(Robolectric.buildActivity(HomeActivity::class.java).setup().get().also { h -> h.findViewById<View>(android.R.id.content).run { measure(View.MeasureSpec.makeMeasureSpec(size.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(size.height, View.MeasureSpec.EXACTLY)); layout(0, 0, size.width, size.height) } }, t)) { it.parent as? View }.first { it.hasOnClickListeners() }.run { width / 4 to top } }.toSet().size)
        for (name in listOf("Chemical Plant Act 1", "Chemical Plant Act 2", "Casino Night Act 1", "Sky Chase")) journal.actCleared(profile.acts.first { it.name == name }.key, emptyList(), 0, null)
        page("home-games", "Level select") {}.let { home -> assertTrue(find(home, "5 of 20 levels cleared") != null && find(home, "Choose your game file") != null) }
        val levels = page("home-levels", "Level select > Sonic 2") {}
        assertTrue(find(levels, "Death Egg") != null)
        // The disc has a game of its own, and a level that was left in the middle waits for the player.
        val twice = profile.acts.first { it.name == "Casino Night Act 2" }
        Kept(org.json.JSONObject().put("version", Kept.VERSION).put("profile", App.games(app).first().profile.id).put("size", rom.size).put("act", twice.key).put("name", twice.name).put("wide", true).put("fast", false)
            .put("guide", org.json.JSONObject()).put("haul", org.json.JSONObject()), ByteArray(4)).write(app, "sonic2")
        page("home-levels-kept", "Level select > Sonic 2") {}.let { home -> assertTrue(find(home, "Resume game") != null && find(home, "From the start") != null && find(home, "Saved in the middle of the level.") != null) }
        Kept.drop(app, "sonic2")
        page("home-levels-sa2b", "Level select > Sonic Adventure 2") {}.let { home ->
            assertTrue(find(home, "0 / 19") != null && find(home, "City Escape") != null && find(home, "Play in order") != null)
            generateSequence(find(home, "Radical Highway")) { it.parent as? View }.first { it is android.widget.ScrollView }.scrollTo(0, 100_000)
            check(home, size, "home-levels-sa2b-end", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
        }
        assertTrue(find(levels, "5 / 20") != null)
        page("settings", "Settings") {}.let { home ->
            assertTrue(find(home, "2 of 11 games, SA2B") != null)
            val sheet = generateSequence(find(home, "Graphics")) { it.parent as? View }.first { it is android.widget.ScrollView }
            assertFalse("all groups fit", sheet.canScrollVertically(1))
            // Back goes to the groups, then to the main menu. Only what is on the screen can be found.
            fun settle() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
            (find(home, "Graphics")!!.parent as View).performClick(); settle()
            assertTrue(find(home, "Aspect ratio") != null && find(home, "Frame rate") != null && find(home, "Guide, bug report") == null)
            @Suppress("DEPRECATION") home.onBackPressed(); settle()
            assertTrue(find(home, "Aspect ratio") == null && find(home, "Guide, bug report") != null)
            @Suppress("DEPRECATION") home.onBackPressed(); settle()
            assertTrue(find(home, "Guide, bug report") == null && find(home, "Level select") != null)
        }
        page("settings-pad", "Settings > Input > Xbox or Nintendo buttons") {}.let { home ->
            fun send(code: Int) = listOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP).forEach { home.dispatchKeyEvent(android.view.KeyEvent(it, code)) }
            press2(home, "Nintendo")
            assertEquals(PadLayout.NINTENDO, App.pad(app).layout)
            send(96)
            check(home, size, "settings-pad-nintendo", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
            press2(home, "Learn buttons")
            for (code in listOf(97, 96, 100)) send(code)
            check(home, size, "settings-pad-asks", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
            send(100); send(99)
            assertTrue("A and B, X and Y were the other way round", App.pad(app).run { letter(97) == 0 && letter(99) == 3 && layout == PadLayout.NINTENDO })
            press2(home, "Xbox")
            assertTrue(App.pad(app).usual && App.pad(app).layout == PadLayout.XBOX)
        }
        page("settings-art", "Settings > General > Link IGDB or ScreenScraper") {}
        App.prefs(app).edit().remove("controller").commit()
        for (group in listOf("Games", "General", "Graphics", "Input", "Help", "About")) page("settings-${group.lowercase()}", "Settings > $group") {}
        page("credits", "Settings > About") {}.let { home ->
            press(home.window.decorView, "Credits and licenses")
            check(home, size, "credits", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
            press(home.window.decorView, "Read the license")
            check(home, size, "license", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
            assertTrue(ArrayList<View>().also { home.window.decorView.findViewsWithText(it, "GNU GENERAL PUBLIC LICENSE", View.FIND_VIEWS_WITH_TEXT) }.isNotEmpty())
            assertTrue(Credit.all(home.assets).all { it.text(home.assets).isNotBlank() })
        }
        // The next version comes up by itself, stays away once skipped, and is there again for who asks.
        fun shown(home: Activity, text: String): Boolean {
            val until = System.currentTimeMillis() + 5000
            while (System.currentTimeMillis() < until) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300))
                if (find(home, text)?.isShown == true) return true
                Thread.sleep(10)
            }
            return false
        }
        val next = Release("99.1", "$SOURCE/releases/tag/v99.1", "$SOURCE/releases/download/v99.1/a.apk", 12_710_329, null)
        val usual = Updates.latest
        try {
            Updates.latest = { next }
            Updates.looked = false
            page("home-update", null) {}.let { home ->
                assertTrue(shown(home, "Emerald Garden 99.1 is out"))
                check(home, size, "home-update", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
                press(home.window.decorView, "Skip")
                assertTrue(shown(home, "Version 99.1 is out. Get it under About."))
            }
            Updates.looked = false
            page("home-update-skipped", null) {}.let { home ->
                assertTrue(shown(home, "Version 99.1 is out. Get it under About."))
                assertFalse(find(home, "Emerald Garden 99.1 is out")?.isShown == true)
                press(home.window.decorView, "Version 99.1 is out. Get it under About.")
                assertTrue(shown(home, "Version 99.1 is out."))
                (find(home, "Version 99.1 is out.")!!.parent as View).performClick()
                assertTrue(shown(home, "Check for updates"))
                press(home.window.decorView, "Check for updates")
                assertTrue(shown(home, "Emerald Garden 99.1 is out"))
            }
            Updates.latest = { throw java.io.IOException() }
            page("home-update-offline", "Settings > About") {}.let { home ->
                press(home.window.decorView, "Check for updates")
                assertTrue(shown(home, "Could not find out. Check your internet connection and try again."))
            }
            Updates.latest = { next.copy(version = "0.1") }
            page("home-update-none", "Settings > About") {}.let { home ->
                press(home.window.decorView, "Check for updates")
                assertTrue(shown(home, "You have the newest version, ${Updates.installed(app)}."))
            }
        } finally { Updates.latest = usual; Updates.looked = true }
        assertThrows(IllegalArgumentException::class.java) { App.add(app, Rom(rom.copyOf().also { "GM 12345678".toByteArray().copyInto(it, 0x180) })) }
        assertThrows("a Sonic 3 without what the app looks for", IllegalArgumentException::class.java) { App.add(app, Rom(Sonic3Test.fakeRom().copyOf(0x400))) }
        App.add(app, Rom(Sonic3Test.fakeRom()))
        App.add(app, Rom(rom))
        assertFalse("the new copy takes the place of the old one", old.exists())
        assertEquals(listOf("sonic2", "sonic3"), App.games(app).filter { !it.profile.onSa2b }.map { it.profile.game })
        journal.actCleared("sonic3:0:0", emptyList(), 0, null)
        // Sonic 1 comes before the others, wherever in the list the player adds it.
        val first = App.add(app, Rom(Sonic1Test.fakeRom()))
        assertEquals(listOf("sonic1", "sonic2", "sonic3"), App.games(app).filter { !it.profile.onSa2b }.map { it.profile.game })
        assertEquals("Green Hill Act 1", App.games(app).first().profile.firstAct.name)
        // A CD goes in as a .chd file, and does not get in the way of the others.
        assertThrows("another disc", IllegalArgumentException::class.java) { App.add(app, SonicCdTest.fakeDisc(listOf(1234, 5)).inputStream()) }
        assertFalse(File(app.noBackupFilesDir, "game.new").exists())
        val cd = App.add(app, SonicCdTest.sonicCd.inputStream()).single()
        assertEquals("a cartridge can still be added", "sonic1", App.add(app, Sonic1Test.fakeRom().inputStream()).single().game)
        assertEquals(listOf("sonic1", "sonic2", "sonic3", "soniccd").toSet(), App.games(app).filter { !it.profile.onSa2b }.map { it.profile.game }.toSet())
        page("home-four-games", "Level select > Sonic CD") {}.let { home -> assertTrue(find(home, "0 / 21") != null && find(home, "Stardust Speedway") != null) }
        page("home-four-games-setup", "Settings > Games") {}
        val advance = listOf("ASOE", "A2NE", "B3SE").mapIndexed { i, code -> java.io.File(app.noBackupFilesDir, "game-sonicadvance${if (i == 0) "" else "${i + 1}"}.gba").apply { writeBytes(AdvanceTest.header("SONICADVANC${i + 1}", code)) } }
        assertEquals(listOf("Sonic Advance", "Sonic Advance 2", "Sonic Advance 3"), App.games(app).filter { !it.profile.onSa2b }.map { it.profile.title }.takeLast(3))
        page("home-advance", "Level select > Sonic Advance 2") {}.let { home -> assertTrue(find(home, "0 / 23") != null) }
        page("home-advance-setup", "Settings > Games") {}
        // The main menu with everything there, as each of the three. The page on GitHub shows these.
        for (r in Runner.entries.reversed()) { App.runner(app, r); page("home-full-${r.id}", null) {} }
        page("settings-games-shine", "Settings > Games") {}.let { home ->
            val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            val uri = android.net.Uri.parse("content://test/${size.name}.md")
            org.robolectric.Shadows.shadowOf(app.contentResolver).registerInputStream(uri, java.io.ByteArrayInputStream(Sonic1Test.fakeRom()))
            HomeActivity::class.java.getDeclaredMethod("onActivityResult", Int::class.java, Int::class.java, android.content.Intent::class.java).apply { isAccessible = true }
                .invoke(home, 1 + Part.GAMES.ordinal, Activity.RESULT_OK, android.content.Intent().setData(uri))
            fun marks() = ArrayList<View>().also { home.window.decorView.findViewsWithText(it, "Sonic 1", View.FIND_VIEWS_WITH_TEXT) }.filter { it.isShown }
                .flatMap { v -> ((v as TextView).text as? android.text.Spanned)?.let { it.getSpans(0, it.length, ShineSpan::class.java).toList() }.orEmpty() }
            val until = System.currentTimeMillis() + 5000
            while (marks().isEmpty() && System.currentTimeMillis() < until) { if (looper.isIdle) Thread.sleep(5) else looper.runOneTask() }
            assertEquals(1, marks().size)
            // Frames move the clock here, so go on one by one.
            val then = android.os.SystemClock.uptimeMillis() + 700
            while (android.os.SystemClock.uptimeMillis() < then) if (looper.isIdle) looper.idleFor(java.time.Duration.ofMillis(5)) else looper.runOneTask()
            assertEquals("it still shines", 1, marks().size)
            // Not with check(), which waits until everything stands still.
            val content = home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            android.graphics.Bitmap.createBitmap(size.width, size.height, android.graphics.Bitmap.Config.ARGB_8888).also { content.draw(android.graphics.Canvas(it)) }
                .let { b -> File("build/screens/settings-games-shine-${size.name}.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
            looper.idleFor(java.time.Duration.ofSeconds(3))
            assertEquals("it ends", 0, marks().size)
            assertTrue(find(home, "Sonic 1 \u2713") != null)
        }
        advance.forEach { it.delete() }
        assertTrue(File(app.noBackupFilesDir, "game-${cd.game}.chd").delete())
        val three = page("home-three-games", "Level select > Sonic 1") {}
        assertTrue(find(three, "0 / 19") != null && find(three, "Final Zone") != null)
        assertTrue(File(app.noBackupFilesDir, "game-${first.single().game}.md").delete())
        page("home-two-games", "Level select") {}.let { home -> assertTrue(find(home, "1 of 12 levels cleared") != null && find(home, "5 of 20 levels cleared") != null) }
        val both = page("home-two-games-2", "Level select > Sonic 2") {}
        page("home-two-games-3", "Level select > Sonic 3") {}.let { home ->
            val sheet = generateSequence(find(home, "Launch Base")) { it.parent as? View }.first { it is android.widget.ScrollView }
            sheet.scrollTo(0, 100_000)
            for (act in listOf("Hydrocity Act 2, locked", "Launch Base Act 2, locked")) {
                val found = ArrayList<View>().also { home.window.decorView.findViewsWithText(it, act, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION) }
                assertTrue("$act can be seen", found.single().run { height >= 47 * size.density && (parent.parent as View).height < 200 * size.density })
            }
            check(home, size, "home-two-games-3", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
        }
        // The cheat opens everything, at once, and counts nothing as cleared.
        page("settings-cheat", "Settings > General") {}.let { home ->
            val cheat = generateSequence(find(home, "Cheats")) { it.parent as? View }.first { v -> ArrayList<View>().also { v.findViewsWithText(it, "On", View.FIND_VIEWS_WITH_TEXT) }.any { it.hasOnClickListeners() } }
            ArrayList<View>().also { cheat.findViewsWithText(it, "On", View.FIND_VIEWS_WITH_TEXT) }.first { it.hasOnClickListeners() }.performClick()
            assertTrue(App.allLevels(app))
            generateSequence(find(home, "Cheats")) { it.parent as? View }.first { it is android.widget.ScrollView }.scrollTo(0, 100_000)
            check(home, size, "settings-cheat", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0))
        }
        val locked = { home: Activity -> ArrayList<View>().also { home.window.decorView.findViewsWithText(it, ", locked", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION) }.size }
        assertEquals("without the cheat all but the cleared ones and those after them wait", 11, locked(both))
        page("home-levels-cheat", "Level select > Sonic 2") {}.let { home ->
            assertEquals(0, locked(home))
            assertTrue(find(home, "5 / 20") != null)
        }
        page("settings-games-both", "Settings > Games") {}
        // Sonic & Knuckles goes under Sonic 3 by itself, and brings Knuckles to the menu.
        assertEquals(Runner.SONIC, App.runner(app))
        App.prefs(app).edit().remove("allLevels").commit()
        page("home-no-knuckles", null) {}.let { home -> press(home.window.decorView, "Knuckles"); assertEquals("not in these games", Runner.SONIC, App.runner(app)); press(home.window.decorView, "Tails"); assertEquals(Runner.TAILS, App.runner(app)) }
        assertEquals(listOf("Sonic & Knuckles"), App.add(app, Rom(KnucklesTest.fakeRom())).map { it.title })
        assertEquals(listOf("Sonic 2", "Sonic 3", "Sonic 3 & Knuckles"), App.games(app).filter { !it.profile.onSa2b }.map { it.profile.title })
        App.add(app, Rom(KnucklesTest.fakeRom()))
        assertEquals("alone it does not take the place of both", listOf("Sonic 2", "Sonic 3", "Sonic 3 & Knuckles"), App.games(app).filter { !it.profile.onSa2b }.map { it.profile.title })
        page("home-knuckles", null) {}.let { home -> press(home.window.decorView, "Knuckles"); assertEquals(Runner.KNUCKLES, App.runner(app)); check(home, size, "home-knuckles", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)) }
        page("home-levels-knuckles", "Level select > Sonic 3") {}.let { home -> generateSequence(find(home, "Launch Base")) { it.parent as? View }.first { it is android.widget.ScrollView }.scrollTo(0, 100_000); check(home, size, "home-levels-knuckles-end", home.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)) }
        page("settings-games-knuckles", "Settings > Games") {}.let { home ->
            for (title in listOf("Sonic 3", "Sonic & Knuckles", "Sonic 3 & Knuckles")) assertTrue(title, find(home, "$title \u2713") != null)
        }
        // Alone it has its own line too.
        App.games(app).forEach { it.file.delete() }
        page("settings-games-none", "Settings > Games") {}.let { home -> assertTrue(find(home, "Sonic & Knuckles") != null) }
        assertEquals(listOf("Sonic & Knuckles"), App.add(app, Rom(KnucklesTest.fakeRom())).map { it.title })
        page("settings-games-knuckles-alone", "Settings > Games") {}.let { home ->
            assertTrue(find(home, "Sonic & Knuckles \u2713") != null && find(home, "Sonic 3 & Knuckles") != null)
        }
        App.games(app).forEach { it.file.delete() }
        File(app.filesDir, "journal.json").delete()
        App.prefs(app).edit().clear().commit()
    }

    /** Presses the one that can be seen. */
    private fun press2(home: Activity, text: String) = ArrayList<View>().also { home.window.decorView.findViewsWithText(it, text, View.FIND_VIEWS_WITH_TEXT) }.first { it.isShown && it.hasOnClickListeners() }.performClick()

    private fun find(home: Activity, text: String): View? {
        val found = ArrayList<View>()
        home.window.decorView.findViewsWithText(found, text, View.FIND_VIEWS_WITH_TEXT)
        return found.firstOrNull { (it as? TextView)?.text?.toString() == text }
    }
}
