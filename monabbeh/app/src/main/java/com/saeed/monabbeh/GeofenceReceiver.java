package com.saeed.monabbeh;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;

import java.util.List;

/** Turns a geofence transition into the same ring the clock alarms use. */
public class GeofenceReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        GeofencingEvent ev = GeofencingEvent.fromIntent(intent);
        if (ev == null || ev.hasError()) return;
        List<Geofence> fences = ev.getTriggeringGeofences();
        if (fences == null) return;
        int transition = ev.getGeofenceTransition();
        Store st = new Store(c);
        for (Geofence g : fences) {
            long id;
            try {
                id = Long.parseLong(g.getRequestId());
            } catch (Throwable t) {
                continue;
            }
            Alarm a = st.find(id);
            if (a == null || !a.enabled || a.geoMode <= 0) continue;
            boolean wanted = a.geoMode == 2
                    ? transition == Geofence.GEOFENCE_TRANSITION_EXIT
                    : transition == Geofence.GEOFENCE_TRANSITION_ENTER;
            if (!wanted) continue;
            Intent svc = new Intent(c, RingService.class);
            svc.setAction(RingService.ACTION_START);
            svc.putExtra("id", id);
            try {
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(svc);
                else c.startService(svc);
            } catch (Throwable t) {
                RingService.postRingNotification(c, id);
            }
        }
    }
}
