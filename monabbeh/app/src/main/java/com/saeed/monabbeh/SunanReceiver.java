package com.saeed.monabbeh;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class SunanReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Notify.ensureChannels(c);
        int idx = i.getIntExtra("idx", -1);
        if (idx >= 0 && idx < 6) Notify.sunan(c, idx);
        SunanScheduler.scheduleAll(c);
    }
}
