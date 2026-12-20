package io.github.theprismsystem.retroarchromm

import io.github.theprismsystem.retroarchromm.Playlists.Result
import io.github.theprismsystem.romm.RomMFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistsTest {
    private val system = "Sony - PlayStation"
    private val platform = Platforms.bySystem.getValue(system)

    private fun game(id: Long, name: String) = Game(RomMFile(id, id, name, 1, "psx"), platform)

    private fun playlist(vararg items: String, header: String = """"version": "1.5", "default_core_name": "Mine"""") =
        """{ $header, "items": [ ${items.joinToString()} ] }"""

    private fun entry(path: String, label: String, core: String = "DETECT") =
        """{ "path": "$path", "label": "$label", "core_path": "$core", "core_name": "$core", "crc32": "DETECT", "db_name": "$system.lpl" }"""

    private fun written(result: Result): JsonObject = Json.parseToJsonElement((result as Result.Write).text).jsonObject

    private fun JsonObject.paths() = getValue("items").jsonArray.map { it.jsonObject.getValue("path").jsonPrimitive.content }

    @Test
    fun makesANewPlaylist() {
        val made = written(Playlists.update(null, system, listOf(game(2, "B.chd"), game(1, "a.chd"))))
        assertEquals(listOf("romm://1/a.chd", "romm://2/B.chd"), made.paths())
        assertEquals("1.5", made.getValue("version").jsonPrimitive.content)
        val first = made.getValue("items").jsonArray[0].jsonObject
        assertEquals("a", first.getValue("label").jsonPrimitive.content)
        assertEquals("DETECT", first.getValue("core_path").jsonPrimitive.content)
        assertEquals("$system.lpl", first.getValue("db_name").jsonPrimitive.content)
    }

    @Test
    fun keepsTheGamesOnTheDeviceAndThePlaylistsSettings() {
        val current = playlist(entry("/roms/Zelda.chd", "Zelda", "/cores/x.so"), entry("romm://9/Gone.chd", "Gone"))
        val updated = written(Playlists.update(current, system, listOf(game(1, "A.chd"))))
        assertEquals(listOf("/roms/Zelda.chd", "romm://1/A.chd"), updated.paths())
        assertEquals("Mine", updated.getValue("default_core_name").jsonPrimitive.content)
        assertEquals("/cores/x.so", updated.getValue("items").jsonArray[0].jsonObject.getValue("core_path").jsonPrimitive.content)
    }

    @Test
    fun aGameOnTheDeviceHidesRomMs() {
        val current = playlist(entry("/roms/CRASH.zip#crash.bin", "Crash Bandicoot"))
        val result = Playlists.update(current, system, listOf(game(1, "Crash.chd"), game(2, "Crash Bandicoot.chd")))
        assertEquals(Result.Unchanged, result)
    }

    @Test
    fun keepsTheCoreThePlayerSetForARomMGame() {
        val current = playlist(entry("romm://1/A.chd", "A", "/cores/mine.so"))
        val updated = written(Playlists.update(current, system, listOf(game(1, "A.chd"), game(2, "B.chd"))))
        assertEquals("/cores/mine.so", updated.getValue("items").jsonArray[0].jsonObject.getValue("core_path").jsonPrimitive.content)
    }

    @Test
    fun writesNothingWhenNothingChanged() {
        val games = listOf(game(1, "A.chd"), game(2, "B.chd"))
        val text = (Playlists.update(null, system, games) as Result.Write).text
        assertEquals(Result.Unchanged, Playlists.update(text, system, games))
        assertEquals(Result.Unchanged, Playlists.update(null, system, emptyList()))
    }

    @Test
    fun removesAPlaylistThatOnlyHadRomMGames() {
        assertEquals(Result.Delete, Playlists.update(playlist(entry("romm://1/A.chd", "A")), system, emptyList()))
        val mixed = playlist(entry("romm://1/A.chd", "A"), entry("/roms/b.chd", "b"))
        assertEquals(listOf("/roms/b.chd"), written(Playlists.update(mixed, system, emptyList())).paths())
    }

    @Test
    fun leavesAPlaylistItCantReadAlone() {
        assertEquals(Result.Unchanged, Playlists.update("#RZIPv…", system, listOf(game(1, "A.chd"))))
        assertEquals(Result.Unchanged, Playlists.update("/roms/a.chd\nA\nDETECT\n", system, listOf(game(1, "A.chd"))))
    }

    @Test
    fun namesWithQuotesSurvive() {
        val made = written(Playlists.update(null, system, listOf(game(1, "Galaga '90 \"x\".chd"))))
        assertTrue(made.paths().single().endsWith("Galaga '90 \"x\".chd"))
    }
}
