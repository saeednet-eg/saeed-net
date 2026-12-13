package com.saeed.monabbeh;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.io.File;

public class RingService extends Service {
    public static final String ACTION_START = "com.saeed.monabbeh.START";
    public static final String ACTION_STOP = "com.saeed.monabbeh.STOP";
    public static final String ACTION_DISMISS = "com.saeed.monabbeh.DISMISS";
    public static final String ACTION_SNOOZE = "com.saeed.monabbeh.SNOOZE";

    private MediaPlayer player;
    private Ringtone ringtone;
    private Vibrator vib;
    private PowerManager.WakeLock wl;
    private PowerManager.WakeLock briefLock;
    private long alarmId = -1;
    private boolean suhoor = false;
    private boolean ringing = false;
    /** True while an alarm is actually ringing, so the app never plays an intro over it. */
    public static volatile boolean RINGING = false;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable autoStop = new Runnable() {
        @Override
        public void run() {
            stopAll(false);
        }
    };

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    /**
     * The ring notification, with the full-screen intent that shows the dismiss
     * screen and a stop action that works even when the screen cannot open.
     */
    public static Notification ringNotification(Context c, long alarmId) {
        return ringNotification(c, alarmId, false);
    }

    public static Notification ringNotification(Context c, long alarmId, boolean suhoor) {
        Alarm a = new Store(c).find(alarmId);
        String title = a != null ? Ui.fmt12(a.hour, a.minute) : Tr.t("منبه");
        if (suhoor) title = Tr.t("سحور") + " · " + title;
        String sub = a != null && a.label != null && a.label.length() > 0 ? a.label : Tr.t("اضغط للإيقاف");

        Intent full = new Intent(c, RingActivity.class);
        full.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        full.putExtra("id", alarmId);
        int pflags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) pflags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent fs = PendingIntent.getActivity(c, 4201, full, pflags);

