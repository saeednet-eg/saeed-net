package com.saeed.monabbeh;

import android.content.Context;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.speech.tts.TextToSpeech;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * Spoken morning brief: the time first, then today's calendar events, then the
 * weather. The time is spoken as soon as the engine is ready, so a slow network
 * can never delay the first word, and a phone without an Arabic voice gets the
 * same brief as a notification instead of silence.
 */
public class Brief {
    private static final String[] HOURS = {Tr.t("الواحدة"), Tr.t("الثانية"), Tr.t("الثالثة"), Tr.t("الرابعة"), Tr.t("الخامسة"), Tr.t("السادسة"),
            Tr.t("السابعة"), Tr.t("الثامنة"), Tr.t("التاسعة"), Tr.t("العاشرة"), Tr.t("الحادية عشرة"), Tr.t("الثانية عشرة")};

    public static void speak(final Context ctx, final Alarm a) {
        final Context c = ctx.getApplicationContext();
        final Speaker sp = new Speaker(c);
        sp.say(clockText());
        new Thread(new Runnable() {
            @Override
            public void run() {
                String cal = calendarText(c);
                sp.say(cal);
                String wx = weatherText(c);
                sp.say(wx);
            }
        }).start();
    }

    private static String clockText() {
        Calendar now = Calendar.getInstance();
        int h = now.get(Calendar.HOUR_OF_DAY);
        int m = now.get(Calendar.MINUTE);
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        StringBuilder sb = new StringBuilder();
        sb.append(Tr.t("صباح الخير. الساعة الآن ")).append(HOURS[h12 - 1]);
        if (m > 0) sb.append(Tr.t(" و ")).append(m).append(Tr.t(" دقيقة"));
        sb.append(h < 12 ? Tr.t(" صباحًا. ") : Tr.t(" مساءً. "));
        return sb.toString();
    }

