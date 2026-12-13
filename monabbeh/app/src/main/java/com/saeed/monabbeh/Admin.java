package com.saeed.monabbeh;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Everything the hidden admin section owns lives in its own preferences file,
 * so «نسيت الباسورد» can wipe the admin settings and the stored hash without
 * touching a single alarm, sound or statistic of the app itself. The password
 * is only ever kept as a salted PBKDF2 hash; nothing here leaves the device.
 */
public class Admin {

    private static final String FILE = "monabbeh_admin";
    private static final int ITER = 12000;

    /** The built-in password, kept only as salt+hash. Never stored as text. */
    private static final String DEFAULT_SALT_HEX = "30e564aa6cdb5bce56a8730e49bc2305";
    /**
     * The built-in password, hashed. Both spellings of the name are accepted:
     * "سعيد ابرهيم" and "سعيد ابراهيم". He types his own name, and a missing
     * alif must never lock him out of his own admin section.
     */
    private static final String[] DEFAULT_HASHES = {
            "a9c69af16eca59ff8f8d53a291919a6c7016571ee5a20eff5fffa52d5636f13a",
            "9caf0b6a5e235d122c7c5dae87d76e5a0c068e3bfc3ae554e38ceb88c1c67de3"};

    /* sections that can be hidden from the user */
    public static final String SEC_PRAYER = "sec_prayer";
    public static final String SEC_ADHKAR = "sec_adhkar";
    public static final String SEC_PROFILE = "sec_profile";
    public static final String SEC_CHALLENGES = "sec_challenges";
    public static final String SEC_STATS = "sec_stats";
    public static final String SEC_SOUNDS = "sec_sounds";
    public static final String SEC_ADHKAR_CARD = "sec_adhkar_card";

    private static boolean session = false;

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /* ---------------- the gate ---------------- */

    /** True once he set his own password; otherwise the built-in one is used. */
    public static boolean hasCustomPassword(Context c) {
        return sp(c).getString("pw_hash", "").length() > 0;
    }

    /**
     * Spacing and Arabic letter variants must never lock him out: strip spaces,
     * unify alef/ya/ta-marbuta and drop the tatweel before hashing.
     */
    public static String normalize(String in) {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < in.length(); i++) {
            char ch = in.charAt(i);
            if (Character.isWhitespace(ch) || ch == '\u0640') continue;
            if (ch == '\u0623' || ch == '\u0625' || ch == '\u0622' || ch == '\u0671') ch = '\u0627';
            else if (ch == '\u0649') ch = '\u064A';
            else if (ch == '\u0629') ch = '\u0647';
            sb.append(ch);
        }
        return sb.toString();
    }

    /**
     * Whether the admin section asks for a password. Off by default: the section
     * opens straight away, and the lock is something he can switch on himself.
     */
    public static boolean lockOn(Context c) {
        return sp(c).getBoolean("lock", false);
    }

    public static void setLockOn(Context c, boolean v) {
        sp(c).edit().putBoolean("lock", v).apply();
        if (!v) session = true;
    }

    /** True once the version row has been tapped seven times. */
    public static boolean entryVisible(Context c) {
        return sp(c).getBoolean("entry", false);
    }

    public static void showEntry(Context c) {
        sp(c).edit().putBoolean("entry", true).apply();
    }

    public static boolean sessionUnlocked() {
        return session;
    }

    public static void lockSession() {
        session = false;
    }

    /** Saves a new password with a fresh random salt. Returns an error, or null. */
    public static String setPassword(Context c, String pw) {
        String norm = normalize(pw);
        if (norm.length() < 4) return Tr.t("الباسورد لازم 4 حروف على الأقل.");
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String hash = hash(norm, salt);
        if (hash == null) return Tr.t("مش قادر أحفظ الباسورد على الجهاز ده.");
        sp(c).edit().putString("pw_salt", b64(salt)).putString("pw_hash", hash).apply();
        session = true;
        return null;
    }

    public static boolean check(Context c, String pw) {
        String norm = normalize(pw);
        if (norm.length() == 0) return false;
        String saltB = sp(c).getString("pw_salt", "");
        String stored = sp(c).getString("pw_hash", "");
        byte[] defSalt = hexToBytes(DEFAULT_SALT_HEX);

        if (saltB.length() == 0 || stored.length() == 0) {
            // nothing was ever saved: the built-in password is the only way in
            return accept(norm, defSalt, "");
        }
        byte[] salt = null;
        try {
            salt = unb64(saltB);
        } catch (Throwable ignored) {
        }
        if (salt == null || stored.length() < 64) {
            // a half-written or unreadable saved password must never lock him out:
            // fall back to the built-in one instead of refusing every password
            return accept(norm, defSalt, "");
        }
        return accept(norm, salt, stored);
    }

    /**
     * Compares in constant time. An empty {@code stored} means nothing was ever
     * saved, so the built-in hashes are the way in; otherwise the saved one is.
     */
    private static boolean accept(String norm, byte[] salt, String stored) {
        String h = hash(norm, salt);
        if (h == null) return false;
        boolean ok = false;
        if (stored.length() == 0) {
            for (String d : DEFAULT_HASHES) ok |= same(h, d);
        } else {
            ok = same(h, stored);
        }
        if (ok) session = true;
        return ok;
    }

    /** Constant-time compare of two hex digests. */
    private static boolean same(String a, String b) {
        if (a == null || b == null) return false;
        try {
            return java.security.MessageDigest.isEqual(hexToBytes(a), hexToBytes(b));
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Wipes the admin file only: his own hash, flags, offsets, counters. Alarms
     * are untouched, and the section falls back to the built-in password.
     */
    public static void reset(Context c) {
        sp(c).edit().clear().apply();
        session = false;
    }

    /** PBKDF2-HMAC-SHA1 over the UTF-8 bytes of the normalized password. */
    static String hash(String normalized, byte[] salt) {
        try {
            byte[] pw = normalized.getBytes("UTF-8");
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA1");
            mac.init(new javax.crypto.spec.SecretKeySpec(pw, "HmacSHA1"));
            byte[] out = new byte[32];
            int off = 0;
            for (int block = 1; off < out.length; block++) {
                mac.update(salt);
                mac.update(new byte[]{(byte) (block >>> 24), (byte) (block >>> 16),
                        (byte) (block >>> 8), (byte) block});
                byte[] u = mac.doFinal();
                byte[] t = u.clone();
                for (int j = 1; j < ITER; j++) {
                    u = mac.doFinal(u);
                    for (int k = 0; k < t.length; k++) t[k] ^= u[k];
                }
                int copy = Math.min(t.length, out.length - off);
                System.arraycopy(t, 0, out, off, copy);
                off += copy;
            }
            return toHex(out);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String toHex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private static byte[] hexToBytes(String s) {
        int n = s.length() / 2;
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) {
            out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static String b64(byte[] b) {
        return Base64.getEncoder().encodeToString(b);
    }

    private static byte[] unb64(String s) {
        return Base64.getDecoder().decode(s);
    }

    /* ---------------- feature visibility ---------------- */

    public static boolean hidden(Context c, String key) {
        return sp(c).getBoolean("hide_" + key, false);
    }

    public static void setHidden(Context c, String key, boolean hide) {
        sp(c).edit().putBoolean("hide_" + key, hide).apply();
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
}
