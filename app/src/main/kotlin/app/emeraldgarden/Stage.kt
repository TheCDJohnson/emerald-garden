package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import app.emeraldgarden.Ui.below

/** How the Sonic games are drawn when they stand on a stage: see stage.c. Only the picture changes, never the game. */
data class Stage(val on: Boolean = false, val blur: Int = 1, val depth: Int = 1, val shadows: Boolean = true, val light: Boolean = true) {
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
        line("Background blur", Stage.BLUR, Stage::blur) { copy(blur = it) }
        line("Depth", Stage.DEPTH, Stage::depth) { copy(depth = it) }
        val shadows = button("Shadows", "Shadows") { copy(shadows = !shadows) }
        val light = button("Lighting", "Lighting") { copy(light = !light) }
        val both = Ui.row(context, shadows, light)
        below(both, 4)
        lights += { stage ->
            shadows.text = "Shadows: ${Stage.ON[if (stage.shadows) 1 else 0]}"
            light.text = "Lighting: ${Stage.ON[if (stage.light) 1 else 0]}"
            Ui.choose(shadows, stage.shadows)
            Ui.choose(light, stage.light)
            both.alpha = if (stage.on) 1f else WAITS
        }
        show()
    }

    private fun button(title: String, what: String, change: Stage.() -> Stage) = Ui.button(context, title) { set(get().change()); show() }.apply {
        textSize = 12f
        minHeight = Ui.dp(context, 48)
        maxLines = 1
        setPadding(Ui.dp(context, 1), Ui.dp(context, 3), Ui.dp(context, 3), Ui.dp(context, 5))
        if (what != title) contentDescription = what
    }

    private fun line(name: String, values: List<String>, now: (Stage) -> Int, with: Stage.(Int) -> Stage) {
        val main = childCount == 0
        val buttons = values.mapIndexed { i, title ->
            button(title, "$name: $title") { with(i) }
        }
        val row = Ui.row(context, *buttons.toTypedArray())
        row.addView(Ui.text(context, name, 12f, if (main) Ui.accent else Ui.ink, true), 0, LayoutParams(Ui.dp(context, 84), LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_VERTICAL })
        below(row, if (main) 0 else 4)
        lights += { stage ->
            buttons.forEachIndexed { i, view -> Ui.choose(view, i == now(stage)) }
            // Without the look, the rest changes nothing.
            if (!main) row.alpha = if (stage.on) 1f else WAITS
        }
    }

    private companion object { const val WAITS = 0.45f }

    fun show() { val now = get(); lights.forEach { it(now) } }
}
