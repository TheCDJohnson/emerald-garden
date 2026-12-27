package app.emeraldgarden

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.ItemType

/** Draws an item: animals from [AnimalArt], and here the rest. Shapes and colors follow the garden's, but nothing comes from the game's files. */
object ItemArt {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** The crystals, and the bars of the stats they raise. */
    private val crystals = mapOf("green" to 0xFF38C860, "yellow" to 0xFFFAD02C, "purple" to 0xFF9A5CF4, "red" to 0xFFF04444)
    private val stats = mapOf("green" to "Run", "yellow" to "Swim", "purple" to "Fly", "red" to "Power")
    private val statCrystals = mapOf(ChaoStat.SWIM to "yellow", ChaoStat.FLY to "purple", ChaoStat.RUN to "green", ChaoStat.POWER to "red").mapValues { Item(ItemType.CRYSTAL, it.value) }
    private const val STAMINA = 0xFF58B0F0

    fun name(item: Item) = item.name.replaceFirstChar(Char::uppercase) + if (item.type == ItemType.CRYSTAL) " crystal (${stats[item.name]})" else ""

    fun color(stat: ChaoStat) = (statCrystals[stat]?.let { crystals.getValue(it.name) } ?: STAMINA).toInt()

    /** The sign of a stat: the crystal that raises it. No crystal raises stamina, so that has a plain ball. */
    fun stat(c: Canvas, stat: ChaoStat, x: Float, y: Float, size: Float) = statCrystals[stat]?.let { draw(c, it, x, y, size) } ?: ball.draw(c, x, y, size)

    fun draw(c: Canvas, item: Item, x: Float, y: Float, size: Float) =
        if (item.type == ItemType.ANIMAL) AnimalArt.draw(c, item.name, x, y, size * 1.1f)
        else drawn.getOrPut(item) { sketch(item) }.draw(c, x, y, size * 1.1f)

    private val rare = setOf("half fish", "skeleton dog", "bat", "dragon", "unicorn", "phoenix")
    /** Rare animals sparkle, so draw them again every [TWINKLE_EVERY] ms with [twinkle]. */
    fun sparkles(item: Item) = item.type == ItemType.ANIMAL && item.name in rare
    const val TWINKLE_EVERY = 50L

    /** A few stars that come and go around an item, one after the other. [now] is the time in ms. */
    fun twinkle(c: Canvas, x: Float, y: Float, size: Float, now: Long) {
        STARS.forEachIndexed { i, (dx, dy, r) ->
            val t = ((now + i * TWINKLE_MS / STARS.size) % TWINKLE_MS) / TWINKLE_MS.toFloat()
            // Lit for most of its round, then away for a moment.
            val much = kotlin.math.sin((t / 0.7f).coerceAtMost(1f) * Math.PI).toFloat()
            if (much > 0.05f) star.draw(c, x + dx * size, y + dy * size, size * r * much)
        }
    }

    private const val TWINKLE_MS = 2000L
    private val STARS = listOf(Triple(-0.42f, -0.36f, 0.34f), Triple(0.44f, -0.12f, 0.26f), Triple(-0.36f, 0.4f, 0.24f), Triple(0.34f, 0.42f, 0.32f), Triple(0.24f, -0.5f, 0.22f))
    private val star by lazy { Sketch { part(0xFFFFF0A0, 0, -100, 24, -24, 100, 0, 24, 24, 0, 100, -24, 24, -100, 0, -24, -24); mark(Sketch.WHITE, 0, -56, 14, -14, 56, 0, 14, 14, 0, 56, -14, 14, -56, 0, -14, -14) } }

    /** The pictures made so far. Only the main thread draws. */
    private val drawn = HashMap<Item, Sketch>()

    private fun sketch(item: Item) = when (item.type) {
        ItemType.CRYSTAL -> crystal(item.name)
        ItemType.EGG -> egg(item.name.removeSuffix(" egg"))
        ItemType.FRUIT -> fruit(item.name.removeSuffix(" fruit"))
        ItemType.SEED -> seed(item.name.removeSuffix(" seed"))
        else -> hat(item.name)
    }

    /** True when this has a picture of its own. The tests ask this for every item there is. */
    fun knows(item: Item) = item.type == ItemType.ANIMAL && item.name in AnimalArt.names || item.type != ItemType.ANIMAL && runCatching { sketch(item) }.isSuccess

