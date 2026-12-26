package app.emeraldgarden

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import app.emeraldgarden.haul.Item
import app.emeraldgarden.haul.ItemType

/** Draws an item. Animals are the device's own emoji and crystals are drawn here, each color with its own mark. */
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

    fun name(item: Item) = item.name.replaceFirstChar(Char::uppercase) + if (item.type == ItemType.CRYSTAL) " crystal (${stats[item.name]})" else ""

    fun draw(c: Canvas, item: Item, x: Float, y: Float, size: Float) {
        if (item.type == ItemType.ANIMAL) {
            text.textSize = size * 0.8f
            c.drawText(animals[item.name] ?: "?", x, y - (text.ascent() + text.descent()) / 2, text)
            return
        }
        val r = size / 2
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
}
