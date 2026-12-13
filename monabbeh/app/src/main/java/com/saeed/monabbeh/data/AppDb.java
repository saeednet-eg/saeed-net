package com.saeed.monabbeh.data;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/**
 * The app's local store. The data is tiny, so main-thread queries are allowed:
 * every read is a handful of rows and every write is a single row.
 */
@Database(entities = {AlarmRow.class, PrayerMarkRow.class, AdhkarCountRow.class,
        AdhkarDoneRow.class, FireRow.class, ProfileRow.class, SettingRow.class},
        version = 4, exportSchema = true)
public abstract class AppDb extends RoomDatabase {
    private static volatile AppDb instance;

    /** Phase 2 columns. Written by hand so the alarms he already has survive. */
    public static final Migration M1_2 = new Migration(1, 2) {
        @Override
        public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE alarms ADD COLUMN gradual INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE alarms ADD COLUMN gradualSeconds INTEGER NOT NULL DEFAULT 30");
            db.execSQL("ALTER TABLE alarms ADD COLUMN vibrate INTEGER NOT NULL DEFAULT 1");
            db.execSQL("ALTER TABLE alarms ADD COLUMN snoozeMin INTEGER NOT NULL DEFAULT 10");
            db.execSQL("ALTER TABLE alarms ADD COLUMN snoozeMax INTEGER NOT NULL DEFAULT 3");
            db.execSQL("ALTER TABLE alarms ADD COLUMN backup INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE alarms ADD COLUMN backupMin INTEGER NOT NULL DEFAULT 5");
            db.execSQL("ALTER TABLE alarms ADD COLUMN category TEXT NOT NULL DEFAULT ''");
            db.execSQL("ALTER TABLE alarms ADD COLUMN date INTEGER NOT NULL DEFAULT 0");
        }
    };

    /** Phase 3: challenge difficulty per alarm. */
    public static final Migration M2_3 = new Migration(2, 3) {
        @Override
        public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE alarms ADD COLUMN difficulty INTEGER NOT NULL DEFAULT 1");
        }
    };

    /** 2.2: prayer-linked alarms, Fajr mode and place alarms. */
    public static final Migration M3_4 = new Migration(3, 4) {
        @Override
        public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE alarms ADD COLUMN prayer INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE alarms ADD COLUMN prayerOffsetMin INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE alarms ADD COLUMN fajrMode INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE alarms ADD COLUMN geoMode INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE alarms ADD COLUMN geoLat REAL NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE alarms ADD COLUMN geoLon REAL NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE alarms ADD COLUMN geoRadius INTEGER NOT NULL DEFAULT 200");
            db.execSQL("ALTER TABLE alarms ADD COLUMN geoName TEXT NOT NULL DEFAULT ''");
        }
    };

    public abstract AlarmDao alarms();

    public abstract StatsDao stats();

    public static AppDb get(Context c) {
        if (instance == null) {
            synchronized (AppDb.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(c.getApplicationContext(), AppDb.class, "monabbeh.db")
                            .allowMainThreadQueries()
                            .addMigrations(M1_2, M2_3, M3_4)
                            .build();
                }
            }
        }
        return instance;
    }
}
