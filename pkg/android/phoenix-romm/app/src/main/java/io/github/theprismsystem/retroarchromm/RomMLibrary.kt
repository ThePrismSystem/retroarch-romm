package io.github.theprismsystem.retroarchromm

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.retroarch.BuildConfig
import io.github.theprismsystem.romm.RomMCovers
import io.github.theprismsystem.romm.RomMFile
import io.github.theprismsystem.romm.RomMGameLink
import io.github.theprismsystem.romm.RomMManager
import io.github.theprismsystem.retroarchromm.Playlists.Result
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** RomM's library in RetroArch's menu: playlists and covers. */
object RomMLibrary {
    private const val TAG = "RomM"
    private const val COVERS_AT_ONCE = 4
    private const val PNG_QUALITY = 100 // PNG has no other
    private const val COPIED = "playlists_copied"
    private const val LISTED = "playlists_listed"

    private val prefs get() = RomMManager.context.getSharedPreferences("retroarch-romm", Context.MODE_PRIVATE)

    private val updating = Mutex()
    private val known = CompletableDeferred<Unit>()
    private val covers = Semaphore(COVERS_AT_ONCE)

    /** The covers on their way, and those RomM doesn't have. */
    private val requested = ConcurrentHashMap.newKeySet<String>()

    private fun platformOf(file: RomMFile): Platform? =
        RomMManager.tabOf(file)?.let(Platforms.bySystem::get) ?: file.platformSlug?.let(Platforms.byName::get)

    /** Brings the playlists up to date with RomM's library, as soon as RetroArch is up. */
    fun update() {
        RomMManager.scope.launch {
            updating.withLock {
                runCatching { updateNow() }.onFailure { Log.e(TAG, "Updating the playlists failed", it) }
            }
        }
    }

    /** Reads the library again, and returns once its games can be started. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        if (RomMManager.refreshLibrary()) RommNative.setFiles(GameFiles.nativeList(RomMManager.files))
    }

    /** Waits until RetroArch's native side knows the files of the stored library. */
    suspend fun awaitFiles() = known.await()

    private fun updateNow() {
        RomMManager.gamePaths() // reads the stored listing the first time
        val files = RomMManager.files
        RommNative.setFiles(GameFiles.nativeList(files))
        known.complete(Unit)
        val games = GameFiles.games(files, ::platformOf)
        val links = games.associate { key(it.platform.system, it.name) to RomMGameLink(it.file.romId, it.file.fileId, it.file.filename) }
        RomMManager.onGamesScanned(RomMManager.catalog.map { it.path }.toSet(), links)
        RomMManager.onScanStarted() // and nothing is left to read, which ends it

        val folder = RetroArch.folders?.playlists ?: return
        if (!RetroArch.isUp || (files.isEmpty() && !RomMManager.prefs.hasCredentials)) return
        copyPlaylistsOnce(File(folder.parentFile, "playlists"), folder)
        val bySystem = games.groupBy { it.platform.system }
        // Comparing the playlists of a large library takes seconds.
        val listed = "${BuildConfig.VERSION_CODE} ${games.hashCode()}"
        if (prefs.getString(LISTED, null) == listed && bySystem.keys.all { playlist(folder, it).isFile }) return
        val changed = Platforms.all.count { write(playlist(folder, it.system), it.system, bySystem[it.system].orEmpty()) }
        prefs.edit().putString(LISTED, listed).apply()
        Log.i(TAG, "${games.size} games on RomM, $changed playlists changed")
        if (changed > 0) RommNative.refreshPlaylists()
    }

    private fun playlist(folder: File, system: String) = File(folder, "$system.lpl")

    private fun write(file: File, system: String, games: List<Game>): Boolean {
        val current = if (file.isFile) file.readText() else null
        when (val result = Playlists.update(current, system, games)) {
            Result.Unchanged -> return false
            Result.Delete -> return file.delete()
            is Result.Write -> {
                val partial = File(file.path + ".part")
                partial.writeText(result.text)
                return partial.renameTo(file)
            }
        }
    }

    /** Takes over the playlists of a RetroArch that is installed too, when this app is new. */
    private fun copyPlaylistsOnce(from: File, to: File) {
        if (prefs.getBoolean(COPIED, false)) return
        to.mkdirs()
        from.listFiles { file -> file.extension == "lpl" }.orEmpty()
            .map { it to File(to, it.name) }
            .filter { (_, copy) -> !copy.exists() }
            .forEach { (file, copy) -> file.copyTo(copy) }
        prefs.edit().putBoolean(COPIED, true).apply()
    }

    /** The key of a game that isn't on RomM itself, but may be the same as one that is. */
    private fun key(system: String, name: String) = "$system:${name.lowercase()}"

    /** The ROM whose saves a game has: its own, or that of the same name for a system [core] plays. */
    fun romIdOf(path: String, core: String, cores: Cores): Long? {
        RomMManager.fileForPath(path)?.let { return it.romId }
        val name = nameOf(path)
        return cores.systems(core).firstNotNullOfOrNull { RomMManager.linkForKey(key(it, name))?.romId }
    }

    /** The name RetroArch gives a game's saves: that of its file, or of the one picked in an archive. */
    fun nameOf(path: String): String = path.substringAfter('#', path).substringAfterLast('/').substringBeforeLast('.')

    fun platformOf(path: String): Platform? = RomMManager.fileForPath(path)?.let(::platformOf)

    fun folderOf(path: String): String =
        RomMManager.fileForPath(path)?.platformSlug ?: File(path.substringBefore('#')).parentFile?.name.orEmpty()

    /** Gets RomM's cover for a game and stores it as the thumbnail that the menu misses. */
    fun fetchCover(path: String, thumbnail: File) {
        if (!requested.add(thumbnail.path)) return
        val romId = RomMManager.fileForPath(path)?.romId ?: return
        RomMManager.scope.launch {
            covers.withPermit {
                val stored = runCatching { storeCover(romId, thumbnail) }
                    .onFailure { Log.w(TAG, "Storing a cover failed: ${it.message}") }.getOrDefault(false)
                if (stored) {
                    requested.remove(thumbnail.path)
                    RommNative.refreshThumbnail()
                }
            }
        }
    }

    /** RetroArch looks for PNG files only, unless it's told otherwise. */
    private fun storeCover(romId: Long, thumbnail: File): Boolean {
        val bytes = RomMCovers.fetch(romId) ?: return false
        val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return false
        thumbnail.parentFile?.mkdirs()
        val partial = File(thumbnail.path + ".part")
        partial.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
        return partial.renameTo(thumbnail)
    }
}
