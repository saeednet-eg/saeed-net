package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The admin password: the Arabic normalisation and the built-in default. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class)
public class AdminTest {

    private Context c;

    @Before
    public void setUp() {
        c = RuntimeEnvironment.getApplication();
        Admin.reset(c);
    }

    @Test
    public void normalisationFoldsTheArabicVariants() {
        assertEquals("سعيدابراهيم", Admin.normalize("سعيد ابراهيم"));
        assertEquals("سعيدابراهيم", Admin.normalize("  سعيد   ابراهيم  "));
        assertEquals("سعيدابراهيم", Admin.normalize("سعيـد ابراهيم"));      // tatweel
        assertEquals("احمد", Admin.normalize("أحمد"));                     // alef hamza
        assertEquals("احمد", Admin.normalize("إحمد"));
        assertEquals("احمد", Admin.normalize("آحمد"));
        assertEquals("مصطفي", Admin.normalize("مصطفى"));                   // alef maqsura
        assertEquals("فاطمه", Admin.normalize("فاطمة"));                   // ta marbuta
        assertEquals("", Admin.normalize(null));
    }

    @Test
    public void theDefaultPasswordWorksInEverySpelling() {
        assertTrue(Admin.check(c, "سعيد ابراهيم"));
        assertTrue("the shorter spelling is the same password",
                Admin.check(c, "سعيد ابرهيم"));
        assertTrue(Admin.check(c, "سعيدإبراهيم"));
        assertTrue(Admin.check(c, "سعيـد  ابراهيم"));
        assertFalse(Admin.check(c, "سعيد"));
        assertFalse(Admin.check(c, ""));
        assertFalse(Admin.check(c, null));
    }

    @Test
    public void changingThePasswordReplacesTheDefault() {
        assertNull(Admin.setPassword(c, "منبه2026"));
        assertTrue(Admin.check(c, "منبه2026"));
        assertFalse("the old default must stop working", Admin.check(c, "سعيد ابراهيم"));
        assertTrue(Admin.hasCustomPassword(c));
    }

    @Test
    public void aShortPasswordIsRefused() {
        assertEquals("الباسورد لازم 4 حروف على الأقل.", Admin.setPassword(c, "12"));
        assertFalse(Admin.hasCustomPassword(c));
        assertTrue("the default still works after a refused change", Admin.check(c, "سعيد ابراهيم"));
    }

    @Test
    public void resetGoesBackToTheDefaultAndKeepsTheRest() {
        Admin.setPassword(c, "منبه2026");
        Admin.setHidden(c, Admin.SEC_PRAYER, true);
        Admin.reset(c);
        assertTrue(Admin.check(c, "سعيد ابراهيم"));
        assertFalse("reset must not silently change what is shown", Admin.hidden(c, Admin.SEC_PRAYER));
    }

    @Test
    public void aWrongPasswordNeverUnlocksTheSession() {
        Admin.lockSession();
        assertFalse(Admin.check(c, "غلط خالص"));
        assertFalse(Admin.sessionUnlocked());
        assertTrue(Admin.check(c, "سعيد ابراهيم"));
        assertTrue(Admin.sessionUnlocked());
    }

    /**
     * The root cause of the lockout: the shipped default was hashed from
     * "سعيدابرهيم" while the screen normalises "سعيد ابراهيم" to
     * "سعيدابراهيم". Both are accepted now, and this pins the bytes down.
     */
    @Test
    public void theBuiltInPasswordIsHashedFromTheTextHeActuallyTypes() throws Exception {
        String withAlif = Admin.normalize("سعيد ابراهيم");
        String withoutAlif = Admin.normalize("سعيد ابرهيم");
        assertEquals("سعيدابراهيم", withAlif);
        assertEquals("سعيدابرهيم", withoutAlif);
        assertTrue("the two spellings really are different byte strings",
                !withAlif.equals(withoutAlif));

        byte[] salt = hex("30e564aa6cdb5bce56a8730e49bc2305");
        assertEquals("hash of «سعيد ابراهيم»",
                "9caf0b6a5e235d122c7c5dae87d76e5a0c068e3bfc3ae554e38ceb88c1c67de3",
                Admin.hash(withAlif, salt));
        assertEquals("hash of «سعيد ابرهيم» (what 2.4/2.5 shipped)",
                "a9c69af16eca59ff8f8d53a291919a6c7016571ee5a20eff5fffa52d5636f13a",
                Admin.hash(withoutAlif, salt));

        // and no Unicode-form surprise: composed and decomposed input normalise the same
        String nfc = java.text.Normalizer.normalize("سعيد ابراهيم", java.text.Normalizer.Form.NFC);
        String nfd = java.text.Normalizer.normalize("سعيد ابراهيم", java.text.Normalizer.Form.NFD);
        assertEquals(Admin.normalize(nfc), Admin.normalize(nfd));
    }

    @Test
    public void aDamagedPreferenceFileStillLetsTheDefaultIn() {
        c.getSharedPreferences("monabbeh_admin", Context.MODE_PRIVATE).edit()
                .putString("pw_salt", "not-base64!!")
                .putString("pw_hash", "abc")
                .commit();
        assertTrue("a broken saved password must not lock him out",
                Admin.check(c, "سعيد ابراهيم"));
    }

    @Test
    public void forgotPasswordEndsInAWorkingLogin() {
        Admin.setPassword(c, "منبه2026");
        Admin.lockSession();
        Admin.reset(c);
        assertTrue(Admin.check(c, "سعيد ابراهيم"));
        assertTrue(Admin.sessionUnlocked());
    }

    private static byte[] hex(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    @Test
    public void theLockIsOffUnlessHeTurnsItOn() {
        assertFalse("the section must open with no password by default", Admin.lockOn(c));
        Admin.setLockOn(c, true);
        assertTrue(Admin.lockOn(c));
        Admin.setLockOn(c, false);
        assertFalse(Admin.lockOn(c));
        assertTrue("switching it off unlocks straight away", Admin.sessionUnlocked());
    }
}
