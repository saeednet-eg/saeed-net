package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Calendar;
import java.util.TimeZone;

/** The two reminder engines: morning/evening adhkar and the Qur'an nudge. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class)
public class RemindersTest {

    private Context c;

    @Before
    public void setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"));
        c = RuntimeEnvironment.getApplication();
    }

    @Test
    public void theAdhkarTimeIsAlwaysInTheNextTwentyFourHours() {
        long now = System.currentTimeMillis();
        long next = AdhkarScheduler.nextAt("05:30");
        assertTrue("should be in the future", next > now);
        assertTrue("should be within a day", next - now <= 24 * 3600000L + 1000);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(next);
        assertEquals(5, cal.get(Calendar.HOUR_OF_DAY));
        assertEquals(30, cal.get(Calendar.MINUTE));
        assertEquals(0, cal.get(Calendar.SECOND));
    }

    @Test
    public void aBrokenAdhkarTimeIsIgnoredInsteadOfCrashing() {
        assertEquals(-1, AdhkarScheduler.nextAt(""));
        assertEquals(-1, AdhkarScheduler.nextAt("abc"));
        assertEquals(-1, AdhkarScheduler.nextAt("05"));
    }

    @Test
    public void schedulingTheAdhkarNeverThrows() {
        AdhkarScheduler.scheduleAll(c);
    }

    @Test
    public void theQuietWindowWorksAcrossMidnight() {
        QuranReminder.setQuiet(c, 23, 7);
        assertTrue(QuranReminder.quiet(c, 23));
        assertTrue(QuranReminder.quiet(c, 0));
        assertTrue(QuranReminder.quiet(c, 6));
        assertFalse(QuranReminder.quiet(c, 7));
        assertFalse(QuranReminder.quiet(c, 12));
        assertFalse(QuranReminder.quiet(c, 22));
    }

    @Test
    public void anEmptyQuietWindowQuietsNothing() {
        QuranReminder.setQuiet(c, 0, 0);
        for (int h = 0; h < 24; h++) assertFalse(QuranReminder.quiet(c, h));
    }

    @Test
    public void theNextNudgeRespectsTheInterval() {
        QuranReminder.setQuiet(c, 0, 0);
        QuranReminder.setMode(c, "interval");
        QuranReminder.setIntervalHours(c, 3);
        long now = System.currentTimeMillis();
        long next = QuranReminder.nextFire(c, now);
        assertTrue(next > now);
        assertTrue("should be about three hours out, got " + (next - now) / 60000 + " min",
                next - now > 120 * 60000L && next - now < 240 * 60000L);
    }

    @Test
    public void theNextNudgeSkipsTheQuietHours() {
        QuranReminder.setMode(c, "interval");
        QuranReminder.setIntervalHours(c, 1);
        int from = 23, to = 7;
        QuranReminder.setQuiet(c, from, to);
        long now = System.currentTimeMillis();
        for (int i = 0; i < 5; i++) {
            long next = QuranReminder.nextFire(c, now);
            assertTrue(next > now);
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(next);
            assertFalse("fired inside the quiet window at " + cal.get(Calendar.HOUR_OF_DAY),
                    QuranReminder.quiet(c, cal.get(Calendar.HOUR_OF_DAY)));
            now = next;
        }
    }

    @Test
    public void theChosenHoursAreTheOnlyOnesUsedInCustomMode() {
        QuranReminder.setQuiet(c, 0, 0);
        QuranReminder.setMode(c, "custom");
        for (int h = 0; h < 24; h++) QuranReminder.setHourChosen(c, h, h == 14);
        long now = System.currentTimeMillis();
        long next = QuranReminder.nextFire(c, now);
        assertTrue(next > now);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(next);
        assertEquals("custom mode should pick the chosen hour", 14, cal.get(Calendar.HOUR_OF_DAY));
    }

    @Test
    public void noChosenHoursMeansNoNudgeAtAll() {
        QuranReminder.setMode(c, "custom");
        for (int h = 0; h < 24; h++) QuranReminder.setHourChosen(c, h, false);
        assertEquals(-1, QuranReminder.nextFire(c, System.currentTimeMillis()));
    }

    @Test
    public void versesAdvanceAndWrapWithoutRepeating() {
        QuranReminder.setMode(c, "interval");
        int n = QuranReminder.VERSES.length;
        int first = QuranReminder.nextVerseIndex(c);
        for (int i = 1; i < n; i++) {
            int next = QuranReminder.nextVerseIndex(c);
            assertEquals((first + i) % n, next);
        }
        assertEquals("after a full round it starts over", first, QuranReminder.nextVerseIndex(c));
    }
}
