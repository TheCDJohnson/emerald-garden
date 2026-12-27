package app.emeraldgarden

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.AssetManager
import android.view.View
import android.widget.LinearLayout
import android.widget.Space
import app.emeraldgarden.Ui.below
import org.json.JSONArray

/** Something inside the app that others made. tools/licenses.py writes the list. */
class Credit(val name: String, val says: String, val license: String, private val file: String) {
    fun text(assets: AssetManager) = App.asset(assets, "$FOLDER/$file")

    companion object {
        private const val FOLDER = "licenses"
        val OWN = Credit("Emerald Garden", "", "GNU GPL, version 3", "gpl-3.txt")
        fun all(assets: AssetManager): List<Credit> = JSONArray(App.asset(assets, "$FOLDER/index.json")).let { a ->
            (0 until a.length()).map(a::getJSONObject).map { Credit(it.getString("name"), it.getString("says"), it.getString("license"), it.getString("file")) }
        }
    }
}

/** Who made what is inside the app, and under which license. A tap shows its text. */
@SuppressLint("ViewConstructor")
class CreditsPage(context: Context, title: View, source: () -> Unit, open: (Credit) -> Unit) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        below(title, 0)
        below(Ui.slab(context, Ui.accent) {
            below(Ui.text(context, "Based on PokeDaisy by Lidor Itzhari", 17f, Ui.accent, true), 0)
            below(Ui.text(context, "This app is free software under the GNU General Public License, version 3. You may use, study, share and change it, and it comes without any warranty. Its source code is on GitHub, for everyone.", 15f, Ui.dim), 2)
            below(Ui.row(context, Ui.button(context, "Read the license") { open(Credit.OWN) }.apply { Ui.paint(this, Ui.card) }, Ui.button(context, "Source code") { source() }.apply { Ui.paint(this, Ui.card) }), 6)
        }, 8)
        below(Ui.slab(context, Ui.red) {
            below(Ui.text(context, "An unofficial fan project, not made or approved by SEGA. Sonic the Hedgehog and Chao belong to SEGA. The app contains no game, and its drawings and menu music are its own.", 15f, Ui.dim), 0)
        }, 8)
        val columns = if (Ui.wide(context)) 3 else 2
        Credit.all(context.assets).chunked(columns).forEach { line ->
            below(Ui.row(context, *(line.map { part(it, open) } + List(columns - line.size) { Space(context) }).toTypedArray()), 6)
        }
    }

    private fun part(credit: Credit, open: (Credit) -> Unit) = Ui.slab(context) {
        below(Ui.text(context, credit.name, 14f, Ui.ink, true), 0)
        below(Ui.text(context, credit.says, 13f, Ui.dim), 0)
        below(Ui.text(context, credit.license, 13f, Ui.accent), 0)
        minimumHeight = Ui.dp(context, 92)
        Ui.paint(this, Ui.background)
        contentDescription = "${credit.name}, ${credit.license}"
        isClickable = true
        isFocusable = true
        setOnClickListener { open(credit) }
        setOnFocusChangeListener { v, on -> Ui.paint(v, if (on) Ui.card else Ui.background, if (on) Ui.accent else 0) }
    }
}
