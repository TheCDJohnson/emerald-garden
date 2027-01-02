package app.emeraldgarden

import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.ItemType
import org.json.JSONObject

/** Something from the black market, by the game's own numbers. */
data class MarketItem(val category: Int, val id: Int)

/** Everything the app knows about one version of SA2B, as read from /profiles. */
class GardenProfile(json: String) {
    private val root = JSONObject(json)
    private val memory = root.getJSONObject("memory")
    private val modes = root.getJSONObject("modes")
    private val menu = root.getJSONObject("menu")
    private val chao = root.getJSONObject("chaoWorld")
    private val stock = root.getJSONObject("stock")
    private val floor = chao.getJSONObject("floor")
    private val kinds = root.getJSONObject("kinds")

    val id: String = root.getString("id")
    val discId: String = root.getString("discId")

    val activeModule = memory.hex("activeModule")
    val moduleBss = memory.hex("moduleBss")
    val moduleManager = memory.hex("moduleManager")
    val topMode = memory.hex("topMode")
    val nextMode = memory.hex("nextMode")
    val transition = memory.hex("transition")
    val stageEntryMode = memory.hex("stageEntryMode")
    val demoMode = memory.hex("demoMode")
    val twoPlayer = memory.hex("twoPlayer")
    val playMode = memory.hex("playMode")
    val stageNumber = memory.hex("stageNumber")
    val playerCharacter = memory.hex("playerCharacter")
    val stageStep = memory.hex("stageStep")
    val saveCardChannel = memory.hex("saveCardChannel")
    val codeStart = memory.hex("codeStart")
    val codeEnd = memory.hex("codeEnd")

    val modeLogos = modes.getInt("logos")
    val modeMovie = modes.getInt("movie")
    val modeMenu = modes.getInt("menu")
    val modeStageStart = modes.getInt("stageStart")
    val modeStage = modes.getInt("stage")

    val menuName: String = menu.getString("name")
    val menuHeader = menu.hex("headerInData")
    val menuControl = menu.hex("controlInBss")
    val menuCardPanel = menu.hex("cardPanelPointerInData")
    val menuTitle = menu.getInt("title")
    val menuMain = menu.getInt("main")
    val menuFiles = menu.getInt("fileSelect")
    val filesCard = menu.getInt("chooseCard")
    val filesFile = menu.getInt("chooseFile")
    val filesConfirm = menu.getInt("confirmFile")
    val panelFileCount = menu.hex("fileCount")
    val panelNewFile = menu.hex("newFile")
    val panelChoice = menu.hex("choice")

    val chaoName: String = chao.getString("name")
    val chaoStage = chao.hex("stageNumber")
    val sonic = chao.getInt("sonic")
    val playStep = chao.getInt("playStep")
    val pauseStep = chao.getInt("pauseStep")
    /** How many rows the pause menu has. The game sets it as a player opens the menu. */
    val pauseRows = chao.hex("pauseRows")
    /** The row the player is on, and which of them quits. */
    val pauseRow = chao.hex("pauseRow")
    val pauseQuit = chao.getInt("pauseQuit")
    /** While one of these bytes is not 0, the game does not pause. */
    val pauseLocks = chao.getJSONArray("pauseLocks").let { a -> (0 until a.length()).map { java.lang.Long.decode(a.getString(it)).toInt() } }
    /** What the pause menu sets when the player quits Chao World there. */
    val saveStep = chao.getInt("saveStep")
    val race = chao.getInt("race")
    /** The stage steps on the way out, after the game has saved. */
    val leaveSteps = chao.getJSONArray("leaveSteps").let { a -> (0 until a.length()).map(a::getInt) }
    val currentArea = chao.hex("currentArea")
    val lobby = chao.getInt("lobby")
    /** The neutral, hero and dark gardens. */
    val gardens = chao.getJSONArray("gardens").let { a -> (0 until a.length()).map(a::getInt) }
    val saveBusy = chao.hex("saveBusyInBss")
    val saved = chao.hex("savedInBss")

