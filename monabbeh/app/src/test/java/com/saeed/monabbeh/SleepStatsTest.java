package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.saeed.monabbeh.data.FireRow;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/** The sleep numbers, computed from recorded rings only. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class)
public class SleepStatsTest {

    private static long at(int daysAgo, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, -daysAgo);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, minute);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private static FireRow fire(long alarmId, long when) {
        FireRow f = new FireRow();
        f.alarmId = alarmId;
        f.at = when;
        return f;
    }

    @Test
    public void nothingRecordedMeansNoInventedNumbers() {
        SleepStats s = SleepStats.compute(new ArrayList<FireRow>(), System.currentTimeMillis());
        assertEquals(0, s.daysWithData);
        assertEquals(-1, s.avgWakeMin);
        assertEquals(-1, s.spreadMin);
    }

    @Test
    public void sevenRingsAtTheSameTimeGiveThatTimeAndZeroSpread() {
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"));
        List<FireRow> fires = new ArrayList<>();
        for (int d = 0; d < 7; d++) fires.add(fire(1, at(d, 6, 30)));
        SleepStats s = SleepStats.compute(fires, System.currentTimeMillis());
        assertEquals(7, s.daysWithData);
        assertEquals(7, s.totalRings);
        assertEquals(6 * 60 + 30, s.avgWakeMin);
        assertEquals(0, s.spreadMin);
        for (int i = 0; i < 7; i++) assertEquals(6 * 60 + 30, s.last7[i]);
    }

    @Test
    public void aWakingTimeAroundMidnightAveragesToMidnightNotNoon() {
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"));
        List<FireRow> fires = new ArrayList<>();
        fires.add(fire(1, at(0, 23, 50)));
        fires.add(fire(1, at(1, 0, 10)));
        SleepStats s = SleepStats.compute(fires, System.currentTimeMillis());
        assertEquals(2, s.daysWithData);
        int near = Math.min(Math.abs(s.avgWakeMin - 0), Math.abs(s.avgWakeMin - 1440));
        assertTrue("mean should be around midnight, was " + s.avgWakeMin, near <= 15);
    }

    @Test
    public void theEarliestRingOfTheDayIsTheWakingTime() {
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"));
        List<FireRow> fires = new ArrayList<>();
        fires.add(fire(1, at(1, 7, 10)));
        fires.add(fire(2, at(1, 5, 45)));
        SleepStats s = SleepStats.compute(fires, System.currentTimeMillis());
        assertEquals(1, s.daysWithData);
        assertEquals(5 * 60 + 45, s.avgWakeMin);
    }

    @Test
    public void aRingFifteenMinutesLateIsCountedAsLate() {
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"));
        Alarm a = new Alarm();
        a.id = 1;
        a.hour = 6;
        a.minute = 30;
        List<Alarm> alarms = new ArrayList<>();
        alarms.add(a);

        List<FireRow> onTime = new ArrayList<>();
        onTime.add(fire(1, at(1, 6, 35)));
        assertEquals(0, SleepStats.countLate(onTime, alarms, System.currentTimeMillis()));

        List<FireRow> late = new ArrayList<>();
        late.add(fire(1, at(1, 7, 0)));
        assertEquals(1, SleepStats.countLate(late, alarms, System.currentTimeMillis()));
    }
}
