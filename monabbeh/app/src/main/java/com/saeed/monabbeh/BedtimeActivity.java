package com.saeed.monabbeh;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.TimePicker;

import java.util.Calendar;
import java.util.List;

/**
 * «أنام امتى؟» — the bedtimes that put a whole number of 90-minute cycles
 * before the wake time. Plain arithmetic on the clock, nothing measured.
 */
public class BedtimeActivity extends Activity {

    private Store store;
    private LinearLayout body;
    private double sleepHours = 7.5;
    private TextView wakeValue;
    private int wakeHour = 7;
    private int wakeMinute = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        store = new Store(this);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("أنام امتى؟")));
        ScrollView sc = new ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 30));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        Ui.insets(this, root);
        rebuild();
    }

    private int wakeMinutes() {
        return wakeHour * 60 + wakeMinute;
    }

    /** One of the two little stat cards under the dial. */
    private void fillStat(LinearLayout card, String label, String value) {
        card.removeAllViews();
        card.addView(Ui.text(this, label, 12, Ui.DIM));
        Ui.gap(this, card, 4);
        TextView v = Ui.num(this, value, 22, Ui.TEXT);
        v.setTypeface(v.getTypeface(), android.graphics.Typeface.BOLD);
        card.addView(v);
    }

    private String hhmm(int minutes) {
        int m = ((minutes % 1440) + 1440) % 1440;
        return Ui.fmt12(m / 60, m % 60);
    }

    private void rebuild() {
        body.removeAllViews();

        // The sleep dial, first: drag the ring, see the bedtime and the wake time.
        LinearLayout dialCard = Ui.card(this);
        dialCard.addView(Ui.section(this, Tr.t("كام ساعة عايز تنام؟")));
        Ui.gap(this, dialCard, 4);
        final Dial dial = new Dial(this);
        dial.setHours(sleepHours);
        dialCard.addView(dial, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Ui.dp(this, 210)));
        final LinearLayout stats = Ui.row(this);
        final LinearLayout bedCard = Ui.card(this);
        Ui.gap(this, dialCard, 8);
        dialCard.addView(stats);
        stats.addView(bedCard, Ui.lpW(1f));

        final Runnable paint = new Runnable() {
            @Override
            public void run() {
                Calendar now = Calendar.getInstance();
                int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
                int mins = (int) Math.round(dial.hours() * 60);
                int wakeAt = nowMin + mins;
                fillStat(bedCard, Tr.t("لو نمت دلوقتي تصحى"), hhmm(wakeAt));
                // the dial owns the wake time from here on
                wakeHour = (wakeAt / 60) % 24;
                wakeMinute = wakeAt % 60;
                if (wakeValue != null) wakeValue.setText(hhmm(wakeAt));
                sleepHours = dial.hours();
            }
        };
        dial.setOnChange(new Dial.OnChange() {
            @Override
            public void onHours(double hours) {
                paint.run();
            }
        });
        paint.run();
        Ui.gap(this, dialCard, 10);
        Button makeAlarm = Ui.button(this, Tr.t("ظبّط منبه على وقت الصحيان"));
        makeAlarm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Calendar now = Calendar.getInstance();
                int wakeAt = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
                        + (int) Math.round(dial.hours() * 60);
                Intent i = new Intent(BedtimeActivity.this, EditAlarmActivity.class);
                i.putExtra("hour", (wakeAt / 60) % 24);
                i.putExtra("minute", wakeAt % 60);
                startActivity(i);
            }
        });
        dialCard.addView(makeAlarm);
        body.addView(dialCard);
        Ui.gap(this, body, 12);

        LinearLayout wake = Ui.card(this);
        wake.addView(Ui.section(this, Tr.t("هتصحى الساعة")));
        Ui.gap(this, wake, 8);
        final TextView val = Ui.num(this, hhmm(wakeMinutes()), 34, Ui.ACCENT);
        wakeValue = val;
        val.setGravity(android.view.Gravity.CENTER);
        wake.addView(val);
        Ui.gap(this, wake, 8);
        Button pick = Ui.ghost(this, Tr.t("غيّر ميعاد الصحيان"));
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new TimePickerDialog(BedtimeActivity.this,
                        new TimePickerDialog.OnTimeSetListener() {
                            @Override
                            public void onTimeSet(TimePicker view, int h, int m) {
                                wakeHour = h;
                                wakeMinute = m;
                                rebuild();
                            }
                        }, wakeHour, wakeMinute, false).show();
            }
        });
        wake.addView(pick);
        body.addView(wake);
        Ui.gap(this, body, 12);

        LinearLayout times = Ui.card(this);
        times.addView(Ui.section(this, Tr.t("أحسن أوقات النوم")));
        Ui.gap(this, times, 6);
        times.addView(Ui.text(this, Tr.t("دورة النوم حوالي 90 دقيقة، وبنحسب 15 دقيقة للدخول في النوم. الأوقات دي حساب بسيط على الساعة — مش قياس لنومك."),
                12, Ui.DIM));
        Ui.gap(this, times, 10);
        for (int cycles = 6; cycles >= 4; cycles--) {
            int bed = wakeMinutes() - cycles * 90 - 15;
            LinearLayout r = Ui.row(this);
            r.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            r.addView(Ui.num(this, hhmm(bed), 18, cycles == 6 ? Ui.ACCENT : Ui.TEXT), Ui.lpW(1f));
            r.addView(Ui.text(this, cycles + Tr.t(" دورات (") + (cycles * 90 / 60) + Tr.t(" ساعة و") 
                    + ((cycles * 90) % 60 == 0 ? "0" : String.valueOf((cycles * 90) % 60)) + Tr.t(" د)"), 12, Ui.DIM));
            times.addView(r);
        }
        Ui.gap(this, times, 10);
        times.addView(Ui.text(this, Tr.t("لو عايز تنام دلوقتي، أحسن تصحى:"), 13, Ui.TEXT));
        Ui.gap(this, times, 6);
        Calendar now = Calendar.getInstance();
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        for (int cycles = 4; cycles <= 6; cycles++) {
            int wakeAt = nowMin + cycles * 90 + 15;
            LinearLayout r = Ui.row(this);
            r.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            r.addView(Ui.num(this, hhmm(wakeAt), 16, Ui.ACCENT), Ui.lpW(1f));
            r.addView(Ui.text(this, cycles + Tr.t(" دورات"), 12, Ui.DIM));
            times.addView(r);
        }
        body.addView(times);
        Ui.gap(this, body, 12);

        LinearLayout rem = Ui.card(this);
        rem.addView(Ui.section(this, Tr.t("تذكير النوم")));
        Ui.gap(this, rem, 6);
        rem.addView(Ui.text(this, Tr.t("منبه يومي قبل وقت النوم بشوية، عشان تلحق تنام في الوقت اللي اخترته."), 12, Ui.DIM));
        Ui.gap(this, rem, 10);
        final int bed = wakeMinutes() - 6 * 90 - 15;
        Button set = Ui.button(this, Tr.t("ظبّط تذكير قبل ") + hhmm(bed));
        set.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setBedtimeReminder(bed);
            }
        });
        rem.addView(set);
        body.addView(rem);
    }

    /** Stores the reminder as a real daily alarm, so it goes through the same scheduler. */
    private void setBedtimeReminder(int minutes) {
        int m = ((minutes % 1440) + 1440) % 1440;
        Alarm found = null;
        List<Alarm> all = store.alarms();
        for (Alarm a : all) {
            if (Tr.t("وقت النوم").equals(a.label) && a.repeat == 0x7F) {
                found = a;
                break;
            }
        }
        if (found == null) {
            found = new Alarm();
            found.id = System.currentTimeMillis();
            found.label = Tr.t("وقت النوم");
            found.repeat = 0x7F;
        }
        found.hour = m / 60;
        found.minute = m % 60;
        found.enabled = true;
        store.upsert(found);
        AlarmScheduler.schedule(this, found);
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("تمام"))
                .setMessage(Tr.t("التذكير اتظبط كل يوم ") + hhmm(m) + ".")
                .setPositiveButton(Tr.t("تمام"), null)
                .show();
    }
}
