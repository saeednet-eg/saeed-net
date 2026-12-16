package com.saeed.monabbeh;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * «إرسال مني»: messages the user writes himself — a dhikr, a line of prayer on
 * the Prophet, anything — and the app delivers them as a notification at the
 * time and repetition he picks. The list lives in its own preferences file as
 * JSON, so nothing here touches the alarm database.
 */
public class SendMe {
    private static final String FILE = "monabbeh_sendme";
    private static final String KEY = "list";
    private static final int BASE = 2000;

    public static final String ONCE = "once";
    public static final String DAILY = "daily";
    public static final String WEEKLY = "weekly";

    public static class Item {
        public long id;
        public String text = "";
        public int hh = 8;
        public int mm = 0;
        public String repeat = DAILY;
        public int dow = Calendar.FRIDAY;
        public boolean on = true;
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static List<Item> list(Context c) {
        List<Item> out = new ArrayList<Item>();
        String raw = sp(c).getString(KEY, "");
        if (raw == null || raw.length() == 0) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Item it = new Item();
                it.id = o.optLong("id");
                it.text = o.optString("text");
                it.hh = o.optInt("hh", 8);
                it.mm = o.optInt("mm", 0);
                it.repeat = o.optString("repeat", DAILY);
                it.dow = o.optInt("dow", Calendar.FRIDAY);
                it.on = o.optBoolean("on", true);
                out.add(it);
            }
        } catch (Exception e) {
        }
        return out;
    }

    public static void save(Context c, List<Item> items) {
        JSONArray arr = new JSONArray();
        try {
            for (Item it : items) {
                JSONObject o = new JSONObject();
                o.put("id", it.id);
                o.put("text", it.text);
                o.put("hh", it.hh);
                o.put("mm", it.mm);
                o.put("repeat", it.repeat);
                o.put("dow", it.dow);
                o.put("on", it.on);
                arr.put(o);
            }
        } catch (Exception e) {
        }
        sp(c).edit().putString(KEY, arr.toString()).apply();
    }

    public static Item find(Context c, long id) {
        for (Item it : list(c)) if (it.id == id) return it;
        return null;
    }

    public static void upsert(Context c, Item item) {
        List<Item> items = list(c);
        if (item.id == 0) item.id = System.currentTimeMillis();
        boolean found = false;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id == item.id) {
                items.set(i, item);
                found = true;
            }
        }
        if (!found) items.add(item);
        save(c, items);
        schedule(c, item);
    }

    public static void delete(Context c, long id) {
        List<Item> items = list(c);
        List<Item> keep = new ArrayList<Item>();
        for (Item it : items) if (it.id != id) keep.add(it);
        save(c, keep);
        cancel(c, id);
    }

    public static void setOn(Context c, long id, boolean on) {
        List<Item> items = list(c);
        for (Item it : items) {
            if (it.id == id) {
                it.on = on;
                if (on) schedule(c, it);
                else cancel(c, id);
            }
        }
        save(c, items);
    }

    /** The next moment this message is due, at least half a minute away. */
    public static long nextMillis(Item it) {
        long now = System.currentTimeMillis();
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, it.hh);
        c.set(Calendar.MINUTE, it.mm);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);

        if (WEEKLY.equals(it.repeat)) {
            for (int i = 0; i < 8; i++) {
                if (c.get(Calendar.DAY_OF_WEEK) == it.dow && c.getTimeInMillis() > now + 20000L) {
                    return c.getTimeInMillis();
                }
                c.add(Calendar.DAY_OF_YEAR, 1);
            }
            return c.getTimeInMillis();
        }
        if (DAILY.equals(it.repeat)) {
            while (c.getTimeInMillis() <= now + 20000L) c.add(Calendar.DAY_OF_YEAR, 1);
            return c.getTimeInMillis();
        }
        if (c.getTimeInMillis() <= now + 20000L) c.add(Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    private static PendingIntent pi(Context c, long id) {
        Intent i = new Intent(c, SendMeReceiver.class);
        i.setAction(SendMeReceiver.ACTION);
        i.putExtra("id", id);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, BASE + (int) (id % 100000), i, flags);
    }

    public static void schedule(Context c, Item it) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null || !it.on || it.text.trim().length() == 0) return;
        long when = nextMillis(it);
        PendingIntent p = pi(c, it.id);
        try {
            if (AlarmScheduler.canExact(am)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, p);
        }
    }

    public static void cancel(Context c, long id) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pi(c, id));
    }

    public static void scheduleAll(Context c) {
        for (Item it : list(c)) {
            if (it.on) schedule(c, it);
            else cancel(c, it.id);
        }
    }

    /** Called by the receiver: show it, then line up the next one. */
    public static void fire(Context c, long id) {
        Item it = find(c, id);
        if (it == null || !it.on) return;
        Notify.sendMe(c, it.text);
        if (ONCE.equals(it.repeat)) {
            it.on = false;
            upsert(c, it);
            cancel(c, id);
        } else {
            schedule(c, it);
        }
    }
}
