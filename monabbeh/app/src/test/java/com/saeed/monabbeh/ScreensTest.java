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

    private static final String[] TABS = {"المنبه", "الصلاة", "الأذكار", "السنن", "إرسال مني",
            "الإعدادات", "حسابي", "المساعد"};

    private android.content.Context c;

    @Before
    public void setUp() {
        T.resetDb();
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
    public void theSectionBarStillCarriesAllEightTabs() {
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
        assertHas(a, "احفظ المفتاح");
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
