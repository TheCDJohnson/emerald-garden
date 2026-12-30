package app.emeraldgarden

import kotlin.math.sqrt

enum class Smoothing(val title: String, val samples: Int, val everySample: Boolean, val filter: Boolean) {
    OFF("Off", 1, false, false),
    /** A filter over the finished picture. Cheap, and a little soft. */
    FXAA("FXAA", 1, false, true),
    MSAA4("MSAA 4x", 4, false, false),
    /** Works out every sample in full, inside textures too. */
    SSAA("SSAA 4x", 4, true, false),
}

/** The largest blur, as a part of the picture's height. */
enum class Blur(val title: String, val radius: Float) { OFF("Off", 0f), SOFT("Soft", 0.006f), MEDIUM("Medium", 0.0095f), STRONG("Strong", 0.013f) }

/** How the garden is drawn. [resolution] and [shadows] are times the console's own. */
data class Look(val resolution: Int, val smoothing: Smoothing, val shadows: Int, val blur: Blur) {
    fun save() = "$resolution,$smoothing,$shadows,$blur"
    override fun toString() = "${resolution}x, ${smoothing.title}, shadows ${shadows}x, depth of field ${blur.title.lowercase()}"

    companion object {
        val RESOLUTIONS = listOf(1, 2, 3, 4)
        val SHADOWS = listOf(1, 2, 4, 8)
        /** MSAA 2x was a choice up to version 0.65. Null for anything this version does not offer. */
        fun of(saved: String?): Look? = runCatching {
            val (resolution, smoothing, shadows, blur) = saved!!.split(",")
            Look(resolution.toInt(), Smoothing.valueOf(if (smoothing == "MSAA2") "MSAA4" else smoothing), shadows.toInt(), Blur.valueOf(blur)).takeIf { it.resolution in RESOLUTIONS && it.shadows in SHADOWS }
        }.getOrNull()
    }
}

enum class Preset(val title: String, val own: Look) {
    /** The console's own picture. */
    LOW("Low", Look(1, Smoothing.OFF, 1, Blur.OFF)),
    MEDIUM("Medium", Look(2, Smoothing.FXAA, 2, Blur.OFF)),
    HIGH("High", Look(3, Smoothing.MSAA4, 4, Blur.OFF)),
}

/** The chosen preset, and what the player made of each of them. */
data class GardenGraphics(val preset: Preset = Preset.MEDIUM, private val changed: Map<Preset, Look> = emptyMap()) {
    val look get() = changed[preset] ?: preset.own
    val custom get() = look != preset.own
    fun with(preset: Preset) = copy(preset = preset)
    fun with(look: Look) = copy(changed = if (look == preset.own) changed - preset else changed + (preset to look))
    fun reset() = copy(changed = changed - preset)

    fun save() = (listOf(preset.name) + changed.map { (p, look) -> "$p=${look.save()}" }).joinToString(";")
    override fun toString() = "${preset.title}${if (custom) ", changed" else ""} ($look)"

    companion object {
        fun of(saved: String?): GardenGraphics {
            val parts = saved.orEmpty().split(";")
            val changed = Preset.entries.mapNotNull { p -> Look.of(parts.find { it.startsWith("${p.name}=") }?.substringAfter("="))?.let { p to it } }
            return GardenGraphics(Preset.entries.find { it.name == parts[0] } ?: Preset.MEDIUM, changed.toMap())
        }
    }
}

/** How far the game's eye is from the player, which is what stays sharp. Use while the game stands still. */
class GardenFocus(private val p: GardenProfile, private val memory: GameMemory) {
    /** 0 when the numbers cannot be right, and then nothing is blurred. */
    fun distance(): Float {
        val player = memory.i32(p.camera.player)
        if (player ushr 24 !in 0x80..0x81) return 0f
        val way = (0..8 step 4).map { float(p.scene.eye + it) - float(player + p.camera.position + it) }
        val far = sqrt(way.sumOf { it.toDouble() * it }).toFloat()
        return if (far > 1f && far < 1000f) far else 0f
    }

    private fun float(address: Int) = Float.fromBits(memory.i32(address))
}
