package com.saeed.monabbeh;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AdhkarReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Notify.ensureChannels(c);
        String action = i.getAction();
        if (AdhkarScheduler.ACTION_AM.equals(action)) {
            Notify.adhkar(c, Tr.t("أذكار الصباح"), Tr.t("اضغط لتقرأ أذكار الصباح وتكمّل عدّادك"), 1);
        } else if (AdhkarScheduler.ACTION_PM.equals(action)) {
            Notify.adhkar(c, Tr.t("أذكار المساء"), Tr.t("اضغط لتقرأ أذكار المساء وتكمّل عدّادك"), 2);
        }
        AdhkarScheduler.scheduleAll(c);
    }
}
