package com.saeed.monabbeh;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.Calendar;

/**
 * The periodic Qur'an reminder: a verse every N hours, or at the hours he
 * picks, never inside the quiet window. Nothing here leaves the phone.
 */
public class QuranReminder {

    public static final String ACTION_FIRE = "com.saeed.monabbeh.QURAN_FIRE";
    private static final String FILE = "monabbeh_quran";

    public static class Verse {
        public final String surah;
        public final int ayah;
        public final String text;

        Verse(String s, int a, String t) {
            surah = s;
            ayah = a;
            text = t;
        }

        public String ref() {
            return Tr.t("سورة ") + Tr.t(surah) + " · " + Tr.t("آية ") + ayah;
        }
    }

    /** The verse he named comes first and is the default. */
    public static final Verse[] VERSES = {
            new Verse("الفرقان", 64,
                    "وَالَّذِينَ يَبِيتُونَ لِرَبِّهِمْ سُجَّدًا وَقِيَامًا"),
            new Verse("الرعد", 28,
                    "أَلَا بِذِكْرِ اللَّهِ تَطْمَئِنُّ الْقُلُوبُ"),
            new Verse("البقرة", 152,
                    "فَاذْكُرُونِي أَذْكُرْكُمْ وَاشْكُرُوا لِي وَلَا تَكْفُرُونِ"),
            new Verse("الشرح", 6,
                    "إِنَّ مَعَ الْعُسْرِ يُسْرًا"),
    };

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean on(Context c) {
        return sp(c).getBoolean("on", false);
    }

    public static void setOn(Context c, boolean v) {
        sp(c).edit().putBoolean("on", v).apply();
        if (v) schedule(c);
        else cancel(c);
    }

    /** "interval" every N hours, or "custom" at the chosen hours. */
    public static String mode(Context c) {
        return sp(c).getString("mode", "interval");
    }

    public static void setMode(Context c, String m) {
        sp(c).edit().putString("mode", m).apply();
        schedule(c);
    }

    public static int intervalHours(Context c) {
        return sp(c).getInt("interval", 2);
    }

    public static void setIntervalHours(Context c, int h) {
        sp(c).edit().putInt("interval", Math.max(1, Math.min(12, h))).apply();
        schedule(c);
    }

    public static boolean hourChosen(Context c, int hour) {
        return sp(c).getBoolean("hour_" + hour, false);
    }

    public static void setHourChosen(Context c, int hour, boolean on) {
        sp(c).edit().putBoolean("hour_" + hour, on).apply();
        schedule(c);
    }

    public static int quietFrom(Context c) {
        return sp(c).getInt("qfrom", 23);
    }

    public static int quietTo(Context c) {
        return sp(c).getInt("qto", 7);
    }

    public static void setQuiet(Context c, int from, int to) {
        sp(c).edit().putInt("qfrom", from).putInt("qto", to).apply();
        schedule(c);
    }

    /** True inside the quiet window (which may cross midnight). */
    public static boolean quiet(Context c, int hour) {
        int f = quietFrom(c);
        int t = quietTo(c);
        if (f == t) return false;
        if (f < t) return hour >= f && hour < t;
        return hour >= f || hour < t;
    }

    public static int nextVerseIndex(Context c) {
        int n = VERSES.length;
        int i = sp(c).getInt("idx", 0);
        sp(c).edit().putInt("idx", (i + 1) % n).apply();
        return i % n;
    }

    private static PendingIntent pi(Context c) {
        Intent i = new Intent(c, QuranReceiver.class);
        i.setAction(ACTION_FIRE);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 7601, i, flags);
    }

    public static void cancel(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(pi(c));
        } catch (Throwable ignored) {
        }
    }

    /** Finds the next allowed moment and arms exactly one alarm for it. */
    public static void schedule(Context c) {
        cancel(c);
        if (!on(c)) return;
        long at = nextFire(c, System.currentTimeMillis());
        if (at <= 0) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent p = pi(c);
        try {
            if (AlarmScheduler.canExact(am)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        } catch (Throwable t) {
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
            } catch (Throwable ignored) {
            }
        }
    }

    /** The next fire strictly after {@code now}, skipping the quiet window. */
    public static long nextFire(Context c, long now) {
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(now + 60000L);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        if ("custom".equals(mode(c))) {
            for (int step = 0; step < 48; step++) {
                int h = t.get(Calendar.HOUR_OF_DAY);
                if (!quiet(c, h) && hourChosen(c, h)) return t.getTimeInMillis();
                t.add(Calendar.HOUR_OF_DAY, 1);
                t.set(Calendar.MINUTE, 0);
            }
            return -1;
        }
        int gap = Math.max(1, intervalHours(c)) * 60;
        t.add(Calendar.MINUTE, gap - 1);
        for (int step = 0; step < 48; step++) {
            if (!quiet(c, t.get(Calendar.HOUR_OF_DAY))) return t.getTimeInMillis();
            t.add(Calendar.MINUTE, gap);
        }
        return -1;
    }
}
