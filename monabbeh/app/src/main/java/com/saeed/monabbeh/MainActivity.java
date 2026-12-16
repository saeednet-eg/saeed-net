package com.saeed.monabbeh;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.graphics.drawable.GradientDrawable;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;

import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private Store store;
    private LinearLayout list;
    private TextView clock;
    private TextView nextLine;
    private static boolean splashShown = false;
    private String lastClockText = "";
    private String lastNextText = "";
    private long lastNextAt = 0;
    private String lastListSig = null;
    private final Handler tick = new Handler(Looper.getMainLooper());
    private final Runnable tickR = new Runnable() {
        @Override
        public void run() {
            paintClock();
            tick.postDelayed(this, 1000 - (System.currentTimeMillis() % 1000));
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        store = new Store(this);
        Notify.ensureChannels(this);

        LinearLayout root = Ui.root(this);

        // The hero: a drawn crescent with its glow, then the live clock as the
        // biggest number on the screen, with the small edit button beside it.
        LinearLayout hero = Ui.col(this);
        hero.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 6));
        Moon moon = new Moon(this);
        hero.addView(moon, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Ui.dp(this, 148)));

        LinearLayout clockRow = Ui.row(this);
        clockRow.setGravity(Gravity.CENTER_VERTICAL);
        clock = Ui.num(this, "", 44, Ui.TEXT);
        clock.setTypeface(clock.getTypeface(), android.graphics.Typeface.BOLD);
        clock.setSingleLine(true);
        clock.setAutoSizeTextTypeUniformWithConfiguration(24, 44, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        clockRow.addView(clock);
        hero.addView(clockRow);

        // The edit affordance carries its own label, right under the time it edits.
        LinearLayout bedRow = Ui.row(this);
        bedRow.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 6));
        TextView voiceLabel = Ui.text(this, "\uD83C\uDF99  " + Tr.t("منبه بالكلام"), 13, Ui.ACCENT);
        voiceLabel.setTypeface(voiceLabel.getTypeface(), android.graphics.Typeface.BOLD);
        voiceLabel.setPadding(0, 0, Ui.dp(this, 16), 0);
        voiceLabel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, VoiceActivity.class));
            }
        });
        bedRow.addView(voiceLabel);
        TextView bedLabel = Ui.text(this, "\u270E  " + Tr.t("أنام امتى؟"), 13, Ui.ACCENT);
        bedLabel.setTypeface(bedLabel.getTypeface(), android.graphics.Typeface.BOLD);
        bedRow.addView(bedLabel);
        bedRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, BedtimeActivity.class));
            }
        });
        hero.addView(bedRow);
        nextLine = Ui.text(this, "", 13, Ui.DIM);
        hero.addView(nextLine);
        root.addView(hero);

        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 10));
        TextView t = Ui.title(this, Tr.t("المنبهات"));
        top.addView(t, Ui.lpW(1f));
        Button add = Ui.button(this, Tr.t("+ منبه"));
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, EditAlarmActivity.class));
            }
        });
        top.addView(add);
        root.addView(top);

        ScrollView sc = new ScrollView(this);
        list = Ui.col(this);
        list.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 10));
        sc.addView(list);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(Ui.floatingBar(this, 0, new Runnable() {
            @Override
            public void run() {
                moreSheet();
            }
        }));
        setContentView(Ui.swipe(this, 0, root));
        Ui.insets(this, root);
        paintClock();

        if (!getSharedPreferences("monabbeh", MODE_PRIVATE).getBoolean("onboarded", false)) {
            // Onboarding owns the permission step on first run.
            startActivity(new Intent(this, OnboardingActivity.class));
        } else {
            firstRunChecks();
        }
        maybeSplash();
    }

    /** The sections that do not get their own place in the floating bar. */
    private void moreSheet() {
        final Class<?>[] targets = {PrayerActivity.class, SunanActivity.class,
                SendMeActivity.class, ProfileActivity.class, SleepStatsActivity.class,
                WeatherActivity.class, SettingsActivity.class, AssistantActivity.class};
        final String[] names = {Tr.t("الصلاة"), Tr.t("السنن"), Tr.t("إرسال مني"),
                Tr.t("حسابي"), Tr.t("إحصائيات النوم"), Tr.t("الطقس"), Tr.t("الإعدادات"),
                Tr.t("المساعد")};
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("المزيد"))
                .setItems(names, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        startActivity(new Intent(MainActivity.this, targets[which]));
                        finish();
                    }
                })
                .show();
    }

    /** True when the system asks for no motion (animation scale 0, or "remove animations"). */
    private boolean animationsOff() {
        try {
            float a = android.provider.Settings.Global.getFloat(getContentResolver(),
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            float t = android.provider.Settings.Global.getFloat(getContentResolver(),
                    android.provider.Settings.Global.TRANSITION_ANIMATION_SCALE, 1f);
            return a == 0f || t == 0f;
        } catch (Throwable e) {
            return false;
        }
    }

    /** An alarm is ringing, or this screen was opened from one: no intro, go straight in. */
    private boolean fromAlarm() {
        try {
            Intent i = getIntent();
            if (i != null && i.getBooleanExtra("from_alarm", false)) return true;
        } catch (Throwable ignored) {
        }
        return RingService.RINGING;
    }

    /**
     * Short logo intro: the mark scales up with a soft glow, then the home
     * screen comes in. Skipped entirely when animations are off, on first run,
     * and whenever an alarm is ringing.
     */
    private void maybeSplash() {
        if (splashShown) return;
        splashShown = true;
        try {
            if (fromAlarm() || animationsOff()) return;
            if (!getSharedPreferences("monabbeh", MODE_PRIVATE).getBoolean("onboarded", false)) return;
            ViewGroup host = findViewById(android.R.id.content);
            if (host == null) return;

            final FrameLayout layer = new FrameLayout(this);
            layer.setBackgroundColor(Ui.BG);
            layer.setClickable(true);

            int glowCol = Ui.ACCENT & 0x00FFFFFF;
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{glowCol, glowCol | 0x55000000, glowCol});
            gd.setShape(GradientDrawable.OVAL);
            gd.setGradientType(GradientDrawable.RADIAL_GRADIENT);
            gd.setGradientRadius(Ui.dp(this, 150));
            final View glow = new View(this);
            glow.setBackground(gd);
            int gs = Ui.dp(this, 250);
            layer.addView(glow, new FrameLayout.LayoutParams(gs, gs, Gravity.CENTER));

            final FrameLayout mark = new FrameLayout(this);
            mark.setBackground(Ui.round(Ui.CARD2, Ui.dp(this, 30)));
            ImageView logo = new ImageView(this);
            // Same artwork as the launcher icon, so the opening animation and the
            // icon on the home screen are one logo.
            logo.setImageResource(R.drawable.logo_mark);
            int ls = Ui.dp(this, 100);
            mark.addView(logo, new FrameLayout.LayoutParams(ls, ls, Gravity.CENTER));
            int ms = Ui.dp(this, 136);
            layer.addView(mark, new FrameLayout.LayoutParams(ms, ms, Gravity.CENTER));

            host.addView(layer, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            mark.setScaleX(0.62f);
            mark.setScaleY(0.62f);
            mark.setAlpha(0f);
            glow.setAlpha(0f);
            glow.animate().alpha(0.8f).setDuration(420).start();
            mark.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(520)
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            mark.animate().scaleX(1.04f).scaleY(1.04f).setDuration(170).start();
                        }
                    }).start();
            layer.postDelayed(new Runnable() {
                @Override
                public void run() {
                    layer.animate().alpha(0f).setDuration(240).withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                host.removeView(layer);
                            } catch (Throwable ignored) {
                            }
                        }
                    }).start();
                }
            }, 780);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Perms.notifRecheck(this);
        rebuild();
        paintClock();
        tick.removeCallbacks(tickR);
        tick.post(tickR);
        if (getSharedPreferences("monabbeh", MODE_PRIVATE).getBoolean("onboarded", false)) {
            // Covers the return from onboarding, where onCreate already ran.
            firstRunChecks();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        tick.removeCallbacks(tickR);
    }

    private void paintClock() {
        if (Swipe.DRAGGING) return;
        Calendar c = Calendar.getInstance();
        int h = c.get(Calendar.HOUR_OF_DAY);
        int m = c.get(Calendar.MINUTE);
        int s = c.get(Calendar.SECOND);
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        if (clock != null) {
            boolean h24 = store.hour24();
            boolean secs = store.showSeconds();
            String body;
            if (h24) {
                body = secs ? String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
                        : String.format(Locale.US, "%02d:%02d", h, m);
            } else {
                body = secs ? String.format(Locale.US, "%d:%02d:%02d", h12, m, s)
                        : String.format(Locale.US, "%d:%02d", h12, m);
            }
            String mark = h24 ? "" : (h < 12 ? Tr.t("ص") : Tr.t("م"));
            String full = body + (mark.length() > 0 ? "\u00A0" + mark : "");
            if (!full.equals(lastClockText)) {
                lastClockText = full;
                if (mark.length() == 0) {
                    clock.setText(body);
                } else {
                    // the marker rides in the same paragraph, smaller, so it keeps the
                    // digits' baseline and reads as one unit
                    android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(full);
                    int at = full.length() - mark.length();
                    sb.setSpan(new android.text.style.RelativeSizeSpan(0.42f), at, full.length(),
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new android.text.style.ForegroundColorSpan(Ui.DIM), at, full.length(),
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    clock.setText(sb);
                }
            }
        }
        // The next-alarm line needs a database read, so it refreshes on its own
        // slow cadence instead of once a second on the main thread.
        if (nextLine != null && System.currentTimeMillis() - lastNextAt > 15000) {
            lastNextAt = System.currentTimeMillis();
            Alarm a = nearest();
            String txt;
            if (a == null) {
                txt = Tr.t("مفيش منبه شغال");
            } else {
                long at = AlarmScheduler.nextTrigger(this, a, System.currentTimeMillis());
                long mins = at > 0 ? Math.max(0, (at - System.currentTimeMillis()) / 60000L) : 0;
                txt = Tr.t("المنبه الجاي ") + Ui.fmt12(a.hour, a.minute)
                        + (a.label.length() > 0 ? " — " + a.label : "")
                        + Tr.t(" • بعد ") + Ui.dur(mins);
            }
            if (!txt.equals(lastNextText)) {
                lastNextText = txt;
                nextLine.setText(txt);
            }
        }
    }

    /** The Friday Al-Kahf alarm, if he turned it on. */
    private Alarm findKahf() {
        for (Alarm a : store.alarms()) {
            if (Tr.t("الكهف").equals(a.label) && a.repeat == Alarm.maskFor(6)) return a;
        }
        return null;
    }

    private void setKahf(boolean on) {
        Alarm existing = findKahf();
        if (!on) {
            if (existing != null) {
                AlarmScheduler.cancel(this, existing);
                store.delete(existing.id);
            }
            lastListSig = null;
            rebuild();
            return;
        }
        Alarm a = existing;
        if (a == null) {
            a = new Alarm();
            a.id = System.currentTimeMillis();
            a.hour = 8;
            a.minute = 0;
        }
        a.label = Tr.t("الكهف");
        a.repeat = Alarm.maskFor(6);            // Fridays only
        a.enabled = true;
        a.sound = "android.resource://" + getPackageName() + "/raw/quran_kahf";
        store.upsert(a);
        AlarmScheduler.schedule(this, a);
        lastListSig = null;
        rebuild();
    }

    private void pickKahfTime() {
        final Alarm a = findKahf();
        if (a == null) return;
        new TimePickerDialog(this, new TimePickerDialog.OnTimeSetListener() {
            @Override
            public void onTimeSet(TimePicker view, int h, int m) {
                a.hour = h;
                a.minute = m;
                store.upsert(a);
                AlarmScheduler.schedule(MainActivity.this, a);
                lastListSig = null;
                rebuild();
                paintClock();
            }
        }, a.hour, a.minute, false).show();
    }

    private Alarm nearest() {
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

    /** Everything the alarm list and the footer card draw, in one cheap string. */
    private String listSignature() {
        StringBuilder sb = new StringBuilder();
        for (Alarm a : store.alarms()) {
            sb.append(a.id).append('|').append(a.enabled ? 1 : 0).append('|')
                    .append(a.hour).append(':').append(a.minute).append('|')
                    .append(a.label).append('|').append(a.repeat).append('|')
                    .append(a.smart ? a.window : 0).append('|')
                    .append(a.voice == null ? 0 : a.voice.length()).append('|')
                    .append(a.challenge).append(a.brief ? 1 : 0).append('|')
                    .append(a.category).append('|').append(store.firedCount(a.id)).append('|')
                    .append(a.prayer).append('|').append(a.prayerOffsetMin).append('|')
                    .append(a.fajrMode ? 1 : 0).append('|').append(a.geoMode).append('|')
                    .append(a.geoName).append(';');
        }
        sb.append(Perms.exact(this) ? 'e' : '-').append(Perms.notifications(this) ? 'n' : '-')
                .append(Perms.fullScreen(this) ? 'f' : '-').append(Perms.batteryFree(this) ? 'b' : '-')
                .append(Ui.ACCENT).append(Tr.rtl() ? 'R' : 'L')
                .append(Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
        return sb.toString();
    }

    private void rebuild() {
        String sig = listSignature();
        if (sig.equals(lastListSig) && list.getChildCount() > 0) return;
        lastListSig = sig;
        list.removeAllViews();
        if (true) {
            list.addView(adhkarCard());
            Ui.gap(this, list, 10);
        }
        List<Alarm> alarms = store.alarms();
        Collections.sort(alarms, new Comparator<Alarm>() {
            @Override
            public int compare(Alarm a, Alarm b) {
                return (a.hour * 60 + a.minute) - (b.hour * 60 + b.minute);
            }
        });
        if (alarms.isEmpty()) {
            TextView empty = Ui.text(this, Tr.t("مفيش منبهات لسه.\nاضغط \"+ منبه\" وتظبط أول منبه."), 15, Ui.DIM);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(this, 30), 0, Ui.dp(this, 30));
            list.addView(empty);
        }
        for (final Alarm a : alarms) {
            list.addView(card(a));
            Ui.gap(this, list, 10);
        }
        list.addView(footerCard());
    }

    /** One dhikr, chosen by the hour, in large type; tapping opens the full list. */
    private View adhkarCard() {
        LinearLayout c = Ui.card(this);
        int total = 0;
        for (Adhkar.Section s : Adhkar.SECTIONS) total += s.items.length;
        if (total == 0) return c;
        int pick = (int) ((System.currentTimeMillis() / 3600000L) % total);
        Adhkar.Section sec = null;
        Adhkar.Item item = null;
        for (Adhkar.Section s : Adhkar.SECTIONS) {
            if (pick < s.items.length) {
                sec = s;
                item = s.items[pick];
                break;
            }
            pick -= s.items.length;
        }
        if (item == null) return c;
        c.addView(Ui.section(this, Tr.t("أذكار الساعة")));
        Ui.gap(this, c, 2);
        c.addView(Ui.text(this, sec.name, 12, Ui.DIM));
        Ui.gap(this, c, 8);
        TextView t = Ui.text(this, item.text, 17, Ui.TEXT);
        t.setLineSpacing(Ui.dp(this, 7), 1f);
        // a long verse must not push the list off the screen
        t.setMaxLines(6);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(t);
        Ui.gap(this, c, 6);
        c.addView(Ui.text(this, Tr.t("اضغط لفتح كل الأذكار"), 12, Ui.DIM));
        c.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, AdhkarActivity.class));
            }
        });
        return c;
    }

    private View card(final Alarm a) {
        LinearLayout c = Ui.card(this);

        LinearLayout row = Ui.row(this);
        String head;
        int size;
        if (a.fajrMode) {
            head = Tr.t("فجر + سحور");
            size = 20;
        } else if (a.prayer > 0) {
            head = a.prayerText();
            size = 20;
        } else if (a.geoMode > 0) {
            head = (a.geoMode == 2 ? Tr.t("لما أسيب ") : Tr.t("لما أوصل "))
                    + (a.geoName.length() > 0 ? a.geoName : "📍");
            size = 20;
        } else {
            head = Ui.fmt12(a.hour, a.minute);
            size = 34;
        }
        TextView time = Ui.num(this, head, size, a.enabled ? Ui.TEXT : Ui.DIM);
        time.setTypeface(time.getTypeface(), android.graphics.Typeface.BOLD);
        row.addView(time, Ui.lpW(1f));

        Switch sw = new Switch(this);
        sw.setChecked(a.enabled);
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                a.enabled = checked;
                store.upsert(a);
                AlarmScheduler.schedule(MainActivity.this, a);
                rebuild();
                paintClock();
            }
        });
        row.addView(sw);
        c.addView(row);

        if (a.label.length() > 0) c.addView(Ui.text(this, a.label, 15, Ui.TEXT));
        c.addView(Ui.text(this, a.repeatText(), 13, Ui.DIM));

        StringBuilder chips = new StringBuilder();
        if (a.smart) chips.append(Tr.t("⏰ ذكي ")).append(a.window).append(Tr.t(" د  "));
        if (a.voice.length() > 0) chips.append(Tr.t("🎙️ رسالتك  "));
        if (a.challenge == 1) chips.append(Tr.t("✍️ مسألة حساب  "));
        if (a.challenge == 2) chips.append(Tr.t("🚶 10 خطوات  "));
        if (a.brief) chips.append(Tr.t("🔊 بريف صوتي"));
        if (a.category != null && a.category.length() > 0) chips.append("  🏷️ ").append(a.category);
        if (chips.length() > 0) {
            Ui.gap(this, c, 6);
            c.addView(Ui.text(this, chips.toString().trim(), 13, Ui.ACCENT));
        }

        if (a.enabled) {
            long next = AlarmScheduler.nextTrigger(this, a, System.currentTimeMillis());
            if (next > 0) {
                long mins = (next - System.currentTimeMillis()) / 60000L;
                c.addView(Ui.text(this, Tr.t("بعد ") + Ui.dur(mins), 13, Ui.DIM));
            }
        }

        c.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, EditAlarmActivity.class);
                i.putExtra("id", a.id);
                startActivity(i);
            }
        });
        c.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                showActions(a);
                return true;
            }
        });
        return c;
    }

    private void showActions(final Alarm a) {
        String[] items = {Tr.t("تعديل"), Tr.t("نسخ المنبه"), Tr.t("احذف")};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Ui.fmt12(a.hour, a.minute))
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            Intent i = new Intent(MainActivity.this, EditAlarmActivity.class);
                            i.putExtra("id", a.id);
                            startActivity(i);
                        } else if (which == 1) {
                            Alarm copy = copyOf(a);
                            store.upsert(copy);
                            AlarmScheduler.schedule(MainActivity.this, copy);
                            rebuild();
                            paintClock();
                        } else {
                            confirmDelete(a);
                        }
                    }
                }).show();
    }

    private Alarm copyOf(Alarm a) {
        Alarm n = new Alarm();
        n.id = System.currentTimeMillis();
        n.hour = a.hour;
        n.minute = a.minute;
        n.repeat = a.repeat;
        n.label = a.label;
        n.sound = a.sound;
        n.smart = a.smart;
        n.window = a.window;
        n.voice = a.voice;
        n.challenge = a.challenge;
        n.brief = a.brief;
        n.enabled = a.enabled;
        n.gradual = a.gradual;
        n.gradualSeconds = a.gradualSeconds;
        n.vibrate = a.vibrate;
        n.snoozeMin = a.snoozeMin;
        n.snoozeMax = a.snoozeMax;
        n.backup = a.backup;
        n.backupMin = a.backupMin;
        n.category = a.category;
        n.date = a.date;
        return n;
    }

    private void confirmDelete(final Alarm a) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("تحذف المنبه؟"))
                .setMessage(Ui.fmt12(a.hour, a.minute) + (a.label.length() > 0 ? " - " + a.label : ""))
                .setPositiveButton(Tr.t("احذف"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        AlarmScheduler.cancel(MainActivity.this, a);
                        store.delete(a.id);
                        rebuild();
                        paintClock();
                    }
                })
                .setNegativeButton(Tr.t("إلغاء"), null)
                .show();
    }

    private View footerCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.section(this, Tr.t("عشان المنبه يرن في ميعاده")));
        Ui.gap(this, c, 6);
        boolean exact = Perms.exact(this);
        boolean notif = Perms.notifications(this);
        boolean batt = Perms.batteryFree(this);
        boolean fs = Perms.fullScreen(this);
        StringBuilder sb = new StringBuilder();
        sb.append(exact ? Tr.t("✔ إذن المنبهات الدقيقة شغال.")
                : Perms.exactAuto(this)
                        ? Tr.t("إذن المنبهات الدقيقة بيجي للتطبيق تلقائيًا على النسخة دي. لو المفتاح في صفحة النظام باين مقفول، سيبك منه — المنبه بيضبط عادي.")
                        : Tr.t("إذن المنبهات الدقيقة مش ممنوح، فالمنبه بيتظبط على أقرب وقت ممكن — هيرن على أي حال."));
        sb.append("\n");
        sb.append(notif ? Tr.t("✔ الإشعارات مسموحة.") : Perms.notifStatusText(this));
        sb.append("\n");
        sb.append(fs ? Tr.t("✔ شاشة الرنين الكاملة مسموحة.") : Tr.t("✘ شاشة الرنين الكاملة مش مسموحة — ممكن تظهر كإشعار بس."));
        sb.append("\n");
        sb.append(batt ? Tr.t("✔ التطبيق مستثنى من تحسين البطارية.") : Tr.t("يفضّل تخرج التطبيق من تحسين البطارية."));
        c.addView(Ui.text(this, sb.toString(), 13, exact && notif && fs ? Ui.DIM : Ui.TEXT));
        Ui.gap(this, c, 10);

        LinearLayout row = Ui.row(this);
        Button p1 = Ui.ghost(this, Tr.t("إذن المنبهات"));
        p1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.openExact(MainActivity.this);
            }
        });
        row.addView(p1, Ui.lpW(1f));
        Button p2 = Ui.ghost(this, Tr.t("الإشعارات"));
        p2.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Requests the runtime permission while the system still allows a
                // dialog, and opens the app's notification page once it does not.
                Perms.notifAction(MainActivity.this, 11);
            }
        });
        row.addView(p2, Ui.lpW(1f));
        c.addView(row);
        Ui.gap(this, c, 4);
        LinearLayout row2 = Ui.row(this);
        Button p3 = Ui.ghost(this, Tr.t("الشاشة الكاملة"));
        p3.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.openFullScreen(MainActivity.this);
            }
        });
        row2.addView(p3, Ui.lpW(1f));
        Button p4 = Ui.ghost(this, Tr.t("البطارية"));
        p4.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.openBattery(MainActivity.this);
            }
        });
        row2.addView(p4, Ui.lpW(1f));
        c.addView(row2);
        Ui.gap(this, c, 6);
        Button bed = Ui.ghost(this, Tr.t("أنام امتى؟"));
        bed.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(MainActivity.this, BedtimeActivity.class));
                } catch (Throwable t) {
                    new AlertDialog.Builder(MainActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                            .setMessage(Tr.t("مش قادر أفتح الشاشة دي على النسخة دي."))
                            .setPositiveButton(Tr.t("تمام"), null).show();
                }
            }
        });
        c.addView(bed);

        /* Al-Kahf on Fridays: opt-in, off by default, a real Friday alarm */
        Ui.gap(this, c, 10);
        LinearLayout kahfRow = Ui.row(this);
        kahfRow.addView(Ui.text(this, Tr.t("سورة الكهف كل جمعة"), 14, Ui.TEXT), Ui.lpW(1f));
        final Alarm kahf = findKahf();
        Switch kSw = new Switch(this);
        kSw.setChecked(kahf != null && kahf.enabled);
        kSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                setKahf(checked);
            }
        });
        kahfRow.addView(kSw);
        c.addView(kahfRow);
        if (kahf != null && kahf.enabled) {
            Ui.gap(this, c, 6);
            Button kTime = Ui.ghost(this, Tr.t("وقت الكهف: ") + Ui.fmt12(kahf.hour, kahf.minute));
            kTime.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pickKahfTime();
                }
            });
            c.addView(kTime);
        }
        return c;
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == 11) Perms.notifResult(this, res, req);
        rebuild();
    }

    private void firstRunChecks() {
        SharedPreferences sp = getSharedPreferences("monabbeh", MODE_PRIVATE);
        if (Build.VERSION.SDK_INT >= 33 && !Perms.runtimeGranted(this)
                && !sp.getBoolean("asked_notif", false)) {
            sp.edit().putBoolean("asked_notif", true).apply();
            Perms.notifAction(this, 11);
        }
        if (Build.VERSION.SDK_INT >= 34 && !Perms.fullScreen(this) && !sp.getBoolean("warned_fs", false)) {
            try {
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null && !nm.canUseFullScreenIntent()) {
                    sp.edit().putBoolean("warned_fs", true).apply();
                    new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle(Tr.t("شاشة الرنين الكاملة"))
                            .setMessage(Tr.t("عشان شاشة المنبه تظهر فوق شاشة القفل، فعّل \"الشاشات الكاملة\" للتطبيق."))
                            .setPositiveButton(Tr.t("افتح الإعدادات"), new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d, int w) {
                                    Perms.openFullScreen(MainActivity.this);
                                }
                            })
                            .setNegativeButton(Tr.t("بعدين"), null)
                            .show();
                }
            } catch (Exception ignored) {
            }
        }
        if (!Perms.exact(this)) {
            // One reminder per app launch, pointing at the real system page.
            SharedPreferences s2 = getSharedPreferences("monabbeh", MODE_PRIVATE);
            if (!s2.getBoolean("warned_exact", false)) {
                s2.edit().putBoolean("warned_exact", true).apply();
                new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle(Tr.t("إذن المنبهات الدقيقة"))
                        .setMessage(Tr.t("المنبه محتاج إذن \"المنبهات والتذكيرات\" عشان يرن في ميعاده بالظبط. هيفتحلك صفحة الإذن."))
                        .setPositiveButton(Tr.t("افتح الصفحة"), new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                Perms.openExact(MainActivity.this);
                            }
                        })
                        .setNegativeButton(Tr.t("بعدين"), null)
                        .show();
            }
        }
    }
}
