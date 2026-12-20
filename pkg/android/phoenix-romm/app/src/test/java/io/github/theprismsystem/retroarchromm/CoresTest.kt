package io.github.theprismsystem.retroarchromm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class CoresTest {
    @get:Rule val temporary = TemporaryFolder()

    private lateinit var cores: Cores
    private lateinit var system: File
    private lateinit var config: File
    private val playStation = Platforms.byName.getValue("psx")

    @Before
    fun setUp() {
        val info = temporary.newFolder("info")
        system = temporary.newFolder("system")
        File(info, "swanstation_libretro.info").writeText(
            "corename = \"SwanStation\"\ndatabase = \"Sony - PlayStation\"\nfirmware0_desc = \"x\"\nfirmware0_path = \"scph5501.bin\"\n"
        )
        File(info, "snes9x_libretro.info").writeText("corename = \"Snes9x\"\ndatabase = \"SNES|Sufami\"\n")
        File(info, "flycast_libretro.info").writeText("corename = \"Flycast\"\n")
        config = temporary.newFolder("config")
        cores = Cores(temporary.newFolder("cores"), info, system, config)
    }

    @Test
    fun takesTheNameOfACoreFromAnything() {
        assertEquals("swanstation", Cores.idOf("/data/data/com.retroarch.aarch64/cores/swanstation_libretro_android.so"))
        assertEquals("bsnes-jg", Cores.idOf("bsnes-jg"))
        assertEquals("gambatte", Cores.idOf("gambatte_libretro"))
        assertNull(Cores.idOf("DETECT"))
        assertNull(Cores.idOf("/data/data/com.retroarch/cores/"))
        assertNull(Cores.idOf("a b"))
    }

    @Test
    fun theCoreAskedForWins() {
        assertEquals("pcsx_rearmed", cores.choose("pcsx_rearmed", playStation))
        assertEquals("odd", cores.choose("/x/odd_libretro_android.so", null))
        assertNull(cores.choose("", null))
    }

    @Test
    fun aCoreWithoutItsBiosIsPassedOver() {
        assertEquals("pcsx_rearmed", cores.choose(null, playStation))
        File(system, "scph5501.bin").writeText("x")
        assertEquals("swanstation", cores.choose(null, playStation))
    }

    @Test
    fun anInstalledCoreIsPreferred() {
        File(system, "scph5501.bin").writeText("x")
        cores.file("pcsx_rearmed").writeText("x")
        assertEquals("pcsx_rearmed", cores.choose("", playStation))
    }

    @Test
    fun readsWhatACorePlays() {
        assertEquals(listOf("SNES", "Sufami"), cores.systems("snes9x"))
        assertEquals("Snes9x", cores.displayName("snes9x"))
        assertEquals(emptyList<String>(), cores.systems("missing"))
        assertEquals("missing", cores.displayName("missing"))
    }

    @Test
    fun givesDreamcastGamesTheirOwnMemoryCards() {
        cores.setFirstOptions("snes9x")
        cores.setFirstOptions("flycast")
        val options = File(config, "Flycast/Flycast.opt")
        assertEquals("reicast_per_content_vmus = \"All VMUs\"\n", options.readText())
        assertEquals(listOf("Flycast"), config.list()!!.toList())

        options.writeText("mine")
        cores.setFirstOptions("flycast")
        assertEquals("mine", options.readText())
    }

    @Test
    fun installsACoreFromItsArchive() {
        cores.install("snes9x", zip("readme.txt" to "no", "snes9x_libretro_android.so" to "core"))
        assertEquals("core", cores.file("snes9x").readText())
        assertFalse(File(cores.file("snes9x").path + ".part").exists())
    }

    @Test
    fun anArchiveWithoutTheCoreInstallsNothing() {
        assertThrows(IOException::class.java) { cores.install("snes9x", zip("other.so" to "x")) }
        assertFalse(cores.file("snes9x").exists())
        assertTrue(cores.file("snes9x").parentFile!!.list()!!.isEmpty())
    }

    private fun zip(vararg files: Pair<String, String>): ZipInputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, text) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
            }
        }
        return ZipInputStream(ByteArrayInputStream(bytes.toByteArray()))
    }
}
