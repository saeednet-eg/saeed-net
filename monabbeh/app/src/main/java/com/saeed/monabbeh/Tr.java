package com.saeed.monabbeh;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;

/**
 * Two languages without rewriting the whole UI into layouts: every Arabic
 * string in the app is passed through {@link #t(String)}, which returns the
 * English text when the app is set to English and the original Arabic when
 * there is no translation yet. Qur'an and du'a texts are deliberately left in
 * Arabic in both languages.
 */
public class Tr {
    public static final String AR = "ar";
    public static final String EN = "en";

    private static String lang = AR;
    private static final HashMap<String, String> EN_MAP = new HashMap<String, String>();

    public static void init(Context c) {
        SharedPreferences sp = c.getSharedPreferences("monabbeh", Context.MODE_PRIVATE);
        lang = sp.getString("lang", AR);
    }

    public static void set(Context c, String code) {
        lang = EN.equals(code) ? EN : AR;
        c.getSharedPreferences("monabbeh", Context.MODE_PRIVATE).edit().putString("lang", lang).apply();
    }

    public static boolean rtl() {
        return !EN.equals(lang);
    }

    public static String lang() {
        return lang;
    }

    public static String t(String ar) {
        if (ar == null || rtl()) return ar;
        String en = EN_MAP.get(ar);
        return en == null ? ar : en;
    }

    private static void put(String ar, String en) {
        EN_MAP.put(ar, en);
    }

