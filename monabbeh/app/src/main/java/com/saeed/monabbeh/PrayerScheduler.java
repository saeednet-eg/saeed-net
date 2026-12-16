package com.saeed.monabbeh;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

public class PrayerScheduler {
    public static final String ACTION_PRAYER = "com.saeed.monabbeh.PRAYER_ALARM";

    private static PendingIntent pi(Context c, int idx, boolean pre, int req) {
        Intent i = new Intent(c, PrayerReceiver.class);
        i.setAction(ACTION_PRAYER);
        i.putExtra("idx", idx);
        i.putExtra("pre", pre);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, req, i, flags);
    }

    public static long millisAt(Calendar day, double hours) {
        Calendar t = (Calendar) day.clone();
        long minutes = Math.round(hours * 60.0);
        t.set(Calendar.HOUR_OF_DAY, 0);
        t.set(Calendar.MINUTE, 0);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        return t.getTimeInMillis() + minutes * 60000L;
    }

    private static void set(AlarmManager am, boolean exact, long when, PendingIntent p) {
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
        }
    }

    private static PendingIntent piDhikr(Context c, int idx, int req) {
        Intent i = new Intent(c, PrayerReceiver.class);
        i.setAction(ACTION_PRAYER);
        i.putExtra("idx", idx);
        i.putExtra("dhikr", true);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, req, i, flags);
    }

    public static void scheduleAll(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        for (int req = 500; req < 700; req++) am.cancel(pi(c, 0, false, req));

        Store s = new Store(c);
        if (s.isHoliday()) return;

        long now = System.currentTimeMillis();
        boolean exact = AlarmScheduler.canExact(am);
        Calendar day = Calendar.getInstance();
        for (int d = 0; d < 2; d++) {
            Calendar dc = (Calendar) day.clone();
            dc.add(Calendar.DAY_OF_YEAR, d);
            double tz = PrayerTimes.tzHoursFor(dc);
            double[] t = PrayerTimes.compute(s.lat(), s.lon(), tz, dc.get(Calendar.YEAR),
                    dc.get(Calendar.MONTH) + 1, dc.get(Calendar.DAY_OF_MONTH), s.method());
            for (int i = 0; i < 6; i++) {
                if (i == PrayerTimes.SUNRISE) continue;
                long when = millisAt(dc, t[i]);
                // The adhan and the adhkar that follow it are separate switches:
                // turning the adhan sound off must not silence the reminder.
                if (s.adhanOn() && s.prayerOn(i)) {
                    int base = 500 + d * 24 + i * 2;
                    if (when > now + 2000L) set(am, exact, when, pi(c, i, false, base));
                    if (s.preMin() > 0) {
                        long pre = when - s.preMin() * 60000L;
                        if (pre > now + 2000L) set(am, exact, pre, pi(c, i, true, base + 1));
                    }
                }
                if (Prefs.dhikrOn(c, i)) {
                    long dh = when + Prefs.dhikrMin(c) * 60000L;
                    if (dh > now + 2000L) set(am, exact, dh, piDhikr(c, i, 600 + d * 24 + i * 2));
                }
            }
        }
    }
}
