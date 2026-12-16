package com.saeed.monabbeh;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * The app's own settings that are not alarms: the adhkar-after-prayer switches,
 * the per-prayer time offsets, the adhan sound and the sounds the user added.
 * It keeps the old preferences file name, so an update keeps everything he set.
 */
public class Prefs {

    private static final String FILE = "monabbeh_admin";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

/* ---------------- adhkar after prayer ---------------- */

    public static boolean dhikrMaster(Context c) {
        return sp(c).getBoolean("dhikr", false);
    }

    public static void setDhikrMaster(Context c, boolean v) {
        sp(c).edit().putBoolean("dhikr", v).apply();
    }

    public static boolean dhikrPrayer(Context c, int idx) {
        return sp(c).getBoolean("dhikr_p" + idx, true);
    }

    public static void setDhikrPrayer(Context c, int idx, boolean v) {
        sp(c).edit().putBoolean("dhikr_p" + idx, v).apply();
    }

    public static boolean dhikrOn(Context c, int idx) {
        return dhikrMaster(c) && dhikrPrayer(c, idx);
    }

    public static int dhikrMin(Context c) {
        return sp(c).getInt("dhikr_min", 5);
    }

    public static void setDhikrMin(Context c, int m) {
        sp(c).edit().putInt("dhikr_min", Math.max(1, Math.min(30, m))).apply();
    }

    /* ---------------- prayer offsets (minutes) ---------------- */

    public static int offset(Context c, int idx) {
        return sp(c).getInt("off_" + idx, 0);
    }

    public static void setOffset(Context c, int idx, int minutes) {
        int v = Math.max(-30, Math.min(30, minutes));
        sp(c).edit().putInt("off_" + idx, v).apply();
    }

    /* ---------------- adhan sound ---------------- */

    public static String defaultAdhan(Context c) {
        return "android.resource://" + c.getPackageName() + "/raw/adhan";
    }

    public static String adhanUriString(Context c) {
        String v = sp(c).getString("adhan_uri", "");
        if (v.length() == 0) return defaultAdhan(c);
        if (v.startsWith("file:") && !new File(v.substring(5)).exists()) return defaultAdhan(c);
        return v;
    }

    public static void setAdhanUri(Context c, String uri) {
        sp(c).edit().putString("adhan_uri", uri).apply();
    }

    public static boolean customAdhan(Context c) {
        return !adhanUriString(c).equals(defaultAdhan(c));
    }

    /* ---------------- local counters ---------------- */

    public static int adhanPlays(Context c) {
        return sp(c).getInt("adhan_plays", 0);
    }

    public static void bumpAdhanPlays(Context c) {
        sp(c).edit().putInt("adhan_plays", adhanPlays(c) + 1).apply();
    }

    /* ---------------- sounds he added ---------------- */

    public static File soundsDir(Context c) {
        File d = new File(c.getFilesDir(), "sounds");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static List<File> userSounds(Context c) {
        List<File> out = new ArrayList<File>();
        File[] fs = soundsDir(c).listFiles();
        if (fs != null) {
            for (File f : fs) {
                if (f.isFile()) out.add(f);
            }
        }
        Collections.sort(out, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        return out;
    }

    public static String label(Context c, File f) {
        return sp(c).getString("label_" + f.getName(), f.getName());
    }

    public static void setLabel(Context c, File f, String label) {
        sp(c).edit().putString("label_" + f.getName(), label).apply();
    }

    /** Copies a picked file into app storage. Returns the stored file, or null. */
    public static File importSound(Context c, Uri uri, String displayName, String ext) {
        InputStream in = null;
        FileOutputStream out = null;
        try {
            in = c.getContentResolver().openInputStream(uri);
            if (in == null) return null;
            File dest = new File(soundsDir(c), "snd_" + System.currentTimeMillis() + ext);
            out = new FileOutputStream(dest);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            if (displayName != null && displayName.length() > 0) setLabel(c, dest, displayName);
            return dest;
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable ignored) {
            }
            try {
                if (out != null) out.close();
            } catch (Throwable ignored) {
            }
        }
    }

    public static String fileUri(File f) {
        return "file:" + f.getAbsolutePath();
    }

    /* ---------------- the sunan reminder ---------------- */

    public static boolean sunanOn(Context c) {
        return sp(c).getBoolean("sunan", true);
    }

    public static void setSunanOn(Context c, boolean v) {
        sp(c).edit().putBoolean("sunan", v).apply();
    }

    public static int sunanMin(Context c) {
        return sp(c).getInt("sunan_min", 10);
    }

    public static void setSunanMin(Context c, int m) {
        sp(c).edit().putInt("sunan_min", Math.max(0, Math.min(60, m))).apply();
    }
}
