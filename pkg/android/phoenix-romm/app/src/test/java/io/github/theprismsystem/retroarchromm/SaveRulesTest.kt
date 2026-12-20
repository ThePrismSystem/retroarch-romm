package io.github.theprismsystem.retroarchromm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SaveRulesTest {
    private val game = "Crash Bandicoot (USA)"

    @Test
    fun knowsTheNamesCoresGiveSaves() {
        for (name in listOf("$game.srm", "$game.1.mcr", "${game}_1.mcd", "$game.sav", "$game.rtc", "$game.eep")) {
            assertTrue(name, SaveRules.isSave(game, name))
        }
    }

    @Test
    fun leavesOtherFilesAlone() {
        for (name in listOf(
            "$game (Rev 1).srm", "Crash Bandicoot.srm", "$game.state", "$game.state3", "$game.state.auto", "$game.state1.png",
            "$game.ldci", "$game.cht", "$game.srm.romm-old", game, "$game/x.srm", ".$game.srm.romm-partial",
        )) {
            assertFalse(name, SaveRules.isSave(game, name))
        }
    }

    @Test
    fun findsTheFoldersRetroArchUses() {
        val folders = SaveFolders(File("/s"), savesByCore = true, savesByContent = false, File("/t"), statesByCore = true, statesByContent = true)
        assertEquals(File("/s/SwanStation"), folders.savesOf("SwanStation", "psx"))
        assertEquals(File("/t/psx/SwanStation"), folders.statesOf("SwanStation", "psx"))
        val plain = folders.copy(savesByCore = false, statesByCore = false)
        assertEquals(File("/s"), plain.savesOf("SwanStation", "psx"))
        assertEquals(File("/t/psx"), plain.statesOf("SwanStation", "psx"))
    }

    @Test
    fun numbersStatesLikeRetroArch() {
        assertEquals(File("/t/$game.state"), SaveRules.state(File("/t"), game, 0))
        assertEquals(File("/t/$game.state3"), SaveRules.state(File("/t"), game, 3))
    }
}
