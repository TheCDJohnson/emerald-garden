package app.emeraldgarden

import org.json.JSONArray
import org.json.JSONObject

/** One act the app can start. */
class Act(val key: String, val name: String, val zone: Int, val act: Int, /** The zone and act the game goes to once this one is cleared, in one word. */ val next: Int, val enemyCount: Int, val startX: Int, val endX: Int, val checkpoints: List<Int>,
    /** The color the app gives the zone. */
    val color: String = "#2E9E4F",
    /** Can come up at random. */
    val random: Boolean = true,
    /** False when the game does not number the enemies here. Each then counts once, which is right where none comes back. */
    val enemiesHaveIds: Boolean = true,
    /** The object the player rides through the whole act, or 0. */
    val carrier: Int = 0,
) {
    /** The name without the act, for example "Hill Top", and then the act alone. */
    val zoneName get() = name.substringBeforeLast(" Act ")
    val actName get() = "Act " + name.substringAfterLast(" Act ", "1")

    /** How far along [x] is, from 0 to 1. */
    fun progress(x: Int) = ((x - startX).toFloat() / (endX - startX)).coerceIn(0f, 1f)
}

/** A game profile, as read from /profiles. All game-specific values come from here. */
class Profile(json: String) {
    private val root = JSONObject(json)
    private val memory = root.getJSONObject("memory")
    private val defeated = root.getJSONObject("enemyDefeated")
    private val table = defeated.getJSONObject("table")
    private val fromParent = defeated.getJSONObject("spawnIdFromParent")

    val id: String = root.getString("id")
    /** The game's short name, for lists. */
    val title: String = root.getString("title")
    val headerVersion: String = root.getString("headerVersion")

    val gameMode = memory.hex("gameMode")
    val levelMode = memory.hex("levelMode")
    val titleCardFlag = memory.hex("titleCardFlag")
    val specialStageMode = memory.hex("specialStageMode")
    val endingMode = memory.hex("endingMode")
    val zone = memory.hex("zone")
    val act = memory.hex("act")
    /** Not 0 makes the game load the level in [zone] and [act]. This is how it goes to the next act itself. */
    val restart = memory.hex("restart")
    /** Goes up by one each frame a level runs, except while [paused] is not 0. */
    val frameCounter = memory.hex("frameCounter")
    val paused = memory.hex("paused")
    val lives = memory.hex("lives")
    val lastCheckpoint = memory.hex("lastCheckpoint")
    val rings = memory.hex("rings")
    val timerMinute = memory.hex("timerMinute")
    val timerSecond = memory.hex("timerSecond")
    val scrollLock = memory.hex("scrollLock")
    val startLives = root.getInt("startLives")

    val player = Player(root.getJSONObject("player"))
    val invincible = InvincibleValues(root.getJSONObject("invincible"))

    val tableStart = table.hex("start")
    val stride = table.hex("stride")
    val slots = (table.hex("end") - tableStart) / stride
    val idOffset = table.hex("id")
    val statusOffset = table.hex("status")
    val spawnOffset = table.hex("spawnId")
    val routineOffset = table.hex("routine")
    val becomes = defeated.hex("becomes")
    /** The status bit the game sets when the player broke the enemy. Without it, the enemy blew itself up. */
    val byPlayer = defeated.hex("byPlayer")
    val enemyIds: Set<Int> = defeated.getJSONArray("enemyIds").let { a -> (0 until a.length()).map { parseHex(a.getString(it)) }.toSet() }
    /** This object is a part of an enemy and has no spawn ID. The object at the address in [parentOffset] has it. */
    val partId = fromParent.hex("id")
    val parentOffset = fromParent.hex("parent")
    /** Objects that must not appear, as ID and routine. */
    val removeObjects: List<Pair<Int, Int>> = root.getJSONArray("removeObjects").objects().map { it.hex("id") to it.hex("routine") }

    val acts: List<Act> = root.getJSONArray("acts").objects().map {
        val zone = it.hex("zone")
        val act = it.getInt("act")
        Act(
            "${root.getString("game")}:$zone:$act", it.getString("name"), zone, act, it.getString("next").let { n -> if (n == "ending") ENDING else parseHex(n) }, it.getInt("enemyCount"), it.hex("startX"), it.hex("endX"),
            it.getJSONArray("checkpoints").let { a -> (0 until a.length()).map { i -> parseHex(a.getString(i)) } },
            it.getString("color"), it.optBoolean("random", true), it.optBoolean("enemiesHaveIds", true), it.optString("carrier").let { c -> if (c.isEmpty()) 0 else parseHex(c) },
        )
    }
    val wide = WidePicture(root.getJSONObject("wide"))
    /** Where everyone's very first playthrough begins. */
    val firstAct: Act = root.getJSONObject("firstAct").let { f -> acts.first { it.zone == f.hex("zone") && it.act == f.getInt("act") } }

    /** Offsets and values of the player's object. */
    class Player(o: JSONObject) {
        val base = o.hex("base")
        val x = base + o.hex("x")
        val y = base + o.hex("y")
        val xSpeed = base + o.hex("xSpeed")
        val ySpeed = base + o.hex("ySpeed")
        val groundSpeed = base + o.hex("groundSpeed")
        val animation = base + o.hex("animation")
        val status = base + o.hex("status")
        val routine = base + o.hex("routine")
        val air = base + o.hex("air")
        val heldBy = base + o.hex("heldBy")
        val safeTime = base + o.hex("safeTime")
        val artTile = base + o.hex("artTile")
        val solidBits = base + o.hex("solidBits")
        val playing = o.getInt("playing")
        val dead = o.getInt("dead")
        val inAir = o.hex("inAir")
        val rolling = o.hex("rolling")
        val onObject = o.hex("onObject")
        val walking = o.getInt("walking")
    }

    class InvincibleValues(o: JSONObject) {
        /** Frames of "cannot be hurt" to keep on the clock. Chosen so the sprite does not blink and rings can still be picked up. */
        val safeTime = o.hex("safeTime")
        val air = o.getInt("air")
        val lastMinute = o.getInt("lastMinute")
        val lastSecond = o.getInt("lastSecond")
        val backToSecond = o.getInt("backToSecond")
    }

    /** The act before [act] in the game. */
    fun before(act: Act) = acts.getOrNull(acts.indexOf(act) - 1)

    /** The player may pick [act]: it is in [cleared], or it never comes up at random and the act before it is. */
    fun open(act: Act, cleared: Set<String>) = act.key in cleared || (!act.random && before(act)?.key in cleared)

    companion object {
        /** Stands for the game's ending as what comes after an act. */
        const val ENDING = -1
        private fun parseHex(s: String) = s.removePrefix("0x").toInt(16)
        private fun JSONObject.hex(key: String) = parseHex(getString(key))
        private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    }
}
