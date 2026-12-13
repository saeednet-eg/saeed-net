package com.saeed.monabbeh.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface AlarmDao {
    @Query("SELECT * FROM alarms")
    List<AlarmRow> all();

    @Query("SELECT * FROM alarms WHERE id = :id")
    AlarmRow byId(long id);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(AlarmRow row);

    @Query("DELETE FROM alarms WHERE id = :id")
    void delete(long id);

    @Query("SELECT COUNT(*) FROM alarms")
    int count();
}
