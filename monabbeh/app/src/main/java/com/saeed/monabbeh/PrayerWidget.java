package com.saeed.monabbeh;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import java.util.Calendar;

/**
 * The prayer widget: the next prayer and its time, computed on the device from
 * his own city and method. No network, no key.
 */
public class PrayerWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context c, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, views(c));
    }

    static String[] nextPrayer(Context c) {
        Store s = new Store(c);
        double[] t = PrayerTimes.compute(s.lat(), s.lon(), PrayerTimes.tzHoursFor(Calendar.getInstance()),
                Calendar.getInstance().get(Calendar.YEAR),
                Calendar.getInstance().get(Calendar.MONTH) + 1,
                Calendar.getInstance().get(Calendar.DAY_OF_MONTH), s.method());
        Calendar now = Calendar.getInstance();
        double nowH = now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60.0;
        int pick = -1;
        for (int i = 0; i < t.length; i++) {
            if (t[i] > nowH) {
                pick = i;
                break;
            }
        }
        if (pick < 0) pick = PrayerTimes.FAJR;    // after Isha: tomorrow's Fajr
        String name = PrayerTimes.name(pick);
        String time = PrayerTimes.hhmm(t[pick]);
        return new String[]{name, time, s.city()};
    }

    private static RemoteViews views(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_prayer);
        try {
            String[] n = nextPrayer(c);
            v.setTextViewText(R.id.pw_name, Tr.t("الصلاة الجاية") + " · " + n[0]);
            v.setTextViewText(R.id.pw_time, n[1]);
            v.setTextViewText(R.id.pw_city, n[2] == null ? "" : n[2]);
        } catch (Throwable t) {
            v.setTextViewText(R.id.pw_name, Tr.t("الصلاة الجاية"));
            v.setTextViewText(R.id.pw_time, "--:--");
            v.setTextViewText(R.id.pw_city, "");
        }
        Intent open = new Intent(c, PrayerActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        v.setOnClickPendingIntent(R.id.pw_time, PendingIntent.getActivity(c, 9201, open, flags));
        v.setOnClickPendingIntent(R.id.pw_name, PendingIntent.getActivity(c, 9202, open, flags));
        return v;
    }

    /** Called whenever the city, method or times change. */
    public static void refresh(Context c) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(c);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(c, PrayerWidget.class));
            for (int id : ids) mgr.updateAppWidget(id, views(c));
        } catch (Throwable ignored) {
        }
    }
}
