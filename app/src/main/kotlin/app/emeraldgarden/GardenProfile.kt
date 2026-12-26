package app.emeraldgarden

import app.emeraldgarden.haul.Item
import org.json.JSONObject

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
    val previousArea = chao.hex("previousArea")
    val currentArea = chao.hex("currentArea")
    val nextArea = chao.hex("nextArea")
    val lobby = chao.getInt("lobby")
    val garden = chao.getInt("neutralGarden")
    val saveBusy = chao.hex("saveBusyInBss")
    val saved = chao.hex("savedInBss")

    val stockCount = stock.hex("count")
    val stockFirst = stock.hex("firstItem")
    val stockStride = stock.getInt("stride")
    val stockTimer = stock.getInt("timer")
    val stockMax = stock.getInt("max")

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

    /** The game's number for an item. */
    fun kind(item: Item): Int = kinds.getInt(item.toString())

    private fun JSONObject.hex(key: String) = getString(key).removePrefix("0x").toLong(16).toInt()
}
