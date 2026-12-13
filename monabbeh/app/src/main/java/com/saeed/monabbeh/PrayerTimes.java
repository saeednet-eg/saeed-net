package com.saeed.monabbeh;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Offline prayer time calculation (PrayTimes style astronomy: solar declination,
 * equation of time, hour angles). No network, no API key.
 */
public class PrayerTimes {
    public static final String[] METHODS = {
            "الهيئة المصرية العامة للمساحة",
            "رابطة العالم الإسلامي",
            "أم القرى - مكة المكرمة",
            "جامعة العلوم الإسلامية - كراتشي",
            "أمريكا الشمالية (ISNA)"
    };
    private static final double[] FAJR_ANGLE = {19.5, 18.0, 18.5, 18.0, 15.0};
    /** negative value = that many minutes after maghrib */
    private static final double[] ISHA_ANGLE = {17.5, 17.0, -90.0, 18.0, 15.0};

    public static final int FAJR = 0, SUNRISE = 1, DHUHR = 2, ASR = 3, MAGHRIB = 4, ISHA = 5;
    public static final String[] NAMES = {"الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"};

    /** Prayer name in the current language. */
    public static String name(int idx) { return Tr.t(NAMES[idx]); }

    /** Calculation method name in the current language. */
    public static String methodName(int idx) { return Tr.t(METHODS[idx]); }

    public static String[] methodNames() {
        String[] out = new String[METHODS.length];
        for (int i = 0; i < METHODS.length; i++) out[i] = Tr.t(METHODS[i]);
        return out;
    }

    private static double dsin(double d) { return Math.sin(Math.toRadians(d)); }

    private static double dcos(double d) { return Math.cos(Math.toRadians(d)); }

    private static double dtan(double d) { return Math.tan(Math.toRadians(d)); }

    private static double darcsin(double x) { return Math.toDegrees(Math.asin(x)); }

    private static double darccos(double x) { return Math.toDegrees(Math.acos(x)); }

    private static double darctan2(double y, double x) { return Math.toDegrees(Math.atan2(y, x)); }

    private static double fixAngle(double a) { return fix(a, 360.0); }

    private static double fixHour(double a) { return fix(a, 24.0); }

    private static double fix(double a, double b) {
        a = a - b * Math.floor(a / b);
        return a < 0 ? a + b : a;
    }

    private static double julian(int y, int m, int d) {
        if (m <= 2) {
            y -= 1;
            m += 12;
        }
        double a = Math.floor(y / 100.0);
        double b = 2 - a + Math.floor(a / 4.0);
        return Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + d + b - 1524.5;
    }

    private static double[] sunPosition(double jd) {
        double d = jd - 2451545.0;
        double g = fixAngle(357.529 + 0.98560028 * d);
        double q = fixAngle(280.459 + 0.98564736 * d);
        double l = fixAngle(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g));
        double e = 23.439 - 0.00000036 * d;
        double ra = fixHour(darctan2(dcos(e) * dsin(l), dcos(l)) / 15.0);
        double eqt = q / 15.0 - ra;
        double decl = darcsin(dsin(e) * dsin(l));
        return new double[]{decl, eqt};
    }

    private static double midDay(double jd) {
        return fixHour(12.0 - sunPosition(jd)[1]);
    }

    private static double angleTime(double angle, double jd, double lat, boolean beforeNoon) {
        double decl = sunPosition(jd)[0];
        double noon = midDay(jd);
        double cosArg = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat));
        if (cosArg > 1.0) cosArg = 1.0;
        if (cosArg < -1.0) cosArg = -1.0;
        double t = darccos(cosArg) / 15.0;
        return beforeNoon ? noon - t : noon + t;
    }

    private static double asrAngle(double lat, double jd) {
        double decl = sunPosition(jd)[0];
        double factor = 1.0; // Shafi'i / standard shadow factor
        double angle = -Math.toDegrees(Math.atan(1.0 / (factor + dtan(Math.abs(lat - decl)))));
        return angle;
    }

    /**
     * @param tzHours offset of the device timezone for that date, in hours
     * @return local clock hours for fajr, sunrise, dhuhr, asr, maghrib, isha
     */
    public static double[] compute(double lat, double lon, double tzHours, int y, int mo, int d, int method) {
        if (method < 0 || method >= METHODS.length) method = 0;
        double jd = julian(y, mo, d) - lon / (15.0 * 24.0);
        double noon = midDay(jd);
        double fajr = angleTime(FAJR_ANGLE[method], jd, lat, true);
        double sunrise = angleTime(0.833, jd, lat, true);
        double dhuhr = noon;
        double asr = angleTime(asrAngle(lat, jd), jd, lat, false);
        double maghrib = angleTime(0.833, jd, lat, false);
        double isha;
        if (ISHA_ANGLE[method] < 0) {
            isha = maghrib + (-ISHA_ANGLE[method]) / 60.0;
        } else {
            isha = angleTime(ISHA_ANGLE[method], jd, lat, false);
        }
        double shift = tzHours - lon / 15.0;
        double[] out = {fixHour(fajr + shift), fixHour(sunrise + shift), fixHour(dhuhr + shift),
                fixHour(asr + shift), fixHour(maghrib + shift), fixHour(isha + shift)};
        return out;
    }

    public static double tzHoursFor(Calendar day) {
        return TimeZone.getDefault().getOffset(day.getTimeInMillis()) / 3600000.0;
    }

    public static double[] today(double lat, double lon, int method) {
        Calendar c = Calendar.getInstance();
        return compute(lat, lon, tzHoursFor(c), c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1,
                c.get(Calendar.DAY_OF_MONTH), method);
    }

    public static String hhmm(double hours) {
        double total = hours * 60.0;
        long m = Math.round(total);
        long hh = (m / 60) % 24;
        long mm = m % 60;
        return String.format(Locale.US, "%02d:%02d", hh, mm);
    }

    /** 12 hour text for the UI */
    public static String hhmm12(double hours) {
        double total = hours * 60.0;
        long m = Math.round(total);
        int hh = (int) ((m / 60) % 24);
        int mm = (int) (m % 60);
        return Ui.fmt12(hh, mm);
    }
}
