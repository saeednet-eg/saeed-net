package com.saeed.monabbeh;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;

/**
 * Fires the periodic verse. It stays quiet during a phone call and never talks
 * over an alarm that is already ringing.
 */
public class QuranReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        try {
            if (!QuranReminder.on(c)) return;
            if (RingService.RINGING) {
                QuranReminder.schedule(c);
                return;
            }
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            int mode = am == null ? AudioManager.MODE_NORMAL : am.getMode();
            if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
                    || mode == AudioManager.MODE_RINGTONE) {
                QuranReminder.schedule(c);
                return;
            }
            int idx = QuranReminder.nextVerseIndex(c);
            Notify.ensureChannels(c);
            Notify.verse(c, QuranReminder.VERSES[idx], idx);
        } catch (Throwable ignored) {
        }
        QuranReminder.schedule(c);
    }
}
