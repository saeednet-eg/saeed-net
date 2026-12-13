package com.saeed.monabbeh;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The weather screen: Open-Meteo, his city, no key, and it says when it was read. */
public class WeatherActivity extends Activity {

    private LinearLayout body;
    private Store store;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Weather.Now last;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        store = new Store(this);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("الطقس")));
        ScrollView sc = new ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 28));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        Ui.insets(this, root);
        paint(null, null);
        load();
    }

    private void load() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final Weather.Now n = Weather.fetch(store.lat(), store.lon());
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        paint(n, null);
                    }
                });
            }
        }).start();
    }

    private void paint(Weather.Now n, String error) {
        if (n != null) last = n;
        body.removeAllViews();

        LinearLayout card = Ui.card(this);
        if (last == null) {
            card.addView(Ui.text(this, Tr.t("بجيب الطقس…"), 15, Ui.DIM));
        } else if (!last.ok) {
            card.addView(Ui.text(this, last.error, 15, Ui.RED));
            Ui.gap(this, card, 8);
            card.addView(Ui.text(this, Tr.t("جرّب تاني لما النت يشتغل."), 12, Ui.DIM));
        } else {
            TextView t = Ui.num(this, Weather.temp(last.temp), 56, Ui.TEXT);
            t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
            t.setGravity(Gravity.CENTER);
            card.addView(t);
            TextView d = Ui.text(this, Weather.describe(last.code), 16, Ui.ACCENT);
            d.setGravity(Gravity.CENTER);
            card.addView(d);
            Ui.gap(this, card, 6);
            LinearLayout row = Ui.row(this);
            row.addView(Ui.text(this, store.city() == null ? "" : store.city(), 13, Ui.DIM), Ui.lpW(1f));
            row.addView(Ui.num(this, Tr.t("أعلى ") + Weather.temp(last.max)
                    + "  ·  " + Tr.t("أدنى ") + Weather.temp(last.min), 12, Ui.DIM));
            card.addView(row);
            Ui.gap(this, card, 6);
            card.addView(Ui.text(this, Tr.t("حاسس زي ") + Weather.temp(last.feels)
                    + "  ·  " + Tr.t("فرصة مطر ") + last.rainChance + "%", 12, Ui.DIM));
            if (last.hours.length > 0) {
                Ui.gap(this, card, 12);
                LinearLayout hours = Ui.row(this);
                for (int i = 0; i < last.hours.length; i++) {
                    LinearLayout col = Ui.col(this);
                    TextView h = Ui.num(this, last.hours[i], 11, Ui.DIM);
                    h.setGravity(Gravity.CENTER);
                    TextView v = Ui.num(this, Weather.temp(last.hourTemps[i]), 14, Ui.TEXT);
                    v.setGravity(Gravity.CENTER);
                    col.addView(h);
                    col.addView(v);
                    hours.addView(col, Ui.lpW(1f));
                }
                card.addView(hours);
            }
            Ui.gap(this, card, 8);
            card.addView(Ui.text(this, Tr.t("آخر تحديث ") + Weather.timeLabel(last.at)
                    + " · Open-Meteo", 10, Ui.DIM));
        }
        body.addView(card);
        Ui.gap(this, body, 12);

        Button again = Ui.ghost(this, Tr.t("حدّث"));
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                load();
            }
        });
        body.addView(again);
        Ui.gap(this, body, 12);
        body.addView(Ui.text(this, Tr.t("الطقس جاي من Open-Meteo (مجاني ومن غير مفتاح) وبيستخدم إحداثيات مدينتك اللي في الإعدادات."),
                11, Ui.DIM));
    }
}
