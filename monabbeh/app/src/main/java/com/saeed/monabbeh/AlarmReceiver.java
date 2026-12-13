package com.saeed.monabbeh;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String action = i.getAction();
        long id = i.getLongExtra("id", -1);

        if (RingService.ACTION_STOP.equals(action)) {
            // Stop from the notification: works even if the ring screen never opened.
            Intent svc = new Intent(c, RingService.class);
            svc.setAction(RingService.ACTION_STOP);
            svc.putExtra("id", id);
            try {
                c.startService(svc);
            } catch (Exception ignored) {
            }
            try {
                android.app.NotificationManager nm =
                        (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) nm.cancel(1);
            } catch (Exception ignored) {
            }
            return;
        }

        if (id <= 0) return;
        // re-arm the next occurrence straight away, so a killed process or a
        // doze window cannot lose tomorrow's alarm
        if (AlarmScheduler.ACTION_RING.equals(action)) {
            try {
                Alarm a = new Store(c).find(id);
                if (a != null && a.enabled) AlarmScheduler.schedule(c, a);
                AlarmScheduler.armWatchdog(c);
            } catch (Throwable ignored) {
            }
        }
        Intent svc;
        if (AlarmScheduler.ACTION_WINDOW.equals(action)) {
            svc = new Intent(c, SmartWakeService.class);
            svc.putExtra("id", id);
        } else {
            svc = new Intent(c, RingService.class);
            svc.setAction(RingService.ACTION_START);
            svc.putExtra("id", id);
            svc.putExtra("suhoor", i.getBooleanExtra("suhoor", false));
        }
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(svc);
            else c.startService(svc);
        } catch (Exception e) {
            // An inexact alarm is not allowed to start a foreground service from
            // the background, so ring through the notification instead of silence.
            RingService.postRingNotification(c, id);
        }
    }
}
