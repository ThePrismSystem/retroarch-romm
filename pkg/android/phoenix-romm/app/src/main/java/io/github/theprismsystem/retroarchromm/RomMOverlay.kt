package io.github.theprismsystem.retroarchromm

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.widget.FrameLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.view.isVisible
import com.google.android.material.button.MaterialButton
import com.retroarch.R
import io.github.theprismsystem.romm.RomMManager
import io.github.theprismsystem.romm.RomMNative
import io.github.theprismsystem.romm.StreamWait
import io.github.theprismsystem.romm.ui.RomMLaunchBar
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The loading bar and the streaming stats over a game. RetroArch draws on the whole window itself,
 * so these are in a window of their own, which lets every touch through.
 */
object RomMOverlay {
    private const val STATS_EVERY_MS = 1_000L
    private const val STATS_TEXT_SP = 11f
    private const val STATS_PADDING_DP = 8
    private const val STATS_BACKGROUND = 0x99000000.toInt()

    private val scope = MainScope()
    private var window: PopupWindow? = null
    private var button: PopupWindow? = null
    private var watching: Job? = null

    fun show(activity: Activity) {
        hide()
        val parent = activity.window.decorView
        if (parent.windowToken == null) return
        val context = ContextThemeWrapper(activity, R.style.Theme_RomM_Overlay)
        val screen = FrameLayout(context)
        RomMLaunchBar.addTo(screen)
        val padding = (STATS_PADDING_DP * context.resources.displayMetrics.density).toInt()
        val panel = TextView(context).apply {
            isVisible = false
            textSize = STATS_TEXT_SP
            setTextColor(Color.WHITE)
            setBackgroundColor(STATS_BACKGROUND)
            setPadding(padding, padding, padding, padding)
        }
        screen.addView(panel, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))
        window = PopupWindow(screen, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, false).apply {
            isTouchable = false
            isClippingEnabled = false
            showAtLocation(parent, Gravity.CENTER, 0, 0)
        }
        watching = scope.launch {
            launch { while (isActive) { update(panel); delay(STATS_EVERY_MS) } }
            RomMManager.streamWait.collect { offerToClose(context, parent, it == StreamWait.UNREACHABLE) }
        }
    }

    /** RetroArch's own menu can't open while the game waits for a server that is gone. */
    private fun offerToClose(context: Context, parent: View, offer: Boolean) {
        button?.dismiss()
        button = null
        if (!offer) return
        val close = MaterialButton(context).apply {
            setText(R.string.romm_close_game)
            setOnClickListener { RomMSession.giveUp() }
        }
        // As large as the screen, or a touch beside the button would close it.
        val screen = FrameLayout(context)
        screen.addView(close, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        button = PopupWindow(screen, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, true).apply {
            showAtLocation(parent, Gravity.CENTER, 0, 0)
        }
    }

    private fun update(panel: TextView) {
        val text = if (StreamingStats.enabled) RomMNative.streamingPanel() else null
        panel.isVisible = !text.isNullOrEmpty()
        panel.text = text
    }

    fun hide() {
        watching?.cancel()
        for (popup in listOfNotNull(window, button)) runCatching { popup.dismiss() } // its activity may be gone
        window = null
        button = null
    }
}
