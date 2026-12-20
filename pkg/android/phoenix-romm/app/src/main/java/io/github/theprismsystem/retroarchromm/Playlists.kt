package io.github.theprismsystem.retroarchromm

import io.github.theprismsystem.romm.RomMPaths
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Puts RomM's games in RetroArch's playlists (.lpl files), next to the games on the device. */
object Playlists {
    private const val DETECT = "DETECT"
    private const val PATH = "path"
    private const val LABEL = "label"
    private const val ITEMS = "items"

    private val json = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    /** RetroArch's own format when its settings ask for neither the old one nor compression. */
    private val EMPTY = buildJsonObject {
        put("version", "1.5")
        put("default_core_path", "")
        put("default_core_name", "")
        put("label_display_mode", 0)
        put("right_thumbnail_mode", 0)
        put("left_thumbnail_mode", 0)
        put("thumbnail_match_mode", 0)
        put("sort_mode", 0)
    }

    sealed interface Result {
        data object Unchanged : Result
        data class Write(val text: String) : Result

        /** Nothing is left of a playlist that only had games on RomM. */
        data object Delete : Result
    }

    /**
     * The playlist [current] (null if there is none) with exactly [games] of RomM in it. The games
     * on the device stay as they are, and hide RomM's of the same name. What the player has set for
     * a RomM game, such as its core, is kept for as long as it's on RomM.
     */
    fun update(current: String?, system: String, games: List<Game>): Result {
        val playlist = if (current == null) EMPTY else parse(current) ?: return Result.Unchanged
        val items = (playlist[ITEMS] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val (remote, local) = items.partition { RomMPaths.isRomMPath(it.text(PATH)) }
        val here = local.flatMap { listOf(nameOf(it.text(PATH)), key(it.text(LABEL))) }.toSet()
        val known = remote.associateBy { it.text(PATH) }

        val wanted = games.filter { key(it.name) !in here }
            .sortedBy { it.label.lowercase() }
            .map { game -> known[game.file.path]?.withLabel(game.label) ?: item(game, system) }
        if (wanted == remote) return Result.Unchanged
        if (wanted.isEmpty() && local.isEmpty()) return Result.Delete
        return Result.Write(json.encodeToString(JsonObject.serializer(), JsonObject(playlist + (ITEMS to JsonArray(local + wanted)))))
    }

    private fun parse(text: String): JsonObject? = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()

    private fun item(game: Game, system: String): JsonObject = buildJsonObject {
        put(PATH, game.file.path)
        put(LABEL, game.label)
        put("core_path", DETECT)
        put("core_name", DETECT)
        put("crc32", DETECT)
        put("db_name", "$system.lpl")
    }

    private fun JsonObject.withLabel(label: String) =
        if (text(LABEL) == label) this else JsonObject(this + (LABEL to JsonPrimitive(label)))

    private fun JsonObject.text(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()

    /** The name of a game by its path, which for one in an archive can be "Game.zip#game.sfc". */
    private fun nameOf(path: String): String = key(path.substringBefore('#').substringAfterLast('/').substringBeforeLast('.'))

    private fun key(name: String) = name.trim().lowercase()
}
