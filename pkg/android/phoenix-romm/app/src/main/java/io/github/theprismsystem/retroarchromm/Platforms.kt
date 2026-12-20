package io.github.theprismsystem.retroarchromm

/** A core for a platform. One that [needsBios] can't start a game without one of its BIOS files. */
data class CoreChoice(val id: String, val needsBios: Boolean)

/**
 * A system as RetroArch names it, with the names its platform can have on RomM, the cores that
 * play it (the preferred one first) and the file types they open.
 */
data class Platform(
    val system: String,
    val names: List<String>,
    val cores: List<CoreChoice>,
    val extensions: Set<String>,
) {
    /** Arcade games are named after their set, such as "sf2ce", so RomM's name is shown instead. */
    val isArcade: Boolean get() = system in ARCADE

    val hasDiscs: Boolean get() = "cue" in extensions || "gdi" in extensions

    private companion object {
        val ARCADE = setOf("FBNeo - Arcade Games", "MAME", "SNK - Neo Geo", "Atomiswave", "Sega - Naomi", "Sega - Naomi 2")
    }
}

/** The platforms the app plays, from the table romm/tools/make_platforms.py writes. */
object Platforms {
    val all: List<Platform> by lazy {
        checkNotNull(javaClass.getResourceAsStream("platforms.tsv")).bufferedReader().useLines { parse(it) }
    }

    /** By the name of the platform or its folder on RomM. */
    val byName: Map<String, Platform> by lazy { all.flatMap { p -> p.names.map { it to p } }.toMap() }

    val bySystem: Map<String, Platform> by lazy { all.associateBy { it.system } }

    fun parse(lines: Sequence<String>): List<Platform> = lines.filter { it.isNotBlank() }.map { line ->
        val (system, names, cores, extensions) = line.split('\t')
        Platform(
            system,
            names.split(' '),
            cores.split(' ').map { CoreChoice(it.removeSuffix("!"), it.endsWith('!')) },
            extensions.split(' ').toSet(),
        )
    }.toList()
}
