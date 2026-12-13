package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowNotificationManager;

import java.io.File;
import java.util.TimeZone;

/** The widget line, the place alarms' permission gate, the sounds list, and a real broadcast. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class)
public class WidgetGeoTest {

    private Context c;

    @Before
    public void setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"));
        T.resetDb();
        c = RuntimeEnvironment.getApplication();
        ShadowApplication sa = Shadows.shadowOf((android.app.Application) c);
        sa.grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }

    @Test
    public void theWidgetSaysThereIsNoAlarmWhenThereIsNone() {
        Store s = new Store(c);
        for (Alarm a : s.alarms()) s.delete(a.id);
        String text = ClockWidget.nextText(c);
        assertNotNull(text);
        assertTrue(text, text.contains("مفيش منبه"));
    }

    @Test
    public void theWidgetShowsTheNextAlarmAndItsTimeLeft() {
        Store s = new Store(c);
        for (Alarm a : s.alarms()) s.delete(a.id);
        Alarm a = new Alarm();
        a.id = 501;
        a.hour = 23;
        a.minute = 59;
        a.repeat = 0x7F;
        a.enabled = true;
        s.upsert(a);

        String text = ClockWidget.nextText(c);
        assertTrue("should name the coming alarm: " + text, text.contains("المنبه الجاي"));
        assertTrue("should say how far away it is: " + text, text.contains("بعد"));
        s.delete(501);
    }

    @Test
    public void aSwitchedOffAlarmNeverAppearsInTheWidget() {
        Store s = new Store(c);
        for (Alarm a : s.alarms()) s.delete(a.id);
        Alarm a = new Alarm();
        a.id = 502;
        a.hour = 5;
        a.minute = 0;
        a.repeat = 0x7F;
        a.enabled = false;
        s.upsert(a);
        assertTrue(ClockWidget.nextText(c).contains("مفيش منبه"));
        s.delete(502);
    }

    @Test
    public void refreshingTheWidgetNeverThrows() {
        ClockWidget.refresh(c);
        new ClockWidget().onReceive(c, new Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE));
    }

    @Test
    public void placeAlarmsDoNothingWithoutTheLocationPermission() {
        assertFalse("no permission was granted", Geo.hasLocation(c));
        assertFalse(Geo.hasBackground(c));
        Geo.syncAll(c); // must return quietly, not throw
    }

    @Test
    public void theLocationPermissionIsReadFromTheSystem() {
        Shadows.shadowOf((android.app.Application) c)
                .grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION);
        assertTrue(Geo.hasLocation(c));
        assertFalse("all-the-time is a separate grant", Geo.hasBackground(c));
    }

    @Test
    public void theSoundsFolderStartsEmptyAndLabelsStick() throws Exception {
        File dir = Admin.soundsDir(c);
        assertNotNull(dir);
        int before = Admin.userSounds(c).size();
        File f = new File(dir, "test-tone.m4a");
        assertTrue(f.createNewFile() || f.exists());
        assertEquals(before + 1, Admin.userSounds(c).size());
        Admin.setLabel(c, f, "أذان المسجد");
        assertEquals("أذان المسجد", Admin.label(c, f));
        assertTrue(f.delete());
    }

    @Test
    public void theMorningAdhkarPostsANotification() {
        ShadowNotificationManager nm = Shadows.shadowOf(
                (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE));
        int before = nm.size();
        // Robolectric does not deliver an explicit broadcast to a manifest receiver, so the
        // receiver is called the way the alarm manager would call it.
        new AdhkarReceiver().onReceive(c, new Intent(c, AdhkarReceiver.class)
                .setAction(AdhkarScheduler.ACTION_AM));
        assertEquals(before + 1, nm.size());
    }

    @Test
    public void theEveningAdhkarIsItsOwnNotification() {
        ShadowNotificationManager nm = Shadows.shadowOf(
                (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE));
        int before = nm.size();
        new AdhkarReceiver().onReceive(c, new Intent(c, AdhkarReceiver.class)
                .setAction(AdhkarScheduler.ACTION_PM));
        assertEquals(before + 1, nm.size());
    }

    @Test
    public void theQuranBroadcastDoesNotCrashWithoutAVerse() {
        c.sendBroadcast(new Intent(c, QuranReceiver.class).setAction(QuranReminder.ACTION_FIRE));
    }
}
