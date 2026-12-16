package com.saeed.monabbeh;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;
import java.util.List;

public class AlarmScheduler {
    public static final String ACTION_RING = "com.saeed.monabbeh.RING";
    public static final String ACTION_WINDOW = "com.saeed.monabbeh.WINDOW";
    /** Fired by the daily re-arm watchdog. */
    public static final String ACTION_WATCHDOG = "com.saeed.monabbeh.WATCHDOG";

    public static long nextTrigger(Alarm a, long now) {
        if (a.date > 0) {
            // a one-time alarm on a specific day
            Calendar t = Calendar.getInstance();
            t.setTimeInMillis(a.date);
            t.set(Calendar.HOUR_OF_DAY, a.hour);
            t.set(Calendar.MINUTE, a.minute);
            t.set(Calendar.SECOND, 0);
            t.set(Calendar.MILLISECOND, 0);
            long at = t.getTimeInMillis();
            return at > now + 1000L ? at : -1;
        }
        Calendar base = Calendar.getInstance();
        base.setTimeInMillis(now);
        for (int i = 0; i < 8; i++) {
            Calendar t = (Calendar) base.clone();
            t.add(Calendar.DAY_OF_YEAR, i);
            t.set(Calendar.HOUR_OF_DAY, a.hour);
            t.set(Calendar.MINUTE, a.minute);
            t.set(Calendar.SECOND, 0);
            t.set(Calendar.MILLISECOND, 0);
            if (t.getTimeInMillis() <= now + 1000L) continue;
            if (a.repeat == 0) {
                return i <= 1 ? t.getTimeInMillis() : -1;
            }
            if ((a.repeat & Alarm.bitFor(t.get(Calendar.DAY_OF_WEEK))) != 0) return t.getTimeInMillis();
        }
        return -1;
    }

    /**
     * When this alarm next fires, honouring a prayer it follows. Prayer times are
     * recomputed from the device's own coordinates and method on every call, so a
     * DST change or a new city is picked up the next time anything reschedules.
     */
    public static long nextTrigger(Context c, Alarm a, long now) {
        if (a.geoMode > 0) return -1;              // a place alarm has no clock time
        if (a.prayer <= 0 && !a.fajrMode) return nextTrigger(a, now);
        Calendar base = Calendar.getInstance();
        base.setTimeInMillis(now);
        for (int i = 0; i < 9; i++) {
            Calendar t = (Calendar) base.clone();
            t.add(Calendar.DAY_OF_YEAR, i);
            long at = prayerMillis(c, a, t);
            if (at <= now + 1000L) continue;
            if (a.repeat == 0) return i <= 1 ? at : -1;
            if ((a.repeat & Alarm.bitFor(t.get(Calendar.DAY_OF_WEEK))) != 0) return at;
        }
        return -1;
    }

    /** The prayer time this alarm follows, on one day, in millis. */
    public static long prayerMillis(Context c, Alarm a, Calendar day) {
        Store s = new Store(c);
        int idx = a.fajrMode ? PrayerTimes.FAJR : Math.max(0, Math.min(5, a.prayer - 1));
        double tz = PrayerTimes.tzHoursFor(day);
        double[] t = PrayerTimes.compute(s.lat(), s.lon(), tz, day.get(Calendar.YEAR),
                day.get(Calendar.MONTH) + 1, day.get(Calendar.DAY_OF_MONTH), s.method());
        double hours = t[idx] + (Prefs.offset(c, idx) + a.prayerOffsetMin) / 60.0;
        return PrayerScheduler.millisAt(day, hours);
    }

