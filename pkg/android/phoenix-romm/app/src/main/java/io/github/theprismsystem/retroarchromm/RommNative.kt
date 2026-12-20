package io.github.theprismsystem.retroarchromm

/** The native side of the app (romm/romm_android.c and romm/romm_source.cpp). Text crosses as UTF-8. */
object RommNative {
    /** Gives RetroArch the class it calls, [RetroArchBridge]. */
    @JvmStatic external fun install(bridge: Class<*>)

    /** The whole library, see [GameFiles.nativeList]. */
    @JvmStatic external fun setFiles(list: ByteArray)

    /** Has RetroArch load a game on its own thread, soon. */
    @JvmStatic external fun launch(core: ByteArray, path: ByteArray, label: ByteArray, newCore: Boolean)

    @JvmStatic external fun closeGame()

    /** Takes the input that waits for RetroArch while it waits itself. */
    @JvmStatic external fun takeInput()

    @JvmStatic external fun refreshPlaylists()

    @JvmStatic external fun refreshThumbnail()

    /** Ends the reads that wait for a server that is gone; the game can't go on after that. */
    @JvmStatic external fun stopReading()

    /** Opens a game on RomM for reading; 0 if that fails. */
    @JvmStatic external fun openFile(path: ByteArray): Long

    @JvmStatic external fun fileSize(file: Long): Long

    @JvmStatic external fun readFile(file: Long, offset: Long, into: ByteArray, count: Int): Int

    @JvmStatic external fun closeFile(file: Long)

    /** The name a core goes by, which is also that of its save folders. */
    @JvmStatic external fun coreName(path: ByteArray): ByteArray?
}
