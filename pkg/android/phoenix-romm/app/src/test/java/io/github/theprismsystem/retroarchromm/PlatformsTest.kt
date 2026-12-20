package io.github.theprismsystem.retroarchromm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformsTest {
    @Test
    fun readsTheTable() {
        val playStation = Platforms.byName.getValue("psx")
        assertEquals("Sony - PlayStation", playStation.system)
        assertEquals(CoreChoice("swanstation", needsBios = true), playStation.cores.first())
        assertEquals(CoreChoice("pcsx_rearmed", needsBios = false), playStation.cores.last())
        assertTrue(playStation.extensions.containsAll(listOf("chd", "cue", "m3u", "zip")))
    }

    @Test
    fun coversCartridgeSystemsToo() {
        for (name in listOf("snes", "n64", "nes", "gb", "gbc", "gba", "nds", "genesis", "sms", "tg16", "arcade", "dc", "psp", "saturn")) {
            val platform = Platforms.byName[name]
            assertTrue(name, platform != null && platform.cores.isNotEmpty())
        }
    }

    @Test
    fun everySystemIsThereOnce() {
        assertEquals(Platforms.all.size, Platforms.bySystem.size)
        assertEquals(Platforms.all.sumOf { it.names.size }, Platforms.byName.size)
    }
}
