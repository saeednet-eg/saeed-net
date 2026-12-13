package com.saeed.monabbeh;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns an Egyptian-Arabic sentence into an alarm: "صحّيني الساعة ستة ونص الصبح",
 * "منبه ٧:٣٠", "كل يوم خمسة الفجر", "بكرة تمانية بالليل". Pure logic, so every
 * phrase can be tested without a microphone.
 */
public class VoiceCommand {

    public boolean ok;
    public String error = "";
    public int hour = -1;
    public int minute;
    public int repeat;          // 0 = one time, 0x7F = every day
    public boolean tomorrow;
    public String heard = "";

    private static final String[][] WORDS = {
            // Egyptian and standard spellings, with the value they mean
            {"اتناشر", "12"}, {"اثناشر", "12"}, {"اطناشر", "12"}, {"اثنى عشر", "12"}, {"12", "12"},
            {"حداشر", "11"}, {"احداشر", "11"}, {"11", "11"},
            {"عشرة", "10"}, {"عشره", "10"}, {"10", "10"},
            {"تسعة", "9"}, {"تسعه", "9"}, {"9", "9"},
            {"تمانية", "8"}, {"ثمانية", "8"}, {"تمانيه", "8"}, {"8", "8"},
            {"سبعة", "7"}, {"سبعه", "7"}, {"7", "7"},
            {"ستة", "6"}, {"سته", "6"}, {"6", "6"},
            {"خمسة", "5"}, {"خمسه", "5"}, {"5", "5"},
            {"اربعة", "4"}, {"اربعه", "4"}, {"4", "4"},
            {"تلاتة", "3"}, {"ثلاثة", "3"}, {"تلاته", "3"}, {"3", "3"},
            {"اتنين", "2"}, {"اثنين", "2"}, {"2", "2"},
            {"واحد", "1"}, {"1", "1"},
    };

    private static final String[] DAY_NAMES = {"السبت", "الاحد", "الاتنين", "الثلاثاء",
            "الاربع", "الخميس", "الجمعة"};

