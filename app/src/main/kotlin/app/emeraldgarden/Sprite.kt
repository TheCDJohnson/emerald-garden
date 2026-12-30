package app.emeraldgarden

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.ceil

/** A pixel picture of an animal or an item. All of them stand in `resources/sprites.txt`, own drawings. The top of that file says how to read it. */
class Sprite private constructor(colors: String, private val rows: List<String>) {
    private val w = rows[0].length
    private val h = rows.size
    private val colors = colors.chunked(6) { it.toString().toInt(16) or (0xFF shl 24) }
    /** The picture with each of its pixels as a block of so many. */
    private val blocks = HashMap<Int, Bitmap>()

    /** Draws it around a point. A picture of [ACROSS] pixels gets [size], so the pixels of all pictures are the same size. */
    fun draw(c: Canvas, x: Float, y: Float, size: Float) {
        val one = size / ACROSS
        // Enlarged in whole blocks first, then fitted: the pixels stay sharp and even at every size.
        val picture = blocks.getOrPut(ceil(one).toInt().coerceIn(2, 8), { block(ceil(one).toInt().coerceIn(2, 8)) })
        place.set(x - w * one / 2, y - h * one / 2, x + w * one / 2, y + h * one / 2)
        c.drawBitmap(picture, null, place, smooth)
    }

    private fun block(n: Int): Bitmap {
        val all = IntArray(w * n * h * n) { i ->
            val sign = rows[i / (w * n) / n][i % (w * n) / n]
            if (sign == '.') 0 else colors[SIGNS.indexOf(sign)]
        }
        return Bitmap.createBitmap(all, w * n, h * n, Bitmap.Config.ARGB_8888).apply { setHasMipMap(true) }
    }

    companion object {
        /** The longer side of an item. Animals are a bit taller, with heads of one size. */
        private const val ACROSS = 50f
        private const val SIGNS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789!$%&()*+,-/:;<>?@[]^_{}~"
        private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        private val place = RectF()

        private val written: Map<String, List<String>> by lazy {
            val found = LinkedHashMap<String, ArrayList<String>>()
            Sprite::class.java.getResourceAsStream("/sprites.txt")!!.bufferedReader().useLines { all ->
                for (line in all) if (line.startsWith("= ")) found[line.substring(2)] = ArrayList() else if (!line.startsWith("#")) found.values.last() += line
            }
            found
        }
        private val made = HashMap<String, Sprite>()

        val names: Set<String> get() = written.keys

        /** One by its kind and name, such as "animal:seal". Only the main thread draws. */
        fun of(name: String): Sprite? = made[name] ?: written[name]?.let { Sprite(it[0], it.drop(1)) }?.also { made[name] = it }
    }
}
