package app.emeraldgarden.haul

import org.json.JSONObject
import kotlin.random.Random

/**
 * The machine that gives one special item after each cleared act. First it picks what kind of thing comes up, then how
 * rare it is among those, then which one. Eggs have rarities of their own.
 */
class SpecialItems(config: JSONObject) {
    private val chances = config.getJSONObject("chances").weights().mapKeys { ItemType.valueOf(it.key.uppercase()) }
    /** How many times as often an egg comes up after a boss. The other kinds share what is left as ever. */
    private val bossChances = config.getDouble("bossEggs").let { times ->
        val all = chances.values.sum()
        val egg = chances.getValue(ItemType.EGG)
        val more = minOf(egg * times, all)
        chances.mapValues { (type, weight) -> if (type == ItemType.EGG) more else weight * (all - more) / (all - egg) }
    }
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
    val all: List<Item> = items.values.flatMap { it.values.flatten() }

    /** How rare an item is among its own kind. */
    fun rarity(item: Item): String = items.getValue(item.type).entries.first { item in it.value }.key

    /** [boss] is after an act that ends with one. */
    fun roll(random: Random, boss: Boolean = false): Item {
        val type = (if (boss) bossChances else chances).pick(random)
        val tiers = items.getValue(type)
        val weights = if (type == ItemType.EGG) eggRarity else rarity
        return tiers.getValue(weights.filterKeys(tiers::containsKey).pick(random)).random(random)
    }

    private companion object {
        fun JSONObject.weights(): Map<String, Double> = keys().asSequence().toList().associateWith(::getDouble)

        fun <T> Map<T, Double>.pick(random: Random): T {
            var at = random.nextDouble() * values.sum()
            for ((what, weight) in this) { at -= weight; if (at < 0) return what }
            return keys.last()
        }
    }
}
