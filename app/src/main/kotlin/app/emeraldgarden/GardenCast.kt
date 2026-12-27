package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/**
 * The characters on the character page, in its order. [likes] is which way chao grow with them, by the game's own rule.
 * With [likes] null the character only exists as a machine, and the garden has no place for those.
 */
enum class Hero(val id: String, val title: String, color: Long, val likes: String?) {
    SONIC("sonic", "Sonic", 0xFF2470E4, "Hero"),
    AMY("amy", "Amy", 0xFF2FA565, "Hero"),
    KNUCKLES("knuckles", "Knuckles", 0xFFD8472C, "Hero"),
    TIKAL("tikal", "Tikal", 0xFFC87A2C, "Hero"),
    TAILS("tails", "Tails", 0xFFE0A818, "Hero"),
    TAILS_WALKER("tails walker", "Tails in his walker", 0xFFE0A818, null),
    CHAO_WALKER("chao walker", "Chao Walker", 0xFF38A8D8, null),
    SHADOW("shadow", "Shadow", 0xFFA82430, "Dark"),
    METAL("metal sonic", "Metal Sonic", 0xFF5C48B0, "Dark"),
    ROUGE("rouge", "Rouge", 0xFF9038A8, "Dark"),
    CHAOS("chaos", "Chaos", 0xFF2C98B4, "Dark"),
    EGGMAN("eggman", "Eggman", 0xFFB83020, "Dark"),
    EGG_WALKER("egg walker", "Eggman in his walker", 0xFFB83020, null),
    DARK_WALKER("dark walker", "Dark Chao Walker", 0xFFA83060, null);

    val color = color.toInt()
    val walks get() = likes != null
    /** The one to draw. A pilot looks the same in a machine. */
    val art get() = when (this) { TAILS_WALKER -> TAILS; EGG_WALKER -> EGGMAN; else -> this }

    companion object { fun of(id: String?) = entries.firstOrNull { it.id == id && it.walks } ?: SONIC }
}

/** The faces, in the app's own style. Nothing here comes from the game's files. */
object HeroArt {
    /** Eyes that meet in the middle, like all hedgehogs have. */
    private fun Sketch.stare(iris: Long, slant: Int = 0) {
        patch(Sketch.WHITE, 4, -22 + slant, 34, -44, 54, -36, 58, 0, 48, 18, 14, 20)
        marks(Sketch.INK, 18, -22, 36, -28, 40, 6, 30, 14, 18, 10)
        marks(iris, 22, -16, 33, -20, 36, 4, 29, 9, 22, 6)
        marks(Sketch.INK, 26, -10, 32, -12, 33, 1, 27, 3)
        marks(Sketch.WHITE, 22, -16, 28, -18, 28, -9, 23, -8)
    }
    private fun Sketch.smile(y: Int) = mark(Sketch.INK, -6, y, 14, y + 4, 34, y - 6, 32, y + 1, 14, y + 10, -6, y + 5)

