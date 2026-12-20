package io.github.theprismsystem.retroarchromm

import kotlinx.coroutines.CompletableDeferred
import java.io.File

class RetroArchFolders(
    val playlists: File,
    val cores: Cores,
    val saves: SaveFolders,
    /** For files that can be made again. */
    val cache: File,
)

/** What the app knows about the RetroArch it runs in. */
object RetroArch {
    private val started = CompletableDeferred<Unit>()

    /** Set by the time RetroArch is up, and again before each launch. */
    @Volatile var folders: RetroArchFolders? = null

    val isUp: Boolean get() = started.isCompleted

    fun onStarted() {
        started.complete(Unit)
    }

    suspend fun awaitStart() = started.await()
}