    static {
        /* ---- sections ---- */
        put("المنبه", "Alarm");
        put("الصلاة", "Prayer");
        put("الأذكار", "Adhkar");
        put("الإعدادات", "Settings");
        put("حسابي", "My account");
        put("المنبهات", "Alarms");

        /* ---- common words ---- */
        put("احفظ", "Save");
        put("احفظ الاسم", "Save name");
        put("احفظ التعديلات", "Save changes");
        put("إلغاء", "Cancel");
        put("احذف", "Delete");
        put("احذف المنبه", "Delete alarm");
        put("إيقاف", "Stop");
        put("إيقاف المنبه", "Stop alarm");
        put("تم", "Done");
        put("تمام", "OK");
        put("تحقق", "Check");
        put("ابدأ", "Start");
        put("بعدين", "Later");
        put("تغيير", "Change");
        put("مفعّل ✔", "On ✔");
        put("مش مفعّل", "Off");
        put("بدون", "Off");
        put("مرة واحدة", "Once");
        put("كل يوم", "Every day");
        put("أيام محددة", "Chosen days");
        put("فاتح", "Light");
        put("غامق", "Dark");
        put("حسب النظام", "Follow system");

        /* ---- alarm list ---- */
        put("+ منبه", "+ Alarm");
        put("منبه جديد", "New alarm");
        put("تعديل المنبه", "Edit alarm");
        put("أضف المنبه", "Add alarm");
        put("مفيش منبه شغال", "No alarm on");
        put("المنبه الجاي ", "Next alarm ");
        put("بعد ", "in ");
        put("مارنّش", "Never rang");
        put("رنّ ", "Rang ");
        put("مرة", "times");
        put("عشان المنبه يرن في ميعاده", "So the alarm rings on time");
        put("يفضّل تخرج التطبيق من تحسين البطارية.", "Best to exempt the app from battery optimisation.");
        put("✘ إذن المنبهات الدقيقة مش ممنوح — المنبه ممكن يتأخر.",
                "✘ Exact alarms not allowed — the alarm may be late.");
        put("✔ إذن المنبهات الدقيقة شغال.", "✔ Exact alarms allowed.");
        put("✔ الإشعارات مسموحة.", "✔ Notifications allowed.");
        put("✘ الإشعارات مقفولة — شاشة الإيقاف مش هتظهر.",
                "✘ Notifications blocked — the stop screen will not appear.");
        put("✔ شاشة الرنين الكاملة مسموحة.", "✔ Full-screen alarm screen allowed.");
        put("✘ شاشة الرنين الكاملة مش مسموحة — ممكن تظهر كإشعار بس.",
                "✘ Full-screen alarm screen not allowed — it may only show as a notification.");
        put("✔ التطبيق مستثنى من تحسين البطارية.", "✔ App exempt from battery optimisation.");
        put("إذن المنبهات", "Alarm permission");
        put("الإشعارات", "Notifications");
        put("الشاشة الكاملة", "Full screen");
        put("البطارية", "Battery");
        put("تحذف المنبه؟", "Delete this alarm?");
        put("لسه مفيش منبهات.", "No alarms yet.");
        put("⏰ ذكي ", "⏰ Smart ");
        put("🎙️ رسالتك  ", "🎙️ Your voice  ");
        put("✍️ مسألة حساب  ", "✍️ Maths  ");
        put("🚶 10 خطوات  ", "🚶 10 steps  ");
        put("🔊 بريف صوتي", "🔊 Spoken brief");

        /* ---- edit alarm ---- */
        put("التكرار", "Repeat");
        put("اسم المنبه (اختياري)", "Alarm name (optional)");
        put("مثال: الشغل", "For example: Work");
        put("الصوت", "Sound");
        put("اختر نغمة المنبه", "Choose the alarm sound");
        put("نغمة المنبه", "Alarm sound");
        put("رسالة صوتية بدل النغمة", "A voice message instead of the sound");
        put("● سجّل", "● Record");
        put("■ وقّف التسجيل", "■ Stop recording");
        put("▶ اسمع", "▶ Play");
        put("جاري التسجيل…", "Recording…");
        put("في رسالة مسجلة ✔", "A message is recorded ✔");
        put("مفيش رسالة مسجلة", "No message recorded");
        put("التسجيل مش متاح على الجهاز.", "Recording is not available on this device.");
        put("التسجيل فشل، جرّب تاني.", "Recording failed, try again.");
        put("مفيش تسجيل تسمعه.", "There is nothing to play.");
        put("مش قادر أشغّل التسجيل.", "Could not play the recording.");
        put("الاستيقاظ الذكي", "Smart wake");
        put("تحدي الإيقاف", "Dismiss challenge");
        put("مسألة حساب", "Maths");
        put("10 خطوات", "10 steps");
        put("بريف صوتي بعد الإيقاف", "Spoken brief after dismissing");
        put("إذن الميكروفون (الرسالة الصوتية)", "Microphone permission (voice message)");
        put("إذن النشاط البدني (عدّاد الخطوات)", "Physical activity permission (step counter)");
        put("إذن التقويم للبريف", "Calendar permission (brief)");

        /* ---- ring screen ---- */
        put("أجب ليتوقف المنبه", "Answer to stop the alarm");
        put(" = ؟", " = ?");
        put("امشِ 10 خطوات ليتوقف المنبه", "Walk 10 steps to stop the alarm");
        put("امسك الموبايل وامشي، هيعدّ الخطوات لوحده.", "Hold the phone and walk, it counts the steps itself.");
        put("الإجابة غير صحيحة، جرّب تاني", "Wrong answer, try again");
        put("اضغط للإيقاف", "Tap to stop");
        put("منبه", "Alarm");
        put("المستشعر مش موجود على الجهاز، استخدم الزر.", "No step sensor on this device, use the button.");
        put("إذن النشاط البدني مش ممنوح، استخدم الزر.", "Physical activity permission is off, use the button.");

        /* ---- prayer ---- */
        put("الفجر", "Fajr");
        put("الشروق", "Sunrise");
        put("الظهر", "Dhuhr");
        put("العصر", "Asr");
        put("المغرب", "Maghrib");
        put("العشاء", "Isha");
        put("مواقيت النهاردة", "Today's times");
        put("علّم كل صلاة صليتها — بيتحسب في «حسابي».", "Mark each prayer you prayed — it counts in My account.");
        put("الباقي على ", "Time left to ");
        put("المواقيت محسوبة على الموبايل بالحسابات الفلكية، بدون نت.",
                "Times are calculated on the phone, offline.");
        put("تنبيه الأذان", "Adhan alert");
        put("تذكير قبل الأذان", "Reminder before the adhan");
        put("الأذان والتذكيرات بتوصل كإشعار، فلازم الإشعارات تكون مسموحة.",
                "The adhan and reminders arrive as notifications, so notifications must be allowed.");
        put("المدينة والمواقيت", "City and prayer times");
        put("تغيير المدينة", "Change city");
        put("طريقة الحساب", "Calculation method");
        put("طريقة الحساب: ", "Calculation method: ");
        put("استخدم موقعي", "Use my location");
        put("إحداثيات يدوية", "Manual coordinates");
        put("اختار المدينة", "Choose the city");
        put("إحداثيات المدينة", "City coordinates");
        put("اسم المدينة", "City name");
        put("خط العرض، مثال 31.28", "Latitude, e.g. 31.28");
        put("خط الطول، مثال 30.52", "Longitude, e.g. 30.52");
        put("خط العرض ", "Latitude ");
        put("  •  خط الطول ", "  •  Longitude ");
        put("مدينة تانية (إحداثيات يدوية)", "Another city (manual coordinates)");
        put("مدينتي", "My city");
        put("موقعي الحالي", "My current location");
        put("موقعي الحالي (", "My current location (");
        put("الموقع", "Location");
        put("لو مفيش إذن موقع، المواقيت بتتحسب على إحداثيات المدينة المختارة.",
                "Without location permission, times use the chosen city.");
        put("خدمة الموقع مش متاحة على الجهاز. اختار المدينة من القائمة.",
                "Location service is not available. Choose the city from the list.");
        put("خدمة الموقع مقفولة في الجهاز. فعّلها، أو اختار المدينة من القائمة.",
                "Location is off on this device. Turn it on, or choose the city from the list.");
        put("مش قادر أطلب الموقع من الجهاز.", "Could not request a location from the device.");
        put("مقدرتش أجيب موقعك في 15 ثانية. جرّب تاني، أو اختار المدينة من القائمة.",
                "No location within 15 seconds. Try again, or choose the city from the list.");
        put("من غير إذن الموقع مش هقدر أجيب مكانك. اختار المدينة من القائمة — المواقيت هتتحسب على إحداثياتها.",
                "Without location permission I cannot find you. Choose the city from the list.");
        put("إعدادات التطبيق", "App settings");
        put("الهيئة المصرية العامة للمساحة", "Egyptian General Authority of Survey");
        put("رابطة العالم الإسلامي", "Muslim World League");
        put("أم القرى - مكة المكرمة", "Umm al-Qura, Makkah");
        put("جامعة العلوم الإسلامية - كراتشي", "University of Islamic Sciences, Karachi");
        put("أمريكا الشمالية (ISNA)", "North America (ISNA)");
        put("الأذان", "Adhan");
        put("نغمة قصيرة", "Short chime");
        put("الفاتحة (تلاوة)", "Al-Fatiha (recitation)");
        put("الكهف (تلاوة)", "Al-Kahf (recitation)");
        put("سورة الكهف (تلاوة كاملة)", "Al-Kahf (full recitation)");
        put("سورة الكهف كل جمعة", "Al-Kahf every Friday");
        put("الكهف", "Al-Kahf");
        put("وقت الكهف: ", "Al-Kahf at ");
        put("سورة الفاتحة (تلاوة)", "Al-Fatiha (recitation)");
        put("أنام امتى؟", "When should I sleep?");
        put("تذكير قرآن", "Qur'an reminder");
        put("المساعد", "Assistant");
        put("منبه بالكلام", "Voice alarm");
        put("إحصائيات النوم", "Sleep stats");
        put("الطقس", "Weather");
        put("صحو", "Clear");
        put("غيوم", "Cloudy");
        put("مطر", "Rain");
        put("شمس وغيوم خفيفة", "Mostly sunny");
        put("حدّث", "Refresh");
        put("بجيب الطقس…", "Getting the weather…");
        put("حاسس زي ", "Feels like ");
        put("فرصة مطر ", "Rain chance ");
        put("أعلى ", "High ");
        put("أدنى ", "Low ");
        put("آخر تحديث ", "Updated ");
        put("آخر 14 يوم", "Last 14 days");
        put("متوسط وقت الصحيان", "Average wake time");
        put("ثبات المواعيد", "Consistency");
        put("أيام فيها رنّة", "Days with a ring");
        put("إجمالي الرنّات", "Total rings");
        put("رنّات متأخرة عن ميعادها", "Late rings");
        put("وقت الصحيان آخر 7 أيام", "Wake time, last 7 days");
        put("المنبه بالكلام", "Voice alarm");
        put("🎙  اضغط واتكلم", "🎙  Tap and speak");
        put("أو اكتبها", "Or type it");
        put("افهم الجملة", "Read the sentence");
        put("اللي فهمته", "What I understood");
        put("احفظ المنبه", "Save alarm");
        put("حماية القسم", "Lock the section");
        put("جرّب المفتاح", "Test key");
        put("بجرب…", "Testing…");
        put("المفتاح شغال ✔ ", "Key works ✔ ");
        put("الحساب", "Account");
        put("القسم مفتوح من غير باسورد. لو عايز تقفله، شغّل الحماية وحدد باسورد — وساعتها بس هيتطلب منك تدخله.",
                "The section is open with no password. Switch protection on and set a password if you want it locked.");
        put("اكتب سؤالك…", "Type your question…");
        put("ابعت", "Send");
        put("إلغاء", "Cancel");
        put("بيكتب…", "Typing…");
        put("اتلغى الطلب.", "Request cancelled.");
        put("المساعد (Gemini)", "Assistant (Gemini)");
        put("الصق المفتاح هنا", "Paste the key here");
        put("احفظ المفتاح", "Save key");
        put("امسح المفتاح", "Remove key");
        put("المفتاح المحفوظ: ", "Saved key: ");
        put("أذكار بعد الصلاة", "Adhkar after prayer");
        put("أذكار بعد صلاة ", "Adhkar after ");
        put("ذكر الساعة", "This hour's dhikr");
        put("اضغط لفتح كل الأذكار", "Tap to open all adhkar");
        put("ساعات الهدوء", "Quiet hours");
        put("ساعات محددة", "Chosen hours");
        put("ساعات التذكير", "Reminder hours");
        put("سورة ", "Surah ");
        put("آية ", "Ayah ");
        put("الفرقان", "Al-Furqan");
        put("الرعد", "Ar-Ra'd");
        put("البقرة", "Al-Baqarah");
        put("الشرح", "Ash-Sharh");
        put("شغال", "On");
        put("هتصحى الساعة", "Wake time");
        put("غيّر ميعاد الصحيان", "Change the wake time");
        put("أحسن أوقات النوم", "Best bedtimes");
        put("تذكير النوم", "Bedtime reminder");
        put("وقت النوم", "Bedtime");
        put("قسم الإدارة", "Admin section");
        put("قسم الإدارة باسورد", "Admin password");
        put("القسم ده مقفول من إعدادات التطبيق.", "This section is turned off in the app settings.");
        put("منبه مكان", "Place alarm");
        put("إزاي يتحدد الوقت", "How the time is set");
        put("مرتبط بصلاة", "Follows a prayer");
        put("وضع الفجر", "Fajr mode");
        put("فجر + سحور", "Fajr + suhoor");
        put("سحور", "Suhoor");
        put("مفيش منبه شغال", "No alarm is on");
        put("المنبه الجاي ", "Next alarm ");
        put("صوت كل صلاة", "Sound for each prayer");
        put("أذان — نغمة قصيرة", "Adhan — short chime");
        put("تسجيل أذان كامل — «Beautiful adhan»، مجال عام CC0 من ويكيميديا كومنز",
                "Full adhan recording — \"Beautiful adhan\", CC0 public domain, Wikimedia Commons");
        put("نغمة قصيرة بدل الأذان الكامل، لو اخترتها لصلاة معينة",
                "A short chime instead of the full adhan, for prayers you set to it");
        put("أذان التطبيق: تسجيل «Beautiful adhan» — مجال عام (CC0 1.0)، من ويكيميديا كومنز.\n"
                + "المصدر: commons.wikimedia.org/wiki/File:Beautiful_adhan.ogg\n"
                + "النغمات القصيرة من صنع التطبيق نفسه.",
                "App adhan: the \"Beautiful adhan\" recording — public domain (CC0 1.0), from Wikimedia Commons.\n"
                + "Source: commons.wikimedia.org/wiki/File:Beautiful_adhan.ogg\n"
                + "The short chimes are made by the app itself.");

        /* ---- adhkar ---- */
        put("خلصت ", "Finished ");
        put(" من ", " of ");
        put(" — العدّاد بيتصفر كل يوم.", " — the counter resets daily.");
        put("صفّر عدّاد النهاردة", "Reset today's counter");
        put("✔ تم", "✔ Done");
        put("صباح", "Morning");
        put("مساء", "Evening");
        put("بعد الصلاة", "After prayer");
        put("النوم", "Sleep");
        put("أذكار الصباح", "Morning adhkar");
        put("أذكار المساء", "Evening adhkar");
        put("أذكار بعد الصلاة", "Adhkar after prayer");
        put("أذكار النوم", "Adhkar before sleep");
        put("افتح الأذكار", "Open adhkar");
        put("تذكير الأذكار", "Adhkar reminders");
        put("اضغط لتقرأ أذكار الصباح وتكمّل عدّادك", "Tap to read the morning adhkar and continue your count");
        put("اضغط لتقرأ أذكار المساء وتكمّل عدّادك", "Tap to read the evening adhkar and continue your count");

        /* ---- permissions ---- */
        put("أذونات مهمة", "Important permissions");
        put("إذن المنبهات الدقيقة", "Exact alarms");
        put("السماح بضبط المنبهات والتذكيرات", "Allow alarms and reminders");
        put("إذن المنبهات والتذكيرات", "Alarms and reminders permission");
        put("تحسين البطارية", "Battery optimisation");
        put("تحسين البطارية للتطبيق", "Battery optimisation for the app");
        put("الشاشة الكاملة (فوق القفل)", "Full screen (over the lock screen)");
        put("شاشة الرنين الكاملة", "Full-screen alarm");
        put("إشعارات التطبيق", "App notifications");
        put("اسمح بالإشعارات", "Allow notifications");
        put("الإشعارات مسموحة ✔", "Notifications allowed ✔");
        put("صفحة التطبيق في إعدادات النظام", "The app's page in system settings");
        put("بدء تلقائي / تشغيل في الخلفية", "Autostart / run in background");
        put("صوت الجهاز (للبريف الصوتي)", "Device voice (for the spoken brief)");
        put("المنبه محتاج إذن المنبهات الدقيقة، والشاشة الكاملة، وإنه يفضل شغال في الخلفية.",
                "The alarm needs exact alarms, full screen, and to keep running in the background.");
        put("لو الصفحة مش بتفتح", "If the page does not open");
        put("بعض التليفونات (زي شاومي) بتخفي صفحة الإذن أو بتقفلها. الأزرار دي بتوصلك لنفس المكان من باب تاني — جرّب واحد واحد.",
                "Some phones (Xiaomi, for example) hide or block that page. These buttons reach the same place another way — try them one by one.");
        put("المنبهات", "Alarms");

        /* ---- onboarding ---- */
        put("خطوة واحدة قبل ما نبدأ", "One step before we start");
        put("الحالة: مفعّل ✔ — المنبه هيضبط في ميعاده بالظبط.",
                "Status: on ✔ — the alarm will fire exactly on time.");
        put("الحالة: مش مفعّل — افتح الصفحة وفعّل الإذن، وارجع هنا والتطبيق هيقرأ الحالة الحقيقية.",
                "Status: off — open the page, allow it, come back and the app reads the real state.");
        put("افتح صفحة الإذن", "Open the permission page");
        put("افتح الصفحة", "Open the page");
        put("افتح الإعدادات", "Open settings");

        /* ---- profile ---- */
        put("اسمك", "Your name");
        put("اكتب اسمك", "Type your name");
        put("المدينة", "City");
        put("آخر 7 أيام", "Last 7 days");
        put("الصلوات اللي علّمتها، والأذكار اللي خلّصتها، كل يوم لوحده.",
                "Prayers you marked and adhkar you finished, day by day.");
        put("اليوم", "Day");
        put("الصلوات", "Prayers");
        put("المجموع: ", "Total: ");
        put(" من 35 صلاة، و", " of 35 prayers, and ");
        put(" ذكر.", " adhkar.");
        put("عندك ", "You have ");
        put(" منبه، منهم ", " alarms, ");
        put(" شغال.", " on.");
        put(" (النهاردة)", " (today)");
        put("كل الأرقام دي محفوظة على الموبايل بس. مفيش حساب ولا تسجيل دخول ولا إنترنت.",
                "All of this is stored on the phone only. No account, no sign-in, no internet.");

        /* ---- settings misc ---- */
        put("عن التطبيق", "About");
        put("منبّه — تطبيق شخصي.\\nمنبهات دقيقة، أذان ومواقيت محسوبة على الجهاز، وأذكار بعدّاد يومي.",
                "Monabbeh — a personal app.\\nExact alarms, adhan and prayer times calculated on the device, and adhkar with a daily counter.");
        put("المظهر", "Appearance");
        put("اللغة", "Language");
        put("العربية", "Arabic");
        put("English", "English");

        /* ---- brief ---- */
        put("بريف الصبح", "Morning brief");
        put("صباح الخير. الساعة الآن ", "Good morning. The time is ");
        put("و ", "and ");
        put(" دقيقة", " minutes");
        put(" صباحًا. ", " in the morning. ");
        put(" مساءً. ", " in the evening. ");
        put("عندك النهاردة: ", "Today you have: ");
        put(" الساعة ", " at ");
        put("مفيش أحداث في التقويم النهاردة. ", "No events in the calendar today. ");
        put("مش قادر أقرأ تقويمك لأن الإذن مش ممنوح. ", "Cannot read your calendar: permission not granted. ");
        put("مش قادر أقرأ التقويم دلوقتي. ", "Cannot read the calendar right now. ");
        put("مش قادر أقرأ التقويم. ", "Cannot read the calendar. ");
        put("والجو في ", "The weather in ");
        put(" دلوقتي ", " is ");
        put(" درجة، ", " degrees, ");
        put("معرفتش أجيب الطقس.", "");
        put("صافي", "clear");
        put("قليل السحاب", "mostly clear");
        put("غايم", "cloudy");
        put("شبورة", "foggy");
        put("رشاش خفيف", "light drizzle");
        put("مطر", "rain");
        put("تلج", "snow");
        put("مطر متقطع", "showers");
        put("رعد وبرق", "thunderstorms");
        put("الجو متقلب", "changeable");

        /* ---- day names, numbers, units ---- */
        put("السبت", "Saturday");
        put("الأحد", "Sunday");
        put("الاثنين", "Monday");
        put("الثلاثاء", "Tuesday");
        put("الأربعاء", "Wednesday");
        put("الخميس", "Thursday");
        put("الجمعة", "Friday");
        put(" س ", " h ");
        put(" د", " m");
        put(" د  ", " m  ");
        put(" دقيقة", " minutes");
        put(" ص", " AM");
        put(" م", " PM");
        put("ص", "AM");
        put("م", "PM");
    }
}
