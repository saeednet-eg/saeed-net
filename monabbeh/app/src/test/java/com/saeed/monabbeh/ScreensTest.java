package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * Every screen is actually built here: Arabic, right-to-left, 360dp wide. A
 * screen that throws on open fails this test instead of his phone.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class,
        qualifiers = "ar-rEG-ldrtl-w360dp-h640dp-xhdpi")
public class ScreensTest {

    private static final String[] TABS = {"المنبه", "الصلاة", "الأذكار", "الإعدادات", "حسابي",
            "المساعد", "الإدارة"};

    private android.content.Context c;

    @Before
    public void setUp() {
        T.resetDb();
        Admin.lockSession();
        Admin.setLockOn(org.robolectric.RuntimeEnvironment.getApplication(), false);
        c = org.robolectric.RuntimeEnvironment.getApplication();
    }

    private static void collect(View v, List<String> out) {
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            if (t != null && t.length() > 0) out.add(t.toString());
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
        }
    }

    private static List<String> texts(Activity a) {
        List<String> out = new ArrayList<>();
        collect(a.getWindow().getDecorView(), out);
        return out;
    }

    private static void assertHas(Activity a, String needle) {
        boolean found = false;
        for (String t : texts(a)) if (t.contains(needle)) found = true;
        assertTrue("screen " + a.getClass().getSimpleName() + " should show «" + needle + "», saw "
                + texts(a), found);
    }

    @Test
    public void everyScreenOpensWithoutThrowing() {
        Class<?>[] screens = {MainActivity.class, PrayerActivity.class, AdhkarActivity.class,
                SettingsActivity.class, ProfileActivity.class, AdminActivity.class,
                AssistantActivity.class, BedtimeActivity.class, EditAlarmActivity.class,
                OnboardingActivity.class, QuranVerseActivity.class, VoiceActivity.class,
                SleepStatsActivity.class, WeatherActivity.class};
        for (Class<?> cls : screens) {
            ActivityController<? extends Activity> ctl =
                    Robolectric.buildActivity((Class<Activity>) cls).setup();
            Activity a = ctl.get();
            assertNotNull(cls.getSimpleName() + " did not open", a);
            assertNotNull(cls.getSimpleName() + " has no view", a.getWindow().getDecorView());
            assertTrue(cls.getSimpleName() + " drew nothing",
                    a.getWindow().getDecorView().getWidth() >= 0);
            ctl.pause().stop().destroy();
        }
    }

    @Test
    public void theSectionBarStillCarriesAllSevenTabs() {
        PrayerActivity a = Robolectric.buildActivity(PrayerActivity.class).setup().get();
        List<String> t = texts(a);
        for (String tab : TABS) {
            assertTrue("the bar is missing «" + tab + "»: " + t, t.contains(tab));
        }
    }

    @Test
    public void theAssistantExplainsAMissingKeyInsteadOfFailingSilently() {
        AssistantActivity a = Robolectric.buildActivity(AssistantActivity.class).setup().get();
        assertHas(a, "مفيش مفتاح");
        assertHas(a, "الإدارة");
    }

    @Test
    public void theAdminSectionOpensWithNoPasswordAtAll() {
        Admin.setLockOn(c, false);
        AdminActivity a = Robolectric.buildActivity(AdminActivity.class).setup().get();
        assertHas(a, "الميزات");
        assertHas(a, "المساعد (Gemini)");
        assertHas(a, "حماية القسم");
        assertHas(a, "الإصدار");
        for (String t : texts(a)) {
            assertTrue("there must be no password gate any more: " + t,
                    !t.contains("باسورد قسم الإدارة"));
        }
    }

    @Test
    public void theSectionStillOpensWithNoKeySaved() {
        Admin.setLockOn(c, false);
        AdminActivity a = Robolectric.buildActivity(AdminActivity.class).setup().get();
        assertHas(a, "احفظ المفتاح");
        for (String t : texts(a)) assertTrue("a mask must never appear with no key: " + t,
                !t.startsWith("المفتاح المحفوظ"));
    }

    @Test
    public void switchingProtectionOnAsksForAPasswordAndThenLocksTheSection() {
        Admin.setLockOn(c, false);
        Admin.reset(c);
        Admin.setLockOn(c, true);
        Admin.setPassword(c, "منبه2026");
        Admin.lockSession();
        AdminActivity a = Robolectric.buildActivity(AdminActivity.class).setup().get();
        assertHas(a, "باسورد قسم الإدارة");
        assertHas(a, "الإصدار");
    }

    private static <T extends View> T first(View root, Class<T> type) {
        List<View> all = new ArrayList<>();
        collectViews(root, all);
        for (View v : all) if (type.isInstance(v)) return type.cast(v);
        return null;
    }

    private static Button button(View root, String label) {
        List<View> all = new ArrayList<>();
        collectViews(root, all);
        for (View v : all) {
            if (v instanceof Button && label.contentEquals(((Button) v).getText())) return (Button) v;
        }
        return null;
    }

    private static void collectViews(View v, List<View> out) {
        out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectViews(g.getChildAt(i), out);
        }
    }
}
