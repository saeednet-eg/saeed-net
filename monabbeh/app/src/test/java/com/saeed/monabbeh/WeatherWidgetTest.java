package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.TimeZone;

/** The weather parsing and the prayer widget's "next prayer". */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class)
public class WeatherWidgetTest {

    private Context c;

    @Before
    public void setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"));
        T.resetDb();
        c = RuntimeEnvironment.getApplication();
        new Store(c).setPlace("القاهرة", 30.0444, 31.2357);
    }

    private static final String SAMPLE = "{\"current\":{\"temperature_2m\":21.4,"
            + "\"apparent_temperature\":23.1,\"weather_code\":2},"
            + "\"daily\":{\"temperature_2m_max\":[26.2],\"temperature_2m_min\":[15.9],"
            + "\"precipitation_probability_max\":[10]},"
            + "\"hourly\":{\"time\":[\"2026-12-13T10:00\",\"2026-12-13T11:00\","
            + "\"2026-12-13T12:00\",\"2026-12-13T13:00\",\"2026-12-13T14:00\","
            + "\"2026-12-13T15:00\",\"2026-12-13T16:00\",\"2026-12-13T17:00\"],"
            + "\"temperature_2m\":[20.1,21.0,22.3,23.4,24.0,23.1,22.0,21.0],"
            + "\"precipitation_probability\":[0,0,5,5,10,10,10,5]}}";

    @Test
    public void theWeatherResponseIsReadCorrectly() {
        Weather.Now n = Weather.parse(SAMPLE, 1700000000000L);
        assertTrue(n.ok);
        assertEquals(21.4, n.temp, 0.01);
        assertEquals(23.1, n.feels, 0.01);
        assertEquals(26.2, n.max, 0.01);
        assertEquals(15.9, n.min, 0.01);
        assertEquals(10, n.rainChance);
        assertTrue("there should be a few hours", n.hours.length >= 3);
        assertTrue(n.hours[0].contains(":"));
        assertEquals(n.hours.length, n.hourTemps.length);
    }

    @Test
    public void aBrokenResponseIsAnErrorNotACrash() {
        Weather.Now n = Weather.parse("<html>nope</html>", 1L);
        assertTrue(!n.ok);
        assertTrue(n.error.length() > 0);
    }

    @Test
    public void weatherCodesBecomeArabicWords() {
        assertEquals("صحو", Weather.describe(0));
        assertEquals("غيوم", Weather.describe(3));
        assertEquals("مطر", Weather.describe(61));
        assertEquals("عاصفة رعدية", Weather.describe(95));
        assertTrue(Weather.describe(-1).length() > 0);
    }

    @Test
    public void theUrlIsTheFreeKeylessEndpoint() {
        String u = Weather.url(30.0444, 31.2357);
        assertTrue(u.startsWith("https://api.open-meteo.com/v1/forecast?"));
        assertTrue(u.contains("latitude=30.0444"));
        assertTrue("no api key anywhere", !u.contains("key"));
    }

    @Test
    public void theWidgetNamesTheComingPrayerWithItsTime() {
        String[] next = PrayerWidget.nextPrayer(c);
        assertNotNull(next);
        assertEquals(3, next.length);
        boolean known = false;
        for (String name : PrayerTimes.NAMES) if (name.equals(next[0])) known = true;
        assertTrue("should name a real prayer: " + next[0], known);
        assertTrue("should carry a clock time: " + next[1], next[1].matches("\\d{2}:\\d{2}"));
        assertEquals("القاهرة", next[2]);
    }

    @Test
    public void theWidgetNeverThrows() {
        new PrayerWidget().onReceive(c, new android.content.Intent(
                android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE));
        PrayerWidget.refresh(c);
        ClockWidget.refresh(c);
    }
}