    private val faces: Map<Hero, Sketch> by lazy {
        mapOf(
            Hero.SONIC to Sketch {
                parts(0xFF1C50C8, 20, -84, 66, -84, 98, -58, 70, -46, 100, -8, 68, -4, 92, 40, 30, 50)
                parts(0xFF2C6CEC, 30, -58, 58, -98, 74, -44)
                marks(0xFFF4C494, 44, -60, 58, -84, 65, -50)
                block(0xFF2C6CEC, 0, -84, 44, -70, 68, -30, 70, 16, 50, 52, 20, 70)
                patch(0xFFF8D0A0, 0, 14, 44, 18, 64, 30, 46, 60, 18, 76)
                stare(0xFF38A848)
                block(Sketch.INK, 10, 16, 11, 24, 0, 31)
                smile(48)
            },
            Hero.AMY to Sketch {
                parts(0xFFE8709C, 40, -66, 72, -60, 92, -10, 88, 46, 66, 62, 52, 20)
                parts(0xFFF48CB0, 30, -64, 56, -96, 70, -46)
                marks(0xFFF8D0A0, 42, -64, 55, -83, 62, -52)
                block(0xFFF48CB0, 0, -86, 46, -72, 70, -30, 70, 16, 50, 52, 20, 68)
                patch(0xFFE02838, 0, -74, 50, -60, 60, -42, 0, -56)
                marks(0xFFF8A8C4, 4, -52, 14, -54, 20, -30, 8, -24)
                patch(0xFFF8D0A0, 0, 14, 44, 18, 62, 30, 46, 58, 18, 74)
                eyes(0xFF38A848, 32, -6, 21, 27)
                marks(Sketch.INK, 48, -26, 66, -36, 58, -18)
                block(Sketch.INK, 8, 22, 9, 29, 0, 35)
                mark(Sketch.INK, -16, 48, 0, 53, 16, 48, 14, 54, 0, 60, -14, 54)
            },
            Hero.KNUCKLES to Sketch {
                parts(0xFFB02018, 30, -70, 70, -60, 96, 10, 98, 70, 80, 54, 72, 84, 50, 40)
                block(0xFFE03828, 0, -88, 44, -74, 68, -34, 70, 14, 50, 52, 20, 70)
                marks(0xFFB02018, 16, -80, 26, -78, 36, -46, 28, -48)
                patch(0xFFF8D0A0, 0, 14, 44, 18, 64, 30, 46, 60, 18, 76)
                stare(0xFF7848C8, 8)
                marks(0xFFE03828, 0, -34, 34, -54, 62, -52, 62, -26, 34, -20, 4, -8)
                block(Sketch.INK, 11, 16, 12, 24, 0, 32)
                mark(Sketch.INK, -24, 54, 0, 50, 26, 46, 26, 52, 0, 57, -24, 60)
            },
            Hero.TIKAL to Sketch {
                parts(0xFFD06828, 34, -60, 68, -48, 86, 10, 84, 88, 62, 88, 54, 30)
                parts(Sketch.WHITE, 57, 48, 87, 48, 86, 64, 58, 64)
                block(0xFFF08838, 0, -86, 44, -74, 68, -34, 70, 14, 50, 50, 20, 68)
                patch(0xFFF0C030, 0, -70, 56, -56, 66, -38, 0, -50)
                block(0xFF28B0A0, 10, -68, 14, -58, 0, -44)
                marks(0xFFFFB068, 8, -46, 18, -44, 22, -30, 12, -28)
                patch(0xFFF8D8AC, 0, 14, 44, 18, 62, 30, 46, 58, 18, 74)
                eyes(0xFF3878D8, 32, -4, 21, 25)
                block(Sketch.INK, 8, 22, 9, 29, 0, 35)
                mark(Sketch.INK, -14, 50, 0, 54, 14, 50, 12, 55, 0, 60, -12, 55)
            },
            Hero.TAILS to Sketch {
                parts(0xFFF0A020, 24, -56, 62, -100, 80, -30)
                marks(Sketch.WHITE, 40, -56, 61, -84, 69, -40)
                parts(Sketch.WHITE, 40, 20, 92, 18, 76, 36, 86, 54, 60, 54, 40, 66)
                block(0xFFF8B828, 6, -92, 14, -70, 50, -60, 70, -26, 70, 14, 46, 40, 20, 56)
                patch(Sketch.WHITE, 0, 14, 44, 14, 72, 26, 50, 58, 18, 74)
                stare(0xFF3888D8)
                block(Sketch.INK, 12, 16, 13, 26, 0, 34)
                mark(Sketch.INK, -22, 46, 0, 53, 22, 46, 19, 56, 0, 64, -19, 56)
                mark(0xFFE05050, -12, 57, 0, 60, 12, 57, 0, 63)
            },
            Hero.CHAO_WALKER to Sketch {
                block(0xFFFFE048, 0, -100, 12, -94, 14, -84, 0, -74)
                block(0xFF7CD4F4, 0, -74, 30, -58, 68, -30, 84, 10, 72, 50, 34, 74)
                marks(0xFFFFE048, 72, -6, 82, 8, 72, 48, 56, 60, 66, 30)
                eyes(0xFF2C4CA8, 34, 6, 17, 24)
                mark(Sketch.INK, -14, 32, 14, 32, 10, 48, -10, 48)
                mark(0xFFF08090, -9, 42, 9, 42, 7, 47, -7, 47)
                marks(0xFFF8A0B8, 50, 34, 66, 32, 62, 42, 50, 43)
            },
            Hero.SHADOW to Sketch {
                parts(0xFF20202C, 14, -76, 60, -98, 96, -76, 70, -60, 100, -26, 68, -14, 94, 28, 30, 50)
                marks(0xFFE02830, 40, -76, 62, -88, 82, -77, 58, -66)
                marks(0xFFE02830, 66, -42, 80, -40, 90, -26, 70, -24)
                marks(0xFFE02830, 68, 0, 74, 0, 84, 20, 68, 16)
                block(0xFF2C2C3C, 0, -82, 44, -70, 68, -30, 70, 16, 50, 52, 20, 70)
                block(0xFFE02830, 6, -82, 8, -56, 0, -36)
                patch(0xFFF0C090, 0, 14, 44, 18, 64, 30, 46, 60, 18, 76)
                stare(0xFFE02830, 10)
                marks(0xFF2C2C3C, 3, -36, 34, -54, 62, -52, 62, -24, 34, -18, 4, -6)
                marks(0xFFE02830, 24, -18, 60, -28, 72, -44, 74, -32, 62, -20, 36, -14)
                block(Sketch.INK, 10, 16, 11, 24, 0, 31)
                mark(Sketch.INK, -20, 53, 0, 51, 20, 53, 20, 58, 0, 56, -20, 58)
            },
            Hero.METAL to Sketch {
                parts(0xFF1C2C98, 20, -84, 70, -90, 98, -66, 70, -52, 100, -12, 68, -6, 90, 38, 30, 48)
                parts(0xFF2C48D0, 34, -56, 54, -100, 72, -46)
                marks(0xFFF0C030, 46, -60, 54, -84, 62, -52)
                block(0xFF2C48D0, 0, -84, 44, -70, 68, -30, 70, 16, 50, 52, 20, 68)
                patch(0xFFB8C0D0, 0, 16, 48, 18, 60, 32, 42, 60, 16, 72)
                patch(Sketch.INK, 0, -20, 34, -44, 58, -32, 58, 4, 44, 18, 0, 14)
                marks(0xFFF03030, 16, -14, 42, -26, 44, 2, 28, 8, 18, 4)
                marks(0xFFFFA0A0, 26, -14, 36, -18, 37, -4, 28, -2)
                block(0xFF1C2C98, 0, 14, 10, 22, 0, 38)
                marks(0xFF60687C, 14, 46, 40, 40, 38, 45, 14, 51)
                marks(0xFF60687C, 10, 57, 32, 51, 30, 56, 10, 62)
            },
            Hero.ROUGE to Sketch {
                parts(0xFFF0E8F0, 24, -50, 68, -100, 88, -72, 78, -20)
                marks(0xFFE8A880, 44, -52, 68, -86, 77, -66, 68, -30)
                block(Sketch.WHITE, 0, -76, 34, -80, 62, -50, 74, 0, 84, 40, 58, 38, 46, 58, 14, 74)
                patch(0xFFF0B890, 0, -34, 14, -46, 42, -40, 60, -14, 60, 24, 44, 54, 12, 70)
                marks(0xFF38A0D8, 10, -16, 34, -40, 60, -34, 60, -8, 34, -6)
                eyes(0xFF28A8A0, 34, 0, 21, 22, 4)
                marks(0xFF38A0D8, 13, -14, 36, -26, 56, -18, 56, -8, 34, -14, 14, -4)
                marks(Sketch.INK, 50, -10, 68, -18, 58, 2)
                block(Sketch.INK, 6, 24, 7, 29, 0, 34)
                mark(0xFFD82858, -16, 46, 0, 43, 16, 46, 0, 58)
            },
            Hero.CHAOS to Sketch {
                parts(0xFF50C0DC, 10, -84, 60, -100, 50, -72, 98, -60, 74, -36, 94, 30, 78, 66, 56, 30)
                block(0xFF78DCEC, 0, -88, 38, -72, 66, -34, 70, 10, 52, 50, 24, 78)
                patch(0xFFA8F0F4, 0, -60, 20, -52, 28, -34, 0, -28)
                block(0xFFF090B8, 0, -70, 13, -62, 13, -48, 0, -40)
                mark(0xFFB84880, -7, -60, 6, -62, 7, -58, -2, -56, 5, -50, -6, -48, -7, -52, 0, -53)
                marks(Sketch.INK, 10, -8, 58, -30, 62, -4, 44, 14, 18, 12)
                marks(0xFF48E060, 18, -4, 52, -20, 55, -4, 41, 8, 22, 7)
                marks(Sketch.INK, 34, -10, 40, -12, 41, 2, 35, 4)
                marks(0xFF50C0DC, 8, 28, 40, 34, 28, 42, 8, 40)
                marks(0xFF50C0DC, 6, 50, 28, 52, 20, 60, 6, 60)
            },
            Hero.EGGMAN to Sketch {
                parts(0xFFB05C18, 6, 34, 40, 24, 98, 40, 80, 50, 92, 66, 60, 62, 30, 58)
                block(0xFFF4C4A0, 0, -92, 40, -82, 62, -44, 62, 10, 50, 56, 24, 84)
                parts(0xFFB05C18, 6, 34, 40, 24, 98, 40, 80, 50, 92, 66, 60, 62, 30, 58)
                patch(0xFF30303C, 0, -76, 48, -66, 56, -52, 0, -58)
                marks(0xFF9098B0, 6, -74, 40, -80, 48, -58, 30, -48, 8, -54)
                marks(0xFF2C3860, 12, -69, 36, -73, 41, -60, 28, -53, 13, -58)
                marks(Sketch.INK, 4, -18, 44, -32, 60, -22, 54, 6, 24, 12, 6, 2)
                marks(0xFF4CC8F0, 10, -14, 42, -26, 53, -18, 48, 1, 25, 6, 11, -1)
                marks(Sketch.WHITE, 16, -12, 30, -18, 26, -4, 16, -2)
                block(0xFFF09078, 13, 0, 18, 22, 10, 36, 0, 40)
                mark(Sketch.WHITE, -32, 62, 0, 66, 32, 62, 20, 76, -20, 76)
                marks(Sketch.INK, 0, 65, 2, 65, 2, 76, 0, 76)
                marks(Sketch.INK, 14, 64, 17, 64, 15, 76, 12, 76)
            },
            Hero.DARK_WALKER to Sketch {
                block(0xFFF04868, 0, -100, 10, -94, 14, -82, 6, -84, 0, -74)
                parts(0xFF24202C, 28, -50, 62, -76, 64, -26)
                block(0xFF383444, 0, -74, 30, -60, 68, -30, 84, 10, 72, 50, 34, 74)
                marks(0xFFF04868, 74, 0, 83, 12, 72, 48, 58, 58, 68, 30)
                marks(Sketch.WHITE, 12, -6, 52, -20, 54, 14, 40, 26, 20, 22)
                marks(0xFFE83050, 26, -6, 42, -12, 43, 12, 36, 18, 27, 14)
                marks(Sketch.INK, 31, -3, 38, -5, 38, 8, 32, 9)
                mark(Sketch.WHITE, -22, 38, 0, 42, 22, 38, 12, 52, -12, 52)
                marks(Sketch.INK, 6, 41, 9, 41, 7, 52, 4, 52)
            },
        )
    }