    val stockCount = stock.hex("count")
    val stockFirst = stock.hex("firstItem")
    /** Shadow, Eggman, Rouge and those in their place carry a stock of their own, this much further on. */
    val stockDark = stock.hex("darkSide")
    val stockStride = stock.getInt("stride")
    val stockTimer = stock.getInt("timer")
    val stockMax = stock.getInt("max")

    /** Dolphin's settings file for this game, with the code for a 16:9 picture switched on. */
    val wideSettings: String = root.getJSONObject("wide").let { w ->
        val name = "$" + w.getString("name")
        val lines = w.getJSONArray("code").let { a -> (0 until a.length()).map(a::getString) }
        (listOf("[Gecko]", name) + lines + listOf("[Gecko_Enabled]", name)).joinToString("\n", postfix = "\n")
    }

    /** What the app needs in a stage. */
    val stages = StageMap(root.getJSONObject("stages"))

    /** The rings from all stages together, which the black market takes as money. Part of the main save. */
    val ringTotal = root.getJSONObject("rings").hex("total")
    val ringMax = root.getJSONObject("rings").getInt("max")

    /** The items the game keeps on the garden floor, one record per memory card slot. */
    val floorItems = floor.hex("inBss") + floor.hex("items")
    val floorCard = floor.hex("cardStride")
    val floorStride = floor.hex("stride")
    val floorCount = floor.getInt("count")
    val floorFree = floor.getInt("free")
    val maxKind = floor.getInt("maxKind")

    /** Everything that lies in a garden, and what the game notes about it for the save. */
    val world = World(root.getJSONObject("world"))

    inner class World(o: JSONObject) {
        val list = o.hex("listInBss")
        val count = o.hex("countInBss")
        /** 1 once the game has noted the garden for the save, in the pause step. */
        val noted = o.hex("notedInBss")
        val places = o.getInt("places")
        val stride = o.hex("stride")
        val record = o.hex("record")
        val task = o.hex("task")
        val work = o.hex("work")
        val size = o.hex("size")
        val position = o.hex("position")
        val area = o.hex("area")
        val state = o.hex("state")
        val at = o.hex("at")
        val categories = o.getJSONArray("categories").let { a -> List(a.length()) { a.getInt(it) } }
        val fruit = o.getInt("fruit")
    }

    /** What the player bought at the black market and the game has not dropped yet. */
    val bought = Bought(root.getJSONObject("bought"))

    /** Offsets are in the garden save record, except the first two. */
    inner class Bought(o: JSONObject) {
        val count = o.hex("countInBss")
        val list = o.hex("listInBss")
        val max = o.getInt("max")
        val flags = o.hex("flags")
        val gardens = listOf(o.hex("heroOpen"), o.hex("darkOpen"))
        /** The places for chao the game keeps free for each garden that is not open yet. */
        val closedGarden = o.getInt("closedGarden")
        val chaoType = o.hex("chao") + o.hex("chaoType")
        val chaoStride = o.hex("chaoStride")
        val chaoCount = o.getInt("chaoCount")
        val egg = o.getJSONObject("categories").getJSONObject("egg").getInt("number")
        /** By category number. [places] is 0 for eggs, which do not lie on the floor. */
        val categories: Map<Int, Category> = o.getJSONObject("categories").let { all ->
            all.keys().asSequence().map(all::getJSONObject).associate {
                it.getInt("number") to Category(it.getInt("maxId"), if (it.has("floor")) it.hex("floor") else 0, it.optInt("places"))
            }
        }
        private val numbers = o.getJSONObject("categories").let { all -> all.keys().asSequence().associate { ItemType.valueOf(it.uppercase()) to all.getJSONObject(it).getInt("number") } }
        private val ids = o.getJSONObject("ids")
        /** The other way round. */
        val itemOf: Map<MarketItem, Item> = ids.keys().asSequence().map { Item(ItemType.valueOf(it.substringBefore(':').uppercase()), it.substringAfter(':')) }.associateBy(::item)
        fun item(item: Item) = MarketItem(numbers.getValue(item.type), ids.getInt(item.toString()))
    }
    class Category(val maxId: Int, val floor: Int, val places: Int)