    /** Folds the letters people type and speak differently, and drops diacritics. */
    static String normalize(String in) {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < in.length(); i++) {
            char ch = in.charAt(i);
            if (ch >= 0x0660 && ch <= 0x0669) {           // Arabic-Indic digits
                sb.append((char) ('0' + (ch - 0x0660)));
                continue;
            }
            if (ch >= 0x06F0 && ch <= 0x06F9) {           // Persian digits
                sb.append((char) ('0' + (ch - 0x06F0)));
                continue;
            }
            if (ch == '\u0640') continue;                 // tatweel
            if (ch >= 0x064B && ch <= 0x0652) continue;   // diacritics
            if (ch == '\u0623' || ch == '\u0625' || ch == '\u0622' || ch == '\u0671') ch = '\u0627';
            else if (ch == '\u0649') ch = '\u064A';
            else if (ch == '\u0629') ch = '\u0647';
            sb.append(ch);
        }
        return sb.toString();
    }

    public static VoiceCommand parse(String heard) {
        VoiceCommand v = new VoiceCommand();
        v.heard = heard == null ? "" : heard;
        String t = normalize(heard).toLowerCase(Locale.US);
        if (t.trim().length() == 0) {
            v.error = Tr.t("مسمعتش حاجة. جرّب تاني وأنا سامعك.");
            return v;
        }

        // an explicit clock time first: 7:30, 07.30, 6
        Matcher m = Pattern.compile("(\\d{1,2})\\s*[:.]\\s*(\\d{1,2})").matcher(t);
        if (m.find()) {
            v.hour = Integer.parseInt(m.group(1));
            v.minute = Integer.parseInt(m.group(2));
        } else {
            int at = -1;
            for (String[] w : WORDS) {
                int i = t.indexOf(w[0]);
                if (i >= 0) {
                    at = i;
                    v.hour = Integer.parseInt(w[1]);
                    break;
                }
            }
            if (at < 0) {
                v.error = Tr.t("مفهمتش الساعة. قول مثلاً: صحّيني الساعة ستة ونص الصبح.");
                return v;
            }
            v.minute = 0;
        }

        // minutes people say instead of numbers
        if (t.contains("ونص") || t.contains("والنص") || t.contains("و نص")) {
            v.minute = 30;
        } else if (t.contains("والربع") || t.contains("وربع") || t.contains("و ربع")) {
            v.minute = 15;
        } else if (t.contains("الا ربع") || t.contains("الا الربع")) {
            v.minute = 45;
            v.hour = v.hour - 1;
        } else if (t.contains("الا عشر") || t.contains("الا عشره")) {
            v.minute = 50;
            v.hour = v.hour - 1;
        } else if (t.contains("والعشر") || t.contains("و عشر")) {
            v.minute = 10;
        }

        boolean am = t.contains("الصبح") || t.contains("صبح") || t.contains("الفجر")
                || t.contains("فجر") || t.contains("am");
        boolean pm = t.contains("بعد الضهر") || t.contains("بعد الظهر") || t.contains("الضهر")
                || t.contains("الظهر") || t.contains("بالليل") || t.contains("الليل")
                || t.contains("العشا") || t.contains("العشاء") || t.contains("مسا")
                || t.contains("pm");

        if (v.hour > 12) {
            // already a 24-hour time
        } else if (pm && v.hour < 12) {
            v.hour += 12;
        } else if (am && v.hour == 12) {
            v.hour = 0;
        } else if (!am && !pm) {
            // no marker: morning hours stay, 12 is noon, 1-3 read as afternoon
            if (v.hour >= 1 && v.hour <= 3) v.hour += 12;
        }
        if (v.hour < 0) v.hour += 24;
        if (v.hour > 23 || v.minute > 59) {
            v.error = Tr.t("الوقت ده مش مظبوط. جرّب تقول الساعة تاني.");
            return v;
        }

        // repetition
        if (t.contains("كل يوم") || t.contains("يوميا")) {
            v.repeat = 0x7F;
        } else if (t.contains("ايام الشغل") || t.contains("الشغل") || t.contains("الاسبوع")) {
            v.repeat = Alarm.maskFor(1) | Alarm.maskFor(2) | Alarm.maskFor(3)
                    | Alarm.maskFor(4) | Alarm.maskFor(5);           // Sunday to Thursday
        } else {
            for (int i = 0; i < DAY_NAMES.length; i++) {
                if (t.contains(normalize(DAY_NAMES[i]))) {
                    v.repeat |= Alarm.maskFor(i);
                }
            }
        }
        if (v.repeat == 0 && t.contains("بكره")) v.tomorrow = true;
        if (v.repeat == 0 && t.contains("بكرة")) v.tomorrow = true;

        v.ok = true;
        return v;
    }

    /** When this would ring, for the confirmation line on screen. */
    public long when() {
        Alarm a = toAlarm();
        long now = System.currentTimeMillis();
        return AlarmScheduler.nextTrigger(a, now);
    }

    public Alarm toAlarm() {
        Alarm a = new Alarm();
        a.hour = hour;
        a.minute = minute;
        a.repeat = repeat;
        a.enabled = true;
        if (tomorrow && repeat == 0) {
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DAY_OF_YEAR, 1);
            c.set(Calendar.HOUR_OF_DAY, 0);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            a.date = c.getTimeInMillis();
        }
        return a;
    }

    /** What he reads back before saving. */
    public String summary() {
        if (!ok) return error;
        StringBuilder sb = new StringBuilder();
        sb.append(Ui.fmt12(hour, minute));
        if (repeat == 0x7F) sb.append(" · ").append(Tr.t("كل يوم"));
        else if (repeat != 0) {
            List<String> days = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                if ((repeat & Alarm.maskFor(i)) != 0) days.add(Alarm.dayName(i));
            }
            sb.append(" · ").append(android.text.TextUtils.join("، ", days));
        } else if (tomorrow) sb.append(" · ").append(Tr.t("بكرة"));
        return sb.toString();
    }
}
