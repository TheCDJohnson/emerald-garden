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
    /** The number the game gives the first checkpoint of this act. */
    private val firstCheckpoint: Int = 1,
    /** The act runs on in the map of the next one, where everything is this much further left. */
    private val joins: Int = 0,
    /** The numbers of [checkpoints], where the game does not count them one by one. */
    private val checkpointNumbers: List<Int>? = null,
    /** Who can play this act, or null for everyone in the game. */
    val runners: Set<Runner>? = null,
    /** Takes the place of [next] for these. */
    private val nextFor: Map<Runner, Int> = emptyMap(),
    /** It ends with a boss. */
    val boss: Boolean = false,
) {
    fun next(runner: Runner) = nextFor[runner] ?: next
    /** Whether this act is cleared once the game goes to [place]. An act may have an exit for each player, and it counts whoever finds it. */
    fun leadsTo(place: Int) = place == next || place in nextFor.values

    /** The name without the act, for example "Hill Top", and then the act alone. */
    val zoneName get() = name.substringBeforeLast(" Act ")
    val actName get() = "Act " + name.substringAfterLast(" Act ", "1")

    /** Whether the app can tell how far along the player is. */
    val tracked get() = endX > startX
    /** How far along [x] is, from 0 to 1. [inNext] when the game is already in the map of the next act. */
    fun progress(x: Int, inNext: Boolean = false) = ((x + (if (inNext) joins else 0) - startX).toFloat() / (endX - startX)).coerceIn(0f, 1f)

    /** How many checkpoints the player has passed when the game says the last was [number]. */
    fun passed(number: Int) = checkpointNumbers?.count { it <= number } ?: (number - firstCheckpoint + 1).coerceAtLeast(0)
}

/**
 * A game profile, as read from /profiles. All game-specific values come from here.
 *
 * Some games tell objects apart by where their code is, which differs from version to version. Such a profile says how to
 * find the places in the player's own file, [rom], and names them with an @. Throws [IllegalArgumentException] when one is
 * not there.
 */
class Profile(json: String, rom: ByteArray? = null) {
    private val root = JSONObject(json)
    private val memory = root.getJSONObject("memory")
    private val defeated = root.getJSONObject("enemyDefeated")
    private val table = defeated.getJSONObject("table")
    private val fromParent = defeated.getJSONObject("spawnIdFromParent")
    private val code: Map<String, Int> = root.optJSONObject("code")?.let { all ->
        all.keys().asSequence().toList().associateWith { name ->
            val o = all.getJSONObject(name)
            val pattern = BytePattern(o.getString("find"))
            val file = requireNotNull(rom) { "this profile needs the game file" }
            val area = root.optJSONObject("codeIn")
            val end = area?.hex("end")?.coerceAtMost(file.size) ?: file.size
            val found = generateSequence(pattern.find(file, area?.hex("start") ?: 0, end)) { pattern.find(file, it + 1, end) }
                .map { at -> (0 until 4).fold(0) { n, i -> n shl 8 or (file[at + o.getInt("offset") + i].toInt() and 0xFF) } }.toSet()
            require(found.isNotEmpty()) { "This version of ${root.getString("title")} is not one the app knows. It has no \"$name\"." }
            // The game may do the same thing in two places.
            require(found.size == 1) { "This version of ${root.getString("title")} is not one the app knows. It has more than one \"$name\"." }
            found.single()
        }
    }.orEmpty()
    /** A number that says what an object is. */
    private fun kind(s: String) = if (s.startsWith("@")) code.getValue(s.drop(1)) else parseHex(s)

    val id: String = root.getString("id")
    /** The same for all versions of a game. The player has one of them in the app. */
    val game: String = root.getString("game")
    /** The game's short name, for lists. */
    val title: String = root.getString("title")
    val headerVersion: String = root.getString("headerVersion")
    val sha1: String = root.optString("sha1")

