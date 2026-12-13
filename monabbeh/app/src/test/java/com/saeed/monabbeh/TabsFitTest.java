package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The section bar is a scrolling row of pills now, so no Arabic label is ever
 * cut. Each pill must be wide enough for its own text at 360dp.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class,
        qualifiers = "ar-rEG-ldrtl-w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TabsFitTest {

    @Test
    public void everyTabFitsInsideItsOwnPill() {
        Activity a = Robolectric.buildActivity(PrayerActivity.class).setup().get();
        HorizontalScrollView sc = scrollOf(a.getWindow().getDecorView());
        assertNotNull("the section bar should be a scroller now", sc);
        LinearLayout bar = (LinearLayout) sc.getChildAt(0);
        assertNotNull(bar);

        int tabs = 0;
        for (int i = 0; i < bar.getChildCount(); i++) {
            View v = bar.getChildAt(i);
            if (!(v instanceof TextView)) continue;
            TextView t = (TextView) v;
            tabs++;
            t.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            assertNotNull("«" + t.getText() + "» has no text layout", t.getLayout());
            assertEquals("«" + t.getText() + "» was cut off", 0, t.getLayout().getEllipsisCount(0));
            float line = t.getLayout().getLineWidth(0);
            float room = t.getMeasuredWidth() - t.getPaddingLeft() - t.getPaddingRight();
            assertTrue("«" + t.getText() + "» needs " + Math.round(line) + "px but its pill has "
                    + Math.round(room) + "px", line <= room + 0.5f);
        }
        assertEquals("all seven sections should be in the bar", 7, tabs);
    }

    @Test
    public void theCurrentTabIsHighlighted() {
        PrayerActivity a = Robolectric.buildActivity(PrayerActivity.class).setup().get();
        HorizontalScrollView sc = scrollOf(a.getWindow().getDecorView());
        LinearLayout bar = (LinearLayout) sc.getChildAt(0);
        int bold = 0;
        boolean currentIsBold = false;
        for (int i = 0; i < bar.getChildCount(); i++) {
            if (!(bar.getChildAt(i) instanceof TextView)) continue;
            TextView t = (TextView) bar.getChildAt(i);
            if (t.getTypeface() != null && t.getTypeface().isBold()) {
                bold++;
                if ("الصلاة".contentEquals(t.getText())) currentIsBold = true;
            }
        }
        assertEquals("exactly one pill is the current one", 1, bold);
        assertTrue("the pill for this screen is the bold one", currentIsBold);
    }

    private static HorizontalScrollView scrollOf(View v) {
        if (v instanceof HorizontalScrollView) return (HorizontalScrollView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                HorizontalScrollView found = scrollOf(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }
}
