package app.emeraldgarden

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import android.text.style.ReplacementSpan
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A check mark that is gray until [start], in uptime, and then jumps, turns green and glows for a moment. The view must be drawn again for each frame. */
class ShineSpan(private val start: Long) : ReplacementSpan() {
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        fm?.let(paint::getFontMetricsInt)
        return paint.measureText(text, start, end).toInt() + 1
    }

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val t = ((SystemClock.uptimeMillis() - this.start) / LENGTH.toFloat()).coerceIn(0f, 1f)
        val size = paint.textSize
        val middleX = x + paint.measureText(text, start, end) / 2
        val middleY = y - size * 0.36f
        // Up at once, then slowly out.
        val light = if (t < RISE) t / RISE else 1 - (t - RISE) / (1 - RISE)
        if (t > 0 && light > 0) {
            val far = size * (0.9f + 0.7f * t)
            glow.style = Paint.Style.FILL
            glow.shader = RadialGradient(middleX, middleY, far, intArrayOf(of(Color.WHITE, 0.55f * light), of(Ui.safe, 0.55f * light), of(Ui.safe, 0f)), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(middleX, middleY, far, glow)
            glow.shader = null
            glow.style = Paint.Style.STROKE
            glow.strokeCap = Paint.Cap.ROUND
            glow.strokeWidth = size * 0.09f
            glow.color = of(Ui.accent, light)
            val out = size * (0.6f + 0.75f * (1 - (1 - t) * (1 - t)))
            for (i in 0 until RAYS) {
                val a = 2 * PI * (i + 0.5) / RAYS
                val inner = out - size * 0.22f * light
                canvas.drawLine(middleX + inner * cos(a).toFloat(), middleY + inner * sin(a).toFloat(), middleX + out * cos(a).toFloat(), middleY + out * sin(a).toFloat(), glow)
            }
        }
        val color = paint.color
        paint.color = Ui.mix(Ui.dim, Ui.safe, (t / RISE).coerceAtMost(1f))
        val grown = 1 + 0.7f * sin(PI * (t / JUMP).coerceAtMost(1f)).toFloat()
        canvas.save()
        canvas.scale(grown, grown, middleX, middleY)
        canvas.drawText(text, start, end, x, y.toFloat(), paint)
        canvas.restore()
        paint.color = color
    }

    private fun of(color: Int, alpha: Float) = Color.argb((255 * alpha).toInt(), Color.red(color), Color.green(color), Color.blue(color))

    companion object {
        const val LENGTH = 1100L
        private const val RISE = 0.14f
        private const val JUMP = 0.4f
        private const val RAYS = 8
    }
}

/** The bells for a game that was added (tools/music/chime.py). */
class Chime(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(4)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val sound = pool.load(context, R.raw.chime, 1)
    /** The [nth] of several in a row sounds a little higher. */
    fun play(nth: Int) { pool.play(sound, 0.8f, 0.8f, 1, 0, minOf(2f, Math.pow(2.0, nth / 12.0).toFloat())) }
    fun release() = pool.release()
}
