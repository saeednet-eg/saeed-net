package com.saeed.monabbeh;

import android.app.Activity;
import android.content.Intent;
import android.media.MediaPlayer;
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
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

public class PrayerActivity extends Activity {
    private Store store;
    private LinearLayout body;
    private MediaPlayer mp;
    private final Button[] preBtns = new Button[6];
    private final int[] preVals = {0, 5, 10, 15, 20, 30};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        if (Ui.blockIfHidden(this, Admin.SEC_PRAYER, Tr.t("الصلاة"))) return;
        store = new Store(this);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("الصلاة")));
        ScrollView sc = new ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 30));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(Ui.swipe(this, 1, root));
        Ui.insets(this, root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        rebuild();
    }

    private void rebuild() {
        body.removeAllViews();

        LinearLayout head = Ui.card(this);
        LinearLayout row = Ui.row(this);
        LinearLayout col = Ui.col(this);
        col.addView(Ui.title(this, store.city()));
        col.addView(Ui.text(this, PrayerTimes.methodName(store.method()), 13, Ui.DIM));
        row.addView(col, Ui.lpW(1f));
        Button edit = Ui.ghost(this, Tr.t("تغيير"));
        edit.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(PrayerActivity.this, SettingsActivity.class));
            }
        });
        row.addView(edit);
        head.addView(row);
        body.addView(head);
        Ui.gap(this, body, 12);

        double[] t = PrayerTimes.today(store.lat(), store.lon(), store.method());
        for (int i = 0; i < t.length; i++) t[i] += Admin.offset(this, i) / 60.0;
        Calendar now = Calendar.getInstance();
        double nowH = now.get(Calendar.HOUR_OF_DAY) + now.get(Calendar.MINUTE) / 60.0;
        int next = -1;
        for (int i = 0; i < 6; i++) {
            if (i == PrayerTimes.SUNRISE) continue;
            if (t[i] > nowH) {
                next = i;
                break;
            }
        }
        double nextTime = next >= 0 ? t[next] : t[PrayerTimes.FAJR];
        double diff = nextTime - nowH;
        if (diff < 0) diff += 24;

        LinearLayout times = Ui.card(this);
        times.addView(Ui.section(this, Tr.t("مواقيت النهاردة")));
        Ui.gap(this, times, 4);
        times.addView(Ui.text(this, Tr.t("علّم كل صلاة صليتها — بيتحسب في «حسابي»."), 12, Ui.DIM));
        Ui.gap(this, times, 8);
        for (int i = 0; i < 6; i++) {
            LinearLayout r = Ui.row(this);
            boolean isNext = (i == next);
            TextView name = Ui.text(this, PrayerTimes.name(i), 16, isNext ? Ui.ACCENT : Ui.TEXT);
            TextView val = Ui.text(this, PrayerTimes.hhmm12(t[i]), 16, isNext ? Ui.ACCENT : Ui.TEXT);
            if (isNext) {
                name.setTypeface(name.getTypeface(), android.graphics.Typeface.BOLD);
                val.setTypeface(val.getTypeface(), android.graphics.Typeface.BOLD);
            }
            r.addView(name, Ui.lpW(1f));
            r.addView(val);
            if (i != PrayerTimes.SUNRISE) {
                final int pidx = i;
                final boolean marked = store.prayed(dayKey(), pidx);
                TextView mark = Ui.text(this, marked ? "✔" : Tr.t("تم"), 13, marked ? Ui.ACCENT : Ui.DIM);
                mark.setGravity(Gravity.CENTER);
                mark.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
                mark.setBackground(marked ? Ui.round(0xFF17352B, Ui.dp(this, 10))
                        : Ui.roundStroke(Ui.CARD2, Ui.dp(this, 10), 0xFF2A4038, Ui.dp(this, 1)));
                mark.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        store.setPrayed(dayKey(), pidx, !store.prayed(dayKey(), pidx));
                        rebuild();
                    }
                });
                LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mp.setMarginStart(Ui.dp(this, 10));
                r.addView(mark, mp);
            }
            r.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));
            times.addView(r);
        }
        Ui.gap(this, times, 6);
        if (next >= 0) {
            int mins = (int) Math.round(diff * 60);
            times.addView(Ui.text(this, Tr.t("الباقي على ") + PrayerTimes.name(next) + ": " + Ui.dur(mins), 13, Ui.DIM));
        }
        Ui.gap(this, times, 4);
        times.addView(Ui.text(this, Tr.t("المواقيت محسوبة على الموبايل بالحسابات الفلكية، بدون نت."), 12, Ui.DIM));
        body.addView(times);
        Ui.gap(this, body, 12);

        LinearLayout adhan = Ui.card(this);
        LinearLayout arow = Ui.row(this);
        arow.addView(Ui.section(this, Tr.t("تنبيه الأذان")), Ui.lpW(1f));
        Switch sw = new Switch(this);
        sw.setChecked(store.adhanOn());
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                store.setAdhanOn(checked);
                PrayerScheduler.scheduleAll(PrayerActivity.this);
                rebuild();
            }
        });
        arow.addView(sw);
        adhan.addView(arow);
        Ui.gap(this, adhan, 8);
        adhan.addView(Ui.text(this, Tr.t("صوت كل صلاة"), 14, Ui.TEXT));
        Ui.gap(this, adhan, 6);
        for (int i = 0; i < 6; i++) {
            if (i == PrayerTimes.SUNRISE) continue;
            final int idx = i;
            LinearLayout r = Ui.row(this);
            r.addView(Ui.text(this, PrayerTimes.name(i), 15, Ui.TEXT), Ui.lpW(1f));
            Switch ps = new Switch(this);
            ps.setChecked(store.prayerOn(i));
            ps.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton v, boolean checked) {
                    store.setPrayerOn(idx, checked);
                    PrayerScheduler.scheduleAll(PrayerActivity.this);
                }
            });
            r.addView(ps);
            r.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            adhan.addView(r);

            LinearLayout sndRow = Ui.row(this);
            sndRow.setPadding(0, 0, 0, Ui.dp(this, 6));
            final Button bAdhan = Ui.ghost(this, Tr.t("الأذان"));
            final Button bChime = Ui.ghost(this, Tr.t("نغمة قصيرة"));
            Button bPlay = Ui.ghost(this, "▶");
            bAdhan.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    store.setPrayerSound(idx, "adhan");
                    rebuild();
                }
            });
            bChime.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    store.setPrayerSound(idx, "chime");
                    rebuild();
                }
            });
            bPlay.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    preview("chime".equals(store.prayerSound(idx)));
                }
            });
            boolean isChime = "chime".equals(store.prayerSound(idx));
            paintSound(bAdhan, !isChime);
            paintSound(bChime, isChime);
            sndRow.addView(bAdhan, Ui.lpW(1f));
            sndRow.addView(bChime, Ui.lpW(1f));
            sndRow.addView(bPlay, new LinearLayout.LayoutParams(Ui.dp(this, 46),
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            adhan.addView(sndRow);
        }
        Ui.gap(this, adhan, 10);
        adhan.addView(Ui.text(this, Tr.t("تذكير قبل الأذان"), 14, Ui.TEXT));
        Ui.gap(this, adhan, 6);
        LinearLayout pre = Ui.row(this);
        for (int i = 0; i < preVals.length; i++) {
            final int v = preVals[i];
            final Button btn = Ui.ghost(this, v == 0 ? Tr.t("بدون") : v + Tr.t(" د"));
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    store.setPreMin(v);
                    PrayerScheduler.scheduleAll(PrayerActivity.this);
                    paintPre();
                }
            });
            preBtns[i] = btn;
            pre.addView(btn, Ui.lpW(1f));
        }
        adhan.addView(pre);
        paintPre();
        body.addView(adhan);
        Ui.gap(this, body, 12);

        LinearLayout adh = Ui.card(this);
        adh.addView(Ui.section(this, Tr.t("الأذكار")));
        Ui.gap(this, adh, 6);
        adh.addView(Ui.text(this, Tr.t("أذكار الصباح والمساء وبعد الصلاة والنوم مع عدّاد لكل ذكر."), 13, Ui.DIM));
        Ui.gap(this, adh, 8);
        Button open = Ui.button(this, Tr.t("افتح الأذكار"));
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(PrayerActivity.this, AdhkarActivity.class));
            }
        });
        adh.addView(open);
        body.addView(adh);
    }

    private void paintSound(Button b, boolean on) {
        if (b == null) return;
        b.setBackground(on ? Ui.round(Ui.ACCENT, Ui.dp(this, 14))
                : Ui.roundStroke(Ui.CARD2, Ui.dp(this, 14), 0xFF2A4038, Ui.dp(this, 1)));
        b.setTextColor(on ? Ui.ON_ACCENT : Ui.TEXT);
    }

    /** Plays whichever sound is selected for the prayer he is looking at. */
    private void preview(boolean chime) {
        stopPreview();
        try {
            mp = MediaPlayer.create(this, chime ? R.raw.tone_bell : R.raw.adhan);
            if (mp != null) {
                mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                    @Override
                    public void onCompletion(MediaPlayer m) {
                        stopPreview();
                    }
                });
                mp.start();
            }
        } catch (Throwable ignored) {
        }
    }

    private void stopPreview() {
        try {
            if (mp != null) {
                if (mp.isPlaying()) mp.stop();
                mp.release();
            }
        } catch (Throwable ignored) {
        }
        mp = null;
    }

    @Override
    protected void onPause() {
        stopPreview();
        super.onPause();
    }

    private String dayKey() {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    private void paintPre() {
        int cur = store.preMin();
        for (int i = 0; i < preBtns.length; i++) {
            boolean on = preVals[i] == cur;
            if (preBtns[i] == null) continue;
            preBtns[i].setBackground(on ? Ui.round(Ui.ACCENT, Ui.dp(this, 14))
                    : Ui.roundStroke(Ui.CARD2, Ui.dp(this, 14), 0xFF2A4038, Ui.dp(this, 1)));
            preBtns[i].setTextColor(on ? 0xFF06120E : Ui.TEXT);
        }
    }
}
