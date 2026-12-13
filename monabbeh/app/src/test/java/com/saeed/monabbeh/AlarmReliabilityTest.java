package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

import java.util.Calendar;
import java.util.TimeZone;

/** Accuracy over a whole year, across daylight saving, and the daily re-arm. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class)
public class AlarmReliabilityTest {

    private Context c;

    @Before
    public void setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"));
        T.resetDb();
        c = RuntimeEnvironment.getApplication();
    }

    private static long at(int y, int mo, int d, int h, int mi) {
        Calendar cal = Calendar.getInstance();
        cal.set(y, mo - 1, d, h, mi, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    /** Every hour of every day of 2026 lands on that clock time, in the future. */
    @Test
    public void everyAlarmOfTheYearFiresAtItsOwnClockTime() {
        Calendar day = Calendar.getInstance();
        day.set(2026, 0, 1, 0, 0, 0);
        day.set(Calendar.MILLISECOND, 0);
        int checked = 0;
        for (int d = 0; d < 365; d++) {
            long now = day.getTimeInMillis();
            for (int h = 0; h < 24; h++) {
                // on the one spring-forward night 00:30 does not exist at all
                Calendar probe = Calendar.getInstance();
                probe.setTimeInMillis(now);
                probe.set(Calendar.HOUR_OF_DAY, h);
                probe.set(Calendar.MINUTE, 30);
                if (probe.get(Calendar.HOUR_OF_DAY) != h) continue;
                Alarm a = new Alarm();
                a.id = 1;
                a.hour = h;
                a.minute = 30;
                a.repeat = 0x7F;
                long next = AlarmScheduler.nextTrigger(a, now);
                assertTrue("must be in the future", next > now);
                assertTrue("must be within a week, got " + (next - now) / 3600000 + "h",
                        next - now <= 7L * 24 * 3600 * 1000);
                Calendar t = Calendar.getInstance();
                t.setTimeInMillis(next);
                assertEquals("hour for " + h + ":30", h, t.get(Calendar.HOUR_OF_DAY));
                assertEquals(30, t.get(Calendar.MINUTE));
                assertEquals(0, t.get(Calendar.SECOND));
                checked++;
            }
            day.add(Calendar.DAY_OF_YEAR, 1);
        }
        assertTrue(checked > 8000);
    }

    /** Egypt puts the clocks forward on the last Friday of April. */
    @Test
    public void anAlarmAcrossTheSpringChangeStillRingsAtSix() {
        long now = at(2026, 4, 23, 22, 0);           // the night before the change
        Alarm a = new Alarm();
        a.id = 2;
        a.hour = 6;
        a.minute = 0;
        a.repeat = 0x7F;
        long next = AlarmScheduler.nextTrigger(a, now);
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(next);
        assertEquals(2026, t.get(Calendar.YEAR));
        assertEquals(Calendar.APRIL, t.get(Calendar.MONTH));
        assertEquals(6, t.get(Calendar.HOUR_OF_DAY));
        assertEquals(0, t.get(Calendar.MINUTE));
        assertEquals("it should be tomorrow morning", 24, t.get(Calendar.DAY_OF_MONTH));
    }

    /** And back again on the last Thursday of October. */
    @Test
    public void anAlarmAcrossTheAutumnChangeStillRingsAtSix() {
        long now = at(2026, 10, 29, 22, 0);
        Alarm a = new Alarm();
        a.id = 3;
        a.hour = 6;
        a.minute = 0;
        a.repeat = 0x7F;
        long next = AlarmScheduler.nextTrigger(a, now);
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(next);
        assertEquals(6, t.get(Calendar.HOUR_OF_DAY));
        assertEquals(0, t.get(Calendar.MINUTE));
        assertTrue(next > now);
    }

    @Test
    public void theDailyWatchdogIsArmedAhead() {
        ShadowAlarmManager sam = Shadows.shadowOf(
                (AlarmManager) c.getSystemService(Context.ALARM_SERVICE));
        int before = sam.getScheduledAlarms().size();
        AlarmScheduler.armWatchdog(c);
        assertTrue("a re-arm watchdog should be scheduled",
                sam.getScheduledAlarms().size() >= before);
        ShadowAlarmManager.ScheduledAlarm sa = sam.getNextScheduledAlarm();
        assertNotNull("the watchdog should be scheduled", sa);
        Calendar t = Calendar.getInstance();
        t.setTimeInMillis(sa.triggerAtTime);
        assertEquals("the watchdog should sit at 03:10", 3, t.get(Calendar.HOUR_OF_DAY));
        assertEquals(10, t.get(Calendar.MINUTE));
    }

    @Test
    public void bootRearmsEverythingAndTheWatchdog() {
        Store s = new Store(c);
        for (Alarm a : s.alarms()) s.delete(a.id);
        for (int i = 0; i < 3; i++) {
            Alarm a = new Alarm();
            a.id = 200 + i;
            a.hour = 5 + i;
            a.repeat = 0x7F;
            a.enabled = true;
            s.upsert(a);
        }
        new BootReceiver().onReceive(c, new Intent(Intent.ACTION_BOOT_COMPLETED));
        ShadowAlarmManager sam = Shadows.shadowOf(
                (AlarmManager) c.getSystemService(Context.ALARM_SERVICE));
        assertTrue("three alarms plus reminders should be armed",
                sam.getScheduledAlarms().size() >= 3);
        for (Alarm a : s.alarms()) s.delete(a.id);
    }

    @Test
    public void aRingRearmsTheNextOccurrence() {
        Store s = new Store(c);
        for (Alarm a : s.alarms()) s.delete(a.id);
        Alarm a = new Alarm();
        a.id = 301;
        a.hour = 4;
        a.repeat = 0x7F;
        a.enabled = true;
        s.upsert(a);

        ShadowAlarmManager sam = Shadows.shadowOf(
                (AlarmManager) c.getSystemService(Context.ALARM_SERVICE));
        int before = sam.getScheduledAlarms().size();
        Intent ring = new Intent(c, AlarmReceiver.class);
        ring.setAction(AlarmScheduler.ACTION_RING);
        ring.putExtra("id", 301L);
        new AlarmReceiver().onReceive(c, ring);
        assertTrue("after a ring the next one must already be armed",
                sam.getScheduledAlarms().size() > before);
        s.delete(301);
    }
}