    /** The suhoor ring that comes ten minutes before Fajr in Fajr mode. */
    private static PendingIntent piSuhoor(Context c, Alarm a) {
        Intent i = new Intent(c, AlarmReceiver.class);
        i.setAction(ACTION_RING);
        i.putExtra("id", a.id);
        i.putExtra("suhoor", true);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, reqCode(a, 5), i, flags);
    }

    private static int reqCode(Alarm a, int slot) {
        return (int) (Math.abs(a.id) % 400000) * 4 + slot;
    }

    private static PendingIntent pi(Context c, Alarm a, String action, int slot) {
        Intent i = new Intent(c, AlarmReceiver.class);
        i.setAction(action);
        i.putExtra("id", a.id);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, reqCode(a, slot), i, flags);
    }

    private static PendingIntent showIntent(Context c, Alarm a) {
        Intent i = new Intent(c, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(c, reqCode(a, 2), i, flags);
    }

    /**
     * A daily 03:10 wake that re-arms everything. Doze, an OEM battery manager or
     * a killed process can drop alarms; one quiet re-arm a day makes that a
     * one-day problem instead of a silent permanent one.
     */
    public static void armWatchdog(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, BootReceiver.class);
            i.setAction(ACTION_WATCHDOG);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent p = PendingIntent.getBroadcast(c, 7901, i, flags);
            Calendar t = Calendar.getInstance();
            t.add(Calendar.DAY_OF_YEAR, 1);
            t.set(Calendar.HOUR_OF_DAY, 3);
            t.set(Calendar.MINUTE, 10);
            t.set(Calendar.SECOND, 0);
            t.set(Calendar.MILLISECOND, 0);
            if (canExact(am)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), p);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), p);
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean canExact(AlarmManager am) {
        if (Build.VERSION.SDK_INT >= 31) return am.canScheduleExactAlarms();
        return true;
    }

    public static void cancel(Context c, Alarm a) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(pi(c, a, ACTION_RING, 0));
        am.cancel(pi(c, a, ACTION_WINDOW, 1));
        am.cancel(pi(c, a, ACTION_RING, 3));
        am.cancel(pi(c, a, ACTION_RING, 4));
        am.cancel(piSuhoor(c, a));
        ClockWidget.refresh(c);
    }

    public static void schedule(Context c, Alarm a) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        cancel(c, a);
        if (!a.enabled) return;
        if (a.geoMode > 0) return;                 // a place alarm is armed by its geofence
        if (new Store(c).isHoliday()) return;
        long now = System.currentTimeMillis();
        long t = nextTrigger(c, a, now);
        if (t <= 0) return;
        PendingIntent ring = pi(c, a, ACTION_RING, 0);
        boolean exact = canExact(am);
        try {
            if (exact) {
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(t, showIntent(c, a)), ring);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, ring);
            }
            if (a.smart && a.window > 0) {
                // Clamp the window instead of dropping it when the alarm is
                // closer than the window itself.
                long w = Math.max(now + 5000L, t - a.window * 60000L);
                if (w < t) {
                    PendingIntent wp = pi(c, a, ACTION_WINDOW, 1);
                    if (exact) {
                        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, w, wp);
                    } else {
                        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, w, wp);
                    }
                }
            }
            if (a.fajrMode) {
                long suhoor = t - 10 * 60000L;
                PendingIntent sp = piSuhoor(c, a);
                if (suhoor > now + 2000L) {
                    if (exact) {
                        am.setAlarmClock(new AlarmManager.AlarmClockInfo(suhoor, showIntent(c, a)), sp);
                    } else {
                        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, suhoor, sp);
                    }
                }
            }
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, ring);
        }
        ClockWidget.refresh(c);
    }

    /** Rings again after the snooze delay. */
    public static void scheduleSnooze(Context c, Alarm a, long at) {
        set(c, a, at, 3);
    }

    /** The safety net: rings again if the first ring was never dismissed. */
    public static void scheduleBackup(Context c, Alarm a, long at) {
        set(c, a, at, 4);
    }

    private static void set(Context c, Alarm a, long at, int slot) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent p = pi(c, a, ACTION_RING, slot);
        try {
            if (canExact(am)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        }
    }

    public static void rescheduleAll(Context c) {
        Store s = new Store(c);
        List<Alarm> list = s.alarms();
        for (Alarm a : list) schedule(c, a);
    }
}
