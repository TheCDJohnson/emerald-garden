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
    val stockStride = stock.getInt("stride")
    val stockTimer = stock.getInt("timer")
    val stockMax = stock.getInt("max")

    /** Dolphin's settings file for this game, with the code for a 16:9 picture switched on. */
    val wideSettings: String = root.getJSONObject("wide").let { w ->
        val name = "$" + w.getString("name")
        val lines = w.getJSONArray("code").let { a -> (0 until a.length()).map(a::getString) }
        (listOf("[Gecko]", name) + lines + listOf("[Gecko_Enabled]", name)).joinToString("\n", postfix = "\n")
    }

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
        /** Pointers: the player, what they hold, its work, and there the chao's record. */
        val player = o.hex("player")
        val held = o.hex("held")
        val heldWork = o.hex("heldWork")
        val heldRecord = o.hex("heldRecord")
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

    /** Where the garden's save records begin, one per memory card slot. */
    val saveRecord = floor.hex("inBss")

    /** The game's number for an item. */
    fun kind(item: Item): Int = kinds.getInt(item.toString())

    private fun JSONObject.hex(key: String) = getString(key).removePrefix("0x").toLong(16).toInt()
}
