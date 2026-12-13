package com.saeed.monabbeh;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.saeed.monabbeh.data.FireRow;

import java.util.List;

/**
 * «إحصائيات النوم»: what the phone actually knows, which is when the alarms rang.
 * No sleep stages, no quality score, no invented numbers.
 */
public class SleepStatsActivity extends Activity {

    private LinearLayout body;
    private Store store;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        store = new Store(this);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("إحصائيات النوم")));
        ScrollView sc = new ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 28));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(Ui.swipe(this, 4, root));
        Ui.insets(this, root);
        paint();
    }

    private void paint() {
        body.removeAllViews();
        List<FireRow> fires = store.fires();
        SleepStats st = SleepStats.compute(fires, System.currentTimeMillis());
        st.lateRings = SleepStats.countLate(fires, store.alarms(), System.currentTimeMillis());

        LinearLayout card = Ui.card(this);
        card.addView(Ui.section(this, Tr.t("آخر 14 يوم")));
        Ui.gap(this, card, 8);
        if (st.daysWithData == 0) {
            card.addView(Ui.text(this, Tr.t("لسه مفيش منبه رنّ. أول ما منبه يرن، الأرقام هنا هتبدأ تظهر."), 14, Ui.DIM));
        } else {
            stat(card, Tr.t("متوسط وقت الصحيان"), st.avgWakeMin >= 0
                    ? Ui.fmt12(st.avgWakeMin / 60, st.avgWakeMin % 60) : "—");
            stat(card, Tr.t("ثبات المواعيد"), st.spreadMin >= 0
                    ? ("± " + st.spreadMin + " " + Tr.t("دقيقة")) : "—");
            stat(card, Tr.t("أيام فيها رنّة"), String.valueOf(st.daysWithData));
            stat(card, Tr.t("إجمالي الرنّات"), String.valueOf(st.totalRings));
            stat(card, Tr.t("رنّات متأخرة عن ميعادها"), String.valueOf(st.lateRings));
        }
        body.addView(card);
        Ui.gap(this, body, 12);

        if (st.daysWithData > 0) {
            LinearLayout chartCard = Ui.card(this);
            chartCard.addView(Ui.section(this, Tr.t("وقت الصحيان آخر 7 أيام")));
            Ui.gap(this, chartCard, 10);
            int[] values = new int[7];
            for (int i = 0; i < 7; i++) values[i] = st.last7[i] < 0 ? 0 : st.last7[i];
            ChartView chart = new ChartView(this, values, Ui.ACCENT);
            chartCard.addView(chart, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    Ui.dp(this, 120)));
            Ui.gap(this, chartCard, 6);
            LinearLayout labels = Ui.row(this);
            for (int i = 0; i < 7; i++) {
                TextView t = Ui.num(this, st.last7[i] < 0 ? "—"
                        : Ui.fmt12(st.last7[i] / 60, st.last7[i] % 60), 9, Ui.DIM);
                t.setGravity(Gravity.CENTER);
                labels.addView(t, Ui.lpW(1f));
            }
            chartCard.addView(labels);
            Ui.gap(this, chartCard, 6);
            LinearLayout days = Ui.row(this);
            for (int i = 0; i < 7; i++) {
                TextView t = Ui.num(this, st.last7Labels[i], 9, Ui.DIM);
                t.setGravity(Gravity.CENTER);
                days.addView(t, Ui.lpW(1f));
            }
            chartCard.addView(days);
            body.addView(chartCard);
            Ui.gap(this, body, 12);
        }

        LinearLayout note = Ui.card(this);
        note.addView(Ui.text(this, Tr.t("الأرقام دي محسوبة من وقت ما المنبه رن فعلاً على الجهاز. التطبيق مابيقيسش مراحل نوم ولا جودة نوم — الموبايل مش جهاز طبي."),
                12, Ui.DIM));
        body.addView(note);
    }

    private void stat(LinearLayout card, String label, String value) {
        LinearLayout r = Ui.row(this);
        r.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        r.addView(Ui.text(this, label, 14, Ui.TEXT), Ui.lpW(1f));
        TextView v = Ui.num(this, value, 15, Ui.ACCENT);
        v.setTypeface(v.getTypeface(), android.graphics.Typeface.BOLD);
        r.addView(v);
        card.addView(r);
    }
}
