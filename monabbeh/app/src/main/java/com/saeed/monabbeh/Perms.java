package com.saeed.monabbeh;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;

import androidx.core.app.NotificationManagerCompat;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Every system page this app needs, each with a fallback chain.
 * Some OEM skins (MIUI / HyperOS and friends) hide or block one of these
 * pages, so a button never dies silently: it tries the exact page first and
 * then walks down to something that always exists.
 */
public class Perms {

    /** Real state of the exact-alarm permission, never what the user last tapped. */
    public static boolean exact(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return false;
        try {
            return am.canScheduleExactAlarms();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean notifications(Context c) {
        return runtimeGranted(c) && channelOn(c);
    }

    /* ================= notifications ================= */

    public static final String POST = "android.permission.POST_NOTIFICATIONS";
    private static final String SP = "monabbeh";

    /** Runtime POST_NOTIFICATIONS state. Below API 33 there is no runtime permission. */
    public static boolean runtimeGranted(Context c) {
        if (Build.VERSION.SDK_INT < 33) return true;
        try {
            return c.checkSelfPermission(POST) == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    /** NotificationManagerCompat.areNotificationsEnabled(): the system's own switch, including channels. */
    public static boolean channelOn(Context c) {
        try {
            return NotificationManagerCompat.from(c).areNotificationsEnabled();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Can a runtime dialog still appear? False once the system says permanently denied. */
    public static boolean canAsk(Context c) {
        if (Build.VERSION.SDK_INT < 33) return false;
        if (runtimeGranted(c)) return false;
        SharedPreferences sp = c.getSharedPreferences(SP, Context.MODE_PRIVATE);
        if (!sp.getBoolean("notif_asked", false)) return true;
        if (!(c instanceof Activity)) return true;
        try {
            return ((Activity) c).shouldShowRequestPermissionRationale(POST);
        } catch (Throwable t) {
            return true;
        }
    }

    /** State of one notification channel, so a blocked channel is visible instead of guessed. */
    public static String channelState(Context c, String id) {
        if (Build.VERSION.SDK_INT < 26) return "-";
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return "?";
            android.app.NotificationChannel ch = nm.getNotificationChannel(id);
            if (ch == null) return "not created yet";
            int imp = ch.getImportance();
            return (imp == NotificationManager.IMPORTANCE_NONE ? "blocked" : "on") + " (importance=" + imp + ")";
        } catch (Throwable t) {
            return "err " + t.getClass().getSimpleName();
        }
    }

    public static String permDetail(Context c) {
        if (Build.VERSION.SDK_INT < 33) return "not needed on API " + Build.VERSION.SDK_INT;
        if (runtimeGranted(c)) return "granted";
        return canAsk(c) ? "denied (can ask again)" : "denied for good";
    }

    public static String exactDetail(Context c) {
        if (Build.VERSION.SDK_INT < 31) return "not needed on API " + Build.VERSION.SDK_INT;
        return (exact(c) ? "granted" : "denied") + " (canScheduleExactAlarms=" + exact(c) + ")";
    }

    /** Short, honest status line for the notification row. */
    public static String notifStatusText(Context c) {
        if (Build.VERSION.SDK_INT < 33) {
            return channelOn(c)
                    ? Tr.t("الإشعارات مسموحة.")
                    : Tr.t("الإشعارات مقفولة من النظام. النسخة دي من أندرويد ملهاش إذن إشعارات، فالقفل جاي من إعدادات النظام نفسها — الزرار هيوديك لصفحة إشعارات التطبيق.");
        }
        if (!runtimeGranted(c)) {
            return canAsk(c)
                    ? Tr.t("إذن الإشعارات مش ممنوح — اضغط الزرار ووافق على الطلب.")
                    : Tr.t("إذن الإشعارات مرفوض نهائي — الزرار هيفتح صفحة إشعارات التطبيق في النظام.");
        }
        return channelOn(c)
                ? Tr.t("الإشعارات مسموحة.")
                : Tr.t("الإذن ممنوح بس الإشعارات مقفولة من النظام — الزرار هيفتح صفحة الإشعارات.");
    }

    /** Appends one line to the in-app notification log the diagnostics card shows. */
    public static void log(Context c, String line) {
        try {
            SharedPreferences sp = c.getSharedPreferences(SP, Context.MODE_PRIVATE);
            String stamp = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date());
            String all = sp.getString("notif_log", "");
            String next = (all == null || all.length() == 0) ? (stamp + " " + line) : (all + "\n" + stamp + " " + line);
            String[] parts = next.split("\n");
            if (parts.length > 10) {
                StringBuilder sb = new StringBuilder();
                for (int i = parts.length - 10; i < parts.length; i++) {
                    if (sb.length() > 0) sb.append("\n");
                    sb.append(parts[i]);
                }
                next = sb.toString();
            }
            sp.edit().putString("notif_log", next).apply();
        } catch (Throwable ignored) {
        }
    }

    public static String logText(Context c) {
        try {
            String all = c.getSharedPreferences(SP, Context.MODE_PRIVATE).getString("notif_log", "");
            return all == null ? "" : all;
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * The one place that decides between a runtime request and the system page,
     * so the notification button can never be a dead switch: request while the
     * system still allows a dialog, and go straight to the app's notification
     * settings once it does not.
     */
    public static void notifAction(Activity a, int req) {
        if (Build.VERSION.SDK_INT < 33) {
            if (channelOn(a)) {
                log(a, "API<33: notifications already on");
            } else {
                log(a, "API<33: no runtime permission, blocked in system -> settings");
                openNotifications(a);
            }
            return;
        }
        if (runtimeGranted(a)) {
            if (channelOn(a)) {
                log(a, "API33+: granted, system switch on");
            } else {
                log(a, "API33+: granted but system switch off -> settings");
                openNotifications(a);
            }
            return;
        }
        SharedPreferences sp = a.getSharedPreferences(SP, Context.MODE_PRIVATE);
        boolean asked = sp.getBoolean("notif_asked", false);
        boolean rationale = false;
        try {
            rationale = a.shouldShowRequestPermissionRationale(POST);
        } catch (Throwable ignored) {
        }
        if (asked && !rationale) {
            log(a, "API33+: permanently denied -> settings page");
            openNotifications(a);
            return;
        }
        sp.edit().putBoolean("notif_asked", true).apply();
        log(a, "API33+: runtime request (asked=" + asked + ", rationale=" + rationale + ")");
        try {
            a.requestPermissions(new String[]{POST}, req);
        } catch (Throwable t) {
            log(a, "request threw " + t.getClass().getSimpleName() + " -> settings");
            openNotifications(a);
        }
    }

    /** Called from onRequestPermissionsResult so a denial is never silent. */
    public static void notifResult(Activity a, int[] res, int req) {
        boolean ok = res != null && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
        if (ok) {
            log(a, "result: granted");
            return;
        }
        boolean rationale = false;
        try {
            rationale = a.shouldShowRequestPermissionRationale(POST);
        } catch (Throwable ignored) {
        }
        if (rationale) {
            log(a, "result: denied, can ask again");
            return;
        }
        log(a, "result: denied for good -> settings page");
        openNotifications(a);
    }

    /** From every onResume: records a real state change, never re-asks. */
    public static void notifRecheck(Context c) {
        String state = "perm=" + (runtimeGranted(c) ? "on" : "off")
                + " system=" + (channelOn(c) ? "on" : "off");
        try {
            SharedPreferences sp = c.getSharedPreferences(SP, Context.MODE_PRIVATE);
            if (!state.equals(sp.getString("notif_state", ""))) {
                sp.edit().putString("notif_state", state).apply();
                log(c, "resume: " + state);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * True when the manifest declares USE_EXACT_ALARM, which Android 13+ grants
     * at install for alarm apps. Then the special-access toggle is not ours to
     * flip and the app must never wait on it.
     */
    public static boolean exactAuto(Context c) {
        try {
            String[] req = c.getPackageManager()
                    .getPackageInfo(c.getPackageName(), PackageManager.GET_PERMISSIONS)
                    .requestedPermissions;
            if (req == null) return false;
            for (String p : req) {
                if ("android.permission.USE_EXACT_ALARM".equals(p)) return true;
            }
        } catch (Throwable t) {
            return false;
        }
        return false;
    }

    public static boolean batteryFree(Context c) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        if (pm == null) return false;
        try {
            return pm.isIgnoringBatteryOptimizations(c.getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean fullScreen(Context c) {
        if (Build.VERSION.SDK_INT < 34) return true;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        try {
            return nm != null && nm.canUseFullScreenIntent();
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean launch(Context c, Intent i) {
        try {
            if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static Intent pkgIntent(String action, String pkg) {
        Intent i = new Intent(action);
        i.setData(Uri.parse("package:" + pkg));
        return i;
    }

    /** The exact-alarm special access page for this app (API 31+), else app details. */
    public static boolean openExact(Context c) {
        String pkg = c.getPackageName();
        if (Build.VERSION.SDK_INT >= 31) {
            if (launch(c, pkgIntent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM", pkg))) return true;
            if (launch(c, new Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM"))) return true;
        }
        return openAppDetails(c);
    }

    /** This app's notification settings. */
    public static boolean openNotifications(Context c) {
        String pkg = c.getPackageName();
        Intent i = new Intent("android.settings.APP_NOTIFICATION_SETTINGS");
        i.putExtra("android.provider.extra.APP_PACKAGE", pkg);
        if (launch(c, i)) return true;
        try {
            Intent legacy = new Intent("android.settings.APP_NOTIFICATION_SETTINGS");
            legacy.putExtra("app_package", pkg);
            legacy.putExtra("app_uid", c.getApplicationInfo().uid);
            if (launch(c, legacy)) return true;
        } catch (Throwable ignored) {
        }
        return openAppDetails(c);
    }

    /** This app's battery optimisation page, falling back to the full list. */
    public static boolean openBattery(Context c) {
        String pkg = c.getPackageName();
        if (launch(c, pkgIntent("android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", pkg))) return true;
        if (launch(c, new Intent("android.settings.IGNORE_BATTERY_OPTIMIZATION_SETTINGS"))) return true;
        return openAppDetails(c);
    }

    /** The app's page in system settings: always exists. */
    public static boolean openAppDetails(Context c) {
        return launch(c, pkgIntent("android.settings.APPLICATION_DETAILS_SETTINGS", c.getPackageName()));
    }

    /** Full-screen intent access page (API 34+). */
    public static boolean openFullScreen(Context c) {
        if (Build.VERSION.SDK_INT >= 34) {
            if (launch(c, pkgIntent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", c.getPackageName()))) {
                return true;
            }
        }
        return openAppDetails(c);
    }

    /** Where the user installs or picks the voice the spoken brief uses. */
    public static boolean openTts(Context c) {
        if (launch(c, new Intent("com.android.settings.TTS_SETTINGS"))) return true;
        if (launch(c, new Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))) return true;
        return openAppDetails(c);
    }

    private static final String[][] AUTOSTART = {
            {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
            {"com.miui.securitycenter", "com.miui.powercenter.PowerSettings"},
            {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
            {"com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"},
            {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
            {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
    };

    /** True when this phone has a vendor "start on boot" page worth offering. */
    public static boolean hasAutostart(Context c) {
        return autostartTarget(c) != null;
    }

    private static ComponentName autostartTarget(Context c) {
        PackageManager pm = c.getPackageManager();
        for (int i = 0; i < AUTOSTART.length; i++) {
            ComponentName cn = new ComponentName(AUTOSTART[i][0], AUTOSTART[i][1]);
            try {
                if (pm.resolveActivity(new Intent().setComponent(cn), 0) != null) return cn;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /** Vendor background/autostart page (MIUI, ColorOS, Funtouch, EMUI). */
    public static boolean openAutostart(Context c) {
        ComponentName cn = autostartTarget(c);
        if (cn == null) return false;
        return launch(c, new Intent().setComponent(cn));
    }
}
