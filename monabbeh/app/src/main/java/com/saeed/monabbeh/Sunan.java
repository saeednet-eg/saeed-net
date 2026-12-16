package com.saeed.monabbeh;

/**
 * The sunan this section is about: the rawatib around every fard, and the daily
 * sunan he can tick off. Indexes follow {@link PrayerTimes} (sunrise has none).
 */
public class Sunan {

    public static final String[] BEFORE = {
            "ركعتان قبل الفرض",
            "",
            "أربع ركعات قبل الفرض",
            "أربع ركعات قبل الفرض (غير مؤكدة)",
            "",
            ""
    };

    public static final String[] AFTER = {
            "",
            "",
            "ركعتان بعد الفرض (وأربع أفضل)",
            "",
            "ركعتان بعد الفرض",
            "ركعتان بعد الفرض، ثم الوتر"
    };

    /** A short line of فضل, only where the narration is well known. */
    public static final String[] FADL = {
            "«ركعتا الفجر خير من الدنيا وما فيها» — رواه مسلم",
            "",
            "",
            "",
            "",
            "الوتر آخره بعد العشاء، وهو سنة مؤكدة"
    };

    /** The reminder text for one prayer, for the notification after it. */
    public static String reminder(int idx) {
        if (idx < 0 || idx >= BEFORE.length) return "";
        StringBuilder sb = new StringBuilder();
        if (BEFORE[idx].length() > 0) sb.append(BEFORE[idx]);
        if (AFTER[idx].length() > 0) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(AFTER[idx]);
        }
        if (FADL[idx].length() > 0) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(FADL[idx]);
        }
        return sb.toString();
    }

    /** The twelve rak'ah of the day, as the reminder card says it. */
    public static final String TWELVE = "«من صلى اثنتي عشرة ركعة في يومه وليلته بُني له بيت في الجنة» — رواه مسلم";

    /** The daily sunan list, plain lines with a short note each. */
    public static final String[][] DAILY = {
            {"الوتر قبل النوم", "آخره بعد صلاة العشاء، ولو ركعة واحدة"},
            {"أذكار الصباح والمساء", "في قسم الأذكار بعدّادها"},
            {"الصلاة على النبي ﷺ", "أكثِر منها يوم الجمعة وليلتها"},
            {"صلاة الضحى", "من بعد شروق الشمس إلى قبيل الظهر"},
            {"سورة الكهف يوم الجمعة", "تُقرأ يوم الجمعة"},
            {"صيام الاثنين والخميس", "إن لم يكن هناك عذر"},
            {"السواك", "عند كل وضوء وصلاة"}
    };
}
