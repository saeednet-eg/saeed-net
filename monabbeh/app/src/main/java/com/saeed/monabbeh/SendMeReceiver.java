package com.saeed.monabbeh;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class SendMeReceiver extends BroadcastReceiver {
    public static final String ACTION = "com.saeed.monabbeh.SENDME";

    @Override
    public void onReceive(Context c, Intent i) {
        Notify.ensureChannels(c);
        SendMe.fire(c, i.getLongExtra("id", 0));
    }
}
