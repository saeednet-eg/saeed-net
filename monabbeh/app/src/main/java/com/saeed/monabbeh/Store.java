package com.saeed.monabbeh;

import android.content.Context;
import android.content.SharedPreferences;

import com.saeed.monabbeh.data.AdhkarCountRow;
import com.saeed.monabbeh.data.AdhkarDoneRow;
import com.saeed.monabbeh.data.AlarmRow;
import com.saeed.monabbeh.data.AppDb;
import com.saeed.monabbeh.data.FireRow;
import com.saeed.monabbeh.data.PrayerMarkRow;
import com.saeed.monabbeh.data.ProfileRow;
import com.saeed.monabbeh.data.SettingRow;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Everything the app stores. Alarms and the daily record live in Room; the two
 * preferences that must be readable before the database opens (theme and
 * language) stay in SharedPreferences.
 *
 * The first launch after the Room move imports whatever the old
 * SharedPreferences file held, so nothing he already set is lost.
 */
public class Store {
    private static final String PREFS = "monabbeh";

    private final Context ctx;
    private final AppDb db;
    private final SharedPreferences sp;

    public Store(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        db = AppDb.get(ctx);
        importOnce();
    }

    /* ---------------- alarms ---------------- */

    public List<Alarm> alarms() {
        List<Alarm> out = new ArrayList<Alarm>();
        for (AlarmRow r : db.alarms().all()) out.add(toAlarm(r));
        return out;
    }

    public Alarm find(long id) {
        AlarmRow r = db.alarms().byId(id);
        return r == null ? null : toAlarm(r);
    }

    public void upsert(Alarm a) {
        db.alarms().upsert(toRow(a));
    }

    public void delete(long id) {
        db.alarms().delete(id);
    }

    public int alarmCount() {
        return db.alarms().count();
    }

    private static Alarm toAlarm(AlarmRow r) {
        Alarm a = new Alarm();
        a.id = r.id;
        a.hour = r.hour;
        a.minute = r.minute;
        a.repeat = r.repeatMask;
        a.label = r.label;
        a.sound = r.sound;
        a.smart = r.smart;
        a.window = r.window;
        a.voice = r.voice;
        a.challenge = r.challenge;
        a.brief = r.brief;
        a.enabled = r.enabled;
        a.gradual = r.gradual;
        a.gradualSeconds = r.gradualSeconds;
        a.vibrate = r.vibrate;
        a.snoozeMin = r.snoozeMin;
        a.snoozeMax = r.snoozeMax;
        a.backup = r.backup;
        a.backupMin = r.backupMin;
        a.category = r.category == null ? "" : r.category;
        a.date = r.date;
        a.difficulty = r.difficulty;
        a.prayer = r.prayer;
        a.prayerOffsetMin = r.prayerOffsetMin;
        a.fajrMode = r.fajrMode;
        a.geoMode = r.geoMode;
        a.geoLat = r.geoLat;
        a.geoLon = r.geoLon;
        a.geoRadius = r.geoRadius;
        a.geoName = r.geoName == null ? "" : r.geoName;
        return a;
    }

    private static AlarmRow toRow(Alarm a) {
        AlarmRow r = new AlarmRow();
        r.id = a.id;
        r.hour = a.hour;
        r.minute = a.minute;
        r.repeatMask = a.repeat;
        r.label = a.label == null ? "" : a.label;
        r.sound = a.sound == null ? "" : a.sound;
        r.smart = a.smart;
        r.window = a.window;
        r.voice = a.voice == null ? "" : a.voice;
        r.challenge = a.challenge;
        r.brief = a.brief;
        r.enabled = a.enabled;
        r.gradual = a.gradual;
        r.gradualSeconds = a.gradualSeconds;
        r.vibrate = a.vibrate;
        r.snoozeMin = a.snoozeMin;
        r.snoozeMax = a.snoozeMax;
        r.backup = a.backup;
        r.backupMin = a.backupMin;
        r.category = a.category == null ? "" : a.category;
        r.date = a.date;
        r.difficulty = a.difficulty;
        r.prayer = a.prayer;
        r.prayerOffsetMin = a.prayerOffsetMin;
        r.fajrMode = a.fajrMode;
        r.geoMode = a.geoMode;
        r.geoLat = a.geoLat;
        r.geoLon = a.geoLon;
        r.geoRadius = a.geoRadius;
        r.geoName = a.geoName == null ? "" : a.geoName;
        return r;
    }

