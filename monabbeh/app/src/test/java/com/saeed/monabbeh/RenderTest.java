package com.saeed.monabbeh;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ScrollView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Renders the real screens with the real fonts to PNGs: 360x740, night, Arabic,
 * RTL. A screen that cannot be drawn fails the test.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class,
        qualifiers = "ar-rEG-ldrtl-w360dp-h740dp-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderTest {

    private Context c;

    @Before
    public void setUp() {
        T.resetDb();
        c = RuntimeEnvironment.getApplication();
        seed();
    }

    /** A few alarms, so the list is not an empty state in the pictures. */
    private void seed() {
        Store s = new Store(c);
        for (Alarm a : s.alarms()) s.delete(a.id);
        s.setPlace("القاهرة", 30.0444, 31.2357);
        s.setMethod(0);

        Alarm a = new Alarm();
        a.id = 1;
        a.hour = 5;
        a.minute = 15;
        a.label = "الفجر";
        a.repeat = 0x7F;
        a.enabled = true;
        a.prayer = 1;
        a.challenge = 1;
        s.upsert(a);

        Alarm b = new Alarm();
        b.id = 2;
        b.hour = 8;
        b.minute = 0;
        b.label = "الشغل";
        b.repeat = 0x3E;
        b.enabled = true;
        b.challenge = 3;
        s.upsert(b);

        Alarm d = new Alarm();
        d.id = 3;
        d.hour = 13;
        d.minute = 30;
        d.label = "";
        d.repeat = 0;
        d.date = System.currentTimeMillis() + 86400000L;
        d.enabled = false;
        s.upsert(d);
    }

    private static void png(Bitmap bmp, String name) throws Exception {
        File out = new File("/downloads/shot-" + name + ".png");
        FileOutputStream fos = new FileOutputStream(out);
        bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
        fos.close();
    }

    private int w(Activity a) {
        return Math.round(360 * a.getResources().getDisplayMetrics().density);
    }

    private int h(Activity a) {
        return Math.round(740 * a.getResources().getDisplayMetrics().density);
    }

    private void shoot(Activity a, String name) throws Exception {
        View v = a.getWindow().getDecorView();
        int w = w(a), h = h(a);
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(bmp));
        png(bmp, name);
    }

    /** Renders a scrolling screen at its full height, so nothing is cut off. */
    private void shootFull(Activity a, String name) throws Exception {
        View decor = a.getWindow().getDecorView();
        ScrollView sc = findScroll(decor);
        View content = sc != null ? sc.getChildAt(0) : decor;
        int w = w(a);
        content.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = Math.max(h(a), content.getMeasuredHeight());
        content.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(Ui.BG);
        content.draw(canvas);
        png(bmp, name);
    }

    private static ScrollView findScroll(View v) {
        if (v instanceof ScrollView) return (ScrollView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                ScrollView s = findScroll(g.getChildAt(i));
                if (s != null) return s;
            }
        }
        return null;
    }

    @Test
    public void home() throws Exception {
        shoot(Robolectric.buildActivity(MainActivity.class).setup().get(), "home");
    }

    @Test
    public void alarmsList() throws Exception {
        // the same screen, rendered down to the end of the list
        shootFull(Robolectric.buildActivity(MainActivity.class).setup().get(), "alarms");
    }

    @Test
    public void alarmEditor() throws Exception {
        // the first screen already carries "إزاي بيحدد الوقت": ساعة محددة / مرتبط بصلاة / وضع الفجر
        shoot(Robolectric.buildActivity(EditAlarmActivity.class).setup().get(), "alarm-editor");
    }

    @Test
    public void prayer() throws Exception {
        shoot(Robolectric.buildActivity(PrayerActivity.class).setup().get(), "prayer");
    }

    @Test
    public void adhkar() throws Exception {
        shoot(Robolectric.buildActivity(AdhkarActivity.class).setup().get(), "adhkar");
    }

    @Test
    public void bedtime() throws Exception {
        shoot(Robolectric.buildActivity(BedtimeActivity.class).setup().get(), "bedtime");
    }

    @Test
    public void settings() throws Exception {
        shoot(Robolectric.buildActivity(SettingsActivity.class).setup().get(), "settings");
    }

    @Test
    public void profile() throws Exception {
        shoot(Robolectric.buildActivity(ProfileActivity.class).setup().get(), "profile");
    }

    @Test
    public void sunan() throws Exception {
        shootFull(Robolectric.buildActivity(SunanActivity.class).setup().get(), "sunan");
    }

    @Test
    public void sendMe() throws Exception {
        SendMe.Item it = new SendMe.Item();
        it.text = "اللَّهُمَّ صَلِّ وَسَلِّمْ عَلَى نَبِيِّنَا مُحَمَّدٍ ﷺ";
        it.hh = 8;
        it.mm = 0;
        it.repeat = SendMe.DAILY;
        it.on = true;
        SendMe.upsert(c, it);
        SendMe.Item once = new SendMe.Item();
        once.text = "أذكار المساء";
        once.hh = 18;
        once.mm = 30;
        once.repeat = SendMe.WEEKLY;
        once.dow = java.util.Calendar.FRIDAY;
        once.on = false;
        SendMe.upsert(c, once);
        shootFull(Robolectric.buildActivity(SendMeActivity.class).setup().get(), "sendme");
    }

    @Test
    public void voice() throws Exception {
        shoot(Robolectric.buildActivity(VoiceActivity.class).setup().get(), "voice");
    }

    @Test
    public void sleepStats() throws Exception {
        shoot(Robolectric.buildActivity(SleepStatsActivity.class).setup().get(), "sleep-stats");
    }

    @Test
    public void weather() throws Exception {
        shoot(Robolectric.buildActivity(WeatherActivity.class).setup().get(), "weather");
    }

    @Test
    public void assistant() throws Exception {
        JSONArray arr = new JSONArray();
        arr.put(new JSONObject().put("r", "u").put("t", "صحّيني بكرة الساعة 6 ونص"));
        arr.put(new JSONObject().put("r", "a")
                .put("t", "تمام، ظبّطت لك منبه 6:30 الصبح. تحب أحطه كل يوم ولا بكرة بس؟"));
        c.getSharedPreferences("monabbeh_chat", Context.MODE_PRIVATE).edit()
                .putString("history", arr.toString()).commit();
        shoot(Robolectric.buildActivity(AssistantActivity.class).setup().get(), "assistant");
    }
}
