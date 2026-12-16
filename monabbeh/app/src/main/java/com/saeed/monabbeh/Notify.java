package com.saeed.monabbeh;

import android.content.Context;
import android.media.AudioAttributes;
import android.net.Uri;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;

public class Notify {
    public static final String CH_RING = "ring_v2";
    public static final String CH_PRAYER = "prayer_v1";
    public static final String CH_PRAYER_CHIME = "prayer_chime_v1";
    public static final String CH_ADHKAR = "adhkar_v1";
    public static final String CH_SERVICE = "service_v1";
    public static final String CH_BRIEF = "brief_v1";
    public static final String CH_VERSE = "quran_verse_v1";
    public static final String CH_DHIKR = "adhkar_prayer_v1";
    public static final String CH_SUNAN = "sunan_prayer_v1";
    public static final String CH_SENDME = "sendme_v1";

    public static void ensureChannels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        NotificationChannel ring = new NotificationChannel(CH_RING, Tr.t("رنين المنبه"), NotificationManager.IMPORTANCE_HIGH);
        ring.setDescription(Tr.t("رنين المنبه بملء الشاشة"));
        ring.setSound(null, null);
        ring.enableVibration(true);
        ring.setBypassDnd(true);
        ring.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ring);

        NotificationChannel svc = new NotificationChannel(CH_SERVICE, Tr.t("خدمة المنبه"), NotificationManager.IMPORTANCE_LOW);
        svc.setSound(null, null);
        svc.enableVibration(false);
        nm.createNotificationChannel(svc);

        NotificationChannel prayer = new NotificationChannel(prayerChannel(c), Tr.t("الأذان"), NotificationManager.IMPORTANCE_HIGH);
        AudioAttributes aa = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        prayer.setSound(adhanUri(c), aa);
        prayer.enableVibration(true);
        prayer.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        prayer.setDescription(Tr.t("تسجيل أذان كامل — «Beautiful adhan»، مجال عام CC0 من ويكيميديا كومنز"));
        nm.createNotificationChannel(prayer);

        NotificationChannel chime = new NotificationChannel(CH_PRAYER_CHIME, Tr.t("أذان — نغمة قصيرة"), NotificationManager.IMPORTANCE_HIGH);
        chime.setSound(chimeUri(c), aa);
        chime.enableVibration(true);
        chime.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        chime.setDescription(Tr.t("نغمة قصيرة بدل الأذان الكامل، لو اخترتها لصلاة معينة"));
        nm.createNotificationChannel(chime);

        NotificationChannel adh = new NotificationChannel(CH_ADHKAR, Tr.t("تذكير الأذكار"), NotificationManager.IMPORTANCE_DEFAULT);
        adh.enableVibration(true);
        nm.createNotificationChannel(adh);

        NotificationChannel verse = new NotificationChannel(CH_VERSE, Tr.t("تذكير قرآن"), NotificationManager.IMPORTANCE_HIGH);
        verse.setSound(chimeUri(c), aa);
        verse.enableVibration(true);
        verse.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(verse);

        NotificationChannel dhikrCh = new NotificationChannel(CH_DHIKR, Tr.t("أذكار بعد الصلاة"), NotificationManager.IMPORTANCE_DEFAULT);
        dhikrCh.enableVibration(true);
        nm.createNotificationChannel(dhikrCh);

        NotificationChannel brief = new NotificationChannel(CH_BRIEF, Tr.t("البريف الصوتي"), NotificationManager.IMPORTANCE_DEFAULT);
        brief.enableVibration(false);
        nm.createNotificationChannel(brief);

        NotificationChannel sunan = new NotificationChannel(CH_SUNAN, Tr.t("سنن بعد الصلاة"), NotificationManager.IMPORTANCE_DEFAULT);
        sunan.enableVibration(true);
        sunan.setDescription(Tr.t("تذكير بالسنن الرواتب بعد كل فرض"));
        nm.createNotificationChannel(sunan);

        NotificationChannel sendMe = new NotificationChannel(CH_SENDME, Tr.t("إرسال مني"), NotificationManager.IMPORTANCE_HIGH);
        sendMe.enableVibration(true);
        sendMe.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        sendMe.setDescription(Tr.t("رسائل يكتبها المستخدم وتوصل كإشعار في وقتها"));
        nm.createNotificationChannel(sendMe);
    }

    /** The adhan sound the admin section currently points at (bundled or his own). */
    public static Uri adhanUri(Context c) {
        return Uri.parse(Prefs.adhanUriString(c));
    }

    /**
     * A channel id that follows the chosen adhan file: Android locks a channel's
     * sound at creation, so a new file needs its own channel to actually play.
     */
    public static String prayerChannel(Context c) {
        if (!Prefs.customAdhan(c)) return CH_PRAYER;
        return "prayer_snd_" + Integer.toHexString(Prefs.adhanUriString(c).hashCode());
    }

    /** The short chime, for prayers set to «نغمة قصيرة». */
    public static Uri chimeUri(Context c) {
        return Uri.parse("android.resource://" + c.getPackageName() + "/raw/tone_bell");
    }

    public static PendingIntent open(Context c, Class<?> cls, int req) {
        Intent i = new Intent(c, cls);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(c, req, i, flags);
    }

    public static void prayer(Context c, int idx, String title, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        boolean chime = "chime".equals(new Store(c).prayerSound(idx));
        if (!chime) Prefs.bumpAdhanPlays(c);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, chime ? CH_PRAYER_CHIME : prayerChannel(c))
                : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_small)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(open(c, PrayerActivity.class, 900 + idx));
        if (Build.VERSION.SDK_INT < 26) b.setSound(chime ? chimeUri(c) : adhanUri(c));
        try {
            nm.notify(900 + idx, b.build());
        } catch (Exception e) {
        }
    }

    public static void prayerPre(Context c, int idx, String title, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CH_ADHKAR) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_small)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(open(c, PrayerActivity.class, 950 + idx));
        try {
            nm.notify(950 + idx, b.build());
        } catch (Exception e) {
        }
    }

    public static void adhkar(Context c, String title, String text, int req) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CH_ADHKAR) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_small)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(open(c, AdhkarActivity.class, 800 + req));
        try {
            nm.notify(800 + req, b.build());
        } catch (Exception e) {
        }
    }

    /** The brief as text, for a phone whose text-to-speech cannot speak Arabic. */
    /** The periodic verse: text on screen, short chime, never over a call or alarm. */
    public static void verse(Context c, QuranReminder.Verse v, int idx) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Intent open = new Intent(c, QuranVerseActivity.class);
        open.putExtra("idx", idx);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(c, 9301, open, flags);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CH_VERSE) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_small)
                .setContentTitle(v.ref())
                .setContentText(v.text)
                .setStyle(new Notification.BigTextStyle().bigText(v.text))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setFullScreenIntent(pi, true);
        try {
            nm.notify(9301, b.build());
        } catch (Exception ignored) {
        }
    }

    /** The short adhkar after a prayer, a few minutes behind the adhan. */
    public static void dhikr(Context c, int idx) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        String text = Tr.t("سُبْحَانَ اللَّهِ ٣٣ · الْحَمْدُ لِلَّهِ ٣٣ · اللَّهُ أَكْبَرُ ٣٤")
                + "\n" + Tr.t("وبعدها: لَا إِلَهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ");
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CH_DHIKR) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_small)
                .setContentTitle(Tr.t("أذكار بعد صلاة ") + PrayerTimes.name(idx))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(open(c, AdhkarActivity.class, 9700 + idx));
        try {
            nm.notify(9700 + idx, b.build());
        } catch (Exception ignored) {
        }
    }

    /** The sunan of one prayer, a few minutes after its adhan. */
    public static void sunan(Context c, int idx) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        String text = Sunan.reminder(idx);
        if (text.length() == 0) return;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CH_SUNAN) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_small)
                .setContentTitle(Tr.t("سنن صلاة ") + PrayerTimes.name(idx))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(open(c, SunanActivity.class, 9810 + idx));
        try {
            nm.notify(9810 + idx, b.build());
        } catch (Exception ignored) {
        }
    }

    /** A message the user wrote for himself. */
    public static void sendMe(Context c, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CH_SENDME) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_small)
                .setContentTitle(Tr.t("رسالتك"))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(open(c, SendMeActivity.class, 9820));
        try {
            nm.notify(9820, b.build());
        } catch (Exception ignored) {
        }
    }

    public static void briefText(Context c, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CH_BRIEF) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_small)
                .setContentTitle(Tr.t("بريف الصبح"))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(open(c, MainActivity.class, 970));
        try {
            nm.notify(970, b.build());
        } catch (Exception e) {
        }
    }

    public static Notification service(Context c, String title, String text) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CH_SERVICE) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_small).setContentTitle(title).setContentText(text).setOngoing(true);
        return b.build();
    }
}
