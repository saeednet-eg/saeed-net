package com.saeed.monabbeh;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Weather from Open-Meteo: free, no key, no account. The numbers are cached so
 * the screen still shows the last reading when there is no network.
 */
public class Weather {

    public static class Now {
        public boolean ok;
        public String error = "";
        public double temp;
        public double feels;
        public int code;
        public double max;
        public double min;
        public int rainChance;
        public long at;
        public String[] hours = new String[0];
        public double[] hourTemps = new double[0];
    }

    /** Arabic description for a WMO weather code. */
    static String describe(int code) {
        if (code == 0) return Tr.t("صحو");
        if (code <= 2) return Tr.t("شمس وغيوم خفيفة");
        if (code == 3) return Tr.t("غيوم");
        if (code <= 48) return Tr.t("شبورة");
        if (code <= 57) return Tr.t("رزّاز");
        if (code <= 67) return Tr.t("مطر");
        if (code <= 77) return Tr.t("تلج");
        if (code <= 82) return Tr.t("مطر متقطع");
        if (code <= 86) return Tr.t("تلج متقطع");
        return Tr.t("عاصفة رعدية");
    }

    static String url(double lat, double lon) {
        return "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                + "&current=temperature_2m,apparent_temperature,weather_code"
                + "&hourly=temperature_2m,precipitation_probability"
                + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                + "&timezone=auto&forecast_days=1";
    }

    public static Now fetch(double lat, double lon) {
        Now n = new Now();
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url(lat, lon)).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestMethod("GET");
            if (conn.getResponseCode() != 200) {
                n.error = Tr.t("خدمة الطقس مش بترد دلوقتي.");
                return n;
            }
            BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();
            return parse(sb.toString(), System.currentTimeMillis());
        } catch (java.net.UnknownHostException e) {
            n.error = Tr.t("مفيش إنترنت.");
            return n;
        } catch (Throwable t) {
            n.error = Tr.t("مش قادر أجيب الطقس دلوقتي.");
            return n;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    static Now parse(String body, long now) {
        Now n = new Now();
        try {
            JSONObject o = new JSONObject(body);
            JSONObject cur = o.getJSONObject("current");
            n.temp = cur.getDouble("temperature_2m");
            n.feels = cur.optDouble("apparent_temperature", n.temp);
            n.code = cur.optInt("weather_code", -1);
            JSONObject daily = o.optJSONObject("daily");
            if (daily != null) {
                n.max = daily.getJSONArray("temperature_2m_max").getDouble(0);
                n.min = daily.getJSONArray("temperature_2m_min").getDouble(0);
                JSONArray rain = daily.optJSONArray("precipitation_probability_max");
                if (rain != null) n.rainChance = rain.optInt(0, 0);
            }
            JSONObject hourly = o.optJSONObject("hourly");
            if (hourly != null) {
                JSONArray times = hourly.getJSONArray("time");
                JSONArray temps = hourly.getJSONArray("temperature_2m");
                java.util.List<String> hs = new java.util.ArrayList<>();
                java.util.List<Double> ts = new java.util.ArrayList<>();
                // start at the hour it is now, then every two hours
                String nowLabel = String.format(Locale.US, "%02d:00",
                        java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY));
                int start = 0;
                for (int i = 0; i < times.length(); i++) {
                    String t = times.getString(i);
                    if (t.length() >= 16 && t.substring(11).compareTo(nowLabel) >= 0) {
                        start = i;
                        break;
                    }
                }
                for (int i = start; i < times.length() && hs.size() < 6; i += 2) {
                    String t = times.getString(i);           // 2026-12-13T15:00
                    String hh = t.length() >= 16 ? t.substring(11, 16) : t;
                    hs.add(hh);
                    ts.add(temps.getDouble(i));
                }
                n.hours = hs.toArray(new String[0]);
                n.hourTemps = new double[ts.size()];
                for (int i = 0; i < ts.size(); i++) n.hourTemps[i] = ts.get(i);
            }
            n.at = now;
            n.ok = true;
        } catch (Throwable t) {
            n.error = Tr.t("رد الطقس مش مفهوم.");
        }
        return n;
    }

    public static String temp(double t) {
        return Math.round(t) + "°";
    }

    static String timeLabel(long at) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(at);
        return String.format(Locale.US, "%02d:%02d", c.get(java.util.Calendar.HOUR_OF_DAY),
                c.get(java.util.Calendar.MINUTE));
    }
}
