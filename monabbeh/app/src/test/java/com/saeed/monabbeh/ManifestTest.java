package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * Every component the app starts has to be in the manifest, and nothing may be
 * in the manifest that has no class. This is the bug that shipped twice.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class)
public class ManifestTest {

    private static final Class<?>[] ACTIVITIES = {
            MainActivity.class, OnboardingActivity.class, EditAlarmActivity.class,
            PrayerActivity.class, AdhkarActivity.class, ProfileActivity.class, SettingsActivity.class,
            RingActivity.class, AssistantActivity.class, SunanActivity.class,
            SendMeActivity.class, BedtimeActivity.class,
            QuranVerseActivity.class, VoiceActivity.class, SleepStatsActivity.class,
            WeatherActivity.class};

    private static final Class<?>[] SERVICES = {RingService.class, SmartWakeService.class};

    private static final Class<?>[] RECEIVERS = {QuranReceiver.class, ClockWidget.class,
            PrayerWidget.class,
            GeofenceReceiver.class, AlarmReceiver.class, PrayerReceiver.class, BootReceiver.class,
            AdhkarReceiver.class, SunanReceiver.class, SendMeReceiver.class};

    private Context ctx() {
        return RuntimeEnvironment.getApplication();
    }

    private ComponentName cn(Class<?> c) {
        return new ComponentName(ctx().getPackageName(), c.getName());
    }

    @Test
    public void everyActivityIsDeclared() throws Exception {
        PackageManager pm = ctx().getPackageManager();
        for (Class<?> c : ACTIVITIES) {
            ActivityInfo ai = pm.getActivityInfo(cn(c), 0);
            assertNotNull("missing from the manifest: " + c.getSimpleName(), ai);
        }
    }

    @Test
    public void everyServiceIsDeclared() throws Exception {
        PackageManager pm = ctx().getPackageManager();
        for (Class<?> c : SERVICES) {
            ServiceInfo si = pm.getServiceInfo(cn(c), 0);
            assertNotNull("missing from the manifest: " + c.getSimpleName(), si);
        }
    }

    @Test
    public void everyReceiverIsDeclared() throws Exception {
        PackageManager pm = ctx().getPackageManager();
        for (Class<?> c : RECEIVERS) {
            ActivityInfo ri = pm.getReceiverInfo(cn(c), 0);
            assertNotNull("missing from the manifest: " + c.getSimpleName(), ri);
        }
    }

    /** A component declared in the manifest whose class does not exist crashes on delivery. */
    @Test
    public void everyDeclaredComponentHasAClass() throws Exception {
        PackageInfo pi = ctx().getPackageManager()
                .getPackageInfo(ctx().getPackageName(), PackageManager.GET_ACTIVITIES
                        | PackageManager.GET_RECEIVERS | PackageManager.GET_SERVICES);
        List<String> names = new ArrayList<>();
        if (pi.activities != null) for (ActivityInfo a : pi.activities) names.add(a.name);
        if (pi.receivers != null) for (ActivityInfo a : pi.receivers) names.add(a.name);
        if (pi.services != null) for (ServiceInfo s : pi.services) names.add(s.name);
        assertTrue("no components found at all", names.size() > 10);
        for (String n : names) {
            Class.forName(n); // throws if the declared class is not there
        }
    }

    @Test
    public void onlyTheLauncherIsExported() throws Exception {
        PackageManager pm = ctx().getPackageManager();
        assertEquals(true, pm.getActivityInfo(cn(MainActivity.class), 0).exported);
        for (Class<?> c : ACTIVITIES) {
            if (c == MainActivity.class) continue;
            assertEquals("should not be exported: " + c.getSimpleName(), false,
                    pm.getActivityInfo(cn(c), 0).exported);
        }
        for (Class<?> c : SERVICES) {
            assertEquals("should not be exported: " + c.getSimpleName(), false,
                    pm.getServiceInfo(cn(c), 0).exported);
        }
        // the widget host and the system are the only ones that may reach in
        assertEquals(true, pm.getReceiverInfo(cn(ClockWidget.class), 0).exported);
        assertEquals(true, pm.getReceiverInfo(cn(PrayerWidget.class), 0).exported);
        assertEquals(true, pm.getReceiverInfo(cn(BootReceiver.class), 0).exported);
        for (Class<?> c : RECEIVERS) {
            if (c == ClockWidget.class || c == BootReceiver.class || c == PrayerWidget.class) continue;
            assertEquals("should not be exported: " + c.getSimpleName(), false,
                    pm.getReceiverInfo(cn(c), 0).exported);
        }
    }

    @Test
    public void theAiTabNeedsNoNewPermissions() throws Exception {
        String[] req = ctx().getPackageManager()
                .getPackageInfo(ctx().getPackageName(), PackageManager.GET_PERMISSIONS).requestedPermissions;
        assertNotNull(req);
        List<String> list = new ArrayList<>();
        for (String p : req) list.add(p);
        assertTrue("the assistant needs the internet", list.contains("android.permission.INTERNET"));
        assertTrue("access network state is needed to tell offline apart",
                list.contains("android.permission.ACCESS_NETWORK_STATE"));
        // nothing that would let the assistant read his files, contacts or messages
        for (String p : list) {
            assertTrue("unexpected permission: " + p,
                    !p.contains("CONTACTS") && !p.contains("READ_SMS") && !p.contains("CALL_LOG")
                            && !p.contains("MANAGE_EXTERNAL_STORAGE")
                            && !p.contains("READ_EXTERNAL_STORAGE"));
        }
    }
}
