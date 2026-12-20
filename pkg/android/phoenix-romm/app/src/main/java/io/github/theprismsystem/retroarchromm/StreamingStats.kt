package io.github.theprismsystem.retroarchromm

import android.content.Context
import io.github.theprismsystem.romm.RomMManager
import io.github.theprismsystem.romm.StreamingStatsSetting

/** Whether the streaming stats are shown over a game, set on the RomM screen. */
object StreamingStats : StreamingStatsSetting {
    private const val KEY = "streaming_stats"

    private val prefs get() = RomMManager.context.getSharedPreferences("retroarch-romm", Context.MODE_PRIVATE)

    override var enabled: Boolean
        get() = prefs.getBoolean(KEY, false)
        set(value) = prefs.edit().putBoolean(KEY, value).apply()
}
