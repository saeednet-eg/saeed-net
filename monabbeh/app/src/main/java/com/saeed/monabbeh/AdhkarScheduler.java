package com.saeed.monabbeh;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

public class AdhkarScheduler {
    public static final String ACTION_AM = "com.saeed.monabbeh.ADHKAR_AM";
    public static final String ACTION_PM = "com.saeed.monabbeh.ADHKAR_PM";

    private static PendingIntent pi(Context c, String action, int req) {
        Intent i = new Intent(c, AdhkarReceiver.class);
        i.setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, req, i, flags);
    }

    public static void scheduleAll(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(pi(c, ACTION_AM, 700));
        am.cancel(pi(c, ACTION_PM, 701));
        Store s = new Store(c);
        if (s.amOn()) set(am, c, s.amTime(), ACTION_AM, 700);
        if (s.pmOn()) set(am, c, s.pmTime(), ACTION_PM, 701);
    }

    private static void set(AlarmManager am, Context c, String hhmm, String action, int req) {
        long when = nextAt(hhmm);
        if (when <= 0) return;
        PendingIntent p = pi(c, action, req);
        try {
            if (AlarmScheduler.canExact(am)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
        }
    }

    public static long nextAt(String hhmm) {
        try {
            String[] p = hhmm.split(":");
            int h = Integer.parseInt(p[0].trim());
            int m = Integer.parseInt(p[1].trim());
            Calendar t = Calendar.getInstance();
            t.set(Calendar.HOUR_OF_DAY, h);
            t.set(Calendar.MINUTE, m);
            t.set(Calendar.SECOND, 0);
            t.set(Calendar.MILLISECOND, 0);
            if (t.getTimeInMillis() <= System.currentTimeMillis() + 1000L) {
                t.add(Calendar.DAY_OF_YEAR, 1);
            }
            return t.getTimeInMillis();
        } catch (Exception e) {
            return -1;
        }
    }
}