    private fun mix(color: Long, other: Long, much: Float) = Ui.mix(color.toInt(), other.toInt(), much).toLong()

    private val ball by lazy { Sketch { block(STAMINA, 30, -72, 72, -30, 72, 30, 30, 72); mark(mix(STAMINA, Sketch.WHITE, 0.6f), -44, -34, -20, -54, -2, -54, -32, -20) } }

    /** A glass tube between two metal ends, with the crystal inside and the sign of its stat on it. */
    private fun crystal(name: String) = Sketch(leans = true) {
        val color = crystals.getValue(name)
        block(mix(color, Sketch.WHITE, 0.62f), 44, -62, 44, 62)
        mark(Sketch.WHITE, -38, -50, -30, -50, -30, 46, -38, 46)
        patch(color, 0, -58, 24, -30, 32, 0, 24, 30, 0, 58)
        mark(mix(color, Sketch.WHITE, 0.45f), 0, -58, -24, -30, -32, 0, -14, -14)
        for (end in listOf(-1, 1)) {
            block(color, 26, 84 * end, 20, 100 * end)
            block(0xFFB4BCCC, 54, 58 * end, 54, 74 * end, 40, 88 * end)
            tint(0xFF6C7488, -54, 70 * end, 54, 70 * end, 54, 76 * end, -54, 76 * end)
        }
        when (name) {
            "green" -> mark(Sketch.INK, -12, -20, 0, -20, 16, 0, 0, 20, -12, 20, 4, 0) // forward
            "yellow" -> mark(Sketch.INK, -24, 4, -10, -12, 10, 2, 22, -10, 24, -2, 10, 14, -10, 0, -22, 12) // a wave
            "purple" -> mark(Sketch.INK, -20, 12, -20, 0, 0, -16, 20, 0, 20, 12, 0, -4) // up
            else -> { mark(Sketch.INK, -18, -5, 18, -5, 18, 5, -18, 5); mark(Sketch.INK, -5, -18, 5, -18, 5, 18, -5, 18) } // a plus
        }
    }

    private const val LEAF = 0xFF34AC48
    private const val STEM = 0xFF6C9C28

    private fun Sketch.stalk(y: Int) {
        part(LEAF, 2, y - 14, 26, y - 40, 72, y - 38, 48, y - 12)
        mark(0xFF8CE080, 8, y - 15, 30, y - 30, 58, y - 33, 32, y - 20)
        part(STEM, -8, y - 34, 6, y - 38, 8, y + 6, -6, y + 6)
    }

    /** Two leaves on a stem, down to [y]. */
    private fun Sketch.sprout(y: Int) {
        parts(LEAF, 0, -60, 20, -90, 74, -92, 52, -64, 16, -52)
        marks(0xFF8CE080, 8, -64, 26, -80, 58, -86, 36, -70)
        block(STEM, 5, -66, 6, y)
    }

    private fun Sketch.sparkle(x: Int, y: Int, r: Int, color: Long = Sketch.WHITE) = mark(color, x, y - r, x + r / 4, y - r / 4, x + r, y, x + r / 4, y + r / 4, x, y + r, x - r / 4, y + r / 4, x - r, y, x - r / 4, y - r / 4)

    private const val GLOW = 0xFFFFE468

