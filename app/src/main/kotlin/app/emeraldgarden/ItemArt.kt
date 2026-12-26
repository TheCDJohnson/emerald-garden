package app.emeraldgarden

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.ItemType

/** Draws an item. Animals and some hats are the device's own emoji. The rest is drawn here, crystals each with their own mark. */
object ItemArt {
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()

    private val animals = mapOf(
        "penguin" to "\uD83D\uDC27", "seal" to "\uD83E\uDDAD", "otter" to "\uD83E\uDDA6", "rabbit" to "\uD83D\uDC07", "cheetah" to "\uD83D\uDC06",
        "warthog" to "\uD83D\uDC17", "bear" to "\uD83D\uDC3B", "tiger" to "\uD83D\uDC05", "gorilla" to "\uD83E\uDD8D", "peacock" to "\uD83E\uDD9A",
        "parrot" to "\uD83E\uDD9C", "condor" to "\uD83E\uDD85", "skunk" to "\uD83E\uDDA8", "sheep" to "\uD83D\uDC11", "raccoon" to "\uD83E\uDD9D",
    )
    private val crystals = mapOf(
        "green" to Color.rgb(64, 196, 120), "yellow" to Color.rgb(240, 200, 64), "purple" to Color.rgb(172, 120, 240), "red" to Color.rgb(240, 96, 88),
    )
    private val stats = mapOf("green" to "Run", "yellow" to "Swim", "purple" to "Fly", "red" to "Power")

    private val emoji = mapOf(
        "mushroom" to "\uD83C\uDF44", "alternate mushroom" to "\uD83C\uDF44", "apple" to "\uD83C\uDF4E", "cardboard box" to "\uD83D\uDCE6", "pan" to "\uD83C\uDF73",
        "paper bag" to "\uD83D\uDECD", "empty can" to "\uD83E\uDD6B", "stump" to "\uD83E\uDEB5", "flower pot" to "\uD83E\uDEB4", "bucket" to "\uD83E\uDEA3", "watermelon" to "\uD83C\uDF49",
    )
    /** Older Androids do not have every emoji. These stand in: paw prints and a top hat. */
    private const val SOME_ANIMAL = "\uD83D\uDC3E"
    private const val SOME_HAT = "\uD83C\uDFA9"
    private val colors = mapOf(
        "yellow" to 0xF5D547, "white" to 0xF4F4F0, "brown" to 0x96683F, "sky blue" to 0x8FD6F7, "pink" to 0xF7A3C4, "blue" to 0x3F6FE0, "grey" to 0x9AA0A6,
        "green" to 0x3FAE5A, "red" to 0xE0483F, "lime green" to 0xA8E04B, "purple" to 0x9A5BD6, "orange" to 0xF59A3C, "black" to 0x34343C,
        "gold" to 0xE8B923, "silver" to 0xC9D1D9, "ruby" to 0xD61A4B, "sapphire" to 0x1F4FC4, "emerald" to 0x12A56B, "amethyst" to 0x9966CC,
        "round" to 0xF28B4B, "square" to 0x6FB7E8, "triangle" to 0x7CC95B, "heart" to 0xEF5D86, "chao" to 0x59D0D8, "hero" to 0xE4F1FF, "dark" to 0x6B4A8C, "strong" to 0xE0483F, "tasty" to 0xF5D547,
    )

    fun name(item: Item) = item.name.replaceFirstChar(Char::uppercase) + if (item.type == ItemType.CRYSTAL) " crystal (${stats[item.name]})" else ""

    private val statCrystals = mapOf(ChaoStat.SWIM to "yellow", ChaoStat.FLY to "purple", ChaoStat.RUN to "green", ChaoStat.POWER to "red").mapValues { Item(ItemType.CRYSTAL, it.value) }
    fun color(stat: ChaoStat) = statCrystals[stat]?.let { crystals.getValue(it.name) } ?: Color.rgb(88, 176, 240)

    /** The sign of a stat: the crystal that raises it. No crystal raises stamina, so that has a plain ball. */
    fun stat(c: Canvas, stat: ChaoStat, x: Float, y: Float, size: Float) {
        statCrystals[stat]?.let { return draw(c, it, x, y, size) }
        fill.color = color(stat)
        c.drawCircle(x, y, size * 0.36f, fill)
    }

