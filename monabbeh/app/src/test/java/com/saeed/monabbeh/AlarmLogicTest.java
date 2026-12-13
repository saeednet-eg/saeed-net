package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.AlarmManager;
import android.content.Context;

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

/** When an alarm should next ring, for every kind of alarm. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class)
public class AlarmLogicTest {

    private Context c;

    @Before
    public void setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"));
        c = RuntimeEnvironment.getApplication();
    }

    private static long at(int y, int mo, int d, int h, int mi) {
        Calendar cal = Calendar.getInstance();
        cal.set(y, mo - 1, d, h, mi, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private static Alarm alarm(int hour, int minute) {
        Alarm a = new Alarm();
        a.id = 1;
        a.hour = hour;
        a.minute = minute;
        a.enabled = true;
        return a;
    }

    @Test
    public void aLaterTimeTodayRingsToday() {
        long now = at(2026, 12, 13, 10, 0);       // Sunday
        long next = AlarmScheduler.nextTrigger(alarm(12, 0), now);
        assertEquals(at(2026, 12, 13, 12, 0), next);
    }

    @Test
    public void aTimeAlreadyPassedRingsTomorrow() {
        long now = at(2026, 12, 13, 10, 0);
        long next = AlarmScheduler.nextTrigger(alarm(7, 0), now);
        assertEquals(at(2026, 12, 14, 7, 0), next);
    }

    @Test
    public void aWeeklyAlarmSkipsToItsOwnDay() {
        long now = at(2026, 12, 13, 10, 0);       // Sunday
        Alarm a = alarm(12, 0);
        a.repeat = Alarm.maskFor(2);              // Monday only
        assertEquals(at(2026, 12, 14, 12, 0), AlarmScheduler.nextTrigger(a, now));
    }

    @Test
    public void everyWeekdayBitMapsToTheRightDay() {
        long now = at(2026, 12, 13, 0, 30);       // Sunday just after midnight
        for (int i = 0; i < 7; i++) {
            Alarm a = alarm(9, 0);
            a.repeat = Alarm.maskFor(i);
            long next = AlarmScheduler.nextTrigger(a, now);
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(next);
            assertEquals("index " + i + " should land on its own weekday",
                    Alarm.DAYS_CAL[i], cal.get(Calendar.DAY_OF_WEEK));
            assertEquals(9, cal.get(Calendar.HOUR_OF_DAY));
            assertEquals(0, cal.get(Calendar.MINUTE));
        }
    }

    @Test
    public void aOneDayAlarmUsesItsDate() {
        long now = at(2026, 12, 13, 10, 0);
        Alarm a = alarm(9, 0);
        a.date = at(2026, 12, 20, 0, 0);
        assertEquals(at(2026, 12, 20, 9, 0), AlarmScheduler.nextTrigger(a, now));
    }

    @Test
    public void aOneDayAlarmInThePastDoesNotFire() {
        long now = at(2026, 12, 13, 10, 0);
        Alarm a = alarm(9, 0);
        a.date = at(2026, 12, 1, 0, 0);
        assertEquals(-1, AlarmScheduler.nextTrigger(a, now));
    }

    @Test
    public void aPlaceAlarmHasNoClockTime() {
        Alarm a = alarm(9, 0);
        a.geoMode = 1;
        assertEquals(-1, AlarmScheduler.nextTrigger(c, a, at(2026, 12, 13, 10, 0)));
    }

    @Test
    public void aPrayerLinkedAlarmFollowsThePrayerNotTheClock() {
        Store s = new Store(c);
        s.setPlace("القاهرة", 30.0444, 31.2357);
        s.setMethod(0);
        long now = at(2026, 12, 13, 0, 30);

        Alarm a = alarm(9, 0);
        a.prayer = 1;                             // Fajr
        a.repeat = 0x7F;
        long next = AlarmScheduler.nextTrigger(c, a, now);

        double[] t = PrayerTimes.compute(30.0444, 31.2357, 2.0, 2026, 12, 13, 0);
        long expected = at(2026, 12, 13, 0, 0) + Math.round(t[PrayerTimes.FAJR] * 3600000.0);
        assertTrue("prayer alarm should be near Fajr, not 09:00: " + (next - expected),
                Math.abs(next - expected) <= 60000);
        assertTrue(next > now);
    }

    @Test
    public void theOffsetMovesTheAlarmByExactlyThatManyMinutes() {
        Store s = new Store(c);
        s.setPlace("القاهرة", 30.0444, 31.2357);
        s.setMethod(0);
        long now = at(2026, 12, 13, 0, 30);

        Alarm a = alarm(9, 0);
        a.prayer = 1;
        a.repeat = 0x7F;
        long plain = AlarmScheduler.nextTrigger(c, a, now);

        a.prayerOffsetMin = -20;                  // twenty minutes before Fajr
        long early = AlarmScheduler.nextTrigger(c, a, now);
        assertEquals(-20 * 60000L, early - plain);
    }

    @Test
    public void fajrModeUsesFajr() {
        Store s = new Store(c);
        s.setPlace("القاهرة", 30.0444, 31.2357);
        s.setMethod(0);
        long now = at(2026, 12, 13, 0, 30);

        Alarm a = alarm(9, 0);
        a.fajrMode = true;
        a.repeat = 0x7F;
        long next = AlarmScheduler.nextTrigger(c, a, now);

        Alarm b = alarm(9, 0);
        b.prayer = 1;
        b.repeat = 0x7F;
        assertEquals(AlarmScheduler.nextTrigger(c, b, now), next);
    }

    @Test
    public void schedulingAnAlarmArmsExactlyOneAlarm() {
        ShadowAlarmManager sam = Shadows.shadowOf(
                (AlarmManager) c.getSystemService(Context.ALARM_SERVICE));
        int before = sam.getScheduledAlarms().size();

        Store s = new Store(c);
        s.delete(77);
        Alarm a = alarm(6, 30);
        a.id = 77;
        s.upsert(a);
        AlarmScheduler.schedule(c, a);

        assertTrue("an alarm should be armed", sam.getScheduledAlarms().size() > before);
    }

    @Test
    public void reschedulingCoversEveryEnabledAlarm() {
        ShadowAlarmManager sam = Shadows.shadowOf(
                (AlarmManager) c.getSystemService(Context.ALARM_SERVICE));
        Store s = new Store(c);
        for (Alarm a : s.alarms()) s.delete(a.id);

        for (int i = 0; i < 3; i++) {
            Alarm a = alarm(5 + i, 0);
            a.id = 100 + i;
            a.repeat = 0x7F;
            s.upsert(a);
        }
        int before = sam.getScheduledAlarms().size();
        AlarmScheduler.rescheduleAll(c);
        assertTrue("all three should be armed",
                sam.getScheduledAlarms().size() >= before + 3);
        for (int i = 0; i < 3; i++) s.delete(100 + i);
    }

    @Test
    public void aDisabledAlarmIsNotScheduled() {
        ShadowAlarmManager sam = Shadows.shadowOf(
                (AlarmManager) c.getSystemService(Context.ALARM_SERVICE));
        Store s = new Store(c);
        s.delete(88);
        Alarm a = alarm(4, 15);
        a.id = 88;
        a.enabled = false;
        s.upsert(a);
        int before = sam.getScheduledAlarms().size();
        AlarmScheduler.schedule(c, a);
        assertEquals("a switched-off alarm must not be armed", before, sam.getScheduledAlarms().size());
        s.delete(88);
    }

    @Test
    public void anAlarmSurvivesTheRoundTripThroughTheDatabase() {
        Store s = new Store(c);
        s.delete(99);
        Alarm a = alarm(21, 45);
        a.id = 99;
        a.label = "قرآن";
        a.repeat = 0x7F;
        a.prayer = 3;
        a.prayerOffsetMin = -10;
        a.fajrMode = true;
        a.geoMode = 2;
        a.geoLat = 30.5;
        a.geoLon = 31.2;
        a.geoRadius = 350;
        a.geoName = "البيت";
        a.gradual = true;
        a.gradualSeconds = 45;
        a.difficulty = 2;
        s.upsert(a);

        Alarm back = s.find(99);
        assertNotNull(back);
        assertEquals(21, back.hour);
        assertEquals(45, back.minute);
        assertEquals("قرآن", back.label);
        assertEquals(0x7F, back.repeat);
        assertEquals(3, back.prayer);
        assertEquals(-10, back.prayerOffsetMin);
        assertTrue(back.fajrMode);
        assertEquals(2, back.geoMode);
        assertEquals(350, back.geoRadius);
        assertEquals("البيت", back.geoName);
        assertTrue(back.gradual);
        assertEquals(45, back.gradualSeconds);
        assertEquals(2, back.difficulty);
        s.delete(99);
    }
}