    /* ---------------- profile ---------------- */

    private ProfileRow profile() {
        ProfileRow p = db.stats().profile();
        if (p == null) {
            p = new ProfileRow();
            db.stats().putProfile(p);
        }
        return p;
    }

    private void saveProfile(ProfileRow p) {
        db.stats().putProfile(p);
    }

    public String name() {
        return profile().name == null ? "" : profile().name;
    }

    public void setName(String v) {
        ProfileRow p = profile();
        p.name = v == null ? "" : v;
        saveProfile(p);
    }

    public String city() {
        return profile().city;
    }

    /** The rings the app actually recorded, newest first. */
    public java.util.List<com.saeed.monabbeh.data.FireRow> fires() {
        return db.stats().allFires();
    }

    public double lat() {
        return profile().lat;
    }

    public double lon() {
        return profile().lon;
    }

    public void setPlace(String city, double lat, double lon) {
        ProfileRow p = profile();
        p.city = city;
        p.lat = lat;
        p.lon = lon;
        saveProfile(p);
    }

    /* ---------------- small settings ---------------- */

    private String get(String key, String def) {
        String v = db.stats().setting(key);
        return v == null ? def : v;
    }

    private void put(String key, String value) {
        SettingRow r = new SettingRow();
        r.key = key;
        r.value = value;
        db.stats().putSetting(r);
    }

    private int getInt(String key, int def) {
        try {
            return Integer.parseInt(get(key, String.valueOf(def)));
        } catch (Exception e) {
            return def;
        }
    }

    private boolean getBool(String key, boolean def) {
        return "1".equals(get(key, def ? "1" : "0"));
    }

    /** index into PrayerTimes.METHODS */
    public int method() {
        return getInt("method", 0);
    }

    public void setMethod(int m) {
        put("method", String.valueOf(m));
    }

    public boolean adhanOn() {
        return getBool("adhanOn", true);
    }

    public void setAdhanOn(boolean v) {
        put("adhanOn", v ? "1" : "0");
    }

    public boolean prayerOn(int idx) {
        return getBool("prayerOn" + idx, true);
    }

    public void setPrayerOn(int idx, boolean v) {
        put("prayerOn" + idx, v ? "1" : "0");
    }

    /** Per-prayer notification sound: "adhan" (the full recording) or "chime" (a short tone). */
    public String prayerSound(int idx) {
        return "chime".equals(get("prayerSound" + idx, "adhan")) ? "chime" : "adhan";
    }

    public void setPrayerSound(int idx, String v) {
        put("prayerSound" + idx, "chime".equals(v) ? "chime" : "adhan");
    }

    /** minutes before the prayer for the reminder, 0 = off */
    public int preMin() {
        return getInt("preMin", 15);
    }

    public void setPreMin(int v) {
        put("preMin", String.valueOf(v));
    }

    public boolean amOn() {
        return getBool("amOn", false);
    }

    public void setAmOn(boolean v) {
        put("amOn", v ? "1" : "0");
    }

    public String amTime() {
        return get("amTime", "07:00");
    }

    public void setAmTime(String v) {
        put("amTime", v);
    }

    public boolean pmOn() {
        return getBool("pmOn", false);
    }

    public void setPmOn(boolean v) {
        put("pmOn", v ? "1" : "0");
    }

    public String pmTime() {
        return get("pmTime", "18:00");
    }

    public void setPmTime(String v) {
        put("pmTime", v);
    }

    /* ---------------- holiday mode ---------------- */

    /** Millis until which alarms stay quiet; 0 = no holiday. */
    public long holidayUntil() {
        return sp.getLong("holidayUntil", 0L);
    }

    public void setHolidayUntil(long v) {
        sp.edit().putLong("holidayUntil", v).apply();
    }

