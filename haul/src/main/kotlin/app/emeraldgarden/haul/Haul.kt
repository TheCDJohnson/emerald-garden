package app.emeraldgarden.haul

import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

/** Animals and crystals drop from enemies. The others are special items, from the machine after a level. */
enum class ItemType { ANIMAL, CRYSTAL, EMBLEM, FRUIT, SEED, HAT, EGG }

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
    val maxItemsPerEnemy = root.getDouble("maxItemsPerEnemy")
    val itemsPerAct = root.getDouble("itemsPerAct")
    val swapSeconds = root.getDouble("swapSeconds")
    /** How long the page after an act waits before it goes to the garden by itself. */
    val gardenCountdownSeconds = root.getDouble("gardenCountdownSeconds")
    val animals = root.getJSONArray("animals").strings()
    val crystals = root.getJSONArray("crystals").strings()
    val special = SpecialItems(root.getJSONObject("special"))

    /** Items to expect from each defeated enemy. */
    fun rate(enemyCount: Int) = if (enemyCount <= 0) 0.0 else minOf(maxItemsPerEnemy, itemsPerAct / enemyCount)
}

/** What a checkpoint keeps: the items, and the enemies that have already paid out. */
data class Snapshot(val items: List<Item>, val defeated: Set<Int>) {
    fun toJson(): JSONObject = JSONObject().put("items", JSONArray(items.map(Item::toString))).put("defeated", JSONArray(defeated.toList()))

    companion object {
        val EMPTY = Snapshot(emptyList(), emptySet())
        fun fromJson(o: JSONObject) = Snapshot(
            o.getJSONArray("items").strings().map(Item::parse), o.getJSONArray("defeated").let { a -> (0 until a.length()).map(a::getInt).toSet() },
        )
    }
}

/** One filled slot. A [banked] item survives a death. */
data class Slot(val item: Item, val banked: Boolean)

/** The items of one act in play. Not thread safe: use it from the emulation thread. */
class Haul(private val config: HaulConfig, enemyCount: Int, private val random: Random, start: Snapshot = Snapshot.EMPTY) {
    private val rate = config.rate(enemyCount)
    private val held = start.items.take(config.slots).map { Slot(it, true) }.toMutableList()
    private val defeated = start.defeated.toMutableSet()
    private val waitingItems = ArrayDeque<Item>()
    private var waited = 0.0

    var banked = start; private set
    /** Goes up with every change, so a screen knows when to draw again. */
    var version = 0; private set

    val slots: List<Slot> get() = held.toList()
    /** The item that found every slot full, and the share of its time that is left. */
    val waiting: Item? get() = waitingItems.firstOrNull()
    val waitingLeft get() = if (waitingItems.isEmpty()) 0.0 else 1 - waited / config.swapSeconds

    /** An enemy was defeated. [id] tells it from every other enemy in the act. False when it already paid out. */
    fun enemyDefeated(id: Int): Boolean {
        val before = earned()
        if (!defeated.add(id)) return false
        repeat(earned() - before) { add(roll()) }
        return true
    }

    /**
     * The items that all defeated enemies together are worth. Each adds the rate to a running total that starts half
     * full, so items come at even steps and a full clear gives what the rate promises. The total follows from
     * [defeated], so a checkpoint keeps it and a death brings it back.
     */
    private fun earned() = (defeated.size * rate + 0.5).toInt()

    private fun roll(): Item =
        if (random.nextBoolean()) Item(ItemType.ANIMAL, config.animals.random(random)) else Item(ItemType.CRYSTAL, config.crystals.random(random))

    private fun add(item: Item) {
        if (held.size < config.slots) held.add(Slot(item, false)) else waitingItems.addLast(item)
        version++
    }

    /** Lets the waiting item's time run down. */
    fun tick(seconds: Double) {
        if (waitingItems.isEmpty()) return
        waited += seconds
        if (waited >= config.swapSeconds) nextWaiting()
    }

    /** Puts the waiting item in place of the one in slot [index]. */
    fun swap(index: Int) {
        val item = waiting ?: return
        if (index !in held.indices) return
        held[index] = Slot(item, false)
        nextWaiting()
    }

    private fun nextWaiting() {
        waitingItems.removeFirst()
        waited = 0.0
        version++
    }

    fun checkpoint() {
        held.replaceAll { it.copy(banked = true) }
        banked = Snapshot(held.map(Slot::item), defeated.toSet())
        version++
    }

    /** Back to the last checkpoint. */
    fun death() {
        held.clear()
        held.addAll(banked.items.map { Slot(it, true) })
        defeated.clear()
        defeated.addAll(banked.defeated)
        waitingItems.clear()
        waited = 0.0
        version++
    }

    /** The act is over. Everything in a slot goes to the garden. An item still waiting is lost. */
    fun finish(): List<Item> = held.map(Slot::item)
}

internal fun JSONArray.strings(): List<String> = (0 until length()).map(::getString)
