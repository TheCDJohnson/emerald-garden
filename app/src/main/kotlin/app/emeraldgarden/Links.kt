package app.emeraldgarden

import android.graphics.Color
import java.net.URLEncoder

/** The icons in the corner of the main menu. One without an [address] does not show. */
enum class Link(val title: String, val icon: Int, val color: Int, val address: String?) {
    YOUTUBE("YouTube", R.drawable.link_youtube, Color.rgb(214, 24, 34), "https://www.youtube.com/@CDsRetroCorner"),
    DISCORD("Discord", R.drawable.link_discord, Color.rgb(88, 101, 242), "https://discord.gg/64fM2rACRE"),
    X("X", R.drawable.link_x, Color.rgb(17, 17, 28), null),
    PATREON("Patreon", R.drawable.link_patreon, Color.rgb(249, 104, 84), "https://www.patreon.com/c/CDsRetroCorner"),
    COFFEE("Buy Me a Coffee", R.drawable.link_coffee, Color.rgb(255, 221, 0), "https://buymeacoffee.com/cdsretro"),
}

/** Where the source code is. The license wants every player to be able to get it. */
const val SOURCE = "https://github.com/TheCDJohnson/emerald-garden"

/** A new issue on GitHub, already filled in. The player sends it, or does not. A long [report] loses its middle, because GitHub refuses long addresses. */
class BugReport(version: String, report: String?) {
    private val start = "**What happened?**\n\n\n**What did you do just before?**\n\n\n"
    private val whole = report?.trim().orEmpty()
    private val shown = if (body(whole).length <= MOST) whole else {
        var keep = whole.length / 2
        while (body(short(keep)).length > MOST) keep = keep * 9 / 10
        short(keep)
    }
    val cut = shown != whole
    val address = "$ISSUES?title=${code("Bug in $version: ")}&body=${body(shown)}"

    private fun short(keep: Int) = whole.take(keep) + "\n\n[... left out ...]\n\n" + whole.takeLast(keep)
    private fun body(report: String) = code(start + if (report.isEmpty()) "" else "**Report**\n```\n$report\n```\n")
    private fun code(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    private companion object {
        const val ISSUES = "$SOURCE/issues/new"
        const val MOST = 6500
    }
}
