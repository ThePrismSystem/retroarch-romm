package io.github.theprismsystem.retroarchromm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DiscSavesTest {
    @get:Rule val temporary = TemporaryFolder()

    private val flycast = DiscSaves.of("Flycast")!!
    private val ppsspp = DiscSaves.of("PPSSPP")!!

    private fun save(name: String, modified: Long = 1_000_000) =
        File(temporary.root, name).apply { parentFile!!.mkdirs(); writeText("x"); setLastModified(modified) }

    @Test
    fun onlySomeCoresNameSavesAfterTheDisc() {
        assertNull(DiscSaves.of("SwanStation"))
    }

    @Test
    fun knowsWhichDiscASaveIsFor() {
        assertEquals("T1403N", flycast.idOf("T1403N.A1.bin"))
        assertEquals("MK-51000", flycast.idOf("MK-51000.D2.bin"))
        assertNull(flycast.idOf("Game.state"))
        assertNull(flycast.idOf("dc_nvmem.bin"))
        assertEquals("ULUS10214", ppsspp.idOf("PSP/SAVEDATA/ULUS10214DATA00/PARAM.SFO"))
        assertNull(ppsspp.idOf("PSP/SAVEDATA/../../evil"))
        assertNull(ppsspp.idOf("PSP/NAND/flash0/kd/ctrl.prx"))
        assertNull(ppsspp.idOf("PSP/SAVEDATA/ULUS10214DATA00/a/b"))
    }

    @Test
    fun findsAllSavesOfADisc() {
        save("T1403N.A1.bin"); save("T1403N.B1.bin"); save("T1404N.A1.bin")
        assertEquals(listOf("T1403N.A1.bin", "T1403N.B1.bin"), flycast.saves(temporary.root, "T1403N"))
        save("PSP/SAVEDATA/ULUS10214DATA00/PARAM.SFO"); save("PSP/SAVEDATA/ULUS10214OPT/A.BIN"); save("PSP/SAVEDATA/ULES00001X/A.BIN")
        assertEquals(
            listOf("PSP/SAVEDATA/ULUS10214DATA00/PARAM.SFO", "PSP/SAVEDATA/ULUS10214OPT/A.BIN"),
            ppsspp.saves(temporary.root, "ULUS10214"),
        )
    }

    @Test
    fun learnsTheDiscFromTheSaveThatChanged() {
        assertNull(flycast.changedSince(temporary.root, 0))
        save("OLD.A1.bin", modified = 5_000_000); save("NEW.A1.bin", modified = 9_000_000); save("other.txt", modified = 9_500_000)
        assertEquals("NEW", flycast.changedSince(temporary.root, 8_000_000))
        assertNull(flycast.changedSince(temporary.root, 9_800_000))
    }
}