    /** Where a chao's record keeps its name and stats, and how to find the chao in Sonic's hands. */
    val record = ChaoRecord(root.getJSONObject("chao"))

    inner class ChaoRecord(o: JSONObject) {
        val name = o.hex("name")
        val nameLength = o.getInt("nameLength")
        val progress = o.hex("progress")
        val grade = o.hex("grade")
        val level = o.hex("level")
        val points = o.hex("points")
        val type = o.hex("type")
        val place = o.hex("place")
        val id = o.hex("id")
        /** The game's number for each stat. */
        val stats: Map<ChaoStat, Int> = o.getJSONObject("stats").let { s -> ChaoStat.entries.associateWith { s.getInt(it.name.lowercase()) } }
        val egg = o.getInt("egg")
        val maxType = o.getInt("maxType")
        val maxLevel = o.getInt("maxLevel")
        val maxGrade = o.getInt("maxGrade")
        /** What a chao took on from animals, a byte for each place on its body: the number of the animal, up to [partMax], or -1. */
        val parts = o.hex("parts")
        val partCount = o.getInt("partCount")
        val partMax = o.getInt("partMax")
        /** Which animals a chao got since it was last born, a bit for each: the one of animal 0 is the lowest. The game's own test for a chaos chao asks for all of them. */
        val animals = o.hex("animals")
        /** Pointers: the player, what they hold, its work, and there the chao's record. */
        val player = o.hex("player")
        val held = o.hex("held")
        val heldWork = o.hex("heldWork")
        val heldRecord = o.hex("heldRecord")
    }

    /** Where a chao's record keeps its needs, from 0 to [Needs.max]. */
    val needs = Needs(root.getJSONObject("needs"))

    inner class Needs(o: JSONObject) {
        val max = o.getInt("max")
        val hunger = o.hex("hunger")
        /** What makes a chao sleep: how sleepy it is, how deep it sleeps, and how tired it is. */
        val sleep = listOf(o.hex("sleepy"), o.hex("sleepDepth"), o.hex("tired"))
    }

    val life = Life(root.getJSONObject("life"))

    /** Where a chao's record keeps how old it is and what becomes of it, and the numbers the game goes by. */
    inner class Life(o: JSONObject) {
        val happiness = o.hex("happiness")
        val age = o.hex("age")
        val adultAge = o.hex("adultAge")
        val left = o.hex("left")
        val most = o.hex("most")
        val rebirths = o.hex("rebirths")
        val timer = o.hex("timer")
        val runPower = o.hex("runPower")
        val swimFly = o.hex("swimFly")
        val darkHero = o.hex("darkHero")
        val growth = o.hex("growth")
        val stress = o.hex("stress")
        val health = o.hex("health")
        val child = o.getInt("child")
        val firstAdult = o.getInt("firstAdult")
        val firstChaos = o.getInt("firstChaos")
        val lastChaos = o.getInt("lastChaos")
        private val r = o.getJSONObject("rules")
        /** From the module's header to the rules. */
        val rules = r.hex("inData") - r.hex("headerInData")
        val evolveAt = r.hex("evolveAt")
        val normalUnder = r.hex("normalUnder")
        val neutralUnder = r.hex("neutralUnder")
        val growthPerAge = r.hex("growthPerAge")
        val rebirthHappiness = r.hex("rebirthHappiness")
        val rebirthStress = r.hex("rebirthStress")
        val ageInterval = r.hex("ageInterval")
    }

    val music = Music(root.getJSONObject("music"))

    /** The game's list of song names, and the work of the part that plays them. */
    inner class Music(o: JSONObject) {
        val work = o.hex("work")
        val names = o.hex("names")
        val count = o.getInt("count")
        val timer = o.hex("timer")
        val state = o.hex("state")
        val handle = o.hex("handle")
        val requested = o.hex("requested")
        val pending = o.hex("pending")
        val current = o.hex("current")
    }

