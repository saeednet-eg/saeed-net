package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import com.saeed.monabbeh.data.AppDb;
import com.saeed.monabbeh.data.AlarmRow;
import com.saeed.monabbeh.data.ProfileRow;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;

/**
 * A database written by the first version of the app, opened by the current one.
 * The exported schema of version 1 is the real thing, not a copy, so this fails
 * the moment a migration stops matching its entity.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class)
public class DbMigrationTest {

    private Context c;

    @Before
    public void setUp() {
        T.resetDb();
        c = RuntimeEnvironment.getApplication();
    }

    private static String resource(String path) throws Exception {
        InputStream in = DbMigrationTest.class.getClassLoader().getResourceAsStream(path);
        assertNotNull("schema not on the test classpath: " + path, in);
        StringBuilder sb = new StringBuilder();
        BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String line;
        while ((line = br.readLine()) != null) sb.append(line).append('\n');
        br.close();
        return sb.toString();
    }

    /** Writes a version-1 database exactly as the first release left it. */
    private void writeVersionOne(File f) throws Exception {
        JSONObject db = new JSONObject(resource("com.saeed.monabbeh.data.AppDb/1.json"))
                .getJSONObject("database");
        JSONArray entities = db.getJSONArray("entities");
        SQLiteDatabase raw = SQLiteDatabase.openOrCreateDatabase(f, null);
        for (int i = 0; i < entities.length(); i++) {
            JSONObject e = entities.getJSONObject(i);
            raw.execSQL(e.getString("createSql").replace("${TABLE_NAME}", e.getString("tableName")));
        }
        raw.execSQL("INSERT INTO alarms (id, hour, minute, repeatMask, window, challenge, label,"
                + " sound, voice, smart, brief, enabled, createdAt) VALUES"
                + " (1, 6, 30, 127, 0, 0, 'الفجر', 'adhan', '', 0, 0, 1, 1700000000000)");
        raw.execSQL("INSERT INTO alarms (id, hour, minute, repeatMask, window, challenge, label,"
                + " sound, voice, smart, brief, enabled, createdAt) VALUES"
                + " (2, 21, 0, 0, 0, 0, '', 'tone_soft', '', 0, 0, 1, 1700000000000)");
        raw.execSQL("INSERT INTO profile (id, name, city, lat, lon)"
                + " VALUES (1, 'سعيد', 'القاهرة', 30.0444, 31.2357)");
        raw.execSQL("INSERT INTO settings (`key`, value) VALUES ('method', '0')");
        raw.setVersion(1);
        raw.close();
    }

    @Test
    public void aVersionOneDatabaseOpensAndKeepsHisAlarms() throws Exception {
        File f = c.getDatabasePath("monabbeh.db");
        File dir = f.getParentFile();
        if (dir != null && !dir.exists()) assertTrue(dir.mkdirs() || dir.exists());
        if (f.exists()) assertTrue(f.delete());
        writeVersionOne(f);

        AppDb db = AppDb.get(c);
        assertEquals("both old alarms should survive", 2, db.alarms().count());

        AlarmRow first = db.alarms().byId(1);
        assertNotNull(first);
        assertEquals(6, first.hour);
        assertEquals(30, first.minute);
        assertEquals(127, first.repeatMask);
        assertEquals("الفجر", first.label);
        // the columns added in 2.2/2.3 have to arrive with usable defaults
        assertEquals("a place alarm must not appear out of nowhere", 0, first.geoMode);
        assertEquals("the default radius", 200, first.geoRadius);
        assertEquals("", first.geoName);
        assertEquals("a prayer link must not appear out of nowhere", 0, first.prayer);
        assertEquals("difficulty default", 1, first.difficulty);
        assertTrue("alarms from the old version are on", first.enabled);

        ProfileRow p = db.stats().profile();
        assertNotNull(p);
        assertEquals("سعيد", p.name);
        assertEquals(30.0444, p.lat, 0.0001);
        assertEquals("0", db.stats().setting("method"));
    }

    @Test
    public void theSchemaChainEndsWhereTheEntitiesAre() throws Exception {
        // every column the migrations add must exist in the exported version 4
        JSONObject v4 = new JSONObject(resource("com.saeed.monabbeh.data.AppDb/4.json"))
                .getJSONObject("database");
        JSONArray entities = v4.getJSONArray("entities");
        boolean sawAlarms = false;
        for (int i = 0; i < entities.length(); i++) {
            JSONObject e = entities.getJSONObject(i);
            if (!"alarms".equals(e.getString("tableName"))) continue;
            sawAlarms = true;
            String sql = e.getString("createSql");
            for (String col : new String[]{"gradual", "gradualSeconds", "vibrate", "snoozeMin",
                    "snoozeMax", "backup", "backupMin", "category", "date", "difficulty",
                    "prayer", "prayerOffsetMin", "fajrMode", "geoMode", "geoLat", "geoLon",
                    "geoRadius", "geoName"}) {
                assertTrue("missing from the current schema: " + col, sql.contains("`" + col + "`"));
            }
        }
        assertTrue(sawAlarms);
    }
}
