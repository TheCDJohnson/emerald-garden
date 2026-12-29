package app.emeraldgarden

/** Who runs through the 2D levels. Each game says whom it has. */
enum class Runner(val id: String, val label: String, val color: Int) {
    SONIC("sonic", "Sonic", 0xFF2470E4.toInt()), TAILS("tails", "Tails", 0xFFF5861F.toInt()), KNUCKLES("knuckles", "Knuckles", 0xFFE82A3E.toInt());

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: SONIC

        /** The acts of [profiles] that [runner] can play, or all of them when there is none. */
        fun acts(profiles: List<Profile>, runner: Runner): List<Act> =
            profiles.flatMap { p -> p.acts.filter { runner in p.runners(it) } }.ifEmpty { profiles.flatMap { it.acts } }
    }
}
