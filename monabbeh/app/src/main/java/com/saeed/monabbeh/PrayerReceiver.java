package com.saeed.monabbeh;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class PrayerReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Notify.ensureChannels(c);
        Store s = new Store(c);
        int idx = i.getIntExtra("idx", -1);
        boolean pre = i.getBooleanExtra("pre", false);
        if (i.getBooleanExtra("dhikr", false)) {
            if (idx >= 0 && idx < 6) Notify.dhikr(c, idx);
            return;
        }
        if (idx >= 0 && idx < 6) {
            String name = PrayerTimes.name(idx);
            if (pre) {
                Notify.prayerPre(c, idx, Tr.t("قرب وقت ") + name,
                        Tr.t("بعد ") + s.preMin() + Tr.t(" دقيقة أذان ") + name + Tr.t(" في ") + s.city());
            } else {
                Notify.prayer(c, idx, Tr.t("أذان ") + name,
                        Tr.t("حان الآن وقت صلاة ") + name + Tr.t(" في ") + s.city());
            }
        }
        PrayerScheduler.scheduleAll(c);
    }
}