        Intent stop = new Intent(c, AlarmReceiver.class);
        stop.setAction(ACTION_STOP);
        stop.putExtra("id", alarmId);
        PendingIntent sp = PendingIntent.getBroadcast(c, 4202, stop, pflags);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, Notify.CH_RING) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_small)
                .setContentTitle(title)
                .setContentText(sub)
                .setCategory(Notification.CATEGORY_ALARM)
                .setPriority(Notification.PRIORITY_MAX)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setFullScreenIntent(fs, true)
                .setContentIntent(fs)
                .addAction(new Notification.Action.Builder(null, Tr.t("إيقاف"), sp).build());
        return b.build();
    }

    /**
     * Posts the ring notification without a service. Used when the exact-alarm
     * permission is missing: an inexact alarm is not allowed to start a
     * foreground service from the background, but it can still post this.
     */
    public static void postRingNotification(Context c, long alarmId) {
        try {
            Notify.ensureChannels(c);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(1, ringNotification(c, alarmId));
        } catch (Exception ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        String action = intent.getAction();
        if (ACTION_SNOOZE.equals(action)) {
            long sid = intent.getLongExtra("id", alarmId);
            if (sid > 0) alarmId = sid;
            Alarm sa = new Store(this).find(alarmId);
            bumpSnooze(alarmId);
            stopRinging();
            if (sa != null) {
                AlarmScheduler.scheduleSnooze(this, sa, System.currentTimeMillis()
                        + Math.max(1, sa.snoozeMin) * 60000L);
            }
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(action) || ACTION_DISMISS.equals(action)) {
            // Stopping from the notification is the same gesture as dismissing on
            // the ring screen: silence it, and speak the brief if it is enabled.
            long id = intent.getLongExtra("id", alarmId);
            if (id > 0) alarmId = id;
            Alarm a = new Store(this).find(alarmId);
            setSnooze(alarmId, 0);
            stopAll(true);
            if (a != null && a.brief) {
                holdProcessForBrief();
                Brief.speak(this, a);
            }
            return START_NOT_STICKY;
        }
        long id = intent.getLongExtra("id", -1);
        if (id > 0) alarmId = id;
        suhoor = intent.getBooleanExtra("suhoor", false);
        startRinging();
        return START_STICKY;
    }

    /** Keeps the process alive long enough for the spoken brief to finish. */
    private void holdProcessForBrief() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm == null) return;
            briefLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "monabbeh:brief");
            briefLock.acquire(90 * 1000L);
        } catch (Exception ignored) {
        }
    }

    private void startRinging() {
        if (ringing) return;
        ringing = true;
        RINGING = true;
        Notify.ensureChannels(this);
        new Store(this).bumpFired(alarmId);

        Notification n = ringNotification(this, alarmId, suhoor);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(1, n);
            }
        } catch (Throwable t) {
            try {
                startForeground(1, n);
            } catch (Throwable t2) {
                // The service type was refused: fall back to a plain notification.
                postRingNotification(this, alarmId);
                stopSelf();
                ringing = false;
                return;
            }
        }

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "monabbeh:ring");
            wl.acquire(20 * 60 * 1000L);
        }

        Alarm a = new Store(this).find(alarmId);
        playAudio(a);
        if (a == null || a.vibrate) vibrate();
        if (a != null && a.backup && a.backupMin > 0) {
            AlarmScheduler.scheduleBackup(this, a, System.currentTimeMillis() + a.backupMin * 60000L);
        }
        h.removeCallbacks(autoStop);
        // A normal alarm gives up after ten minutes; a Qur'an recitation is meant
        // to keep playing, so it gets the length of the track instead.
        Alarm sounding = new Store(this).find(alarmId);
        String snd = sounding == null || sounding.sound == null ? "" : sounding.sound;
        boolean recitation = snd.contains("/raw/quran_");
        h.postDelayed(autoStop, (recitation ? 45 : 10) * 60 * 1000L);

        try {
            Intent act = new Intent(this, RingActivity.class);
            act.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
            act.putExtra("id", alarmId);
            startActivity(act);
        } catch (Exception ignored) {
        }
    }

    private void playAudio(Alarm a) {
        Uri uri = null;
        try {
            if (a != null && a.voice != null && a.voice.length() > 0 && new File(a.voice).exists()) {
                uri = Uri.fromFile(new File(a.voice));
            } else if (a != null && a.sound != null && a.sound.length() > 0) {
                uri = Uri.parse(a.sound);
            }
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        } catch (Exception e) {
            uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        }

        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            try {
                am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
            } catch (Exception ignored) {
            }
        }
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            player.setDataSource(this, uri);
            player.setLooping(true);
            player.prepare();
            player.start();
            if (a != null && a.gradual) rampVolume(Math.max(2, a.gradualSeconds / 2));
            return;
        } catch (Exception e) {
            try {
                if (player != null) {
                    player.release();
                    player = null;
                }
            } catch (Exception ignored) {
            }
        }
        try {
            ringtone = RingtoneManager.getRingtone(this, uri);
            if (ringtone != null) {
                if (Build.VERSION.SDK_INT >= 28) ringtone.setLooping(true);
                ringtone.play();
            }
        } catch (Exception ignored) {
        }
    }

    private void vibrate() {
        try {
            vib = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (vib == null || !vib.hasVibrator()) return;
            long[] pattern = {0, 900, 700};
            if (Build.VERSION.SDK_INT >= 26) {
                vib.vibrate(VibrationEffect.createWaveform(pattern, 0));
            } else {
                vib.vibrate(pattern, 0);
            }
        } catch (Exception ignored) {
        }
    }

    private void rampVolume(final int steps) {
        final AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        final int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, max / 8), 0);
        } catch (Exception ignored) {
        }
        final int[] step = {1};
        Runnable r = new Runnable() {
            @Override
            public void run() {
                if (!ringing || player == null) return;
                step[0]++;
                int v = Math.max(1, Math.min(max, max * step[0] / steps));
                try {
                    am.setStreamVolume(AudioManager.STREAM_ALARM, v, 0);
                } catch (Exception ignored) {
                }
                if (step[0] < steps) h.postDelayed(this, 2000);
            }
        };
        h.postDelayed(r, 2000);
    }

    private int snoozeCount(long id) {
        return getSharedPreferences("monabbeh", MODE_PRIVATE).getInt("snooze_" + id, 0);
    }

    private void setSnooze(long id, int v) {
        getSharedPreferences("monabbeh", MODE_PRIVATE).edit().putInt("snooze_" + id, v).apply();
    }

    private void bumpSnooze(long id) {
        setSnooze(id, snoozeCount(id) + 1);
    }

    /** Silence everything and leave the alarm as it was. */
    private void stopRinging() {
        h.removeCallbacks(autoStop);
        try {
            if (player != null) {
                if (player.isPlaying()) player.stop();
                player.release();
            }
        } catch (Exception ignored) {
        }
        player = null;
        try {
            if (ringtone != null && ringtone.isPlaying()) ringtone.stop();
        } catch (Exception ignored) {
        }
        ringtone = null;
        try {
            if (vib != null) vib.cancel();
        } catch (Exception ignored) {
        }
        try {
            if (wl != null && wl.isHeld()) wl.release();
        } catch (Exception ignored) {
        }
        wl = null;
        try {
            stopForeground(true);
        } catch (Exception ignored) {
        }
        ringing = false;
        RINGING = false;
        stopSelf();
    }

    private void stopAll(boolean dismissed) {
        h.removeCallbacks(autoStop);
        try {
            if (player != null) {
                if (player.isPlaying()) player.stop();
                player.release();
            }
        } catch (Exception ignored) {
        }
        player = null;
        try {
            if (ringtone != null && ringtone.isPlaying()) ringtone.stop();
        } catch (Exception ignored) {
        }
        ringtone = null;
        try {
            if (vib != null) vib.cancel();
        } catch (Exception ignored) {
        }
        try {
            if (wl != null && wl.isHeld()) wl.release();
        } catch (Exception ignored) {
        }
        wl = null;

        if (alarmId > 0) {
            Store s = new Store(this);
            Alarm a = s.find(alarmId);
            if (a != null) {
                AlarmScheduler.cancel(this, a);
                if (a.repeat == 0) {
                    // A one-shot alarm is spent whether he dismissed it or it
                    // timed out; leaving it "on" would arm nothing.
                    a.enabled = false;
                    s.upsert(a);
                } else {
                    AlarmScheduler.schedule(this, a);
                }
            }
        }
        try {
            stopForeground(true);
        } catch (Exception ignored) {
        }
        ringing = false;
        RINGING = false;
        stopSelf();
    }

    @Override
    public void onDestroy() {
        RINGING = false;
        h.removeCallbacks(autoStop);
        try {
            if (player != null) {
                player.release();
                player = null;
            }
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }
}
