package com.saeed.monabbeh;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/** Resolves light or dark from the saved choice, falling back to the system. */
public class Theme {
    public static final String SYSTEM = "system";
    public static final String LIGHT = "light";
    public static final String DARK = "dark";

    public static String mode(Context c) {
        SharedPreferences sp = c.getSharedPreferences("monabbeh", Context.MODE_PRIVATE);
        return sp.getString("theme", SYSTEM);
    }

    public static void setMode(Context c, String mode) {
        c.getSharedPreferences("monabbeh", Context.MODE_PRIVATE).edit().putString("theme", mode).apply();
    }

    public static boolean dark(Context c) {
        String m = mode(c);
        if (DARK.equals(m)) return true;
        if (LIGHT.equals(m)) return false;
        int ui = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return ui == Configuration.UI_MODE_NIGHT_YES;
    }

    public static String label(Context c) {
        String m = mode(c);
        if (LIGHT.equals(m)) return Tr.t("فاتح");
        if (DARK.equals(m)) return Tr.t("غامق");
        return Tr.t("حسب النظام");
    }
}