    public boolean isHoliday() {
        return holidayUntil() > System.currentTimeMillis();
    }

    /* ---------------- clock and accent ---------------- */

    public boolean hour24() {
        return sp.getBoolean("hour24", false);
    }

    public void setHour24(boolean v) {
        sp.edit().putBoolean("hour24", v).apply();
    }

    public boolean showSeconds() {
        return sp.getBoolean("showSeconds", true);
    }

    public void setShowSeconds(boolean v) {
        sp.edit().putBoolean("showSeconds", v).apply();
    }

    /** 0 green, 1 blue, 2 purple, 3 amber */
    public int accent() {
        return sp.getInt("accent", 0);
    }

    public void setAccent(int v) {
        sp.edit().putInt("accent", v).apply();
    }

    /* ---------------- backup ---------------- */

    /** Everything worth keeping, as JSON text. */
    public String exportJson() {
        try {
            org.json.JSONObject root = new org.json.JSONObject();
            org.json.JSONArray arr = new org.json.JSONArray();
            for (Alarm a : alarms()) arr.put(a.toJson());
            root.put("alarms", arr);
            org.json.JSONObject prof = new org.json.JSONObject();
            prof.put("name", name());
            prof.put("city", city());
            prof.put("lat", lat());
            prof.put("lon", lon());
            root.put("profile", prof);
            org.json.JSONObject set = new org.json.JSONObject();
            set.put("method", method());
            set.put("preMin", preMin());
            set.put("adhanOn", adhanOn());
            set.put("amOn", amOn());
            set.put("amTime", amTime());
            set.put("pmOn", pmOn());
            set.put("pmTime", pmTime());
            set.put("theme", theme());
            set.put("lang", lang());
            set.put("accent", accent());
            set.put("hour24", hour24());
            set.put("showSeconds", showSeconds());
            root.put("settings", set);
            root.put("version", 1);
            return root.toString(2);
        } catch (Exception e) {
            return null;
        }
    }