    val cast = Cast(root.getJSONObject("characters"))

    /** The game's number for a character. The game makes those in [second] in place of another one, and only for two players. */
    inner class Cast(o: JSONObject) {
        val special = o.hex("special")
        val twoPlayerOffset = o.hex("twoPlayerOffset")
        val specialOffset = o.hex("specialOffset")
        private val numbers = o.getJSONObject("numbers")
        private val second = o.getJSONObject("second")
        fun number(hero: Hero): Int = numbers.getInt(base(hero).id)
        /** The game goes by the character's number too: the odd ones are on the Dark side. */
        fun dark(hero: Hero) = number(hero) % 2 != 0
        fun base(hero: Hero): Hero = second.optJSONObject(hero.id)?.let { Hero.of(it.getString("as")) } ?: hero
        /** The function that makes the character [hero] takes the place of, or null when the game makes [hero] itself. */
        fun create(hero: Hero): Int? = second.optJSONObject(hero.id)?.hex("create")
    }

    val statsBox = StatsBox(root.getJSONObject("statsBox"))

    /** The game's box with the stats of a chao: its task, its work and what is in there. */
    inner class StatsBox(o: JSONObject) {
        val task = o.hex("taskInBss")
        val work = o.hex("work")
        val mode = o.hex("mode")
        val lastMode = o.getInt("lastMode")
        val x = o.hex("x")
        val y = o.hex("y")
        val goalX = o.hex("goalX")
        val record = o.hex("record")
        val usualY = o.getDouble("usualY").toFloat()
    }

    val prompt = Prompt(root.getJSONObject("prompt"))

    /** The game's list of actions and their words, and what it looks at before it shows one next to the B button. */
    inner class Prompt(o: JSONObject) {
        val list = o.hex("list")
        val length = o.getInt("length")
        /** By the number of a character, the place in the list where their own moves start. */
        val own: Map<Int, Int> = o.getJSONObject("own").let { m -> m.keys().asSequence().associate { it.toInt() to m.getInt(it) } }
        val starts = (listOf(0) + own.values).distinct()
        val words = o.hex("words")
        val shown = o.hex("shown")
        val covered = o.hex("covered")
        val button = o.hex("button")
        val pad = o.hex("pad")
        val base = o.hex("base")
        val character = o.hex("character")
        val actions = o.hex("actions")
        val count = o.hex("count")
        val selected = o.hex("selected")
    }

    val camera = Camera(root.getJSONObject("camera"))

    /** The camera's task and its work, which has the [goal] the camera follows, and the player's work with their [position]. */
    inner class Camera(o: JSONObject) {
        val task = o.hex("taskInBss")
        val header = o.hex("headerInData")
        val distance = o.hex("distanceInData")
        val player = o.hex("player")
        val work = o.hex("work")
        val position = o.hex("position")
        val goal = o.hex("goal")
        val targetHeight = o.hex("targetHeight")
        val height = o.hex("height")
    }

    val scene = Scene(root.getJSONObject("scene"))

    /** What the graphics settings need: the function whose first call ends the scene, the copy around the shadows, and the eye's place. */
    inner class Scene(o: JSONObject) {
        val end = o.hex("end")
        val shadowMarker = o.hex("shadowMarker")
        val eye = o.hex("eye")
    }

    /** Where the garden's save records begin, one per memory card slot. */
    val saveRecord = floor.hex("inBss")

    /** The game's number for an item. */
    fun kind(item: Item): Int = kinds.getInt(item.toString())

    /** The other way round: the animals and crystals. */
    val itemOf: Map<Int, Item> = kinds.keys().asSequence().associate { kinds.getInt(it) to Item(ItemType.valueOf(it.substringBefore(':').uppercase()), it.substringAfter(':')) }

    private fun JSONObject.hex(key: String) = getString(key).removePrefix("0x").toLong(16).toInt()
}