    private fun fruit(name: String) = Sketch {
        when (name) {
            "round" -> {
                block(0xFF2478F0, 34, -52, 70, -20, 74, 28, 46, 70, 0, 90)
                patch(0xFF60A8FF, 66, 40, 46, 70, 0, 90); mark(0xFF7CC0FF, -52, -18, -30, -38, -14, -38, -40, -4)
                stalk(-54)
            }
            "square" -> {
                block(0xFF1CCC48, 52, -58, 74, -40, 68, 66, 46, 84)
                patch(0xFF5CF0B0, 71, 14, 68, 66, 46, 84, 0, 88); mark(0xFF8CF890, -58, -32, -40, -44, -20, -44, -52, -12)
                stalk(-54)
            }
            "triangle" -> {
                block(0xFFFCA41C, 12, -60, 46, 20, 76, 74, 56, 90)
                patch(0xFFFCDC3C, 58, 42, 76, 74, 56, 90); mark(0xFFFFD868, -14, -34, -6, -44, -4, -30, -30, 18, -38, 18)
                stalk(-56)
            }
            "hero" -> {
                block(0xFFFCDC1C, 34, -70, 74, -36, 88, 4, 66, 48, 26, 72)
                patch(0xFFFFF084, 72, 36, 66, 48, 26, 72, 0, 56); mark(0xFFFFFAC4, -62, -22, -30, -52, -8, -52, -44, -8)
            }
            "dark" -> {
                part(0xFF8C1414, 40, -74, 84, -40, 72, 8, 34, 52, -24, 76, -96, 80, -46, 46, -14, 10, 8, -36)
                tint(0xFFF05020, 40, -74, 84, -40, 79, -18, 54, -26, 40, -14, 30, -40, 14, -44); mark(0xFFC83828, 4, -20, 16, -18, -10, 28, -44, 56, -18, 24)
                part(STEM, 60, -62, 76, -96, 92, -88, 78, -46)
            }
            "heart" -> {
                block(0xFFF41C94, 0, -36, 22, -62, 62, -66, 92, -32, 80, 20, 40, 66, 0, 94)
                mark(0xFFFF8CCC, -72, -26, -54, -50, -34, -50, -58, -8)
                stalk(-44)
            }
            "chao" -> {
                block(0xFF20CCF4, 6, -62, 20, -36, 60, -16, 78, 22, 62, 66, 28, 88)
                patch(0xFFB4F07C, 6, -62, 20, -36, 0, -24); mark(0xFFA0F0FF, -58, 14, -42, -8, -24, -8, -46, 26)
                stalk(-58)
            }
            "mushroom", "alternate mushroom" -> {
                block(0xFFF4D0A0, 32, 34, 36, 78, 0, 94)
                block(0xFF2C9C28, 32, -84, 70, -52, 94, 14, 78, 40, 0, 54)
                tint(Sketch.WHITE, -24, -34, 8, -40, 26, -20, 14, 2, -16, 4, -32, -14)
                tint(Sketch.WHITE, -60, -44, -32, -72, -22, -62, -46, -36); tint(Sketch.WHITE, 40, -66, 58, -56, 66, -38, 48, -46)
                tint(Sketch.WHITE, -88, 0, -64, -6, -58, 18, -78, 32, -92, 14); tint(Sketch.WHITE, 60, -4, 82, -12, 93, 14, 82, 32, 62, 22)
                // They look the same in the garden, but this one gives more.
                if (name != "mushroom") { sparkle(-62, -78, 24, GLOW); sparkle(74, -78, 18, GLOW); sparkle(66, 74, 24, GLOW); sparkle(-64, 70, 16, GLOW) }
            }
            else -> error(name)
        }
    }

    private fun seed(name: String) = Sketch {
        sprout(-10)
        when (name) {
            "round" -> { block(0xFFE4F4FF, 20, -20, 48, 6, 50, 46, 26, 80); patch(0xFF4C8CF0, 50, 46, 26, 80, 0, 64); marks(0xFF88A8D0, 0, -20, 3, -20, 3, 64, 0, 64); marks(0xFF88A8D0, 14, -14, 18, -14, 30, 30, 20, 66, 16, 66, 25, 30) }
            "square" -> { block(0xFFD0E820, 42, -24, 58, -8, 54, 74, 38, 88); patch(0xFF20C49C, 42, -24, 58, -8, 57, 16, 40, 26, 28, 14, 14, 28, 0, 14); mark(0xFFF4FC8C, -48, 28, -38, 34, -38, 66, -48, 60) }
            "triangle" -> { block(0xFFC4DC1C, 8, -26, 30, 22, 58, 78, 40, 90); patch(0xFFF47C24, 44, 50, 58, 78, 40, 90, 0, 90, 0, 72, 16, 54, 28, 70); mark(0xFFECFC8C, -10, -4, -2, -14, -4, 8, -20, 38, -26, 38) }
            "hero" -> { block(0xFFEC1CA4, 10, -28, 34, 0, 62, 22, 60, 60, 30, 88); patch(0xFFFCD838, 10, -28, 34, 0, 24, 14, 12, 4, 0, 18); mark(0xFFFF8CD8, -50, 32, -36, 20, -24, 22, -42, 46) }
            "dark" -> { block(0xFF8C3C10, 18, -24, 46, 0, 58, 44, 50, 84, 20, 90); marks(0xFF5C2408, 14, -18, 20, -18, 34, 24, 26, 78, 20, 78, 27, 26); mark(0xFFC86C30, -44, 20, -34, 4, -28, 6, -42, 40) }
            "strong" -> { block(0xFFF48424, 10, -30, 20, 2, 54, 24, 56, 58, 26, 88); patch(0xFFFCCC50, 10, -30, 20, 2, 0, 16); mark(0xFFFFB870, -46, 34, -30, 20, -18, 22, -38, 48) }
            "tasty" -> { part(0xFFF4C848, 4, -26, 34, -26, 44, 10, 28, 56, -16, 88, -56, 78, -62, 42, -32, 8); mark(0xFFFFEEA0, -50, 44, -26, 18, -14, 18, -40, 52) }
            else -> error(name)
        }
    }

