package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.google.android.gms.location.Geofence;
import com.saeed.monabbeh.data.AppDb;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** The bedtime arithmetic and the geofence request that place alarms build. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class, qualifiers = "ar-rEG-ldrtl-w360dp-h640dp-xhdpi")
public class BedtimeGeoTest {

    private android.content.Context c;

    @Before
    public void setUp() {
        T.resetDb();
        c = org.robolectric.RuntimeEnvironment.getApplication();
    }

    private static List<String> texts(Activity a) {
        List<String> out = new ArrayList<>();
        collect(a.getWindow().getDecorView(), out);
        return out;
    }

    private static void collect(View v, List<String> out) {
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            if (t != null) out.add(t.toString());
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), out);
        }
    }

    private static void set(Object o, String name, int value) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.setInt(o, value);
    }

    private static void call(Object o, String name) throws Exception {
        java.lang.reflect.Method m = o.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        m.invoke(o);
    }

    @Test
    public void theDialSetsTheWakeTimeAndTheCycleCardsFollowIt() throws Exception {
        BedtimeActivity a = Robolectric.buildActivity(BedtimeActivity.class).setup().get();
        call(a, "rebuild");
        java.util.Calendar now = java.util.Calendar.getInstance();
        int nowMin = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE);
        int wake = (nowMin + 450) % (24 * 60);
        String expect = Ui.fmt12(wake / 60, wake % 60);
        List<String> t = texts(a);
        assertTrue("the wake time should be the dial's (" + expect + "), saw " + t,
                t.toString().contains(expect));
        assertTrue("the screen must say this is arithmetic: " + t,
                t.toString().contains("مش قياس لنومك"));
    }

    @Test
    public void theReminderButtonNamesTheBedtimeItWouldSet() throws Exception {
        BedtimeActivity a = Robolectric.buildActivity(BedtimeActivity.class).setup().get();
        set(a, "wakeHour", 6);
        set(a, "wakeMinute", 30);
        call(a, "rebuild");
        boolean found = false;
        for (String s : texts(a)) if (s.contains("ظبّط تذكير قبل")) found = true;
        assertTrue("there should be a reminder button that names its time: " + texts(a), found);
    }

    @Test
    public void aFenceIsNeverTighterThanAHundredMetres() {
        Alarm a = new Alarm();
        a.geoRadius = 50;
        assertEquals(100, Geo.radiusFor(a));
        a.geoRadius = 200;
        assertEquals(200, Geo.radiusFor(a));
        a.geoRadius = 0;
        assertEquals(100, Geo.radiusFor(a));
    }

    @Test
    public void arrivingAndLeavingBecomeTheRightTransitions() {
        Store s = new Store(c);
        for (Alarm a : s.alarms()) s.delete(a.id);

        Alarm arrive = new Alarm();
        arrive.id = 601;
        arrive.geoMode = 1;
        arrive.enabled = true;
        arrive.geoLat = 30.1;
        arrive.geoLon = 31.3;
        arrive.geoRadius = 250;
        s.upsert(arrive);

        Alarm leave = new Alarm();
        leave.id = 602;
        leave.geoMode = 2;
        leave.enabled = true;
        leave.geoLat = 30.2;
        leave.geoLon = 31.4;
        leave.geoRadius = 300;
        s.upsert(leave);

        Alarm off = new Alarm();
        off.id = 603;
        off.geoMode = 0;
        off.enabled = true;
        s.upsert(off);

        Alarm disabled = new Alarm();
        disabled.id = 604;
        disabled.geoMode = 1;
        disabled.enabled = false;
        s.upsert(disabled);

        List<Geofence> fences = Geo.fencesFor(s);
        assertEquals("only the two live place alarms", 2, fences.size());
        boolean sawEnter = false, sawExit = false;
        for (Geofence f : fences) {
            if ("601".equals(f.getRequestId())) {
                assertEquals(Geofence.GEOFENCE_TRANSITION_ENTER, f.getTransitionTypes());
                sawEnter = true;
            }
            if ("602".equals(f.getRequestId())) {
                assertEquals(Geofence.GEOFENCE_TRANSITION_EXIT, f.getTransitionTypes());
                sawExit = true;
            }
        }
        assertTrue(sawEnter);
        assertTrue(sawExit);
        for (Alarm a : s.alarms()) s.delete(a.id);
    }

    @Test
    public void aHolidaySuspendsEveryPlaceAlarm() {
        Store s = new Store(c);
        for (Alarm a : s.alarms()) s.delete(a.id);
        Alarm a = new Alarm();
        a.id = 605;
        a.geoMode = 1;
        a.enabled = true;
        s.upsert(a);
        s.setHolidayUntil(System.currentTimeMillis() + 86400000L);
        assertTrue("nothing should be registered on a holiday", Geo.fencesFor(s).isEmpty());
        s.setHolidayUntil(0L);
        assertEquals(1, Geo.fencesFor(s).size());
        for (Alarm x : s.alarms()) s.delete(x.id);
    }
}
