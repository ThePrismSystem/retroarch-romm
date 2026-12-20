package io.github.theprismsystem.retroarchromm

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.theprismsystem.romm.RomMManager
import io.github.theprismsystem.romm.StreamWait
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * RetroArch reads a game on the thread that also answers to Android. While that one waits for data,
 * this keeps Android from taking the app for frozen: it takes the input, and if Android itself waits
 * for RetroArch, which it does when the player leaves the app, it ends the game.
 */
object StallGuard {
    private const val CHECK_EVERY_MS = 500L

    /** Android gives an app five seconds. */
    private const val PATIENCE_MS = 3_000L

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var answered = 0L
    private var guard: Job? = null

    @Synchronized
    fun start() {
        guard?.cancel()
        answered = SystemClock.uptimeMillis()
        guard = RomMManager.scope.launch {
            while (isActive) {
                main.post { answered = SystemClock.uptimeMillis() }
                delay(CHECK_EVERY_MS)
                if (!isWaiting()) continue
                RommNative.takeInput()
                if (SystemClock.uptimeMillis() - answered > PATIENCE_MS) {
                    RomMSession.giveUp()
                    break
                }
            }
        }
    }

    @Synchronized
    fun stop() {
        guard?.cancel()
        guard = null
    }

    private fun isWaiting() =
        RomMManager.streamWait.value != StreamWait.NONE || RomMManager.launchProgress.value?.visible == true
}
