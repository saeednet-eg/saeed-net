package com.saeed.monabbeh.data;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** One ring of one alarm. */
@Entity(tableName = "fires")
public class FireRow {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public long alarmId;
    public long at;
}
