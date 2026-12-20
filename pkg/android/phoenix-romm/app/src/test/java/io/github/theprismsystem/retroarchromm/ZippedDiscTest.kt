package io.github.theprismsystem.retroarchromm

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class ZippedDiscTest {
    @get:Rule val temporary = TemporaryFolder()

    private val track = Random(1).nextBytes(300_000) + ByteArray(2_000_000)

    private class Bytes(private val bytes: ByteArray) : ByteSource {
        override val size get() = bytes.size.toLong()

        override fun read(offset: Long, into: ByteArray, count: Int): Int {
            val available = minOf(count.toLong(), size - offset).toInt()
            bytes.copyInto(into, 0, offset.toInt(), offset.toInt() + available)
            return available
        }
    }

    private fun zip(vararg files: Pair<String, ByteArray>, stored: Boolean = false, comment: String? = null): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.setComment(comment)
            for ((name, data) in files) {
                zip.putNextEntry(ZipEntry(name).apply {
                    if (stored) {
                        method = ZipEntry.STORED
                        size = data.size.toLong()
                        crc = CRC32().apply { update(data) }.value
                    }
                })
                zip.write(data)
            }
        }
        return out.toByteArray()
    }

    private val disc = arrayOf("Game.gdi" to "3 tracks".toByteArray(), "track01.bin" to track, "track02.raw" to ByteArray(0))

    @Test
    fun unpacksADiscInAllItsParts() {
        for (bytes in listOf(zip(*disc), zip(*disc, stored = true), zip(*disc, comment = "TORRENTZIPPED-60EC6D38"))) {
            val zipped = ZippedDisc.open(Bytes(bytes))!!
            val folder = temporary.newFolder()
            var last = 0L
            zipped.unpack(folder) { last = it }
            assertEquals("Game.gdi", zipped.sheet)
            assertEquals(setOf("Game.gdi", "track01.bin", "track02.raw"), folder.list()!!.toSet())
            assertArrayEquals(track, File(folder, "track01.bin").readBytes())
            assertEquals(zipped.size, last)
            assertEquals(track.size + 8L, zipped.size)
        }
    }

    @Test
    fun takesTheListOfDiscsFirst() {
        val bytes = zip("d1.cue" to ByteArray(1), "d2.cue" to ByteArray(1), "Game.m3u" to ByteArray(1))
        assertEquals("Game.m3u", ZippedDisc.open(Bytes(bytes))!!.sheet)
    }

    @Test
    fun dropsFoldersFromTheNames() {
        val bytes = zip("Game/" to ByteArray(0), "Game/Game.cue" to ByteArray(3), "../../evil.bin" to ByteArray(3))
        val folder = temporary.newFolder()
        ZippedDisc.open(Bytes(bytes))!!.unpack(folder) {}
        assertEquals(setOf("Game.cue", "evil.bin"), folder.list()!!.toSet())
    }

    @Test
    fun othersAreLeftToRetroArch() {
        assertNull(ZippedDisc.open(Bytes(zip("sonic.md" to ByteArray(100)))))
        assertNull(ZippedDisc.open(Bytes(ByteArray(100))))
        assertNull(ZippedDisc.open(Bytes(ByteArray(0))))
    }

    @Test
    fun aDamagedTrackIsAnError() {
        val bytes = zip(*disc, stored = true)
        bytes[1000] = (bytes[1000] + 1).toByte()
        assertThrows(IOException::class.java) { ZippedDisc.open(Bytes(bytes))!!.unpack(temporary.newFolder()) {} }
    }

    @Test
    fun aReadThatFailsIsAnError() {
        val bytes = zip(*disc)
        val failing = object : ByteSource by Bytes(bytes) {
            override fun read(offset: Long, into: ByteArray, count: Int) =
                if (offset in 200_000L..250_000L) 0 else Bytes(bytes).read(offset, into, count)
        }
        assertThrows(IOException::class.java) { ZippedDisc.open(failing)!!.unpack(temporary.newFolder()) {} }
    }
}
