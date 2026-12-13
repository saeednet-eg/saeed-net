package com.saeed.monabbeh.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** How many adhkar were finished on one day (day = yyyyMMdd). */
@Entity(tableName = "adhkar_done")
public class AdhkarDoneRow {
    @PrimaryKey
    @NonNull
    public String day;
    public int done;
}
