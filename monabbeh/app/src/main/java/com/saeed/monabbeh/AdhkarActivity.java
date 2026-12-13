package com.saeed.monabbeh;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class AdhkarActivity extends Activity {
    private Store store;
    private LinearLayout body;
    private int section = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        if (Ui.blockIfHidden(this, Admin.SEC_ADHKAR, Tr.t("الأذكار"))) return;
        store = new Store(this);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("الأذكار")));
        ScrollView sc = new ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 30));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(Ui.swipe(this, 2, root));
        Ui.insets(this, root);
        rebuild();
    }

    private String dayKey() {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    private String key(int item) {
        return dayKey() + "_" + section + "_" + item;
    }

    private void rebuild() {
        body.removeAllViews();

        LinearLayout tabs = Ui.row(this);
        for (int i = 0; i < Adhkar.SECTIONS.length; i++) {
            final int idx = i;
            Button b2 = i == section ? Ui.button(this, shortName(i)) : Ui.ghost(this, shortName(i));
            b2.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
            b2.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    section = idx;
                    rebuild();
                }
            });
            tabs.addView(b2, Ui.lpW(1f));
        }
        body.addView(tabs);
        Ui.gap(this, body, 12);

        Adhkar.Section sec = Adhkar.SECTIONS[section];
        int done = 0;
        for (int i = 0; i < sec.items.length; i++) {
            if (store.adhkarCount(key(i)) >= sec.items[i].count) done++;
        }
        LinearLayout head = Ui.card(this);
        head.addView(Ui.title(this, Tr.t(sec.name)));
        Ui.gap(this, head, 4);
        head.addView(Ui.text(this, Tr.t("خلصت ") + done + Tr.t(" من ") + sec.items.length + Tr.t(" — العدّاد بيتصفر كل يوم."),
                13, Ui.DIM));
        Ui.gap(this, head, 8);
        Button reset = Ui.ghost(this, Tr.t("صفّر عدّاد النهاردة"));
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                for (int i = 0; i < Adhkar.SECTIONS[section].items.length; i++) {
                    store.setAdhkarCount(key(i), 0);
                }
                rebuild();
            }
        });
        head.addView(reset);
        body.addView(head);
        Ui.gap(this, body, 10);

        for (int i = 0; i < sec.items.length; i++) {
            body.addView(itemCard(sec.items[i], i));
            Ui.gap(this, body, 10);
        }
    }

    private String shortName(int i) {
        switch (i) {
            case 0: return Tr.t("صباح");
            case 1: return Tr.t("مساء");
            case 2: return Tr.t("بعد الصلاة");
            default: return Tr.t("النوم");
        }
    }

    private View itemCard(final Adhkar.Item item, final int index) {
        final String k = key(index);
        int c = store.adhkarCount(k);
        final boolean finished = c >= item.count;

        final LinearLayout card = Ui.card(this);
        if (finished) card.setBackground(Ui.round(0xFF17352B, Ui.dp(this, 18)));

        card.addView(Ui.text(this, item.title, 13, Ui.ACCENT));
        Ui.gap(this, card, 6);
        card.addView(Ui.text(this, item.text, 17, Ui.TEXT));
        Ui.gap(this, card, 10);

        final TextView counter = Ui.num(this, finished ? Tr.t("✔ تم") : c + " / " + item.count,
                15, finished ? Ui.ACCENT : Ui.DIM);
        counter.setGravity(Gravity.CENTER);
        card.addView(counter);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int now = store.adhkarCount(k);
                if (now >= item.count) return;
                now++;
                store.setAdhkarCount(k, now);
                if (now >= item.count) {
                    store.bumpAdhkarDone(dayKey());
                    counter.setText(Tr.t("✔ تم"));
                    counter.setTextColor(Ui.ACCENT);
                    card.setBackground(Ui.round(0xFF17352B, Ui.dp(AdhkarActivity.this, 18)));
                    rebuild();
                } else {
                    counter.setText(now + " / " + item.count);
                }
            }
        });
        return card;
    }
}
