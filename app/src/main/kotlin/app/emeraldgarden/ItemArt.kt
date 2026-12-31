package app.emeraldgarden

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.ItemType

/** Draws the animals and items: the animals and chaos drives as on the player's disc once [DiscIcons] has read it, and everything else from [Sprite]. */
object ItemArt {
    /** The crystals, and the bars of the stats they raise. */
    private val crystals = mapOf("green" to 0xFF18C456, "yellow" to 0xFFF5B400, "purple" to 0xFF9250F2, "red" to 0xFFF03434)
    private val stats = mapOf("green" to "Run", "yellow" to "Swim", "purple" to "Fly", "red" to "Power")
    private val statCrystals = mapOf(ChaoStat.SWIM to "yellow", ChaoStat.FLY to "purple", ChaoStat.RUN to "green", ChaoStat.POWER to "red")
    private const val STAMINA = 0xFF2F9CF5

    fun name(item: Item) = item.name.replaceFirstChar(Char::uppercase) + if (item.type == ItemType.CRYSTAL) " crystal (${stats[item.name]})" else ""

    fun color(stat: ChaoStat) = (statCrystals[stat]?.let(crystals::getValue) ?: STAMINA).toInt()

    /** The sign of a stat: the crystal that raises it. No crystal raises stamina, so that has a heart. */
    fun stat(c: Canvas, stat: ChaoStat, x: Float, y: Float, size: Float) {
        val crystal = statCrystals[stat]
        if (crystal != null && DiscIcons.draw(c, Item(ItemType.CRYSTAL, crystal), x, y, size * 1.12f)) return
        Sprite.of("crystal:" + (crystal ?: "stamina"))!!.draw(c, x, y, size * 1.1f)
    }

    fun draw(c: Canvas, item: Item, x: Float, y: Float, size: Float) { if (!DiscIcons.draw(c, item, x, y, size * 1.12f)) picture(item)?.draw(c, x, y, size * 1.1f) }

    fun ring(c: Canvas, x: Float, y: Float, r: Float) = Picture.of("sign:ring")!!.draw(c, x, y, r * 2)

    private fun picture(item: Item) = Sprite.of("${item.type.name.lowercase()}:${item.name}")

    /** True when this has a picture of its own. The tests ask this for every item there is. */
    fun knows(item: Item) = picture(item) != null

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
            if (much > 0.05f) star(c, x + dx * size, y + dy * size, size * r * much / 2)
        }
    }

    private const val TWINKLE_MS = 2000L
    private val STARS = listOf(Triple(-0.42f, -0.36f, 0.34f), Triple(0.44f, -0.12f, 0.26f), Triple(-0.36f, 0.4f, 0.24f), Triple(0.34f, 0.42f, 0.32f), Triple(0.24f, -0.5f, 0.22f))
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val star = Path()
    private fun star(c: Canvas, x: Float, y: Float, r: Float) {
        fun shape(r: Float, color: Int) {
            star.rewind()
            for (i in 0 until 8) {
                val far = if (i % 2 == 0) r else r * 0.34f
                val px = x + far * kotlin.math.sin(i * Math.PI / 4).toFloat()
                val py = y - far * kotlin.math.cos(i * Math.PI / 4).toFloat()
                if (i == 0) star.moveTo(px, py) else star.lineTo(px, py)
            }
            star.close()
            fill.color = color
            c.drawPath(star, fill)
        }
        shape(r, Color.rgb(255, 214, 40))
        shape(r * 0.62f, Color.WHITE)
    }
}
