package com.saeed.monabbeh.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** Small key/value settings that do not deserve a column. */
@Entity(tableName = "settings")
public class SettingRow {
    @PrimaryKey
    @NonNull
    public String key;
    @NonNull
    public String value;
}
