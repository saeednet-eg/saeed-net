package com.saeed.monabbeh;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * «حسابي»: his name and city, and the local record of what the app saw —
 * prayers marked, adhkar finished, alarms and how often each one rang.
 * Everything here is read from this device's own storage; nothing is sent.
 */
public class ProfileActivity extends Activity {
    private Store store;
    private LinearLayout body;
    private EditText nameBox;
    private EditText cityBox;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        if (Ui.blockIfHidden(this, Admin.SEC_PROFILE, Tr.t("حسابي"))) return;
        store = new Store(this);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("حسابي")));
        ScrollView sc = new ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 30));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(Ui.swipe(this, 4, root));
        Ui.insets(this, root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        rebuild();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == 61) Perms.notifResult(this, res, req);
        rebuild();
    }

    private static String dayKey(Calendar c) {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(c.getTime());
    }

    private static String dayName(Calendar c) {
        int d = c.get(Calendar.DAY_OF_WEEK);
        for (int i = 0; i < Alarm.DAYS_CAL.length; i++) {
            if (Alarm.DAYS_CAL[i] == d) return Alarm.dayName(i);
        }
        return "";
    }

    private void addBadge(LinearLayout parent, String label, boolean won) {
        LinearLayout r = Ui.row(this);
        r.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        r.addView(Ui.text(this, (won ? "✔ " : "• ") + label, 14, won ? Ui.ACCENT : Ui.DIM), Ui.lpW(1f));
        parent.addView(r);
    }

    private Alarm nearestAlarm() {
        Alarm best = null;
        long bt = Long.MAX_VALUE;
        for (Alarm a : store.alarms()) {
            if (!a.enabled) continue;
            long t = AlarmScheduler.nextTrigger(this, a, System.currentTimeMillis());
            if (t > 0 && t < bt) {
                bt = t;
                best = a;
            }
        }
        return best;
    }

    private void rebuild() {
        body.removeAllViews();

        /* ---- name ---- */
        LinearLayout who = Ui.card(this);
        who.addView(Ui.section(this, Tr.t("اسمك")));
        Ui.gap(this, who, 8);
        nameBox = new EditText(this);
        nameBox.setText(store.name());
        nameBox.setHint(Tr.t("اكتب اسمك"));
        nameBox.setHintTextColor(Ui.DIM);
        nameBox.setTextColor(Ui.TEXT);
        nameBox.setSingleLine(true);
        nameBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nameBox.setBackground(Ui.roundStroke(Ui.CARD2, Ui.dp(this, 12), 0xFF2A4038, Ui.dp(this, 1)));
        nameBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        who.addView(nameBox);
        Ui.gap(this, who, 10);
        Ui.gap(this, who, 8);
        who.addView(Ui.text(this, Tr.t("المدينة"), 14, Ui.TEXT));
        Ui.gap(this, who, 6);
        cityBox = new EditText(this);
        cityBox.setText(store.city());
        cityBox.setHint(Tr.t("المدينة"));
        cityBox.setHintTextColor(Ui.DIM);
        cityBox.setTextColor(Ui.TEXT);
        cityBox.setSingleLine(true);
        cityBox.setBackground(Ui.roundStroke(Ui.CARD2, Ui.dp(this, 12), Ui.STROKE, Ui.dp(this, 1)));
        cityBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        who.addView(cityBox);
        Ui.gap(this, who, 10);
        Button save = Ui.button(this, Tr.t("احفظ الاسم"));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String name = nameBox.getText().toString().trim();
                String city = cityBox.getText().toString().trim();
                String err = store.saveProfile(name, city);
                if (err == null) {
                    new android.app.AlertDialog.Builder(ProfileActivity.this,
                            android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(Tr.t("تم الحفظ ✔"))
                            .setMessage(Tr.t("الاسم: ") + (name.length() == 0 ? "—" : name)
                                    + "\n" + Tr.t("المدينة: ") + store.city())
                            .setPositiveButton(Tr.t("تمام"), null)
                            .show();
                } else {
                    new android.app.AlertDialog.Builder(ProfileActivity.this,
                            android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(Tr.t("الحفظ فشل"))
                            .setMessage(err)
                            .setPositiveButton(Tr.t("تمام"), null)
                            .show();
                }
                rebuild();
            }
        });
        who.addView(save);
        Ui.gap(this, who, 10);
        LinearLayout cityRow = Ui.row(this);
        cityRow.addView(Ui.text(this, Tr.t("المدينة المحفوظة"), 13, Ui.DIM), Ui.lpW(1f));
        cityRow.addView(Ui.text(this, store.city(), 13, Ui.ACCENT));
        who.addView(cityRow);
        body.addView(who);
        Ui.gap(this, body, 12);

        /* ---- last seven days ---- */
        LinearLayout week = Ui.card(this);
        week.addView(Ui.section(this, Tr.t("آخر 7 أيام")));
        Ui.gap(this, week, 4);
        week.addView(Ui.text(this, Tr.t("الصلوات اللي علّمتها، والأذكار اللي خلّصتها، كل يوم لوحده."), 12, Ui.DIM));
        Ui.gap(this, week, 10);

        LinearLayout head = Ui.row(this);
        head.addView(Ui.text(this, Tr.t("اليوم"), 13, Ui.DIM), Ui.lpW(1f));
        head.addView(Ui.text(this, Tr.t("الصلوات"), 13, Ui.DIM), Ui.lpW(1f));
        head.addView(Ui.text(this, Tr.t("الأذكار"), 13, Ui.DIM), Ui.lpW(1f));
        week.addView(head);

        int totalPrayed = 0;
        int totalAdhkar = 0;
        Calendar day = Calendar.getInstance();
        day.add(Calendar.DAY_OF_YEAR, -6);
        for (int i = 0; i < 7; i++) {
            String key = dayKey(day);
            int pr = store.prayedCount(key);
            int ad = store.adhkarDone(key);
            totalPrayed += pr;
            totalAdhkar += ad;
            LinearLayout r = Ui.row(this);
            r.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            boolean today = i == 6;
            r.addView(Ui.text(this, dayName(day) + (today ? Tr.t(" (النهاردة)") : ""), 14,
                    today ? Ui.ACCENT : Ui.TEXT), Ui.lpW(1f));
            r.addView(Ui.num(this, pr + " / 5", 14, pr == 5 ? Ui.ACCENT : Ui.TEXT), Ui.lpW(1f));
            r.addView(Ui.num(this, String.valueOf(ad), 14, ad > 0 ? Ui.ACCENT : Ui.TEXT), Ui.lpW(1f));
            week.addView(r);
            day.add(Calendar.DAY_OF_YEAR, 1);
        }
        Ui.gap(this, week, 8);
        week.addView(Ui.text(this, Tr.t("المجموع: ") + totalPrayed + Tr.t(" من 35 صلاة، و") + totalAdhkar + Tr.t(" ذكر."), 13, Ui.DIM));
        if (!Admin.hidden(this, Admin.SEC_STATS)) {
            body.addView(week);
            Ui.gap(this, body, 12);
        }

        /* ---- alarms ---- */
        LinearLayout alarms = Ui.card(this);
        alarms.addView(Ui.section(this, Tr.t("المنبهات")));
        Ui.gap(this, alarms, 6);
        List<Alarm> list = store.alarms();
        int on = 0;
        for (Alarm a : list) if (a.enabled) on++;
        alarms.addView(Ui.text(this, Tr.t("عندك ") + list.size() + Tr.t(" منبه، منهم ") + on + Tr.t(" شغال."), 13, Ui.DIM));
        Ui.gap(this, alarms, 8);
        if (list.isEmpty()) {
            alarms.addView(Ui.text(this, Tr.t("لسه مفيش منبهات."), 14, Ui.TEXT));
        }
        for (Alarm a : list) {
            LinearLayout r = Ui.row(this);
            r.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            r.addView(Ui.num(this, Ui.fmt12(a.hour, a.minute), 16, a.enabled ? Ui.TEXT : Ui.DIM), Ui.lpW(1f));
            if (a.label.length() > 0) r.addView(Ui.text(this, a.label, 13, Ui.DIM), Ui.lpW(1f));
            int fired = store.firedCount(a.id);
            r.addView(Ui.text(this, fired == 0 ? Tr.t("مارنّش") : Tr.t("رنّ ") + fired + Tr.t(" مرة"), 13,
                    fired == 0 ? Ui.DIM : Ui.ACCENT));
            alarms.addView(r);
        }
        body.addView(alarms);
        Ui.gap(this, body, 12);

        /* ---- charts ---- */
        LinearLayout charts = Ui.card(this);
        charts.addView(Ui.section(this, Tr.t("الرسم البياني")));
        Ui.gap(this, charts, 4);
        charts.addView(Ui.text(this, Tr.t("رنات المنبه في آخر 7 أيام"), 13, Ui.DIM));
        Ui.gap(this, charts, 8);
        charts.addView(new ChartView(this, store.ringsByDay(7), Ui.ACCENT),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 90)));
        Ui.gap(this, charts, 12);
        charts.addView(Ui.text(this, Tr.t("أذكار خلّصتها في آخر 7 أيام"), 13, Ui.DIM));
        Ui.gap(this, charts, 8);
        charts.addView(new ChartView(this, store.adhkarByDay(7), Ui.ACCENT),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 90)));
        if (!Admin.hidden(this, Admin.SEC_STATS)) {
            body.addView(charts);
            Ui.gap(this, body, 12);
        }

        /* ---- streak + achievements ---- */
        LinearLayout ach = Ui.card(this);
        ach.addView(Ui.section(this, Tr.t("السلسلة والإنجازات")));
        Ui.gap(this, ach, 8);
        int streak = store.prayerStreak();
        ach.addView(Ui.text(this, streak == 0
                ? Tr.t("مفيش سلسلة لسه — علّم الخمس صلوات النهاردة وتبدأ.")
                : Tr.t("سلسلة ") + streak + Tr.t(" يوم بالخمس صلوات كاملة."),
                14, streak > 0 ? Ui.ACCENT : Ui.DIM));
        Ui.gap(this, ach, 10);
        int rings = store.fireTotal();
        int perfect = store.perfectDayCount();
        int adhkarWeek = 0;
        int[] ad = store.adhkarByDay(7);
        for (int v : ad) adhkarWeek += v;
        addBadge(ach, Tr.t("أول منبه"), store.alarmCount() > 0);
        addBadge(ach, Tr.t("5 صلوات في يوم"), perfect > 0);
        addBadge(ach, Tr.t("7 أيام سلسلة"), streak >= 7);
        addBadge(ach, Tr.t("10 رنات"), rings >= 10);
        addBadge(ach, Tr.t("50 رنة"), rings >= 50);
        addBadge(ach, Tr.t("10 أذكار في أسبوع"), adhkarWeek >= 10);
        if (!Admin.hidden(this, Admin.SEC_STATS)) {
            body.addView(ach);
            Ui.gap(this, body, 12);
        }

        /* ---- sleep assistant ---- */
        LinearLayout sleep = Ui.card(this);
        sleep.addView(Ui.section(this, Tr.t("مساعد النوم")));
        Ui.gap(this, sleep, 8);
        Alarm next = nearestAlarm();
        if (next == null) {
            sleep.addView(Ui.text(this, Tr.t("ظبّط منبه الأول عشان أحسبلك وقت النوم."), 13, Ui.DIM));
        } else {
            int totalMin = next.hour * 60 + next.minute - 450;
            if (totalMin < 0) totalMin += 24 * 60;
            String hhmm = Ui.fmt12(totalMin / 60, totalMin % 60);
            sleep.addView(Ui.text(this, Tr.t("منبهك الجاي ") + Ui.fmt12(next.hour, next.minute), 14, Ui.TEXT));
            Ui.gap(this, sleep, 6);
            sleep.addView(Ui.text(this, Tr.t("لو عايز تنام 7 ساعات ونص، نام ") + hhmm, 16, Ui.ACCENT));
            Ui.gap(this, sleep, 6);
            sleep.addView(Ui.text(this, Tr.t("ده حساب بسيط من ميعاد منبهك — التطبيق مابيقيسش نوم ولا مراحل نوم."),
                    12, Ui.DIM));
        }
        if (!Admin.hidden(this, Admin.SEC_STATS)) {
            body.addView(sleep);
            Ui.gap(this, body, 12);
        }

        LinearLayout diag = Ui.card(this);
        diag.addView(Ui.section(this, Tr.t("تشخيص")));
        Ui.gap(this, diag, 8);
        StringBuilder d = new StringBuilder();
        d.append("Android ").append(android.os.Build.VERSION.RELEASE)
                .append(" · API ").append(android.os.Build.VERSION.SDK_INT)
                .append(" · ").append(android.os.Build.MANUFACTURER)
                .append(" ").append(android.os.Build.MODEL).append("\n");
        d.append("POST_NOTIFICATIONS: ").append(Perms.permDetail(this)).append("\n");
        d.append("notificationsEnabled: ").append(Perms.channelOn(this) ? "true" : "false").append("\n");
        d.append("canAskAgain: ").append(Perms.canAsk(this) ? "true" : "false").append("\n");
        d.append("channel ring_v2: ").append(Perms.channelState(this, Notify.CH_RING)).append("\n");
        d.append("exactAlarm: ").append(Perms.exactDetail(this)).append("\n");
        d.append("fullScreenIntent: ").append(Perms.fullScreen(this) ? "allowed" : "blocked").append("\n");
        d.append("batteryUnrestricted: ").append(Perms.batteryFree(this) ? "true" : "false").append("\n");
        d.append("profile.name: ").append(store.name().length() == 0 ? "(empty)" : store.name()).append("\n");
        d.append(store.diagnostics());
        diag.addView(Ui.text(this, d.toString(), 12, Ui.DIM));
        Ui.gap(this, diag, 8);
        diag.addView(Ui.text(this, Tr.t("الإشعارات: ") + Perms.notifStatusText(this), 12,
                Perms.notifications(this) ? Ui.ACCENT : Ui.RED));
        Ui.gap(this, diag, 8);
        String log = Perms.logText(this);
        diag.addView(Ui.text(this, Tr.t("آخر المسارات اللي التطبيق خدها مع الإشعارات:") + "\n"
                + (log.length() == 0 ? "—" : log), 11, Ui.DIM));
        Ui.gap(this, diag, 10);
        LinearLayout nRow = Ui.row(this);
        Button fixNotif = Ui.ghost(this, Tr.t("شغّل الإشعارات"));
        fixNotif.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.notifAction(ProfileActivity.this, 61);
            }
        });
        nRow.addView(fixNotif, Ui.lpW(1f));
        Button openNotif = Ui.ghost(this, Tr.t("صفحة الإشعارات"));
        openNotif.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.log(ProfileActivity.this, "button: open notification settings");
                Perms.openNotifications(ProfileActivity.this);
            }
        });
        nRow.addView(openNotif, Ui.lpW(1f));
        diag.addView(nRow);
        Ui.gap(this, diag, 6);
        LinearLayout dRow = Ui.row(this);
        Button refresh = Ui.ghost(this, Tr.t("تحديث"));
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                rebuild();
            }
        });
        dRow.addView(refresh, Ui.lpW(1f));
        Button openEx = Ui.ghost(this, Tr.t("صفحة إذن المنبهات"));
        openEx.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.openExact(ProfileActivity.this);
            }
        });
        dRow.addView(openEx, Ui.lpW(1f));
        diag.addView(dRow);
        body.addView(diag);
        Ui.gap(this, body, 12);

        LinearLayout note = Ui.card(this);
        note.addView(Ui.text(this, Tr.t("كل الأرقام دي محفوظة على الموبايل بس. مفيش حساب ولا تسجيل دخول ولا إنترنت."),
                12, Ui.DIM));
        body.addView(note);
    }
}
