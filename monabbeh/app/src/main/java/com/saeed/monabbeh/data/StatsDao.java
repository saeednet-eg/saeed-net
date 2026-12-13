package com.saeed.monabbeh.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface StatsDao {
    @Query("SELECT * FROM prayer_marks WHERE day = :day AND idx = :idx")
    PrayerMarkRow mark(String day, int idx);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putMark(PrayerMarkRow row);

    @Query("SELECT COUNT(*) FROM prayer_marks WHERE day = :day AND marked = 1")
    int prayedCount(String day);

    @Query("SELECT count FROM adhkar_counts WHERE key = :key")
    Integer adhkarCount(String key);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putAdhkarCount(AdhkarCountRow row);

    @Query("SELECT done FROM adhkar_done WHERE day = :day")
    Integer adhkarDone(String day);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putAdhkarDone(AdhkarDoneRow row);

    @Insert
    void addFire(FireRow row);

    @Query("SELECT COUNT(*) FROM fires WHERE alarmId = :alarmId")
    int fireCount(long alarmId);

    @Query("SELECT COUNT(*) FROM fires")
    int fireTotal();

    @Query("SELECT at FROM fires")
    List<Long> fireTimes();

    @Query("SELECT * FROM fires ORDER BY at DESC LIMIT 500")
    List<FireRow> allFires();

    @Query("SELECT * FROM adhkar_done")
    List<AdhkarDoneRow> allDone();

    @Query("SELECT day FROM prayer_marks WHERE marked = 1 GROUP BY day HAVING COUNT(*) >= 5 ORDER BY day DESC")
    List<String> perfectDays();

    @Query("SELECT * FROM profile WHERE id = 1")
    ProfileRow profile();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putProfile(ProfileRow row);

    @Query("SELECT value FROM settings WHERE key = :key")
    String setting(String key);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putSetting(SettingRow row);

    @Query("SELECT * FROM settings")
    List<SettingRow> allSettings();
}
