package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import app.emeraldgarden.Ui.below

/** How the Sonic games are drawn when they stand on a stage: see stage.c. Only the picture changes, never the game. */
data class Stage(val on: Boolean = true, val blur: Int = 1, val depth: Int = 0, val shadows: Boolean = true, val light: Boolean = true) {
    fun save() = "$on,$blur,$depth,$shadows,$light"
    override fun toString() = if (!on) "off" else "on (blur ${BLUR[blur]}, depth ${DEPTH[depth]}, shadows ${ON[if (shadows) 1 else 0]}, light ${ON[if (light) 1 else 0]})".lowercase()

    companion object {
        val ON = listOf("Off", "On")
        val BLUR = listOf("Off", "Soft", "Strong")
        val DEPTH = listOf("Off", "Low", "High")
        /** The usual one for anything this version does not offer. */
        fun of(saved: String?): Stage = runCatching {
            val (on, blur, depth, shadows, light) = saved!!.split(",")
            Stage(on.toBooleanStrict(), blur.toInt(), depth.toInt(), shadows.toBooleanStrict(), light.toBooleanStrict()).takeIf { it.blur in BLUR.indices && it.depth in DEPTH.indices }
        }.getOrNull() ?: Stage()
    }
}

/** The switches for it, the same in the settings and during a level. */
@SuppressLint("ViewConstructor")
class StageSwitches(context: Context, private val get: () -> Stage, private val set: (Stage) -> Unit) : LinearLayout(context) {
    private val lights = ArrayList<(Stage) -> Unit>()

    init {
        orientation = VERTICAL
        line("2.5D look", Stage.ON, { if (it.on) 1 else 0 }) { copy(on = it == 1) }
        line("Blur", Stage.BLUR, Stage::blur, "Background blur") { copy(blur = it) }
        line("Depth", Stage.DEPTH, Stage::depth) { copy(depth = it) }
        val shadows = button("Shadows") { copy(shadows = !shadows) }
        val light = button("Lighting") { copy(light = !light) }
        val both = Ui.setting(context, "Effects", listOf(shadows, light))
        below(both, GAP)
        lights += { stage ->
            for ((view, name, on) in listOf(Triple(shadows, "Shadows", stage.shadows), Triple(light, "Lighting", stage.light))) {
                Ui.pick(view, on)
                view.text = if (on) "$name \u2713" else name
                view.contentDescription = "$name: ${Stage.ON[if (on) 1 else 0]}"
            }
            both.alpha = if (stage.on) 1f else WAITS
        }
        show()
    }

    private fun button(title: String, change: Stage.() -> Stage) = Ui.button(context, title) { set(get().change()); show() }

    private fun line(name: String, values: List<String>, now: (Stage) -> Int, said: String = name, with: Stage.(Int) -> Stage) {
        val main = childCount == 0
        val buttons = values.mapIndexed { i, title -> button(title) { with(i) }.apply { contentDescription = "$said: $title" } }
        val row = Ui.setting(context, name, buttons)
        below(row, if (main) 0 else GAP)
        lights += { stage ->
            buttons.forEachIndexed { i, view -> Ui.pick(view, i == now(stage)) }
            // Without the look, the rest changes nothing.
            if (!main) row.alpha = if (stage.on) 1f else WAITS
        }
    }

    private companion object { const val WAITS = 0.45f; const val GAP = 3 }

    fun show() { val now = get(); lights.forEach { it(now) } }
}