    fun of(hero: Hero): Sketch = faces.getValue(hero.art)
}

/** A character's picture to tap, in a white frame that turns red for the chosen one. */
@SuppressLint("ViewConstructor")
class Portrait(context: Context, val hero: Hero, onClick: () -> Unit) : View(context), Leaning {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letter = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.heavy; textAlign = Paint.Align.RIGHT; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    var chosen = false
        set(value) { field = value; isSelected = value; Ui.paint(this, if (value) Ui.red else Color.WHITE); invalidate() }

    init {
        chosen = false
        contentDescription = hero.title
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    override fun onDraw(c: Canvas) {
        val right = width - 3 * d
        val bottom = height - 3 * d
        val tile = { gap: Float -> path.lean(gap + gap * Slab.SLANT, gap, right - gap - gap * Slab.SLANT, bottom - gap, (bottom - 2 * gap) * Slab.SLANT) }
        if (chosen) { paint.color = Color.WHITE; c.drawPath(tile(3 * d), paint) }
        paint.color = hero.color
        c.drawPath(tile(if (chosen) 5 * d else 3 * d), paint)
        c.save()
        c.clipPath(path)
        // Rays from below, as on a poster.
        paint.color = Ui.mix(hero.color, Color.WHITE, 0.2f)
        val x = right / 2
        for (i in -2..2) {
            path.rewind(); path.moveTo(x, bottom); path.lineTo(x + (i * 0.62f - 0.14f) * height, -d); path.lineTo(x + (i * 0.62f + 0.14f) * height, -d); path.close()
            c.drawPath(path, paint)
        }
        HeroArt.of(hero).draw(c, x, bottom * 0.52f, minOf(right * 0.95f, bottom * 0.9f))
        if (!hero.walks) c.drawColor(Color.argb(140, 17, 17, 28))
        if (hero.art != hero) {
            letter.textSize = height * 0.3f
            val at = right - 6 * d - bottom * Slab.SLANT * 0.9f
            letter.style = Paint.Style.STROKE; letter.strokeWidth = 4 * d; letter.color = Ui.background; c.drawText("M", at, bottom - 6 * d, letter)
            letter.style = Paint.Style.FILL; letter.color = Color.WHITE; c.drawText("M", at, bottom - 6 * d, letter)
        }
        c.restore()
    }
}
