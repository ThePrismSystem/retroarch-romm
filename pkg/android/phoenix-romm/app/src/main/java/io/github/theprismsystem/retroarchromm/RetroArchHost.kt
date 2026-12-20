package io.github.theprismsystem.retroarchromm

import io.github.theprismsystem.romm.RomMHost
import io.github.theprismsystem.romm.RomMPaths
import java.io.File

/** What the RomM kit needs from RetroArch. */
class RetroArchHost(private val filesDir: File) : RomMHost {
    override val tabsBySlug: Map<String, String> = Platforms.byName.mapValues { it.value.system }

    override val platformsJson = tabsBySlug.keys.joinToString(",", "[", "]") { "\"$it\"" }

    /**
     * Small blocks: cores read CDs a few sectors at a time, from all over the disc, and most
     * cartridge games are smaller than a mebibyte.
     */
    override val engineTuningJson = """{"cache":{"block_size_mib":0.25,"foreground_slots":8,""" +
        """"background_workers":4,"read_ahead":{"maximum_blocks":64},""" +
        """"progressive":{"minimum_open_seconds":5.0,"minimum_read_calls":64}}}"""

    override val supportsSaveStates = true

    /** There can be tens of thousands of games, so covers come as the menu shows them. */
    override val downloadsAllCovers = false

    override val streamingStats = StreamingStats

    private val extensions = Platforms.all.flatMapTo(HashSet()) { it.extensions }

    override fun userDirectory(): File = filesDir

    override fun requestLibraryRescan() = RomMLibrary.update()

    override fun onCoversChanged() = Unit

    override fun isSupportedFileName(name: String): Boolean = RomMPaths.hasExtension(name, extensions)
}
