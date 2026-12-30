package app.emeraldgarden

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * A sign, such as the ring and the emblem, in the app's own style: bold flat shapes with a white edge. All of them stand in `resources/pictures.txt`,
 * own drawings, as places from -100 to 100. The top of that file says how to read it.
 */
class Picture private constructor(lines: List<String>) {
    private class Part(val path: Path, val color: Int, val line: Float, val edged: Boolean)

    private val edges = ArrayList<Path>()
    private val parts = ArrayList<Part>()
    private val middleX: Float
    private val middleY: Float
    /** The longer side with its edge, so every picture fills its place alike. */
    private val across: Float

    init {
        for (line in lines) {
            val f = line.split('|')
            when (f[0]) {
                "e" -> edges += path(f[1])
                "f" -> parts += Part(path(f[2]).apply { if (f.size > 3) op(path(f[3]), Path.Op.INTERSECT) }, color(f[1]), 0f, false)
                "l" -> parts += Part(path(f[3]), color(f[1]), f[2].toFloat(), false)
                "k" -> parts += Part(path(f[3]), color(f[1]), f[2].toFloat(), true)
                else -> error("no such line in the pictures: ${f[0]}")
            }
        }
        val all = RectF()
        val one = RectF()
        edges.forEachIndexed { i, p -> p.computeBounds(one, true); if (i == 0) all.set(one) else all.union(one) }
        middleX = all.centerX()
        middleY = all.centerY()
        across = maxOf(all.width(), all.height()) + EDGE
    }

    /** Draws it around a point. [size] is its longer side. */
    fun draw(c: Canvas, x: Float, y: Float, size: Float) {
        c.save()
        c.translate(x, y)
        c.scale(size / across, size / across)
        c.translate(-middleX, -middleY)
        fill.color = Color.WHITE
        pen.color = Color.WHITE
        pen.strokeWidth = EDGE
        for (e in edges) { c.drawPath(e, fill); c.drawPath(e, pen) }
        for (p in parts) {
            if (p.line == 0f || p.edged) { fill.color = p.color; c.drawPath(p.path, fill) }
            if (p.line > 0f) { pen.color = if (p.edged) Color.WHITE else p.color; pen.strokeWidth = p.line; c.drawPath(p.path, pen) }
        }
        c.restore()
    }

    companion object {
        private const val EDGE = 13f
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }

        /** The lines of each picture. A picture is made when it is first drawn. Only the main thread draws. */
        private val written: Map<String, List<String>> by lazy {
            val found = LinkedHashMap<String, ArrayList<String>>()
            Picture::class.java.getResourceAsStream("/pictures.txt")!!.bufferedReader().useLines { all ->
                for (line in all) if (line.startsWith("= ")) found[line.substring(2)] = ArrayList() else if (!line.startsWith("#") && line.isNotEmpty()) found.values.last() += line
            }
            found
        }
        private val made = HashMap<String, Picture>()

        val names: Set<String> get() = written.keys

        /** One by its kind and name, such as "sign:ring". */
        fun of(name: String): Picture? = made[name] ?: written[name]?.let { Picture(it) }?.also { made[name] = it }

        private fun color(hex: String) = hex.toInt(16) or (0xFF shl 24)

        /** M, L, C and Z with places on the page, which is all that these pictures use. */
        private fun path(d: String) = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            var i = 0
            while (i < d.length) {
                val sign = d[i++]
                val from = i
                while (i < d.length && d[i] !in "MLCZ") i++
                val n = d.substring(from, i).split(' ').filter(String::isNotEmpty).map(String::toFloat)
                when (sign) {
                    'M' -> moveTo(n[0], n[1])
                    'L' -> for (k in n.indices step 2) lineTo(n[k], n[k + 1])
                    'C' -> for (k in n.indices step 6) cubicTo(n[k], n[k + 1], n[k + 2], n[k + 3], n[k + 4], n[k + 5])
                    'Z' -> close()
                    else -> error("no such sign in a picture: $sign")
                }
            }
        }
    }
}