    fun draw(c: Canvas, item: Item, x: Float, y: Float, size: Float) {
        val r = size / 2
        when (item.type) {
            ItemType.ANIMAL -> return emoji(c, animals[item.name]?.takeIf(text::hasGlyph) ?: SOME_ANIMAL, x, y, size)
            ItemType.EGG -> return egg(c, item.name.removeSuffix(" egg"), x, y, r)
            ItemType.FRUIT -> emoji[item.name].let { return if (it != null) emoji(c, it, x, y, size) else fruit(c, item.name.removeSuffix(" fruit"), x, y, r) }
            ItemType.SEED -> return seed(c, item.name.removeSuffix(" seed"), x, y, r)
            ItemType.HAT -> return if (item.name.endsWith("beanie")) beanie(c, item.name.removeSuffix(" beanie"), x, y, r)
                else emoji(c, emoji[item.name]?.takeIf(text::hasGlyph) ?: SOME_HAT, x, y, size)
            ItemType.CRYSTAL -> Unit
        }
        fill.color = crystals[item.name] ?: Color.GRAY
        path.rewind()
        path.moveTo(x, y - r); path.lineTo(x + r * 0.72f, y); path.lineTo(x, y + r); path.lineTo(x - r * 0.72f, y); path.close()
        c.drawPath(path, fill)
        line.color = Color.argb(220, 12, 20, 18)
        line.strokeWidth = size * 0.07f
        val m = r * 0.26f
        path.rewind()
        when (item.name) {
            "green" -> { path.moveTo(x - m * 0.6f, y - m); path.lineTo(x + m * 0.6f, y); path.lineTo(x - m * 0.6f, y + m) } // forward
            "yellow" -> { path.moveTo(x - m * 1.4f, y); path.quadTo(x - m * 0.7f, y - m * 1.4f, x, y); path.quadTo(x + m * 0.7f, y + m * 1.4f, x + m * 1.4f, y) } // a wave
            "purple" -> { path.moveTo(x - m, y + m * 0.6f); path.lineTo(x, y - m * 0.6f); path.lineTo(x + m, y + m * 0.6f) } // up
            else -> { path.moveTo(x - m, y); path.lineTo(x + m, y); path.moveTo(x, y - m); path.lineTo(x, y + m) } // a plus
        }
        c.drawPath(path, line)
    }

    private fun emoji(c: Canvas, s: String, x: Float, y: Float, size: Float) {
        text.textSize = size * 0.8f
        c.drawText(s, x, y - (text.ascent() + text.descent()) / 2, text)
    }

    private fun color(name: String) = Color.BLACK or (colors[name] ?: 0x9AA0A6)

    /** Fills [path], with a dark edge so it shows on any background. */
    private fun shape(c: Canvas, color: Int, r: Float) {
        fill.color = color
        c.drawPath(path, fill)
        line.color = Color.argb(150, 12, 20, 18)
        line.strokeWidth = r * 0.09f
        c.drawPath(path, line)
    }

    fun ring(c: Canvas, x: Float, y: Float, r: Float) {
        line.strokeWidth = r * 0.42f
        line.color = Color.rgb(196, 130, 20)
        c.drawCircle(x, y, r * 0.74f, line)
        line.strokeWidth = r * 0.24f
        line.color = Color.rgb(255, 212, 64)
        c.drawCircle(x, y, r * 0.74f, line)
    }