    private static String calendarText(Context c) {
        Cursor cur = null;
        try {
            long now = System.currentTimeMillis();
            long end = now + 24L * 60 * 60 * 1000;
            cur = c.getContentResolver().query(
                    CalendarContract.Instances.CONTENT_URI.buildUpon()
                            .appendPath(Long.toString(now))
                            .appendPath(Long.toString(end)).build(),
                    new String[]{CalendarContract.Instances.TITLE,
                            CalendarContract.Instances.BEGIN},
                    null, null, CalendarContract.Instances.BEGIN + " ASC");
            if (cur == null) return Tr.t("مش قادر أقرأ التقويم. ");
            StringBuilder sb = new StringBuilder();
            int n = 0;
            while (cur.moveToNext() && n < 3) {
                String title = cur.getString(0);
                long begin = cur.getLong(1);
                Calendar t = Calendar.getInstance();
                t.setTimeInMillis(begin);
                if (n == 0) sb.append(Tr.t("عندك النهاردة: "));
                else sb.append(Tr.t("، و"));
                sb.append(title).append(Tr.t(" الساعة ")).append(t.get(Calendar.HOUR_OF_DAY)).append(":")
                        .append(String.format(Locale.US, "%02d", t.get(Calendar.MINUTE)));
                n++;
            }
            if (n == 0) return Tr.t("مفيش أحداث في التقويم النهاردة. ");
            sb.append(". ");
            return sb.toString();
        } catch (SecurityException e) {
            return Tr.t("مش قادر أقرأ تقويمك لأن الإذن مش ممنوح. ");
        } catch (Exception e) {
            return Tr.t("مش قادر أقرأ التقويم دلوقتي. ");
        } finally {
            if (cur != null) {
                try {
                    cur.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static String weatherText(Context c) {
        Store s = new Store(c);
        HttpURLConnection conn = null;
        try {
            String url = "https://api.open-meteo.com/v1/forecast?latitude=" + s.lat()
                    + "&longitude=" + s.lon() + "&current=temperature_2m,weather_code&timezone=auto";
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3000);
            conn.setRequestMethod("GET");
            if (conn.getResponseCode() != 200) return Tr.t("معرفتش أجيب الطقس.");
            BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
            StringBuilder body = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) body.append(line);
            r.close();
            JSONObject o = new JSONObject(body.toString());
            JSONObject cur = o.getJSONObject("current");
            double temp = cur.getDouble("temperature_2m");
            int code = cur.optInt("weather_code", -1);
            return Tr.t("والجو في ") + s.city() + Tr.t(" دلوقتي ") + Math.round(temp) + Tr.t(" درجة، ") + describe(code) + ".";
        } catch (Exception e) {
            return "";
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String describe(int code) {
        if (code == 0) return Tr.t("صافي");
        if (code <= 2) return Tr.t("قليل السحاب");
        if (code == 3) return Tr.t("غايم");
        if (code == 45 || code == 48) return Tr.t("شبورة");
        if (code >= 51 && code <= 57) return Tr.t("رشاش خفيف");
        if (code >= 61 && code <= 67) return Tr.t("مطر");
        if (code >= 71 && code <= 77) return Tr.t("تلج");
        if (code >= 80 && code <= 82) return Tr.t("مطر متقطع");
        if (code >= 95) return Tr.t("رعد وبرق");
        return Tr.t("الجو متقلب");
    }

    /**
     * Holds the engine across the whole brief: lines that arrive before the
     * engine is ready are buffered and spoken in order once it is.
     */
    private static class Speaker {
        private final Context c;
        private final Handler main = new Handler(Looper.getMainLooper());
        private final List<String> pending = new ArrayList<String>();
        private TextToSpeech tts;
        private boolean ready;
        private boolean dead;
        private final Runnable shutdown = new Runnable() {
            @Override
            public void run() {
                try {
                    if (tts != null) {
                        tts.stop();
                        tts.shutdown();
                    }
                } catch (Exception ignored) {
                }
                tts = null;
                dead = true;
            }
        };

        Speaker(Context c) {
            this.c = c;
            tts = new TextToSpeech(c, new TextToSpeech.OnInitListener() {
                @Override
                public void onInit(int status) {
                    onReady(status);
                }
            });
        }

        void say(final String s) {
            if (s == null || s.trim().length() == 0) return;
            main.post(new Runnable() {
                @Override
                public void run() {
                    if (dead) return;
                    if (!ready) {
                        pending.add(s);
                        return;
                    }
                    speakNow(s);
                }
            });
        }

        private void onReady(int status) {
            if (status != TextToSpeech.SUCCESS) {
                fail();
                return;
            }
            int avail = tts.isLanguageAvailable(new Locale("ar"));
            if (avail == TextToSpeech.LANG_MISSING_DATA || avail == TextToSpeech.LANG_NOT_SUPPORTED) {
                int fb = tts.setLanguage(Locale.getDefault());
                if (fb == TextToSpeech.LANG_MISSING_DATA || fb == TextToSpeech.LANG_NOT_SUPPORTED) {
                    fail();
                    return;
                }
            } else {
                tts.setLanguage(new Locale("ar"));
            }
            ready = true;
            for (int i = 0; i < pending.size(); i++) speakNow(pending.get(i));
            pending.clear();
            main.removeCallbacks(shutdown);
            main.postDelayed(shutdown, 120 * 1000L);
        }

        private void speakNow(String s) {
            try {
                HashMap<String, String> params = new HashMap<String, String>();
                params.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "brief");
                tts.speak(s, TextToSpeech.QUEUE_ADD, params);
                main.removeCallbacks(shutdown);
                main.postDelayed(shutdown, 120 * 1000L);
            } catch (Exception e) {
                fail();
            }
        }

        /** No usable voice: hand the same brief to a notification instead. */
        private void fail() {
            if (dead) return;
            dead = true;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < pending.size(); i++) sb.append(pending.get(i));
            pending.clear();
            try {
                if (tts != null) tts.shutdown();
            } catch (Exception ignored) {
            }
            tts = null;
            if (sb.length() > 0) Notify.briefText(c, sb.toString());
        }
    }
}
