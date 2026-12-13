package com.saeed.monabbeh;

import org.json.JSONObject;

import java.util.Locale;

public class Alarm {
    public long id;
    public int hour = 7;
    public int minute = 0;
    /** bitmask over (Calendar.DAY_OF_WEEK - 1); 0 means "once" */
    public int repeat = 0;
    public String label = "";
    public String sound = "";
    public boolean smart = false;
    public int window = 30;
    public String voice = "";
    /** 0 = none, 1 = maths, 2 = steps */
    public int challenge = 0;
    public boolean brief = false;
    public boolean enabled = true;
    /* phase 2 */
    public boolean gradual = false;
    public int gradualSeconds = 30;
    public boolean vibrate = true;
    public int snoozeMin = 10;
    public int snoozeMax = 3;
    public boolean backup = false;
    public int backupMin = 5;
    public String category = "";
    /** a specific day at that time (millis at midnight), 0 = repeat as usual */
    public long date = 0;
    /** 0 easy, 1 medium, 2 hard */
    public int difficulty = 1;
    /* 2.2 */
    /** 0 = a normal clock alarm, else PrayerTimes index + 1: the time follows that prayer */
    public int prayer = 0;
    /** minutes relative to the prayer; negative = before it */
    public int prayerOffsetMin = 0;
    /** suhoor ten minutes before Fajr, then the adhan at Fajr, as one alarm */
    public boolean fajrMode = false;
    /** 0 = none, 1 = arrive at the place, 2 = leave the place */
    public int geoMode = 0;
    public double geoLat = 0, geoLon = 0;
    public int geoRadius = 200;
    public String geoName = "";

    public static final String[] DAYS_AR = {"السبت", "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة"};
    public static final int[] DAYS_CAL = {
            java.util.Calendar.SATURDAY, java.util.Calendar.SUNDAY, java.util.Calendar.MONDAY,
            java.util.Calendar.TUESDAY, java.util.Calendar.WEDNESDAY, java.util.Calendar.THURSDAY,
            java.util.Calendar.FRIDAY};

    /** The day name in the current language. */
    public static String dayName(int index) { return Tr.t(DAYS_AR[index]); }

    public static int bitFor(int calendarDay) { return 1 << (calendarDay - 1); }

    public static int maskFor(int index) { return 1 << (DAYS_CAL[index] - 1); }

    public String timeText() {
        return String.format(Locale.US, "%02d:%02d", hour, minute);
    }

    /** How this alarm's time is described in the list. */
    public String prayerText() {
        if (fajrMode) return Tr.t("وضع الفجر: سحور قبل الفجر بـ 10 د + أذان الفجر");
        if (prayer <= 0) return "";
        int idx = Math.max(0, Math.min(5, prayer - 1));
        String base = PrayerTimes.name(idx);
        if (prayerOffsetMin == 0) return Tr.t("مع أذان ") + base;
        if (prayerOffsetMin < 0) return Tr.t("قبل ") + base + Tr.t(" بـ ") + (-prayerOffsetMin) + Tr.t(" دقيقة");
        return Tr.t("بعد ") + base + Tr.t(" بـ ") + prayerOffsetMin + Tr.t(" دقيقة");
    }

    public String repeatText() {
        if (repeat == 0) return Tr.t("مرة واحدة");
        if (repeat == 0x7F) return Tr.t("كل يوم");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if ((repeat & maskFor(i)) != 0) {
                if (sb.length() > 0) sb.append(Tr.t("، "));
                sb.append(dayName(i));
            }
        }
        return sb.toString();
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("h", hour);
            o.put("m", minute);
            o.put("rep", repeat);
            o.put("label", label);
            o.put("sound", sound);
            o.put("smart", smart);
            o.put("win", window);
            o.put("voice", voice);
            o.put("ch", challenge);
            o.put("brief", brief);
            o.put("en", enabled);
            o.put("prayer", prayer);
            o.put("poff", prayerOffsetMin);
            o.put("fajr", fajrMode);
            o.put("gmode", geoMode);
            o.put("glat", geoLat);
            o.put("glon", geoLon);
            o.put("grad", geoRadius);
            o.put("gname", geoName);
        } catch (Exception e) {
        }
        return o;
    }

    public static Alarm fromJson(JSONObject o) {
        Alarm a = new Alarm();
        a.id = o.optLong("id");
        a.hour = o.optInt("h", 7);
        a.minute = o.optInt("m", 0);
        a.repeat = o.optInt("rep", 0);
        a.label = o.optString("label", "");
        a.sound = o.optString("sound", "");
        a.smart = o.optBoolean("smart", false);
        a.window = o.optInt("win", 30);
        a.voice = o.optString("voice", "");
        a.challenge = o.optInt("ch", 0);
        a.brief = o.optBoolean("brief", false);
        a.enabled = o.optBoolean("en", true);
        a.prayer = o.optInt("prayer", 0);
        a.prayerOffsetMin = o.optInt("poff", 0);
        a.fajrMode = o.optBoolean("fajr", false);
        a.geoMode = o.optInt("gmode", 0);
        a.geoLat = o.optDouble("glat", 0);
        a.geoLon = o.optDouble("glon", 0);
        a.geoRadius = o.optInt("grad", 200);
        a.geoName = o.optString("gname", "");
        return a;
    }
}
