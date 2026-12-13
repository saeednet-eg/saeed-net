package com.saeed.monabbeh.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Progress on one dhikr: key = yyyyMMdd_section_item. */
@Entity(tableName = "adhkar_counts")
public class AdhkarCountRow {
    @PrimaryKey
    @NonNull
    public String key;
    public int count;
}