    val gameMode = memory.hex("gameMode")
    val levelMode = memory.hex("levelMode")
    val titleCardFlag = memory.hex("titleCardFlag")
    val specialStageMode = memory.hex("specialStageMode")
    val endingMode = memory.hex("endingMode")
    val zone = memory.hex("zone")
    val act = memory.hex("act")
    /** The zone and act the player is in, one byte each. Some games load the next act's map before the act is over, and have the truth here. */
    val shownAct = memory.optString("shownAct").let { if (it.isEmpty()) zone else parseHex(it) }
    /** Not 0 makes the game load the level in [zone] and [act]. This is how it goes to the next act itself. */
    val restart = memory.hex("restart")
    /** Goes up by one each frame a level runs, except while [paused] is not 0. */
    val frameCounter = memory.hex("frameCounter")
    val paused = memory.hex("paused")
    /** The game first fades out the screen before the act, and sets [frameCounter] to 0 after that. */
    val fadesFirst = memory.optBoolean("fadesFirst")
    /** Where the app asks a CD game for an act, or 0. The game takes requests in [waitMode], and that is also where it goes after a game over. */
    val request = memory.optString("request").let { if (it.isEmpty()) 0 else parseHex(it) }
    val waitMode = memory.optString("waitMode").let { if (it.isEmpty()) -1 else parseHex(it) }
    val lives = memory.hex("lives")
    val lastCheckpoint = memory.hex("lastCheckpoint")
    val rings = memory.hex("rings")
    val timerMinute = memory.hex("timerMinute")
    val timerSecond = memory.hex("timerSecond")
    val scrollLock = memory.hex("scrollLock")
    val startLives = root.getInt("startLives")
    /** Values to keep in the game's memory, two bytes each, as address and value. */
    val hold: List<Pair<Int, Int>> = root.optJSONArray("hold")?.objects().orEmpty().map { it.hex("address") to it.hex("value") }

    /** Who is in this game, and the number it gives them. */
    private val runners: Map<Runner, Int> = root.getJSONObject("players").let { o -> Runner.entries.filter { o.has(it.id) }.associateWith { o.getInt(it.id) } }
    /** Where the game keeps who plays, two bytes each. It looks there when a level loads. */
    private val runnerAt: List<Int> = root.getJSONObject("players").optJSONArray("addresses")?.let { a -> (0 until a.length()).map { parseHex(a.getString(it)) } }.orEmpty()
    /** Single bytes to set to 0 when the app starts an act, so that nothing from the act before comes along. */
    val clear: List<Int> = root.optJSONArray("clear")?.let { a -> (0 until a.length()).map { parseHex(a.getString(it)) } }.orEmpty()

    fun runners(act: Act): Set<Runner> = act.runners ?: runners.keys
    /** Who plays [act] when the player wants [runner]. */
    fun runner(act: Act, runner: Runner): Runner = runners(act).let { if (runner in it) runner else it.first() }
    /** Addresses and values that make the game load a level with [runner]. */
    fun choose(runner: Runner): List<Pair<Int, Int>> = runnerAt.map { it to runners.getValue(runner) }

    val player = Player(root.getJSONObject("player"))
    val invincible = InvincibleValues(root.getJSONObject("invincible"))

    val tableStart = table.hex("start")
    val stride = table.hex("stride")
    val slots = (table.hex("end") - tableStart) / stride
    val idOffset = table.hex("id")
    /** What an object is takes four bytes instead of one. */
    val longIds = table.optInt("idSize", 1) == 4
    val statusOffset = table.hex("status")
    val spawnOffset = table.hex("spawnId")
    val routineOffset = table.hex("routine")
    /** Without this, an object's spawn ID is one byte. With it, it is the address of the object's place in this list. */
    val spawnList: IntRange? = table.optJSONObject("spawnList")?.let { it.hex("start") until it.hex("end") }
    /** What a defeated enemy turns into, step by step. */
    val becomes: Set<Int> = defeated.getString("becomes").split('|').map(::kind).toSet()
    /** The status bit the game sets when the player broke the enemy. Without it, the enemy blew itself up. */
    val byPlayer = defeated.hex("byPlayer")
    /** Null when only enemies can be defeated by the player. */
    val enemyIds: Set<Int>? = defeated.optJSONArray("enemyIds")?.let { a -> (0 until a.length()).map { parseHex(a.getString(it)) }.toSet() }
    /** This object, or any when it is null, is a part of an enemy when it has no spawn ID. The object at the address in [parentOffset] has it. */
    val partId: Int? = fromParent.optString("id").ifEmpty { null }?.let(::parseHex)
    val parentOffset = fromParent.hex("parent")
    /** Objects that must not appear, as ID and routine. */
    val removeObjects: List<Pair<Int, Int>> = root.getJSONArray("removeObjects").objects().map { kind(it.getString("id")) to it.hex("routine") }

