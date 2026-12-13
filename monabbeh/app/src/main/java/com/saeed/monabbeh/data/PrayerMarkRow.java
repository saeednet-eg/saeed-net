package com.saeed.monabbeh.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;

/** A prayer the user marked as prayed on one day (day = yyyyMMdd). */
@Entity(tableName = "prayer_marks", primaryKeys = {"day", "idx"})
public class PrayerMarkRow {
    @NonNull
    public String day;
    public int idx;
    public boolean marked;
}
