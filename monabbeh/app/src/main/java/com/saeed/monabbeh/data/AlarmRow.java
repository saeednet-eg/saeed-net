package com.saeed.monabbeh.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** One alarm, as stored. */
@Entity(tableName = "alarms")
public class AlarmRow {
    @PrimaryKey
    public long id;
    public int hour;
    public int minute;
    public int repeatMask;
    public int window;
    public int challenge;
    @NonNull
    public String label = "";
    @NonNull
    public String sound = "";
    @NonNull
    public String voice = "";
    public boolean smart;
    public boolean brief;
    public boolean enabled;
    public long createdAt;
    /* phase 2 */
    public boolean gradual;
    public int gradualSeconds = 30;
    public boolean vibrate = true;
    public int snoozeMin = 10;
    public int snoozeMax = 3;
    public boolean backup;
    public int backupMin = 5;
    @NonNull
    public String category = "";
    /** a specific day at that time (millis at midnight), 0 = repeat as usual */
    public long date;
    /** 0 easy, 1 medium, 2 hard */
    public int difficulty;
    /* 2.2 */
    public int prayer;
    public int prayerOffsetMin;
    public boolean fajrMode;
    public int geoMode;
    public double geoLat;
    public double geoLon;
    public int geoRadius;
    @NonNull
    public String geoName = "";
}
