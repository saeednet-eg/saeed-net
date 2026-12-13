package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The prayer maths against an independent source: Aladhan (api.aladhan.com) with
 * the same Egyptian method (19.5 / 17.5), Cairo 30.0444, 31.2357.
 */
public class PrayerTimesTest {

    private static final double LAT = 30.0444, LON = 31.2357;

    /** {y, mo, d, tzHours, fajr, sunrise, dhuhr, asr, maghrib, isha} in local minutes. */
    private static final double[][] REFERENCE = {
            // api.aladhan.com/v1/timings/15-06-2026?method=5  (Egypt is UTC+3 in June)
            {2026, 6, 15, 3, 4 * 60 + 8, 5 * 60 + 53, 12 * 60 + 56, 16 * 60 + 31, 19 * 60 + 58, 21 * 60 + 31},
            // 13-12-2026 (UTC+2)
            {2026, 12, 13, 2, 5 * 60 + 9, 6 * 60 + 42, 11 * 60 + 49, 14 * 60 + 38, 16 * 60 + 56, 18 * 60 + 19},
            // 01-01-2026 (UTC+2)
            {2026, 1, 1, 2, 5 * 60 + 19, 6 * 60 + 51, 11 * 60 + 59, 14 * 60 + 47, 17 * 60 + 6, 18 * 60 + 29},
    };

    private static int minutes(double hours) {
        return (int) Math.round(hours * 60.0);
    }

    @Test
    public void matchesTheEgyptianAuthorityWithinTwoMinutes() {
        for (double[] row : REFERENCE) {
            double[] t = PrayerTimes.compute(LAT, LON, row[3], (int) row[0], (int) row[1], (int) row[2], 0);
            String day = (int) row[0] + "-" + (int) row[1] + "-" + (int) row[2];
            for (int i = 0; i < 6; i++) {
                int want = (int) row[4 + i];
                int got = minutes(t[i]);
                assertTrue(day + " prayer " + i + ": got " + got + " want " + want,
                        Math.abs(got - want) <= 2);
            }
        }
    }

    @Test
    public void theTimesAreInOrderAllYear() {
        for (int month = 1; month <= 12; month++) {
            double[] t = PrayerTimes.compute(LAT, LON, 2.0, 2026, month, 15, 0);
            assertTrue("fajr before sunrise, month " + month, t[0] < t[1]);
            assertTrue("sunrise before dhuhr, month " + month, t[1] < t[2]);
            assertTrue("dhuhr before asr, month " + month, t[2] < t[3]);
            assertTrue("asr before maghrib, month " + month, t[3] < t[4]);
            assertTrue("maghrib before isha, month " + month, t[4] < t[5]);
            for (double h : t) assertTrue("hour out of range: " + h, h >= 0 && h < 24);
        }
    }

    @Test
    public void everyMethodGivesUsableTimes() {
        for (int m = 0; m < PrayerTimes.METHODS.length; m++) {
            double[] t = PrayerTimes.compute(LAT, LON, 2.0, 2026, 3, 1, m);
            assertTrue("fajr before sunrise for method " + m, t[0] < t[1]);
            assertTrue("maghrib before isha for method " + m, t[4] < t[5]);
        }
    }

    @Test
    public void aBadMethodFallsBackInsteadOfCrashing() {
        double[] t = PrayerTimes.compute(LAT, LON, 2.0, 2026, 3, 1, 99);
        assertTrue(t[0] < t[1]);
        assertTrue(t[4] < t[5]);
    }

    @Test
    public void aFarNorthCityDoesNotProduceGarbage() {
        // Tromsø in June: the sun never sets, so the angle never reaches the horizon
        double[] t = PrayerTimes.compute(69.65, 18.96, 2.0, 2026, 6, 21, 0);
        for (double h : t) assertTrue("hour out of range: " + h, h >= 0 && h < 24);
    }

    @Test
    public void hhmmFormatsTheClock() {
        assertEquals("05:09", PrayerTimes.hhmm(5 + 9 / 60.0));
        assertEquals("00:00", PrayerTimes.hhmm(0));
        assertEquals("23:59", PrayerTimes.hhmm(23 + 59 / 60.0));
        assertEquals("04:08", PrayerTimes.hhmm(4 + 8 / 60.0));
    }
}
