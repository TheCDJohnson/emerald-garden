package app.emeraldgarden

/** Who runs through the 2D levels. Each game says whom it has. */
enum class Runner(val id: String, val label: String) {
    SONIC("sonic", "Sonic"), TAILS("tails", "Tails"), KNUCKLES("knuckles", "Knuckles");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: SONIC

        /** The acts of [profiles] that [runner] can play, or all of them when there is none. */
        fun acts(profiles: List<Profile>, runner: Runner): List<Act> =
            profiles.flatMap { p -> p.acts.filter { runner in p.runners(it) } }.ifEmpty { profiles.flatMap { it.acts } }
    }
}
