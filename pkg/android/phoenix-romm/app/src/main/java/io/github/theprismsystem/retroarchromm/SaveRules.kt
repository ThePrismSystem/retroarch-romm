package io.github.theprismsystem.retroarchromm

import java.io.File

/** Where RetroArch keeps saves, and whether in a folder for each content folder and each core. */
data class SaveFolders(
    val saves: File,
    val savesByCore: Boolean,
    val savesByContent: Boolean,
    val states: File,
    val statesByCore: Boolean,
    val statesByContent: Boolean,
) {
    fun savesOf(core: String, content: String): File = folder(saves, savesByCore, savesByContent, core, content)

    fun statesOf(core: String, content: String): File = folder(states, statesByCore, statesByContent, core, content)

    private fun folder(base: File, byCore: Boolean, byContent: Boolean, core: String, content: String): File {
        val inContent = if (byContent && content.isNotEmpty()) File(base, content) else base
        return if (byCore) File(inContent, core) else inContent
    }
}

/** Which files in those folders are a game's. They are all named after it. */
object SaveRules {
    const val SLOTS = 10

    // "Game.srm", "Game.1.mcr", "Game_1.mcd"
    private val SAVE = Regex("""(_\d)?(\.[A-Za-z0-9]{1,8}){1,2}""")

    // States and their pictures, when they share the folder; patches, cheats and the last disc used.
    private val OTHER = Regex("""(state|replay|png|ldci|cht|ips|bps|ups|xdelta|opt|cfg|rmp|lpl|romm)\d*""")

    fun isSave(game: String, file: String): Boolean {
        if (!file.startsWith(game) || '/' in file) return false
        val rest = file.substring(game.length)
        return SAVE.matches(rest) && rest.split('.').drop(1).none { OTHER.matches(it.lowercase()) }
    }

    fun saves(folder: File, game: String): List<File> =
        folder.listFiles { file -> file.isFile && isSave(game, file.name) }.orEmpty().sortedBy { it.name }

    /** Slot 0 is the one RetroArch starts with, and has no number in its name. */
    fun state(folder: File, game: String, slot: Int): File =
        File(folder, "$game.state${if (slot == 0) "" else slot}")
}
