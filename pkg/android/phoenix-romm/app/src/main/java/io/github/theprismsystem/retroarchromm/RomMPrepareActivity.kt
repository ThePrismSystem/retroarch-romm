package io.github.theprismsystem.retroarchromm

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.retroarch.R
import io.github.theprismsystem.romm.RomMManager
import io.github.theprismsystem.romm.RomMPaths
import io.github.theprismsystem.romm.sync.RomMSaveSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Over RetroArch while a game gets ready: its core is downloaded if it's missing, and its saves come
 * from RomM, for which the save picker may be shown. RetroArch itself can't show such a window.
 */
class RomMPrepareActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var launch: Launch
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        launch = Launch(
            intent.getStringExtra(PATH).orEmpty(), intent.getStringExtra(CORE).orEmpty(), intent.getStringExtra(LABEL).orEmpty(),
        )
        preparing = launch
        setContentView(R.layout.romm_prepare_activity)
        status = findViewById(R.id.romm_prepare_status)
        findViewById<TextView>(R.id.romm_prepare_title).text = launch.label.ifEmpty { RomMLibrary.nameOf(launch.path) }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = finish()
        })
        lifecycleScope.launch {
            runCatching { prepare(launch) }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                Log.e(TAG, "Preparing the game failed", it)
                RomMSession.toast(if (it is NoSpaceException) R.string.romm_prepare_no_space else R.string.romm_prepare_failed)
            }
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (preparing === launch) preparing = null
        if (isFinishing && !loaded) RomMSaveSync.afterExit(launch.path)
    }

    private suspend fun prepare(launch: Launch) {
        RetroArch.awaitStart()
        RomMLibrary.awaitFiles()
        val isRomM = RomMPaths.isRomMPath(launch.path)
        if (isRomM && RomMManager.fileForPath(launch.path) == null) {
            status.setText(R.string.romm_prepare_connecting)
            withContext(Dispatchers.IO) { RomMManager.ensureConnected() }
            // A launcher can know a game that RomM got after the library was last read.
            if (RomMManager.isConnected() && RomMManager.fileForPath(launch.path) == null) {
                status.setText(R.string.romm_prepare_library)
                RomMLibrary.refresh()
            }
        }

        val cores = checkNotNull(RetroArch.folders).cores
        val id = withContext(Dispatchers.IO) { cores.choose(launch.core, RomMLibrary.platformOf(launch.path)) }
            ?: return RomMSession.toast(R.string.romm_prepare_no_core)
        val file = cores.file(id)
        val missing = !file.isFile
        if (missing) {
            status.text = getString(R.string.romm_prepare_core, cores.displayName(id))
            withContext(Dispatchers.IO) { cores.download(id, Build.SUPPORTED_ABIS.first()) }
        }
        val name = withContext(Dispatchers.IO) { RommNative.coreName(file.path.toByteArray())?.let { String(it) } }
            ?: cores.displayName(id)
        val core = LoadedCore(id, name)

        RomMSession.remember(launch.path, core)
        status.setText(R.string.romm_prepare_saves)
        holdForSaves(launch.path)
        // The kit has said why.
        if (isRomM && !RomMManager.isConnected()) return
        if (isRomM) unpack(launch.path)
        withContext(Dispatchers.IO) { cores.setFirstOptions(id) }
        loaded = true
        RomMSession.load(launch, core, file, missing)
    }

    /** Unpacks a disc that is kept in an archive, which RetroArch then finds in its cache. */
    private suspend fun unpack(path: String) {
        if (!RomMPaths.hasExtension(path, setOf("zip")) || RomMLibrary.platformOf(path)?.hasDiscs != true) return
        val bar = findViewById<LinearProgressIndicator>(R.id.romm_prepare_progress)
        UnpackedDiscs(checkNotNull(RetroArch.folders).cache).prepare(path) { done, size ->
            runOnUiThread {
                status.setText(R.string.romm_prepare_unpacking)
                bar.setProgressCompat((done * bar.max / size).toInt(), false)
            }
        }
    }

    /** Waits while RomM's saves for the game come down and a streamed game connects. */
    private suspend fun holdForSaves(path: String) {
        val held = suspendCancellableCoroutine { waiting ->
            val held = RomMSaveSync.holdBoot(path, { supportFragmentManager }) { if (waiting.isActive) waiting.resume(true) }
            if (!held) waiting.resume(false)
        }
        // Uses up the pass for this launch, or the next one would go without its saves.
        if (held) RomMSaveSync.holdBoot(path, { null }) {}
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val TAG = "RomM"
        private const val PATH = "path"
        private const val CORE = "core"
        private const val LABEL = "label"

        /** The game that is getting ready. */
        private var preparing: Launch? = null

        /** A game that is getting ready goes on if it's asked for again, and makes way for another one. */
        fun show(activity: Activity, launch: Launch) {
            val intent = Intent(activity, RomMPrepareActivity::class.java)
                .putExtra(PATH, launch.path).putExtra(CORE, launch.core).putExtra(LABEL, launch.label)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            if (launch != preparing) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
            activity.startActivity(intent)
        }
    }
}