    private fun star(x: Float, y: Float, r: Float, points: Int, inner: Float) {
        path.rewind()
        for (i in 0 until points * 2) {
            val far = if (i % 2 == 0) r else r * inner
            val at = Math.PI * i / points - Math.PI / 2
            val px = x + far * Math.cos(at).toFloat()
            val py = y + far * Math.sin(at).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
    }

    private fun sparkle(c: Canvas, x: Float, y: Float, r: Float) {
        star(x, y, r, 4, 0.3f)
        fill.color = Color.WHITE
        c.drawPath(path, fill)
    }

    private fun egg(c: Canvas, name: String, x: Float, y: Float, r: Float) {
        val plain = name.removePrefix("shiny ")
        path.rewind()
        path.moveTo(x, y - r)
        path.cubicTo(x + r * 0.55f, y - r, x + r * 0.78f, y - r * 0.1f, x + r * 0.78f, y + r * 0.28f)
        path.cubicTo(x + r * 0.78f, y + r * 0.75f, x + r * 0.42f, y + r, x, y + r)
        path.cubicTo(x - r * 0.42f, y + r, x - r * 0.78f, y + r * 0.75f, x - r * 0.78f, y + r * 0.28f)
        path.cubicTo(x - r * 0.78f, y - r * 0.1f, x - r * 0.55f, y - r, x, y - r)
        path.close()
        shape(c, color(plain), r)
        fill.color = Color.argb(110, 255, 255, 255)
        for ((dx, dy, size) in listOf(Triple(-0.3f, 0.35f, 0.2f), Triple(0.35f, 0.1f, 0.16f), Triple(0.1f, 0.68f, 0.14f))) c.drawCircle(x + dx * r, y + dy * r, size * r, fill)
        // Shiny ones and the metals and jewels sparkle.
        if (plain != name || plain in JEWELS) { sparkle(c, x - r * 0.25f, y - r * 0.3f, r * 0.4f); sparkle(c, x + r * 0.62f, y - r * 0.62f, r * 0.28f) }
    }

    private fun fruit(c: Canvas, name: String, x: Float, y: Float, r: Float) {
        val top = y - r * 0.5f
        path.rewind()
        when (name) {
            "square" -> path.addRoundRect(x - r * 0.72f, top, x + r * 0.72f, y + r * 0.92f, r * 0.2f, r * 0.2f, Path.Direction.CW)
            "triangle" -> { path.moveTo(x, top - r * 0.1f); path.lineTo(x + r * 0.86f, y + r * 0.9f); path.lineTo(x - r * 0.86f, y + r * 0.9f); path.close() }
            "heart" -> {
                path.moveTo(x, y + r * 0.95f)
                path.cubicTo(x - r * 1.3f, y + r * 0.1f, x - r * 0.7f, y - r * 0.9f, x, y - r * 0.2f)
                path.cubicTo(x + r * 0.7f, y - r * 0.9f, x + r * 1.3f, y + r * 0.1f, x, y + r * 0.95f)
                path.close()
            }
            else -> path.addCircle(x, y + r * 0.2f, r * 0.74f, Path.Direction.CW)
        }
        shape(c, color(name), r)
        if (name == "chao") { fill.color = Color.rgb(245, 213, 71); c.drawCircle(x, y + r * 0.2f, r * 0.3f, fill) }
        leaf(c, x, y - r * 0.4f, r)
    }

    private fun leaf(c: Canvas, x: Float, y: Float, r: Float) {
        path.rewind()
        path.moveTo(x, y); path.quadTo(x + r * 0.1f, y - r * 0.55f, x + r * 0.6f, y - r * 0.5f); path.quadTo(x + r * 0.5f, y, x, y); path.close()
        shape(c, Color.rgb(86, 180, 90), r)
    }

    private fun seed(c: Canvas, name: String, x: Float, y: Float, r: Float) {
        path.rewind(); path.addOval(x - r * 0.55f, y - r * 0.35f, x + r * 0.55f, y + r * 0.95f, Path.Direction.CW)
        shape(c, Color.rgb(150, 104, 63), r)
        path.rewind(); path.addCircle(x, y + r * 0.32f, r * 0.28f, Path.Direction.CW)
        shape(c, color(name), r)
        leaf(c, x, y - r * 0.32f, r)
    }

    private fun beanie(c: Canvas, name: String, x: Float, y: Float, r: Float) {
        val main = if (name.startsWith("black")) color("black") else color(name)
        path.rewind()
        path.moveTo(x - r * 0.8f, y + r * 0.5f)
        path.cubicTo(x - r * 0.8f, y - r * 0.95f, x + r * 0.8f, y - r * 0.95f, x + r * 0.8f, y + r * 0.5f)
        path.close()
        shape(c, main, r)
        path.rewind(); path.addRoundRect(x - r * 0.92f, y + r * 0.35f, x + r * 0.92f, y + r * 0.8f, r * 0.18f, r * 0.18f, Path.Direction.CW)
        shape(c, Color.WHITE, r)
        path.rewind(); path.addRect(x - r * 0.68f, y - r * 0.2f, x + r * 0.68f, y + r * 0.02f, Path.Direction.CW)
        fill.color = Color.WHITE
        c.drawPath(path, fill)
        path.rewind(); path.addCircle(x, y - r * 0.68f, r * 0.24f, Path.Direction.CW)
        shape(c, Color.WHITE, r)
    }

    private val JEWELS = setOf("gold", "silver", "ruby", "sapphire", "emerald", "amethyst")
}
