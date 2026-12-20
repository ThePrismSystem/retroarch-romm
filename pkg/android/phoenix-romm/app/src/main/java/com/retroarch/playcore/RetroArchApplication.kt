package com.retroarch.playcore

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.retroarch.browser.retroactivity.RetroActivityCommon
import io.github.theprismsystem.retroarchromm.RetroArchBridge
import io.github.theprismsystem.retroarchromm.RetroArchHost
import io.github.theprismsystem.retroarchromm.RetroArchSaveAdapter
import io.github.theprismsystem.retroarchromm.RomMSession
import io.github.theprismsystem.retroarchromm.RommNative
import io.github.theprismsystem.romm.RomMManager
import io.github.theprismsystem.romm.sync.RomMSaveSync

/** The application class RetroArch's manifest names; here it also starts RomM. */
class RetroArchApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        System.loadLibrary("retroarch-activity")
        RommNative.install(RetroArchBridge::class.java)
        RomMSaveSync.install(RetroArchSaveAdapter)
        RomMManager.initialize(this, RetroArchHost(filesDir))
        registerActivityLifecycleCallbacks(PauseWatcher)
    }

    /** These are told of a pause before RetroArch's native side is. */
    private object PauseWatcher : ActivityLifecycleCallbacks {
        override fun onActivityPaused(activity: Activity) {
            if (activity is RetroActivityCommon) RomMSession.onPause()
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}
