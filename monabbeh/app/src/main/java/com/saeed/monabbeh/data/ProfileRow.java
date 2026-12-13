package com.saeed.monabbeh.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** The single profile row: his name and place. */
@Entity(tableName = "profile")
public class ProfileRow {
    @PrimaryKey
    public int id = 1;
    @NonNull
    public String name = "";
    @NonNull
    public String city = "مطوبس، كفر الشيخ";
    public double lat = 31.28;
    public double lon = 30.52;
}
