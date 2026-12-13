package com.saeed.monabbeh;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/**
 * Watches the accelerometer during the smart-wake window and rings on the first
 * clear movement. The normal exact alarm at the set time stays scheduled as the
 * fallback, so the alarm still rings on time if no movement is detected.
 */
public class SmartWakeService extends Service implements SensorEventListener {
    private SensorManager sm;
    private PowerManager.WakeLock wl;
    private long alarmId = -1;
    private float gravity = 9.81f;
    private int hits = 0;
    private boolean fired = false;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable giveUp = new Runnable() {
        @Override
        public void run() {
            stopSelf();
        }
    };

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        alarmId = intent.getLongExtra("id", -1);
        Notify.ensureChannels(this);
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(2, Notify.service(this, Tr.t("نافذة الاستيقاظ الذكي"), Tr.t("هيرن أول ما تحس بحركة")), 1073741824);
            } else {
                startForeground(2, Notify.service(this, Tr.t("نافذة الاستيقاظ الذكي"), Tr.t("هيرن أول ما تحس بحركة")));
            }
        } catch (Exception e) {
            try {
                startForeground(2, Notify.service(this, Tr.t("نافذة الاستيقاظ الذكي"), Tr.t("هيرن أول ما تحس بحركة")));
            } catch (Exception ignored) {
            }
        }

        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        Sensor accel = sm != null ? sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        if (accel == null || alarmId <= 0) {
            stopSelf();
            return START_NOT_STICKY;
        }
        // The accelerometer is not a wakeup sensor: without holding the CPU the
        // window would pass with the phone asleep and nothing would be detected.
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "monabbeh:smartwake");
                wl.acquire(45 * 60 * 1000L);
            }
        } catch (Exception ignored) {
        }
        sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_NORMAL);
        h.postDelayed(giveUp, 45 * 60 * 1000L);
        return START_STICKY;
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (fired) return;
        float x = e.values[0], y = e.values[1], z = e.values[2];
        double mag = Math.sqrt(x * x + y * y + z * z);
        gravity = 0.9f * gravity + 0.1f * (float) mag;
        double linear = Math.abs(mag - gravity);
        if (linear > 1.1) hits++;
        else if (hits > 0) hits--;
        if (hits >= 3) {
            fired = true;
            Intent s = new Intent(this, RingService.class);
            s.setAction(RingService.ACTION_START);
            s.putExtra("id", alarmId);
            try {
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(s);
                else startService(s);
            } catch (Exception ignored) {
            }
            stopSelf();
        }
    }

    @Override
    public void onAccuracyChanged(Sensor s, int acc) {
    }

    @Override
    public void onDestroy() {
        h.removeCallbacks(giveUp);
        if (sm != null) sm.unregisterListener(this);
        try {
            if (wl != null && wl.isHeld()) wl.release();
        } catch (Exception ignored) {
        }
        wl = null;
        super.onDestroy();
    }
}