    val acts: List<Act> = root.getJSONArray("acts").objects().map {
        val zone = it.hex("zone")
        val act = it.getInt("act")
        Act(
            "$game:$zone:$act", it.getString("name"), zone, act, it.getString("next").let { n -> if (n == "ending") ENDING else parseHex(n) }, it.getInt("enemyCount"), it.hex("startX"), it.hex("endX"),
            it.getJSONArray("checkpoints").let { a -> (0 until a.length()).map { i -> parseHex(a.getString(i)) } },
            it.getString("color"), it.optBoolean("random", true), it.optBoolean("enemiesHaveIds", true), it.optString("carrier").let { c -> if (c.isEmpty()) 0 else parseHex(c) },
            it.optInt("firstCheckpoint", 1), it.optString("joins").let { j -> if (j.isEmpty()) 0 else parseHex(j) },
            it.optJSONArray("checkpointNumbers")?.let { a -> (0 until a.length()).map(a::getInt) },
            it.optJSONArray("for")?.let { a -> (0 until a.length()).map { i -> Runner.of(a.getString(i)) }.toSet() },
            it.optJSONObject("nextFor")?.let { o -> o.keys().asSequence().associate { who -> Runner.of(who) to o.hex(who) } }.orEmpty(),
            it.optBoolean("boss"),
        )
    }
    /** Null when the app cannot show this game in 16:9. */
    val wide: WidePicture? = root.optJSONObject("wide")?.let(::WidePicture)
    /** Null for a game that is not for the Game Boy Advance. These need nothing more for 16:9. */
    val advance: AdvanceGame? = root.optJSONObject("gba")?.let(::AdvanceGame)
    /** For the game that has the Tiny Chao Garden on it. */
    val tiny: TinyGame? = root.optJSONObject("tiny")?.let(::TinyGame)
    /** Dolphin plays it, from the disc that also has the Chao Garden. */
    val onSa2b = root.optString("system") == "gamecube"
    /** Null for a game on a cartridge. */
    val disc: DiscChanges? = root.optJSONObject("disc")?.let(::DiscChanges)
    /** Where everyone's very first playthrough begins. */
    val firstAct: Act = root.getJSONObject("firstAct").let { f -> acts.first { it.zone == f.hex("zone") && it.act == f.getInt("act") } }

    /** Offsets and values of the player's object. */
    class Player(o: JSONObject) {
        val base = o.hex("base")
        /** Some games keep this for the player alone, away from the player's object. The profile then has its address and not an offset. */
        private fun place(at: Int) = if (at < 0x100) base + at else at
        val x = base + o.hex("x")
        val y = base + o.hex("y")
        val xSpeed = base + o.hex("xSpeed")
        val ySpeed = base + o.hex("ySpeed")
        val groundSpeed = base + o.hex("groundSpeed")
        val animation = base + o.hex("animation")
        val status = base + o.hex("status")
        val routine = base + o.hex("routine")
        val air = place(o.hex("air"))
        val heldBy = place(o.hex("heldBy"))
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
        /** Bytes that clock takes. */
        val safeTimeSize = o.optInt("safeTimeSize", 2)
        val air = o.getInt("air")
        val lastMinute = o.getInt("lastMinute")
        val lastSecond = o.getInt("lastSecond")
        val backToSecond = o.getInt("backToSecond")
    }

    /** The acts one after the other, without the ones that are only for somebody else than [runner]. */
    fun inOrder(runner: Runner): List<Act> = runners.keys.let { all -> if (runner in all) runner else all.first() }.let { who -> acts.filter { who in runners(it) } }
    /** The act after [act] in [inOrder]. After the last one it starts over. */
    fun after(act: Act, runner: Runner): Act = inOrder(runner).let { it[(it.indexOf(act) + 1) % it.size] }

    /** The act that comes before [act], for each of those who can play it. Their ways through a game can differ. */
    fun before(act: Act): Map<Runner, Act> = runners(act).mapNotNull { who -> inOrder(who).let { it.getOrNull(it.indexOf(act) - 1) }?.let { who to it } }.toMap()

    /** The player may pick [act]: it is in [cleared], or one that leads to it is, however the player came to that one. */
    fun open(act: Act, cleared: Set<String>) = act.key in cleared || before(act).values.any { it.key in cleared } || acts.any { it.key in cleared && leads(it, act) }
    private fun leads(from: Act, to: Act) = from.leadsTo(to.zone shl 8 or to.act)

    companion object {
        /** Stands for the game's ending as what comes after an act. */
        const val ENDING = -1
        private fun parseHex(s: String) = s.removePrefix("0x").toInt(16)
        /** A game that another emulator plays has its memory map [elsewhere][StageMap]. */
        private fun JSONObject.hex(key: String) = if (!has(key) && optBoolean("elsewhere")) 0 else parseHex(getString(key))
        private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    }
}
