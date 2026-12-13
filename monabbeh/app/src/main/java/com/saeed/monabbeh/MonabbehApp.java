package com.saeed.monabbeh;

import android.app.Application;

/**
 * Runs in every process, including a cold start woken by an alarm broadcast, so
 * the language is set before any notification or screen text is built.
 */
public class MonabbehApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Tr.init(this);
        Notify.ensureChannels(this);
        // arm the daily re-arm watchdog on every process start; it is idempotent
        AlarmScheduler.armWatchdog(this);
    }
}
