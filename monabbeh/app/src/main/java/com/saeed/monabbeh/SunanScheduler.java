package com.saeed.monabbeh;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

/**
 * The reminder that follows every prayer: it fires a few minutes after the
 * adhan with the sunan of that prayer, so the two never compete for the same
 * moment. It keeps its own request codes, well away from the adhan's.
 */
public class SunanScheduler {
    public static final String ACTION = "com.saeed.monabbeh.SUNAN";

    private static final int BASE = 1200;

    private static PendingIntent pi(Context c, int idx, int req) {
        Intent i = new Intent(c, SunanReceiver.class);
        i.setAction(ACTION);
        i.putExtra("idx", idx);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, req, i, flags);
    }

    private static void set(AlarmManager am, boolean exact, long when, PendingIntent p) {
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
        }
    }

    public static void scheduleAll(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        for (int req = BASE; req < BASE + 100; req++) am.cancel(pi(c, 0, req));
        if (!Prefs.sunanOn(c)) return;

        Store s = new Store(c);
        if (s.isHoliday()) return;

        long now = System.currentTimeMillis();
        boolean exact = AlarmScheduler.canExact(am);
        int delay = Prefs.sunanMin(c) * 60000;
        Calendar day = Calendar.getInstance();
        for (int d = 0; d < 2; d++) {
            Calendar dc = (Calendar) day.clone();
            dc.add(Calendar.DAY_OF_YEAR, d);
            double tz = PrayerTimes.tzHoursFor(dc);
            double[] t = PrayerTimes.compute(s.lat(), s.lon(), tz, dc.get(Calendar.YEAR),
                    dc.get(Calendar.MONTH) + 1, dc.get(Calendar.DAY_OF_MONTH), s.method());
            for (int i = 0; i < 6; i++) {
                if (i == PrayerTimes.SUNRISE) continue;
                if (Sunan.reminder(i).length() == 0) continue;
                long when = PrayerScheduler.millisAt(dc, t[i]) + delay;
                if (when > now + 5000L) set(am, exact, when, pi(c, i, BASE + d * 24 + i * 2));
            }
        }
    }
}
