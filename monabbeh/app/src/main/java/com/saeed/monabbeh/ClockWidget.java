package com.saeed.monabbeh;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/**
 * The home-screen widget. The time itself is a TextClock, which the launcher
 * draws without waking this app at all; the app only rewrites the "next alarm"
 * line when an alarm actually changes, so the widget costs nothing to keep.
 */
public class ClockWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context c, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, views(c));
    }

    private static RemoteViews views(Context c) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_clock);
        v.setTextViewText(R.id.w_next, nextText(c));
        Intent open = new Intent(c, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        v.setOnClickPendingIntent(R.id.w_clock,
                PendingIntent.getActivity(c, 9101, open, flags));
        v.setOnClickPendingIntent(R.id.w_next,
                PendingIntent.getActivity(c, 9102, open, flags));
        return v;
    }

    static String nextText(Context c) {
        Store st = new Store(c);
        Alarm best = null;
        long bt = Long.MAX_VALUE;
        long now = System.currentTimeMillis();
        for (Alarm a : st.alarms()) {
            if (!a.enabled) continue;
            long t = AlarmScheduler.nextTrigger(c, a, now);
            if (t > 0 && t < bt) {
                bt = t;
                best = a;
            }
        }
        if (best == null) return Tr.t("مفيش منبه شغال");
        long mins = Math.max(0, (bt - now) / 60000L);
        String head = best.prayer > 0 || best.fajrMode ? best.prayerText() : Ui.fmt12(best.hour, best.minute);
        return Tr.t("المنبه الجاي ") + head + Tr.t(" • بعد ") + Ui.dur((int) mins);
    }

    /** Called whenever alarms change, so the widget never shows a stale line. */
    public static void refresh(Context c) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(c);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(c, ClockWidget.class));
            for (int id : ids) mgr.updateAppWidget(id, views(c));
        } catch (Throwable ignored) {
        }
    }
}
