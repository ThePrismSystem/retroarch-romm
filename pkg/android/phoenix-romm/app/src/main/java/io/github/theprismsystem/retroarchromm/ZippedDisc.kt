package io.github.theprismsystem.retroarchromm

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Inflater

/** A file that can be read from anywhere. */
interface ByteSource {
    val size: Long

    /** Returns how many bytes were read, fewer than [count] only at the end or if reading fails. */
    fun read(offset: Long, into: ByteArray, count: Int): Int
}

/**
 * A disc that is kept in a .zip with a file for each track. No core can read it like that, and
 * RetroArch would unpack only one of the files.
 */
class ZippedDisc private constructor(private val source: ByteSource, private val entries: List<Entry>, val sheet: String) {
    private class Entry(val name: String, val deflated: Boolean, val crc: Long, val packed: Long, val size: Long, val header: Long)

    /** The size of all files once they're unpacked. */
    val size: Long get() = entries.sumOf { it.size }

    /** Unpacks all files into [folder]. [onProgress] gets the bytes written so far. */
    fun unpack(folder: File, onProgress: (Long) -> Unit) {
        var done = 0L
        for (entry in entries) {
            File(folder, entry.name).outputStream().use { out ->
                val crc = CRC32()
                unpack(entry) { bytes, count ->
                    out.write(bytes, 0, count)
                    crc.update(bytes, 0, count)
                    done += count
                    onProgress(done)
                }
                if (crc.value != entry.crc) throw IOException("${entry.name} is damaged")
            }
        }
    }

    private fun unpack(entry: Entry, write: (ByteArray, Int) -> Unit) {
        val header = source.part(entry.header, LOCAL_HEADER_SIZE)
        var offset = entry.header + LOCAL_HEADER_SIZE + header.short(26) + header.short(28)
        var left = entry.packed
        val packed = ByteArray(CHUNK)
        val next = {
            val count = minOf(left, CHUNK.toLong()).toInt()
            if (source.read(offset, packed, count) != count) throw IOException("Reading ${entry.name} failed")
            offset += count
            left -= count
            count
        }
        if (!entry.deflated) {
            while (left > 0) write(packed, next())
            return
        }
        val inflater = Inflater(true)
        try {
            val bytes = ByteArray(CHUNK)
            while (!inflater.finished()) {
                val count = inflater.inflate(bytes)
                if (count > 0) write(bytes, count)
                else if (inflater.needsInput() && left > 0) inflater.setInput(packed, 0, next())
                else if (!inflater.finished()) throw IOException("${entry.name} is incomplete")
            }
        } finally {
            inflater.end()
        }
    }

    companion object {
        /** In the order they are looked for. */
        private val SHEETS = listOf("m3u", "gdi", "cue", "ccd", "toc", "mds")

        private const val CHUNK = 1 shl 18
        private const val LOCAL_HEADER_SIZE = 30
        private const val ENTRY_SIZE = 46
        private const val ENTRY = 0x02014b50
        private const val END_SIZE = 22
        private const val END = 0x06054b50
        private const val LONGEST_COMMENT = 0xFFFF
        private const val STORED = 0
        private const val DEFLATED = 8

        /** Null if [source] isn't a .zip, or has no disc in it. */
        fun open(source: ByteSource): ZippedDisc? {
            val tail = source.part(maxOf(0, source.size - END_SIZE - LONGEST_COMMENT), END_SIZE + LONGEST_COMMENT)
            val end = (tail.limit() - END_SIZE downTo 0).firstOrNull { tail.getInt(it) == END } ?: return null
            val directory = source.part(tail.int(end + 16), tail.int(end + 12).toInt())
            val entries = ArrayList<Entry>()
            var at = 0
            while (at + ENTRY_SIZE <= directory.limit() && directory.getInt(at) == ENTRY) {
                val nameSize = directory.short(at + 28)
                val name = String(directory.array(), at + ENTRY_SIZE, nameSize).substringAfterLast('/')
                val method = directory.short(at + 10)
                if (name.isNotEmpty() && name != "..") {
                    if (method != STORED && method != DEFLATED) return null
                    entries += Entry(
                        name, method == DEFLATED, directory.int(at + 16),
                        directory.int(at + 20), directory.int(at + 24), directory.int(at + 42),
                    )
                }
                at += ENTRY_SIZE + nameSize + directory.short(at + 30) + directory.short(at + 32)
            }
            val sheet = SHEETS.firstNotNullOfOrNull { extension ->
                entries.firstOrNull { it.name.substringAfterLast('.').equals(extension, ignoreCase = true) }
            } ?: return null
            return ZippedDisc(source, entries, sheet.name)
        }

        /** As much of the [count] bytes from [offset] on as the file has. */
        private fun ByteSource.part(offset: Long, count: Int): ByteBuffer {
            val bytes = ByteArray(minOf(count.toLong(), size - offset).coerceAtLeast(0).toInt())
            if (read(offset, bytes, bytes.size) != bytes.size) throw IOException("Reading the archive failed")
            return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        }

        private fun ByteBuffer.short(at: Int): Int = getShort(at).toInt() and 0xFFFF

        private fun ByteBuffer.int(at: Int): Long = getInt(at).toLong() and 0xFFFFFFFFL
    }
}
