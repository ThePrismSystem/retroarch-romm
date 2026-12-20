package io.github.theprismsystem.retroarchromm

import android.app.Activity
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.retroarch.R
import com.retroarch.browser.mainmenu.MainMenuActivity
import com.retroarch.browser.preferences.util.UserPreferences
import io.github.theprismsystem.romm.RomMManager
import io.github.theprismsystem.romm.RomMPaths
import io.github.theprismsystem.romm.StreamWait
import io.github.theprismsystem.romm.sync.RomMSaveSync
import io.github.theprismsystem.romm.ui.RomMSettingsActivity
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

/** A game to start. [core] is the name or path of a core, or empty; [label] may be empty too. */
data class Launch(val path: String, val core: String, val label: String)

/** A core by the name of its file, and by the one it gives itself. */
data class LoadedCore(val id: String, val name: String)

/** RomM around a game in RetroArch: what happens before it's loaded and after it's closed. */
object RomMSession {
    private const val UPLOAD_TIMEOUT_MS = 10_000L
    private const val EXTRA_ROM = "ROM"
    private const val EXTRA_CORE = "LIBRETRO"
    private const val EXTRA_CONFIG = "CONFIGFILE"
    private const val EXTRA_LABEL = "LABEL"

    private val main = Handler(Looper.getMainLooper())
    private var activity = WeakReference<Activity>(null)

    /** The core of each game that was started, which says where its saves are. */
    private val cores = ConcurrentHashMap<String, LoadedCore>()

    /** When the game of each save was started. */
    private val started = ConcurrentHashMap<String, Long>()

    fun coreOf(path: String): LoadedCore? = cores[path]

    /** When a game was started since the app runs, by the key of its saves. */
    fun playedSince(key: String): Long? = started[key]

    /** RetroArch's activity is being created. Its intent may ask for a game. */
    fun attach(activity: Activity) {
        this.activity = WeakReference(activity)
        UserPreferences.updateConfigFile(activity)
        val intent = activity.intent
        val launch = take(intent)
        complete(activity, intent)
        when {
            launch != null -> main.post { prepare(launch) }
            !intent.hasExtra(EXTRA_ROM) -> Updates.check(activity)
        }
    }

    /** An app asks for a game while RetroArch runs; false leaves that to RetroArch. */
    fun onNewIntent(intent: Intent): Boolean {
        val launch = take(intent) ?: return false
        prepare(launch)
        return true
    }

    /** Takes the game out of an intent if saves or the game itself can come from RomM. */
    private fun take(intent: Intent): Launch? {
        val path = intent.getStringExtra(EXTRA_ROM) ?: return null
        if (!RomMPaths.isRomMPath(path) && !RomMManager.prefs.hasCredentials) return null
        val launch = Launch(path, intent.getStringExtra(EXTRA_CORE).orEmpty(), intent.getStringExtra(EXTRA_LABEL).orEmpty())
        intent.removeExtra(EXTRA_ROM)
        intent.removeExtra(EXTRA_CORE)
        return launch
    }

    /** Other apps may start RetroArch without all it needs, or with the paths of another RetroArch. */
    private fun complete(activity: Activity, intent: Intent) {
        val rom = intent.getStringExtra(EXTRA_ROM)
        val core = intent.getStringExtra(EXTRA_CORE)
        val config = intent.getStringExtra(EXTRA_CONFIG)?.takeIf { File(it).canRead() }
        MainMenuActivity.PACKAGE_NAME = activity.packageName
        MainMenuActivity.startRetroActivity(
            intent, rom, core ?: "${activity.applicationInfo.dataDir}/cores/",
            config ?: UserPreferences.getDefaultConfigPath(activity),
            intent.getStringExtra("IME"), activity.applicationInfo.dataDir, activity.applicationInfo.sourceDir,
        )
    }

    fun hold(launch: Launch): Boolean {
        val prefs = RomMManager.prefs
        if (!prefs.hasCredentials || !(prefs.syncSaves || prefs.syncStates)) return false
        val core = Cores.idOf(launch.core) ?: return false
        val known = RetroArch.folders?.let { RomMLibrary.romIdOf(launch.path, core, it.cores) } ?: return false
        main.post { prepare(launch) }
        return known > 0
    }

    fun start(launch: Launch): Boolean {
        if (!RomMManager.prefs.hasCredentials) {
            showSettings()
            return false
        }
        main.post { prepare(launch) }
        return true
    }

    private fun prepare(launch: Launch) {
        activity.get()?.let { RomMPrepareActivity.show(it, launch) }
    }

    /** Everything is in place: RetroArch loads the game. */
    fun load(launch: Launch, core: LoadedCore, file: File, newCore: Boolean) {
        cores[launch.path] = core
        started[RetroArchSaveAdapter.keyOf(launch.path, core)] = System.currentTimeMillis()
        activity.get()?.let { RomMOverlay.show(it) }
        StallGuard.start()
        RommNative.launch(file.path.toByteArray(), launch.path.toByteArray(), launch.label.toByteArray(), newCore)
    }

    fun remember(path: String, core: LoadedCore) {
        cores[path] = core
    }

    fun closed(path: String) {
        StallGuard.stop()
        main.post { RomMOverlay.hide() }
        RomMSaveSync.afterExit(path)
    }

    /** Ends a game that waits for a server it can't reach. */
    fun giveUp() {
        RommNative.stopReading()
        RommNative.closeGame()
        toast(R.string.romm_closed_unreachable)
    }

    /**
     * RetroArch's activity is about to pause, for which Android waits until RetroArch's own thread
     * answers. It can't while it waits for data.
     */
    fun onPause() {
        if (RomMManager.streamWait.value == StreamWait.UNREACHABLE) giveUp()
    }

    fun finishUploads() {
        RomMSaveSync.awaitUpload(UPLOAD_TIMEOUT_MS)
    }

    fun showSettings() {
        main.post { activity.get()?.let { RomMSettingsActivity.launch(it) } }
    }

    fun toast(message: Int) {
        main.post { Toast.makeText(RomMManager.context, message, Toast.LENGTH_LONG).show() }
    }
}
