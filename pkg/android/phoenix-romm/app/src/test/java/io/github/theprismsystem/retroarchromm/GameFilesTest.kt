package io.github.theprismsystem.retroarchromm

import io.github.theprismsystem.romm.RomMFile
import org.junit.Assert.assertEquals
import org.junit.Test

class GameFilesTest {
    private fun file(id: Long, rom: Long, name: String, folder: String = "psx", category: String? = null, title: String? = null) =
        RomMFile(id, rom, name, 1, folder, category, title)

    private fun shown(vararg files: RomMFile) =
        GameFiles.games(files.toList()) { Platforms.byName[it.platformSlug] }

    @Test
    fun aMultiDiscGameShowsUpOnce() {
        val games = shown(
            file(1, 10, "Game (Disc 1).chd"), file(2, 10, "Game (Disc 2).chd"), file(3, 10, "Game.m3u"),
            file(4, 11, "Other.chd"),
        )
        assertEquals(listOf("Game", "Other"), games.map { it.label })
    }

    @Test
    fun tracksAreShownByTheirSheet() {
        val games = shown(file(1, 10, "Game (Track 1).bin"), file(2, 10, "Game (Track 2).bin"), file(3, 10, "Game.cue"))
        assertEquals(listOf("Game.cue"), games.map { it.file.filename })
    }

    @Test
    fun discsWithoutAListAreShownOneByOne() {
        assertEquals(2, shown(file(1, 10, "Game (Disc 1).chd"), file(2, 10, "Game (Disc 2).chd")).size)
    }

    @Test
    fun leavesOutWhatIsntAGame() {
        val games = shown(
            file(1, 10, "Game.chd"), file(2, 10, "Game.txt"), file(3, 11, "Patch.chd", category = "update"),
            file(4, 12, "Game.switch", folder = "switch"), file(5, 13, "Hack.chd", category = "hack"),
        )
        assertEquals(listOf("Game", "Hack"), games.map { it.label })
    }

    @Test
    fun arcadeSetsAreNamedAfterTheGame() {
        val game = shown(file(1, 10, "sf2ce.zip", folder = "arcade", title = "Street Fighter II")).single()
        assertEquals("Street Fighter II", game.label)
        assertEquals("sf2ce", game.name)
        assertEquals("sf2ce", shown(file(1, 10, "sf2ce.zip", folder = "arcade")).single().label)
    }

    @Test
    fun theNativeListHasOneLinePerFile() {
        val list = String(GameFiles.nativeList(listOf(file(1, 10, "Pokémon\tRed.gb", "gb"), file(2, 10, "b.gb", "gb"))))
        assertEquals("1\t10\tgb\tPokémon Red.gb\n2\t10\tgb\tb.gb", list)
    }
}
