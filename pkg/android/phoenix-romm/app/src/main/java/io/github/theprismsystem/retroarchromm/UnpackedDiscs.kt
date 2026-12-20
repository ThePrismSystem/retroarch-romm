package io.github.theprismsystem.retroarchromm

import io.github.theprismsystem.romm.RomMPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class NoSpaceException : IOException("Not enough free storage")

/** Discs from archives in RetroArch's [cache] folder, one at a time since they can take a gigabyte. */
class UnpackedDiscs(cache: File) {
    private val discs = File(cache, "romm")

    /** Unpacks the disc in the archive at [path], unless it's there already or the archive has none. */
    suspend fun prepare(path: String, onProgress: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
        val folder = File(discs, checkNotNull(RomMPaths.fileId(path)).toString())
        discs.listFiles().orEmpty().filter { it != folder }.forEach { it.deleteRecursively() }
        val note = File(folder, NOTE)
        if (note.isFile) return@withContext
        folder.deleteRecursively()

        val file = RommNative.openFile(path.toByteArray())
        if (file == 0L) throw IOException("The archive can't be opened")
        try {
            val disc = ZippedDisc.open(Streamed(file)) ?: return@withContext
            folder.mkdirs()
            if (folder.usableSpace < disc.size + SPACE_LEFT) throw NoSpaceException()
            var shown = 0L
            disc.unpack(folder) { done ->
                ensureActive()
                if (done - shown >= PROGRESS_STEP) {
                    shown = done
                    onProgress(done, disc.size)
                }
            }
            note.writeText(disc.sheet) // last: without it, the folder counts as unfinished
        } finally {
            RommNative.closeFile(file)
        }
    }

    private class Streamed(private val file: Long) : ByteSource {
        override val size = RommNative.fileSize(file)

        override fun read(offset: Long, into: ByteArray, count: Int) = RommNative.readFile(file, offset, into, count)
    }

    private companion object {
        /** romm_unpacked() in romm/romm_source.cpp reads it. */
        const val NOTE = ".sheet"
        const val SPACE_LEFT = 256L shl 20
        const val PROGRESS_STEP = 4L shl 20
    }
}
