package com.saeed.monabbeh;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The Gemini API key: encrypted with an AES-256-GCM key that lives in the
 * Android Keystore, so the stored blob is useless on its own. The plain key is
 * never written to any file, never logged, and never shown back in full.
 */
public class AiKey {

    private static final String FILE = "monabbeh_ai";
    private static final String ALIAS = "monabbeh_ai_key";
    private static final String PREFS_KEY = "gemini_key_gcm";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            return (SecretKey) ks.getKey(ALIAS, null);
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }

    public static boolean save(Context c, String plain) {
        try {
            String trimmed = plain == null ? "" : plain.trim();
            if (trimmed.length() == 0) return false;
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = cipher.getIV();
            byte[] body = cipher.doFinal(trimmed.getBytes("UTF-8"));
            byte[] all = new byte[iv.length + body.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(body, 0, all, iv.length, body.length);
            sp(c).edit().putString(PREFS_KEY, Base64.encodeToString(all, Base64.NO_WRAP)).apply();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** The plain key, for the HTTPS header only. */
    public static String get(Context c) {
        try {
            String blob = sp(c).getString(PREFS_KEY, "");
            if (blob.length() == 0) return "";
            byte[] all = Base64.decode(blob, Base64.NO_WRAP);
            if (all.length < 13) return "";
            byte[] iv = new byte[12];
            byte[] body = new byte[all.length - 12];
            System.arraycopy(all, 0, iv, 0, 12);
            System.arraycopy(all, 12, body, 0, body.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(body), "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    public static boolean has(Context c) {
        return get(c).length() > 0;
    }

    public static void clear(Context c) {
        sp(c).edit().remove(PREFS_KEY).apply();
    }

    /** «••••» + last four characters, for the admin screen. */
    public static String masked(Context c) {
        String k = get(c);
        if (k.length() == 0) return "";
        String tail = k.length() <= 4 ? k : k.substring(k.length() - 4);
        return "••••••••" + tail;
    }
}