    /** Restores a backup. Returns the number of alarms written, or -1. */
    public int importJson(String text) {
        try {
            org.json.JSONObject root = new org.json.JSONObject(text);
            org.json.JSONArray arr = root.optJSONArray("alarms");
            int n = 0;
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    Alarm a = Alarm.fromJson(arr.getJSONObject(i));
                    if (a.id > 0) {
                        upsert(a);
                        n++;
                    }
                }
            }
            org.json.JSONObject prof = root.optJSONObject("profile");
            if (prof != null) {
                ProfileRow p = profile();
                p.name = prof.optString("name", p.name);
                p.city = prof.optString("city", p.city);
                p.lat = prof.optDouble("lat", p.lat);
                p.lon = prof.optDouble("lon", p.lon);
                saveProfile(p);
            }
            org.json.JSONObject set = root.optJSONObject("settings");
            if (set != null) {
                setMethod(set.optInt("method", method()));
                setPreMin(set.optInt("preMin", preMin()));
                setAdhanOn(set.optBoolean("adhanOn", adhanOn()));
                setAmOn(set.optBoolean("amOn", amOn()));
                setAmTime(set.optString("amTime", amTime()));
                setPmOn(set.optBoolean("pmOn", pmOn()));
                setPmTime(set.optString("pmTime", pmTime()));
                setTheme(set.optString("theme", theme()));
                setLang(set.optString("lang", lang()));
                setAccent(set.optInt("accent", accent()));
                setHour24(set.optBoolean("hour24", hour24()));
                setShowSeconds(set.optBoolean("showSeconds", showSeconds()));
            }
            return n;
        } catch (Exception e) {
            return -1;
        }
    }

    /* ---------------- look and language ---------------- */

    /** "system", "light" or "dark" */
    public String theme() {
        return sp.getString("theme", "system");
    }

    public void setTheme(String v) {
        sp.edit().putString("theme", v).apply();
    }

    /** "ar" or "en" */
    public String lang() {
        return sp.getString("lang", "ar");
    }

    public void setLang(String v) {
        sp.edit().putString("lang", v).apply();
    }

    /* ---------------- adhkar ---------------- */

    public int adhkarCount(String key) {
        Integer v = db.stats().adhkarCount(key);
        return v == null ? 0 : v;
    }

    public void setAdhkarCount(String key, int v) {
        AdhkarCountRow r = new AdhkarCountRow();
        r.key = key;
        r.count = v;
        db.stats().putAdhkarCount(r);
    }

    /** How many adhkar items were finished on that day (yyyyMMdd). */
    public int adhkarDone(String day) {
        Integer v = db.stats().adhkarDone(day);
        return v == null ? 0 : v;
    }

    public void bumpAdhkarDone(String day) {
        AdhkarDoneRow r = new AdhkarDoneRow();
        r.day = day;
        r.done = adhkarDone(day) + 1;
        db.stats().putAdhkarDone(r);
    }

    /* ---------------- prayer marks ---------------- */

    public boolean prayed(String day, int idx) {
        PrayerMarkRow r = db.stats().mark(day, idx);
        return r != null && r.marked;
    }

    public void setPrayed(String day, int idx, boolean v) {
        PrayerMarkRow r = new PrayerMarkRow();
        r.day = day;
        r.idx = idx;
        r.marked = v;
        db.stats().putMark(r);
    }

    /** The five prayers marked for that day; sunrise is not one of them. */
    public int prayedCount(String day) {
        return db.stats().prayedCount(day);
    }

    /* ---------------- rings ---------------- */

    public int firedCount(long id) {
        return db.stats().fireCount(id);
    }

    public void bumpFired(long id) {
        if (id <= 0) return;
        FireRow f = new FireRow();
        f.alarmId = id;
        f.at = System.currentTimeMillis();
        db.stats().addFire(f);
    }

    public int fireTotal() {
        return db.stats().fireTotal();
    }

    /* ---------------- weekly numbers ---------------- */

    private static String key(java.util.Calendar c) {
        return new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(c.getTime());
    }

    /** Rings per day for the last `days` days, oldest first. */
    public int[] ringsByDay(int days) {
        int[] out = new int[days];
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.add(java.util.Calendar.DAY_OF_YEAR, -(days - 1));
        java.util.HashMap<String, Integer> idx = new java.util.HashMap<String, Integer>();
        for (int i = 0; i < days; i++) {
            idx.put(key(c), i);
            c.add(java.util.Calendar.DAY_OF_YEAR, 1);
        }
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US);
        for (Long t : db.stats().fireTimes()) {
            if (t == null || t <= 0) continue;
            Integer i = idx.get(f.format(new java.util.Date(t)));
            if (i != null) out[i]++;
        }
        return out;
    }

    /** Adhkar finished per day for the last `days` days, oldest first. */
    public int[] adhkarByDay(int days) {
        int[] out = new int[days];
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.add(java.util.Calendar.DAY_OF_YEAR, -(days - 1));
        java.util.HashMap<String, Integer> idx = new java.util.HashMap<String, Integer>();
        for (int i = 0; i < days; i++) {
            idx.put(key(c), i);
            c.add(java.util.Calendar.DAY_OF_YEAR, 1);
        }
        for (com.saeed.monabbeh.data.AdhkarDoneRow r : db.stats().allDone()) {
            Integer i = idx.get(r.day);
            if (i != null) out[i] = r.done;
        }
        return out;
    }

    /** Consecutive days ending today (or yesterday) with all five prayers marked. */
    public int prayerStreak() {
        java.util.HashSet<String> days = new java.util.HashSet<String>(db.stats().perfectDays());
        int streak = 0;
        java.util.Calendar c = java.util.Calendar.getInstance();
        if (!days.contains(key(c))) c.add(java.util.Calendar.DAY_OF_YEAR, -1);
        while (days.contains(key(c))) {
            streak++;
            c.add(java.util.Calendar.DAY_OF_YEAR, -1);
        }
        return streak;
    }

    public int perfectDayCount() {
        return db.stats().perfectDays().size();
    }

    /** Plain text state of the database, for the diagnostics card. */
    public String diagnostics() {
        try {
            int version = db.getOpenHelper().getReadableDatabase().getVersion();
            int profileRows = db.stats().profile() == null ? 0 : 1;
            return "DB v" + version + " · " + Tr.t("منبهات") + "=" + db.alarms().count()
                    + " · " + Tr.t("رنات") + "=" + db.stats().fireTotal()
                    + " · profile=" + profileRows;
        } catch (Throwable t) {
            return "DB error: " + t.getClass().getSimpleName() + " " + t.getMessage();
        }
    }

    /** Writes the profile and reports what happened, so a failure is visible. */
    public String saveProfile(String name, String city) {
        try {
            ProfileRow p = profile();
            p.name = name == null ? "" : name;
            if (city != null && city.length() > 0) p.city = city;
            saveProfile(p);
            String back = name();
            if (!(name == null ? "" : name).equals(back)) {
                return Tr.t("الكتابة اتمت لكن القيمة رجعت مختلفة: ") + back;
            }
            return null;
        } catch (Throwable t) {
            return t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }

    /* ---------------- one-time import from the old store ---------------- */

    private void importOnce() {
        if (sp.getBoolean("db_migrated", false)) return;
        SharedPreferences.Editor done = sp.edit().putBoolean("db_migrated", true);

        try {
            String json = sp.getString("alarms", "[]");
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Alarm a = Alarm.fromJson(o);
                if (a.id > 0) db.alarms().upsert(toRow(a));
            }
        } catch (Exception ignored) {
        }

        ProfileRow p = profile();
        p.name = sp.getString("name", p.name == null ? "" : p.name);
        p.city = sp.getString("city", p.city);
        try {
            p.lat = Double.parseDouble(sp.getString("lat", String.valueOf(p.lat)));
            p.lon = Double.parseDouble(sp.getString("lon", String.valueOf(p.lon)));
        } catch (Exception ignored) {
        }
        saveProfile(p);

        String[] ints = {"method", "preMin"};
        for (String k : ints) {
            if (sp.contains(k)) put(k, String.valueOf(sp.getInt(k, 0)));
        }
        String[] bools = {"adhanOn", "amOn", "pmOn", "prayerOn0", "prayerOn1", "prayerOn2",
                "prayerOn3", "prayerOn4", "prayerOn5"};
        for (String k : bools) {
            if (sp.contains(k)) put(k, sp.getBoolean(k, false) ? "1" : "0");
        }
        String[] strings = {"amTime", "pmTime"};
        for (String k : strings) {
            if (sp.contains(k)) put(k, sp.getString(k, ""));
        }

        Map<String, ?> all = sp.getAll();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            try {
                if (k.startsWith("ad_") && v instanceof Integer) {
                    AdhkarCountRow r = new AdhkarCountRow();
                    r.key = k.substring(3);
                    r.count = (Integer) v;
                    db.stats().putAdhkarCount(r);
                } else if (k.startsWith("adhdone_") && v instanceof Integer) {
                    AdhkarDoneRow r = new AdhkarDoneRow();
                    r.day = k.substring(9);
                    r.done = (Integer) v;
                    db.stats().putAdhkarDone(r);
                } else if (k.startsWith("prayed_") && v instanceof Boolean) {
                    String rest = k.substring(7);
                    int cut = rest.lastIndexOf('_');
                    if (cut > 0) {
                        PrayerMarkRow r = new PrayerMarkRow();
                        r.day = rest.substring(0, cut);
                        r.idx = Integer.parseInt(rest.substring(cut + 1));
                        r.marked = (Boolean) v;
                        db.stats().putMark(r);
                    }
                } else if (k.startsWith("fired_") && v instanceof Integer) {
                    long alarmId = Long.parseLong(k.substring(6));
                    int n = (Integer) v;
                    for (int i = 0; i < n; i++) {
                        FireRow f = new FireRow();
                        f.alarmId = alarmId;
                        f.at = 0L;
                        db.stats().addFire(f);
                    }
                }
            } catch (Exception ignored) {
            }
        }
        done.apply();
    }
}
