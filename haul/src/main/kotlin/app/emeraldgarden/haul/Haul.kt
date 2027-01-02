package app.emeraldgarden.haul

import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** Animals and crystals drop from enemies. The others are special items, from the machine after a level. */
enum class ItemType { ANIMAL, CRYSTAL, FRUIT, SEED, HAT, EGG }

data class Item(val type: ItemType, val name: String) {
    override fun toString() = "${type.name.lowercase()}:$name"

    companion object {
        fun parse(s: String) = Item(ItemType.valueOf(s.substringBefore(':').uppercase()), s.substringAfter(':'))
    }
}

/** The tuning numbers, from /config/haul.json. */
class HaulConfig(json: String) {
    private val root = JSONObject(json)
    val slots = root.getInt("slots")
    /** The app never counts higher than these. */
    val maxRings = root.getInt("maxRings")
    val maxEmblems = root.getInt("maxEmblems")
    /** How long the page after an act waits before it goes to the garden by itself. */
    val gardenCountdownSeconds = root.getDouble("gardenCountdownSeconds")
    /** A random level is none of this many played last, as long as the list of levels to do has others. */
    val levelsBeforeRepeat = root.getInt("levelsBeforeRepeat")
    /** A level that was left sooner than this does not count as played. */
    val playedAfterSeconds = root.getInt("playedAfterSeconds")
    val animals = root.getJSONArray("animals").strings()
    /** These come instead of an ordinary animal in [rareAnimalPercent] of all animal drops. */
    val rareAnimals = root.getJSONArray("rareAnimals").strings()
    val rareAnimalPercent = root.getDouble("rareAnimalPercent")
    val crystals = root.getJSONArray("crystals").strings()
    /** What raises each trait of a chao, by the trait's name. */
    val traits: Map<String, Trait> = root.getJSONObject("traits").let { all -> all.keys().asSequence().associateWith { all.getJSONObject(it).let { t -> Trait(t.getJSONArray("animals").strings(), t.getJSONArray("crystals").strings()) } } }
    /** How many of all drops are for the trait the player asks for. The rest is as without it. */
    val focusPercent = root.getDouble("focusPercent")
    val special = SpecialItems(root.getJSONObject("special"))
    val camera = root.getJSONObject("gardenCamera").let { c ->
        val number = { key: String -> c.getDouble(key).toFloat() }
        CameraConfig(number("turnPerSecond"), number("tiltPerSecond"), number("lowest"), number("highest"), number("deadZone"))
    }
}

/** The animals and crystals that raise one trait. */
class Trait(val animals: List<String>, val crystals: List<String>)

/** How the right stick moves the garden camera, in degrees. [lowest] and [highest] are how far it may stand over Sonic. */
class CameraConfig(val turnPerSecond: Float, val tiltPerSecond: Float, val lowest: Float, val highest: Float, val deadZone: Float)

/** What a checkpoint keeps: the items, the enemies that have already paid out, and which items are locked, by place. */
data class Snapshot(val items: List<Item>, val defeated: Set<Int>, val locked: Set<Int> = emptySet()) {
    fun toJson(): JSONObject = JSONObject().put("items", JSONArray(items.map(Item::toString)))
        .put("defeated", JSONArray(defeated.toList())).put("locked", JSONArray(locked.toList()))

    companion object {
        val EMPTY = Snapshot(emptyList(), emptySet())
        fun fromJson(o: JSONObject) = Snapshot(
            o.getJSONArray("items").strings().map(Item::parse), o.getJSONArray("defeated").ints(),
            // Missing in a journal from version 0.8 or older.
            o.optJSONArray("locked")?.ints().orEmpty(),
        )
        private fun JSONArray.ints() = (0 until length()).map(::getInt).toSet()
    }
}

