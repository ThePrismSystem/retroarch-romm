package com.retroarch.playcore;

import android.content.Intent;

import com.retroarch.browser.retroactivity.RetroActivityCommon;

import io.github.theprismsystem.retroarchromm.RomMSession;

/**
 * Stands in for the one of ../../../../../../../play-core-stub, whose calls are also where RomM needs
 * to know about RetroArch's activity.
 */
public class PlayCoreManager {

    private PlayCoreManager() {}

    private static final PlayCoreManager instance = new PlayCoreManager();

    public static PlayCoreManager getInstance() {
        return instance;
    }

    public void onCreate(RetroActivityCommon newActivity) {
        RomMSession.INSTANCE.attach(newActivity);
    }

    public boolean onNewIntent(Intent intent) {
        return RomMSession.INSTANCE.onNewIntent(intent);
    }

    public void onDestroy() {}

    public String[] getInstalledModules() {
        return new String[0];
    }

    public void downloadCore(final String coreName) {}
    public void deleteCore(String coreName) {}
}
