package com.saeed.monabbeh;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * قسم السنن: the rawatib around every fard, the reminder that follows each
 * prayer, the prayer-on-the-Prophet counter and the daily sunan list.
 */
public class SunanActivity extends Activity {
    private Store store;
    private LinearLayout body;

    private static final int[] PRAYERS = {PrayerTimes.FAJR, PrayerTimes.DHUHR, PrayerTimes.ASR,
            PrayerTimes.MAGHRIB, PrayerTimes.ISHA};
    private static final int[] DELAYS = {5, 10, 15, 20};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        store = new Store(this);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("السنن")));
        ScrollView sc = new ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 30));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(Ui.swipe(this, 3, root));
        Ui.insets(this, root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        rebuild();
    }

    private String dayKey() {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    private String markKey(int idx) {
        return "sunan_" + dayKey() + "_" + idx;
    }

    private void rebuild() {
        body.removeAllViews();

        /* ---------------- today's rawatib ---------------- */
        int done = 0;
        for (int p : PRAYERS) if (store.adhkarCount(markKey(p)) > 0) done++;

        LinearLayout head = Ui.card(this);
        head.addView(Ui.section(this, Tr.t("سنن اليوم")));
        Ui.gap(this, head, 6);
        head.addView(Ui.text(this, Tr.t(Sunan.TWELVE), 13, Ui.DIM));
        Ui.gap(this, head, 6);
        head.addView(Ui.text(this, Tr.t("خلّصت ") + done + Tr.t(" من ") + PRAYERS.length
                + Tr.t(" — العدّاد بيتصفّر كل يوم."), 13, done == PRAYERS.length ? Ui.ACCENT : Ui.DIM));
        body.addView(head);
        Ui.gap(this, body, 10);

        for (int p : PRAYERS) {
            body.addView(prayerCard(p));
            Ui.gap(this, body, 10);
        }

        /* ---------------- the reminder after every prayer ---------------- */
        LinearLayout rem = Ui.card(this);
        rem.addView(Ui.section(this, Tr.t("تذكير بعد الصلاة")));
        Ui.gap(this, rem, 6);
        rem.addView(Ui.text(this, Tr.t("إشعار بعد كل فرض بسننه، بيوصل حتى لو التطبيق مقفول."),
                13, Ui.DIM));
        Ui.gap(this, rem, 10);

        LinearLayout onRow = Ui.row(this);
        onRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView onLabel = Ui.text(this, Tr.t("نبّهني بسنن كل صلاة"), 15, Ui.TEXT);
        onRow.addView(onLabel, Ui.lpW(1f));
        Switch on = new Switch(this);
        on.setChecked(Prefs.sunanOn(this));
        on.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b2, boolean v) {
                Prefs.setSunanOn(SunanActivity.this, v);
                SunanScheduler.scheduleAll(SunanActivity.this);
                rebuild();
            }
        });
        onRow.addView(on);
        rem.addView(onRow);

        if (Prefs.sunanOn(this)) {
            Ui.gap(this, rem, 10);
            rem.addView(Ui.text(this, Tr.t("بعد الأذان بـ"), 13, Ui.DIM));
            Ui.gap(this, rem, 6);
            LinearLayout pills = Ui.row(this);
            for (final int m : DELAYS) {
                Button pb = Prefs.sunanMin(this) == m ? Ui.button(this, m + Tr.t(" د"))
                        : Ui.ghost(this, m + Tr.t(" د"));
                pb.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
                pb.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Prefs.setSunanMin(SunanActivity.this, m);
                        SunanScheduler.scheduleAll(SunanActivity.this);
                        rebuild();
                    }
                });
                pills.addView(pb, Ui.lpW(1f));
            }
            rem.addView(pills);
        }
        body.addView(rem);
        Ui.gap(this, body, 10);

        /* ---------------- prayer on the Prophet ---------------- */
        final String salawatKey = "salawat_" + dayKey();
        final int count = store.adhkarCount(salawatKey);
        LinearLayout sal = Ui.card(this);
        sal.addView(Ui.section(this, Tr.t("الصلاة على النبي ﷺ")));
        Ui.gap(this, sal, 6);
        sal.addView(Ui.text(this, Tr.t("اللَّهُمَّ صَلِّ وَسَلِّمْ عَلَى نَبِيِّنَا مُحَمَّدٍ"), 17, Ui.TEXT));
        Ui.gap(this, sal, 8);
        TextView num = Ui.num(this, String.valueOf(count), 34, Ui.ACCENT);
        num.setGravity(Gravity.CENTER);
        sal.addView(num);
        Ui.gap(this, sal, 4);
        TextView hint = Ui.text(this, Tr.t("اضغط الكارت وتعدّ"), 12, Ui.DIM);
        hint.setGravity(Gravity.CENTER);
        sal.addView(hint);
        Ui.gap(this, sal, 8);
        Button reset = Ui.ghost(this, Tr.t("صفّر عدّاد النهاردة"));
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                store.setAdhkarCount(salawatKey, 0);
                rebuild();
            }
        });
        sal.addView(reset);
        sal.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                store.setAdhkarCount(salawatKey, store.adhkarCount(salawatKey) + 1);
                rebuild();
            }
        });
        body.addView(sal);
        Ui.gap(this, body, 10);

        /* ---------------- daily sunan ---------------- */
        LinearLayout daily = Ui.card(this);
        daily.addView(Ui.section(this, Tr.t("سنن يومية")));
        for (int i = 0; i < Sunan.DAILY.length; i++) {
            Ui.gap(this, daily, 8);
            daily.addView(Ui.text(this, "• " + Tr.t(Sunan.DAILY[i][0]), 15, Ui.TEXT));
            daily.addView(Ui.text(this, Sunan.DAILY[i][1], 12, Ui.DIM));
        }
        Ui.gap(this, daily, 12);
        Button toAdhkar = Ui.ghost(this, Tr.t("افتح قسم الأذكار بعدّادها"));
        toAdhkar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(SunanActivity.this, AdhkarActivity.class));
                finish();
            }
        });
        daily.addView(toAdhkar);
        body.addView(daily);
    }

    private View prayerCard(final int idx) {
        final String key = markKey(idx);
        final boolean done = store.adhkarCount(key) > 0;

        LinearLayout card = Ui.card(this);
        if (done) card.setBackground(Ui.round(Ui.OK, Ui.dp(this, 18)));

        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = Ui.title(this, PrayerTimes.name(idx));
        name.setTextColor(done ? Ui.ACCENT : Ui.TEXT);
        top.addView(name, Ui.lpW(1f));
        top.addView(Ui.text(this, done ? Tr.t("✔ تم") : Tr.t("علّم"), 13,
                done ? Ui.ACCENT : Ui.DIM));
        card.addView(top);

        String before = Sunan.BEFORE[idx];
        String after = Sunan.AFTER[idx];
        if (before.length() > 0) {
            Ui.gap(this, card, 6);
            card.addView(Ui.text(this, Tr.t("قبل الفرض: ") + Tr.t(before), 14, Ui.TEXT));
        }
        if (after.length() > 0) {
            Ui.gap(this, card, 4);
            card.addView(Ui.text(this, Tr.t("بعد الفرض: ") + Tr.t(after), 14, Ui.TEXT));
        }
        if (Sunan.FADL[idx].length() > 0) {
            Ui.gap(this, card, 6);
            card.addView(Ui.text(this, Tr.t(Sunan.FADL[idx]), 12, Ui.DIM));
        }

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                store.setAdhkarCount(key, store.adhkarCount(key) > 0 ? 0 : 1);
                rebuild();
            }
        });
        return card;
    }
}
