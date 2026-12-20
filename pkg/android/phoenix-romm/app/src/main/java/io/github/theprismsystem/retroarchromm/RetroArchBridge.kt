package io.github.theprismsystem.retroarchromm

import android.util.Log
import java.io.File

/** What RetroArch tells the app, on RetroArch's own thread. Nothing here may wait. */
object RetroArchBridge {
    private const val SAVES_BY_CORE = 1
    private const val SAVES_BY_CONTENT = 2
    private const val STATES_BY_CORE = 4
    private const val STATES_BY_CONTENT = 8

    @JvmStatic
    fun onStarted() {
        Log.i("RomM", "RetroArch is up")
        RetroArch.onStarted()
        RomMLibrary.update()
    }

    @JvmStatic
    fun onSettings(folders: Array<ByteArray>, flags: Int) {
        val paths = folders.map { File(String(it)) }
        RetroArch.folders = RetroArchFolders(
            playlists = paths[0],
            cores = Cores(paths[4], paths[5], paths[6], paths[8]),
            cache = paths[7],
            saves = SaveFolders(
                saves = paths[2],
                savesByCore = flags and SAVES_BY_CORE != 0,
                savesByContent = flags and SAVES_BY_CONTENT != 0,
                states = paths[3],
                statesByCore = flags and STATES_BY_CORE != 0,
                statesByContent = flags and STATES_BY_CONTENT != 0,
            ),
        )
    }

    /** Whether the app starts this game, which isn't on RomM itself but can have saves there. */
    @JvmStatic
    fun hold(path: ByteArray, core: ByteArray, label: ByteArray): Boolean =
        RomMSession.hold(Launch(String(path), String(core), String(label)))

    /** A game on RomM was picked. */
    @JvmStatic
    fun start(path: ByteArray, core: ByteArray, label: ByteArray): Boolean =
        RomMSession.start(Launch(String(path), String(core), String(label)))

    @JvmStatic
    fun onClosed(path: ByteArray) = RomMSession.closed(String(path))

    @JvmStatic
    fun showSettings() = RomMSession.showSettings()

    @JvmStatic
    fun fetchCover(path: ByteArray, thumbnail: ByteArray) = RomMLibrary.fetchCover(String(path), File(String(thumbnail)))

    /** RetroArch ends its process when this returns, so this one does wait. */
    @JvmStatic
    fun onShutdown() = RomMSession.finishUploads()
}
