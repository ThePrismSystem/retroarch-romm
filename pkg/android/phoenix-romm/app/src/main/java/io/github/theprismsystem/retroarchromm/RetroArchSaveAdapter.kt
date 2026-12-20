package io.github.theprismsystem.retroarchromm

import android.content.Context
import io.github.theprismsystem.romm.RomMManager
import io.github.theprismsystem.romm.sync.SaveAdapter
import io.github.theprismsystem.romm.sync.SaveMember
import io.github.theprismsystem.romm.sync.SaveTarget
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * RetroArch's saves and states for the RomM kit. Cores that play the same system mostly write the
 * same kind of save, so those are shared between them; states only fit the core that made them.
 */
object RetroArchSaveAdapter : SaveAdapter {
    override val emulator = "retroarch"

    override val stateSlots = SaveRules.SLOTS

    override val slotNumbers = 0 until SaveRules.SLOTS

    override fun target(path: String): SaveTarget? {
        val core = RomMSession.coreOf(path) ?: return null
        val folders = RetroArch.folders ?: return null
        val romId = RomMLibrary.romIdOf(path, core.id, folders.cores) ?: return null
        val game = RomMLibrary.nameOf(path)
        return SaveTarget(
            key = keyOf(path, core),
            romId = romId,
            title = game,
            baseName = game,
            detail = "${core.name}\n${RomMLibrary.folderOf(path)}",
        )
    }

    fun keyOf(path: String, core: LoadedCore) = "${RomMLibrary.nameOf(path)} (${core.name})"

    override fun saveRoot(target: SaveTarget): File = folders().savesOf(core(target), content(target))

    private val discIds get() = RomMManager.context.getSharedPreferences("disc-ids", Context.MODE_PRIVATE)

    override fun saveMembers(target: SaveTarget): List<SaveMember> {
        val root = saveRoot(target)
        val discs = DiscSaves.of(core(target)) ?: return SaveRules.saves(root, target.baseName).map { SaveMember(it.name, it) }
        val played = RomMSession.playedSince(target.key)?.let { discs.changedSince(root, it) }
        if (played != null) learn(target, played)
        val id = played ?: discIds.getString(target.key, null) ?: return emptyList()
        return discs.saves(root, id).map { SaveMember(it, File(root, it)) }
    }

    override fun accepts(target: SaveTarget, entryName: String): Boolean {
        val discs = DiscSaves.of(core(target)) ?: return SaveRules.isSave(target.baseName, entryName)
        val id = discs.idOf(entryName) ?: return false
        learn(target, id)
        return true
    }

    private fun learn(target: SaveTarget, id: String) = discIds.edit().putString(target.key, id).apply()

    override fun stateFile(target: SaveTarget, slot: Int): File =
        SaveRules.state(folders().statesOf(core(target), content(target)), target.baseName, slot)

    override fun stateName(target: SaveTarget, slot: Int): String = "%s.s%02d".format(target.key, slot)

    /** Uploads left over from last time start before RetroArch has said where its saves are. */
    private fun folders(): SaveFolders {
        if (RetroArch.folders == null) runBlocking { RetroArch.awaitStart() }
        return checkNotNull(RetroArch.folders).saves
    }

    private fun core(target: SaveTarget) = target.detail.substringBefore('\n')

    private fun content(target: SaveTarget) = target.detail.substringAfter('\n')
}
