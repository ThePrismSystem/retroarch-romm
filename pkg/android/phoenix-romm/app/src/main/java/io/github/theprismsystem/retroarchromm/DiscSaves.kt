package io.github.theprismsystem.retroarchromm

import java.io.File

/**
 * The saves of a core that names them after the id on the disc, such as "T1403N", instead of the
 * game's file. The id shows when the game saves.
 */
class DiscSaves private constructor(private val folder: String, private val save: Regex) {
    fun idOf(name: String): String? = save.matchEntire(name)?.groupValues?.get(1)

    /** The names of a disc's saves in [root], the core's save folder. */
    fun saves(root: File, id: String): List<String> = names(root).filter { idOf(it) == id }.sorted().toList()

    /** The id of the disc that was saved to last, if that was after [time]. */
    fun changedSince(root: File, time: Long): String? =
        names(root).filter { idOf(it) != null }
            .map { it to File(root, it).lastModified() }
            .filter { (_, modified) -> modified >= time }
            .maxByOrNull { (_, modified) -> modified }
            ?.let { (name, _) -> idOf(name) }

    private fun names(root: File): Sequence<String> =
        File(root, folder).walkTopDown().maxDepth(MAX_DEPTH).filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath }

    companion object {
        private const val MAX_DEPTH = 2

        private val byCore = mapOf(
            "Flycast" to DiscSaves("", Regex("""([^/]+)\.[A-D][12]\.bin""")),
            "PPSSPP" to DiscSaves("PSP/SAVEDATA", Regex("""PSP/SAVEDATA/([A-Z]{4}\d{5})[^/]*/[^/]+"""))
        )

        fun of(core: String): DiscSaves? = byCore[core]
    }
}