/** One filled slot. A [banked] item survives a death. A [locked] one never makes room for a new drop. [serial] tells it from every other item of the act, also from the same thing dropped twice. */
data class Slot(val item: Item, val banked: Boolean, val locked: Boolean = false, val serial: Int = 0)

/** The slot the next drop replaces: the last one that is not locked. Null while there is room, or when all are locked. */
fun List<Slot>.nextOut(count: Int): Int? = if (size < count) null else indexOfLast { !it.locked }.takeIf { it >= 0 }

/** The items of one act in play. Every enemy drops one, more of them for the trait in [focus] if there is one. Not thread safe: use it from the emulation thread. */
class Haul(private val config: HaulConfig, private val random: Random, start: Snapshot = Snapshot.EMPTY, focus: String? = null) {
    private val wanted = config.traits[focus]
    private var serial = 0
    private val held = kept(start)
    private val defeated = start.defeated.toMutableSet()

    /** Goes on from what [toJson] gave in the middle of an act. */
    constructor(config: HaulConfig, random: Random, kept: JSONObject, focus: String?) : this(config, random, Snapshot.fromJson(kept.getJSONObject("banked")), focus) {
        val now = Snapshot.fromJson(kept)
        val safe = kept.getJSONArray("safe")
        serial = 0
        held.clear()
        now.items.take(config.slots).forEachIndexed { i, item -> held += Slot(item, safe.getBoolean(i), i in now.locked, ++serial) }
        defeated += now.defeated
    }

    /** Everything as it is now, with what the last checkpoint kept. */
    fun toJson(): JSONObject = snapshot().toJson().put("safe", JSONArray(held.map(Slot::banked))).put("banked", banked.toJson())

    private fun snapshot() = Snapshot(held.map(Slot::item), defeated.toSet(), held.indices.filter { held[it].locked }.toSet())

    var banked = start; private set
    /** Goes up with every change, so a screen knows when to draw again. */
    var version = 0; private set

    val slots: List<Slot> get() = held.toList()

    private fun kept(s: Snapshot) = s.items.take(config.slots).mapIndexed { i, item -> Slot(item, true, i in s.locked, ++serial) }.toMutableList()

    /** An enemy was defeated. [id] tells it from every other enemy in the act. False when it already paid out. */
    fun enemyDefeated(id: Int): Boolean {
        if (!defeated.add(id)) return false
        val drop = Slot(roll(), false, serial = ++serial)
        if (held.size < config.slots) held.add(drop) else held.nextOut(config.slots)?.let { held[it] = drop }
        version++
        return true
    }

    private fun roll(): Item =
        if (wanted != null && random.nextDouble() * 100 < config.focusPercent) { if (random.nextBoolean()) Item(ItemType.ANIMAL, wanted.animals.random(random)) else Item(ItemType.CRYSTAL, wanted.crystals.random(random)) }
        else if (random.nextBoolean()) Item(ItemType.ANIMAL, (if (random.nextDouble() * 100 < config.rareAnimalPercent) config.rareAnimals else config.animals).random(random))
        else Item(ItemType.CRYSTAL, config.crystals.random(random))

    /** Locks the item in slot [index], or lets it go again. */
    fun lock(index: Int) {
        val slot = held.getOrNull(index) ?: return
        held[index] = slot.copy(locked = !slot.locked)
        version++
    }

    fun checkpoint() {
        held.replaceAll { it.copy(banked = true) }
        banked = snapshot()
        version++
    }

    /** Back to the last checkpoint. Items that are still the same keep the lock they have now. */
    fun death() {
        val back = kept(banked).mapIndexed { i, slot -> held[i].let { if (it.banked) it else slot } }
        held.clear()
        held.addAll(back)
        defeated.clear()
        defeated.addAll(banked.defeated)
        version++
    }

    /** The act is over. Everything in a slot goes to the garden. */
    fun finish(): List<Item> = held.map(Slot::item)
}

internal fun JSONArray.strings(): List<String> = (0 until length()).map(::getString)
