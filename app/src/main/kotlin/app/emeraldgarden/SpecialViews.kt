package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** The corner of a screen: the player's rings, and their emblems next to the garden's sprout. */
@SuppressLint("ViewConstructor")
class Tally(context: Context) : LinearLayout(context) {
    private val rings: TextView = Ui.text(context, "0", 18f, Ui.ink, true)
    private val emblems: TextView = Ui.text(context, "0", 18f, Ui.ink, true)

    init {
        gravity = Gravity.CENTER_VERTICAL
        count(object : View(context) {
            override fun onDraw(c: Canvas) = ItemArt.ring(c, width / 2f, height / 2f, width / 2f)
        }, 20, rings)
        count(ImageView(context).apply { setImageResource(R.drawable.sprout) }, 28, emblems, 12)
    }

    private fun count(icon: View, size: Int, number: TextView, before: Int = 0) {
        addView(icon, LayoutParams(Ui.dp(context, size), Ui.dp(context, size)).apply { marginStart = Ui.dp(context, before) })
        addView(number, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = Ui.dp(context, 5) })
    }

    fun show(emblems: Int, rings: Int) {
        this.rings.text = "%,d".format(rings)
        this.emblems.text = "$emblems"
        contentDescription = "${App.haul(0, rings).ifEmpty { "No rings" }}, " + if (emblems == 1) "1 emblem" else "$emblems emblems"
    }
}

/** The square window of the special item machine. The reel runs downward behind it. */
@SuppressLint("ViewConstructor")
class MachineWindow(context: Context, private val onStopped: () -> Unit) : View(context), Leaning {
    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val box = RectF()
    private val path = Path()
    private var reel: Reel? = null
    private var stopped = false

    fun show(reel: Reel?) {
        this.reel = reel
        stopped = false
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val side = minOf(w / (1 + Slab.SLANT), h.toFloat()) - 4 * d
        box.set((w - side) / 2, (h - side) / 2, (w + side) / 2, (h + side) / 2)
        val edge = Color.argb(210, 0, 0, 0)
        shade.shader = LinearGradient(0f, box.top, 0f, box.bottom, intArrayOf(edge, Color.TRANSPARENT, Color.TRANSPARENT, edge), floatArrayOf(0f, 0.3f, 0.7f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val r = reel ?: return
        val now = SystemClock.uptimeMillis()
        val done = r.done(now)
        fill.color = Ui.card
        val by = box.height() * Slab.SLANT
        c.drawPath(path.lean(box.left - by / 2, box.top, box.right + by / 2, box.bottom, by), fill)
        c.save()
        c.clipPath(path)
        val at = r.position(now)
        val step = box.height() * 0.82f
        val glow = r.afterglow(now)
        val first = kotlin.math.floor(at).toInt()
        for (i in first - 1..first + 2) {
            val item = r.strip.getOrNull(i) ?: continue
            // The prize jumps up a little as the reel stops.
            val pop = if (done && i == r.strip.lastIndex) 1 + 0.18f * kotlin.math.sin(glow * Math.PI).toFloat() else 1f
            ItemArt.draw(c, item, box.centerX(), box.centerY() - (i - at) * step, box.width() * 0.62f * pop)
        }
        c.drawPath(path, shade)
        c.restore()
        frame.strokeWidth = (if (done) 4 else 3) * d
        frame.color = if (done) color(r.rarity) else Ui.dim
        c.drawPath(path, frame)
        if (done && !stopped) { stopped = true; post(onStopped) }
        if (!done || glow < 1) postInvalidateOnAnimation()
    }

    companion object {
        fun color(rarity: String) = when (rarity) {
            "uncommon" -> Color.rgb(96, 170, 255)
            "rare" -> Color.rgb(190, 130, 255)
            "legendary" -> Color.rgb(255, 176, 60)
            else -> Ui.accent
        }
    }
}
