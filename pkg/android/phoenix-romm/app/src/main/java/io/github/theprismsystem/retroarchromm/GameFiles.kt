package io.github.theprismsystem.retroarchromm

import io.github.theprismsystem.romm.RomMCatalog
import io.github.theprismsystem.romm.RomMFile
import io.github.theprismsystem.romm.RomMPaths

/** A game on RomM as a playlist shows it. */
data class Game(val file: RomMFile, val platform: Platform) {
    /** The name of the file, which is also what RetroArch calls the game's saves. */
    val name: String get() = file.filename.substringBeforeLast('.')

    val label: String get() = if (platform.isArcade) file.romName?.ifBlank { null } ?: name else name
}

/** Which files of RomM's library are games, rather than parts of one. */
object GameFiles {
    private val DISC_LISTS = setOf("m3u")
    private val TRACK_LISTS = setOf("cue", "gdi", "ccd", "toc", "mds")

    /** Multi-disc games show up once, by their .m3u, and those split into tracks by their sheet. */
    fun games(files: List<RomMFile>, platformOf: (RomMFile) -> Platform?): List<Game> =
        files.filter { it.category !in RomMCatalog.ADD_ON_CATEGORIES }
            .groupBy { it.romId }.values
            .flatMap { rom ->
                val playable = rom.mapNotNull { file ->
                    platformOf(file)?.takeIf { RomMPaths.hasExtension(file.filename, it.extensions) }?.let { Game(file, it) }
                }
                playable.withExtension(DISC_LISTS) ?: playable.withExtension(TRACK_LISTS) ?: playable
            }

    private fun List<Game>.withExtension(extensions: Set<String>): List<Game>? =
        filter { RomMPaths.hasExtension(it.file.filename, extensions) }.ifEmpty { null }

    /** A list of all files for RommNative.setFiles. */
    fun nativeList(files: List<RomMFile>): ByteArray = files.joinToString("\n") { file ->
        listOf(file.fileId, file.romId, file.platformSlug.orEmpty(), file.filename)
            .joinToString("\t") { it.toString().replace('\t', ' ').replace('\n', ' ') }
    }.toByteArray()
}
