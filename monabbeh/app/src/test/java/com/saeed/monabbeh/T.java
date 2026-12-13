package com.saeed.monabbeh;

import java.lang.reflect.Field;

/** Test-only helpers. */
final class T {
    private T() {
    }

    /** Forgets the cached database so each test starts from its own fresh app folder. */
    static void resetDb() {
        try {
            Field f = Class.forName("com.saeed.monabbeh.data.AppDb").getDeclaredField("instance");
            f.setAccessible(true);
            f.set(null, null);
        } catch (Throwable ignored) {
        }
    }
}
