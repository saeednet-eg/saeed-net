package com.saeed.monabbeh;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Notify.ensureChannels(c);
        AlarmScheduler.rescheduleAll(c);
        Geo.syncAll(c);
        ClockWidget.refresh(c);
        PrayerWidget.refresh(c);
        QuranReminder.schedule(c);
        PrayerScheduler.scheduleAll(c);
        AdhkarScheduler.scheduleAll(c);
        SunanScheduler.scheduleAll(c);
        SendMe.scheduleAll(c);
        AlarmScheduler.armWatchdog(c);
    }
}