    private fun hat(name: String) = Sketch {
        when (name) {
            "apple" -> { block(0xFFE03028, 0, -36, 24, -52, 60, -46, 82, -10, 72, 48, 42, 82, 0, 76); mark(0xFFFF9080, -64, -6, -48, -32, -30, -32, -52, 8); stalk(-42) }
            "cardboard box" -> {
                parts(0xFFA87C28, 60, -30, 98, 4, 90, 44, 62, 26)
                block(0xFFE8C060, 48, -72, 72, -34, 0, -34); block(0xFFC89838, 72, -34, 66, 72)
                patch(0xFFF4E0A8, 12, -72, 14, -34, 14, 2)
            }
            "pan" -> {
                parts(0xFFD89410, 58, 44, 98, 54, 92, 76, 54, 74)
                block(0xFFFCBC1C, 48, -62, 76, -34, 72, 34, 82, 58, 56, 74); patch(0xFFFFE070, 48, -62, 66, -44, 0, -38)
                mark(Sketch.WHITE, -60, -18, -44, -24, -48, 16, -60, 22)
            }
            "paper bag" -> {
                block(0xFFC88C4C, 74, -76, 68, 0, 80, 84, 64, 70, 48, 86, 32, 70, 16, 86, 0, 72)
                patch(0xFF6C4420, 74, -76, 66, -58, 0, -62); marks(0xFFA06C34, 42, -40, 48, -40, 38, 50, 32, 50); mark(0xFFE8BC84, -58, -44, -46, -46, -52, 30, -60, 30)
            }
            "empty can" -> {
                block(0xFFDCE0E8, 66, -80, 66, 66, 48, 84)
                patch(0xFF8890A4, 66, -80, 48, -64, 0, -60)
                for (y in listOf(-38, -14, 10, 34)) tint(0xFF7C8498, -66, y, 66, y, 66, y + 9, -66, y + 9)
                mark(Sketch.WHITE, -52, -50, -38, -48, -38, 72, -50, 70)
            }
            "stump" -> {
                part(LEAF, -44, -66, -90, -74, -70, -98, -36, -88); part(LEAF, -40, -66, -30, -98, -10, -88, -22, -64)
                block(0xFF7C5028, 58, -56, 56, 30, 88, 84, 54, 72, 34, 90, 14, 74, 0, 90)
                patch(0xFFE0B878, 48, -70, 62, -56, 46, -40, 0, -36); patch(0xFFB48848, 22, -60, 30, -54, 20, -46)
                marks(0xFF50300F, 12, -16, 18, -16, 22, 58, 15, 58); marks(0xFF50300F, 36, -24, 42, -24, 46, 44, 40, 40)
            }
            "flower pot" -> { block(0xFFDC5C2C, 50, -84, 64, 34); block(0xFFF07C48, 84, 34, 80, 78); mark(0xFFFFB48C, -42, -66, -30, -66, -38, 22, -50, 22) }
            "bucket" -> {
                block(0xFFB4C4DC, 50, -80, 82, 70, 60, 84); patch(0xFF8098BC, 78, 52, 82, 70, 60, 84)
                patch(0xFF8098BC, 50, -80, 53, -66, 0, -62); mark(Sketch.WHITE, -40, -50, -28, -48, -44, 42, -60, 40)
            }
            "watermelon" -> {
                parts(0xFF7CC848, 0, -66, 10, -84, 40, -98, 34, -80, 10, -62)
                block(0xFF4CB82C, 34, -70, 74, -34, 84, 16, 64, 60, 26, 84)
                patch(0xFF14501C, 8, -70, 5, -40, 13, -14, 6, 16, 12, 44, 5, 84)
                marks(0xFF14501C, 26, -70, 38, -66, 44, -34, 58, -4, 48, 26, 50, 68, 36, 76, 32, 28, 40, -2, 30, -36)
                marks(0xFF14501C, 62, -45, 72, -35, 82, 14, 75, 34, 72, 6)
            }
            "red beanie" -> beanie(0xFFF4641C, 0xFFFCD424, 0xFFE02C20)
            "blue beanie" -> beanie(0xFF1C84E0, 0xFF28DCA4, 0xFF2468D8)
            "black and white beanie" -> beanie(0xFF585460, 0xFFC8BCB8, 0xFF3C3A44)
            else -> error(name)
        }
    }

