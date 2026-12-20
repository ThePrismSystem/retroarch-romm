package io.github.theprismsystem.retroarchromm

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.retroarch.BuildConfig
import com.retroarch.R
import io.github.theprismsystem.romm.RomMManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class Release(@SerialName("tag_name") val tag: String, @SerialName("html_url") val page: String)

/** Offers new releases of this app, which aren't in any store. */
object Updates {
    private const val LATEST = "https://api.github.com/repos/ThePrismSystem/retroarch-romm/releases/latest"
    private const val CHECKED = "updates_checked"
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private const val TIMEOUT_MS = 10_000

    /** RetroArch's version, then the number of this app's release of it. */
    private val RELEASE = Regex("""v?(\d+)\.(\d+)\.(\d+)-romm\.(\d+)""")

    private val json = Json { ignoreUnknownKeys = true }

    /** Looks once a day. Builds that aren't a release themselves never do. */
    fun check(activity: Activity) {
        val prefs = activity.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (numbers(BuildConfig.VERSION_NAME) == null || now - prefs.getLong(CHECKED, 0) < DAY_MS) return
        RomMManager.scope.launch {
            val answer = runCatching { withContext(Dispatchers.IO) { get(LATEST) } }
                .onFailure { Log.w("RomM", "Looking for updates failed: ${it.message}") }.getOrNull() ?: return@launch
            prefs.edit().putLong(CHECKED, now).apply()
            val release = parse(answer)?.takeIf { isNewer(it.tag, than = BuildConfig.VERSION_NAME) } ?: return@launch
            withContext(Dispatchers.Main) { if (!activity.isFinishing && !activity.isDestroyed) offer(activity, release) }
        }
    }

    private fun offer(activity: Activity, release: Release) {
        AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setMessage(activity.getString(R.string.romm_update, release.tag.removePrefix("v")))
            .setPositiveButton(R.string.romm_update_open) { _, _ ->
                runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.page))) }
            }
            .setNegativeButton(R.string.romm_update_later, null)
            .show()
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        try {
            return connection.inputStream.bufferedReader().readText()
        } finally {
            connection.disconnect()
        }
    }

    fun parse(answer: String): Release? = runCatching { json.decodeFromString(Release.serializer(), answer) }.getOrNull()

    fun isNewer(tag: String, than: String): Boolean {
        val (other, own) = (numbers(tag) ?: return false) to (numbers(than) ?: return false)
        return other.zip(own).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } ?: false
    }

    private fun numbers(version: String): List<Int>? =
        RELEASE.matchEntire(version)?.groupValues?.drop(1)?.map { it.toInt() }
}
