package app.emeraldgarden.haul

import org.json.JSONObject
import kotlin.random.Random

/**
 * The machine that gives one special item after each cleared act. First it picks what kind of thing comes up, then how
 * rare it is among those, then which one. Eggs have rarities of their own.
 */
class SpecialItems(config: JSONObject) {
    private val chances = config.getJSONObject("chances").weights().mapKeys { ItemType.valueOf(it.key.uppercase()) }
    private val rarity = config.getJSONObject("rarity").weights()
    private val eggRarity = config.getJSONObject("eggRarity").weights()
    private val items: Map<ItemType, Map<String, List<Item>>> = config.getJSONObject("items").let { all ->
        all.keys().asSequence().associate { name ->
            val type = ItemType.valueOf(name.uppercase())
            val tiers = all.getJSONObject(name)
            type to tiers.keys().asSequence().associateWith { tier -> tiers.getJSONArray(tier).strings().map { Item(type, it) } }
        }
    }

    /** Everything that can come up. */
    val all: List<Item> = listOf(EMBLEM) + items.values.flatMap { it.values.flatten() }

    /** How rare an item is among its own kind, or null for an emblem. */
    fun rarity(item: Item): String? = items[item.type]?.entries?.firstOrNull { item in it.value }?.key

    fun roll(random: Random): Item {
        val type = chances.pick(random)
        val tiers = items[type] ?: return EMBLEM
        val weights = if (type == ItemType.EGG) eggRarity else rarity
        return tiers.getValue(weights.filterKeys(tiers::containsKey).pick(random)).random(random)
    }

    companion object {
        val EMBLEM = Item(ItemType.EMBLEM, "emblem")

        private fun JSONObject.weights(): Map<String, Double> = keys().asSequence().toList().associateWith(::getDouble)

        private fun <T> Map<T, Double>.pick(random: Random): T {
            var at = random.nextDouble() * values.sum()
            for ((what, weight) in this) { at -= weight; if (at < 0) return what }
            return keys.last()
        }
    }
}