    /** Striped, with two eyes like a chao's, and a pompom. */
    private fun Sketch.beanie(one: Long, two: Long, pompom: Long) {
        block(one, 8, -58, 24, -34, 64, -4, 78, 30, 70, 68, 60, 90)
        patch(two, 45, -18, 64, -4, 70, 11, 0, 11)
        patch(two, 78, 32, 71, 60, 0, 60)
        patch(two, 66, 76, 60, 90, 0, 90)
        block(pompom, 14, -100, 28, -86, 28, -66, 14, -52)
        marks(Sketch.WHITE, 12, 18, 24, 4, 38, 4, 50, 18, 50, 40, 38, 54, 24, 54, 12, 40)
        marks(Sketch.INK, 18, 20, 26, 10, 36, 10, 44, 20, 44, 38, 36, 48, 26, 48, 18, 38)
    }

    private val eggs = mapOf(
        "yellow" to 0xFFFADC28, "white" to 0xFFF6F6F2, "brown" to 0xFFA8701C, "sky blue" to 0xFF38DCF8, "pink" to 0xFFF88CE0, "blue" to 0xFF4458F4, "grey" to 0xFF9C9CA4,
        "green" to 0xFF14A428, "red" to 0xFFEC2424, "lime green" to 0xFFA8EC1C, "purple" to 0xFFB02CEC, "orange" to 0xFFFA901C, "black" to 0xFF44444E,
    )
    private val jewels = mapOf("gold" to 0xFFF0C020, "silver" to 0xFFC4D0DC, "ruby" to 0xFFE01C48, "sapphire" to 0xFF2450DC, "emerald" to 0xFF10B464, "amethyst" to 0xFF9464D0)

    /** Plain ones have one light, shiny ones sparkle too, and metals and jewels are cut like a stone. */
    private fun egg(name: String) = Sketch {
        val color = eggs[name.removePrefix("shiny ")] ?: jewels.getValue(name)
        block(color, 22, -96, 50, -62, 72, -6, 74, 38, 54, 76, 22, 94)
        if (name in jewels) {
            val light = mix(color, Sketch.WHITE, 0.4f)
            val dark = mix(color, Sketch.INK, 0.25f)
            mark(light, -22, -96, 22, -96, 0, -52); mark(light, -72, -6, -50, -62, -28, -8); mark(light, 0, -52, -28, -8, 28, -8)
            mark(dark, 28, -8, 72, -6, 74, 38); mark(dark, -28, -8, 0, 52, -54, 76); mark(dark, 0, 52, 22, 94, -22, 94)
        } else if (name in eggs) mark(mix(color, Sketch.WHITE, 0.55f), -46, -20, -28, -58, -10, -66, -30, -14, -36, 14, -50, 14)
        if (name !in eggs) {
            // White on white would not show.
            val shine = if (name == "shiny white" || name == "silver") 0xFF3C9CF0 else Sketch.WHITE
            sparkle(-26, -34, 30, shine); sparkle(40, 42, 24, shine); sparkle(34, -44, 15, shine)
        }
    }

    fun ring(c: Canvas, x: Float, y: Float, r: Float) {
        line.strokeWidth = r * 0.42f
        line.color = Color.rgb(196, 130, 20)
        c.drawCircle(x, y, r * 0.74f, line)
        line.strokeWidth = r * 0.24f
        line.color = Color.rgb(255, 212, 64)
        c.drawCircle(x, y, r * 0.74f, line)
    }

}
