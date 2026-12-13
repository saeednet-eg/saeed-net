package com.saeed.monabbeh;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingClient;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;

import java.util.ArrayList;
import java.util.List;

/**
 * Place alarms ride on the phone's geofencing service. Registration needs the
 * location permission, and reliable delivery while the app is closed also needs
 * "allow all the time"; without it the app says so instead of pretending.
 */
public class Geo {

    public static final String ACTION_GEO = "com.saeed.monabbeh.GEOFENCE";

    public static boolean hasLocation(Context c) {
        try {
            return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    || c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean hasBackground(Context c) {
        if (Build.VERSION.SDK_INT < 29) return true;
        try {
            return c.checkSelfPermission("android.permission.ACCESS_BACKGROUND_LOCATION")
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private static PendingIntent pi(Context c) {
        Intent i = new Intent(c, GeofenceReceiver.class);
        i.setAction(ACTION_GEO);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 7301, i, flags);
    }

    /** The system refuses a fence tighter than 100 m, so nothing smaller is ever asked for. */
    static int radiusFor(Alarm a) {
        return Math.max(100, a.geoRadius);
    }

    /** One fence per active place alarm, arrive or leave. */
    static List<Geofence> fencesFor(Store st) {
        boolean holiday = st.isHoliday();
        List<Geofence> fences = new ArrayList<Geofence>();
        for (Alarm a : st.alarms()) {
            if (a.geoMode <= 0 || !a.enabled || holiday) continue;
            int transition = a.geoMode == 2 ? Geofence.GEOFENCE_TRANSITION_EXIT
                    : Geofence.GEOFENCE_TRANSITION_ENTER;
            try {
                fences.add(new Geofence.Builder()
                        .setRequestId(String.valueOf(a.id))
                        .setCircularRegion(a.geoLat, a.geoLon, radiusFor(a))
                        .setExpirationDuration(Geofence.NEVER_EXPIRE)
                        .setTransitionTypes(transition)
                        .setNotificationResponsiveness(60000)
                        .build());
            } catch (Throwable ignored) {
            }
        }
        return fences;
    }

    /** Re-registers every place alarm. Safe to call on save, boot and open. */
    public static void syncAll(Context c) {
        if (!hasLocation(c)) return;
        Store st = new Store(c);
        List<Geofence> fences = fencesFor(st);
        GeofencingClient client = LocationServices.getGeofencingClient(c);
        try {
            client.removeGeofences(pi(c));
        } catch (Throwable ignored) {
        }
        if (fences.isEmpty()) return;
        GeofencingRequest req = new GeofencingRequest.Builder()
                .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
                .addGeofences(fences)
                .build();
        try {
            client.addGeofences(req, pi(c));
        } catch (Throwable ignored) {
        }
    }
}
