package app.emeraldgarden.phase0

import org.json.JSONArray
import org.json.JSONObject

/** One act of a profile. */
class Act(val name: String, val zone: Int, val act: Int, val enemyCount: Int, val startX: Int, val endX: Int)

/** A game profile, as read from /profiles. All game-specific values come from here. */
class Profile(json: String) {
    private val root = JSONObject(json)
    private val memory = root.getJSONObject("memory")
    private val defeated = root.getJSONObject("enemyDefeated")
    private val table = defeated.getJSONObject("table")

    val id: String = root.getString("id")
    val headerVersion: String = root.getString("headerVersion")

    val gameMode = memory.hex("gameMode")
    val levelMode = memory.hex("levelMode")
    val titleCardFlag = memory.hex("titleCardFlag")
    val zone = memory.hex("zone")
    val act = memory.hex("act")
    val rings = memory.hex("rings")
    val lives = memory.hex("lives")
    val timerMinute = memory.hex("timerMinute")
    val lastCheckpoint = memory.hex("lastCheckpoint")
    val playerX = memory.hex("playerX")

    val tableStart = table.hex("start")
    val tableEnd = table.hex("end")
    val stride = table.hex("stride")
    val idOffset = table.hex("id")
    val spawnOffset = table.hex("spawnId")
    val becomes = defeated.hex("becomes")
    val enemyIds: Set<Int> = defeated.getJSONArray("enemyIds").let { a -> (0 until a.length()).map { parseHex(a.getString(it)) }.toSet() }

    val acts: List<Act> = root.getJSONArray("acts").objects().map {
        val start = it.getJSONObject("start")
        val progress = it.getJSONObject("progress")
        Act(it.getString("name"), start.getInt("zone"), start.getInt("act"), it.getInt("enemyCount"), progress.hex("startX"), progress.hex("endX"))
    }

    fun act(zone: Int, act: Int): Act? = acts.firstOrNull { it.zone == zone && it.act == act }

    private companion object {
        fun parseHex(s: String) = s.removePrefix("0x").toInt(16)
        fun JSONObject.hex(key: String) = parseHex(getString(key))
        fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    }
}
