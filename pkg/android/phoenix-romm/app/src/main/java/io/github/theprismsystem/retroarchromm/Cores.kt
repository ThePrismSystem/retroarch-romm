package io.github.theprismsystem.retroarchromm

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/** RetroArch's cores: which one plays a game, and getting it from RetroArch's own server. */
class Cores(
    private val folder: File,
    private val infoFolder: File,
    private val systemFolder: File,
    private val configFolder: File,
) {

    fun file(id: String): File = File(folder, "$id$SUFFIX")

    /**
     * The core to use: the one that was [asked] for (as a name or a path, perhaps one of another
     * RetroArch), else the first for the platform that is installed and has its BIOS, else the
     * first that has its BIOS.
     */
    fun choose(asked: String?, platform: Platform?): String? {
        asked?.let(::idOf)?.let { return it }
        val choices = platform?.cores.orEmpty()
        val ready = choices.filter { !it.needsBios || hasBios(it.id) }.ifEmpty { choices }
        return (ready.firstOrNull { file(it.id).isFile } ?: ready.firstOrNull())?.id
    }

    /** The systems a core plays, as RetroArch names them. */
    fun systems(id: String): List<String> = info(id)["database"].orEmpty().split('|').filter { it.isNotEmpty() }

    fun displayName(id: String): String = info(id)["corename"]?.ifEmpty { null } ?: id

    private fun hasBios(id: String): Boolean {
        val info = info(id)
        return info.any { (key, value) -> FIRMWARE.matches(key) && File(systemFolder, value).isFile }
    }

    private fun info(id: String): Map<String, String> {
        val file = File(infoFolder, "${id}_libretro.info")
        if (!file.isFile) return emptyMap()
        return file.readLines().mapNotNull { INFO_LINE.matchEntire(it)?.destructured }
            .associate { (key, value) -> key to value }
    }

    /**
     * Flycast keeps one memory card for all games unless it's told otherwise, which then can't be
     * kept with each game on RomM. Options that are there already stay as they are.
     */
    fun setFirstOptions(id: String) {
        val options = FIRST_OPTIONS[id] ?: return
        val name = displayName(id)
        val file = File(configFolder, "$name/$name.opt")
        if (file.exists()) return
        file.parentFile?.mkdirs()
        file.writeText(options)
    }

    /** Downloads a core; blocking. */
    fun download(id: String, abi: String) {
        val connection = URL("$SERVER/$abi/${file(id).name}.zip").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("The core server answered ${connection.responseCode} for $id")
            }
            install(id, ZipInputStream(connection.inputStream.buffered()))
        } finally {
            connection.disconnect()
        }
    }

    /** Puts the core from [zip] in place only once all of it is there. */
    fun install(id: String, zip: ZipInputStream) {
        val target = file(id)
        folder.mkdirs()
        val partial = File(folder, "${target.name}.part")
        try {
            var entry = zip.nextEntry
            while (entry != null && entry.name != target.name) entry = zip.nextEntry
            if (entry == null) throw IOException("No ${target.name} in the download")
            partial.outputStream().use { zip.copyTo(it) }
            if (!partial.renameTo(target)) throw IOException("Could not put ${target.name} in place")
        } finally {
            partial.delete()
        }
    }

    companion object {
        private const val SUFFIX = "_libretro_android.so"
        private const val SERVER = "https://buildbot.libretro.com/nightly/android/latest"
        private const val TIMEOUT_MS = 20_000
        private val FIRST_OPTIONS = mapOf("flycast" to "reicast_per_content_vmus = \"All VMUs\"\n")
        private val INFO_LINE = Regex("""(\w+)\s*=\s*"(.*)"\s*""")
        private val FIRMWARE = Regex("""firmware\d+_path""")
        private val ID = Regex("""[\w.-]+""")

        /** "swanstation" for "/data/…/cores/swanstation_libretro_android.so"; null if it names no core. */
        fun idOf(core: String): String? =
            core.substringAfterLast('/').removeSuffix(".so").removeSuffix("_android").removeSuffix("_libretro")
                .takeIf { ID.matches(it) && it != "DETECT" }
    }
}
