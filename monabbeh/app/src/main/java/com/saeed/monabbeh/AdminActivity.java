package com.saeed.monabbeh;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/**
 * The hidden admin section. Nothing here is reachable until the version row in
 * Settings has been tapped seven times, and the password is only ever kept as a
 * salted hash in the admin preferences file.
 */
public class AdminActivity extends Activity {

    private static final int REQ_SOUND = 7101;
    private LinearLayout body;
    private MediaPlayer mp;
    private TextView errLine;

    private static final String[][] SECTIONS = {
            {Admin.SEC_PRAYER, "الصلاة والمواقيت"},
            {Admin.SEC_ADHKAR, "الأذكار"},
            {Admin.SEC_PROFILE, "حسابي"},
            {Admin.SEC_CHALLENGES, "التحديات جوه المنبه"},
            {Admin.SEC_STATS, "الإحصائيات والرسوم"},
            {Admin.SEC_SOUNDS, "مكتبة الأصوات جوه المنبه"},
            {Admin.SEC_ADHKAR_CARD, "كارت الذكر في الشاشة الرئيسية"},
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("الإدارة")));
        ScrollView sc = new ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 30));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(Ui.swipe(this, 6, root));
        Ui.insets(this, root);
        gate();
    }

    private void gate() {
        body.removeAllViews();
        // no password unless he switched protection on himself
        if (Admin.lockOn(this) && !Admin.sessionUnlocked()) {
            unlockScreen();
            return;
        }
        content();
    }

    private TextView aiStatus;

    private EditText field(String hint, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Ui.DIM);
        e.setTextColor(Ui.TEXT);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT
                | (password ? InputType.TYPE_TEXT_VARIATION_PASSWORD : 0));
        e.setBackground(Ui.roundStroke(Ui.CARD2, Ui.dp(this, 12), 0xFF2A4038, Ui.dp(this, 1)));
        e.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        return e;
    }

    /** The installed version, so a wrong build is obvious on the lock screen. */
    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "";
        }
    }

    private void unlockScreen() {
        LinearLayout c = Ui.card(this);
        TextView title = Ui.section(this, Tr.t("باسورد قسم الإدارة"));
        title.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                forgotDialog();
                return true;
            }
        });
        c.addView(title);
        Ui.gap(this, c, 4);
        c.addView(Ui.text(this, Tr.t("الإصدار ") + versionName(), 11, Ui.DIM));
        Ui.gap(this, c, 6);
        c.addView(Ui.text(this, Tr.t("اضغط مطوّل على العنوان لو نسيت الباسورد."), 12, Ui.DIM));
        Ui.gap(this, c, 10);
        final EditText p1 = field(Tr.t("الباسورد"), true);
        c.addView(p1);
        Ui.gap(this, c, 8);
        errLine = Ui.text(this, "", 12, Ui.RED);
        c.addView(errLine);
        Ui.gap(this, c, 10);
        Button go = Ui.button(this, Tr.t("دخول"));
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Admin.check(AdminActivity.this, p1.getText().toString())) {
                    gate();
                } else {
                    errLine.setText(Tr.t("الباسورد غلط."));
                }
            }
        });
        c.addView(go);
        Ui.gap(this, c, 8);
        Button forgot = Ui.ghost(this, Tr.t("نسيت الباسورد"));
        forgot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                forgotDialog();
            }
        });
        c.addView(forgot);
        body.addView(c);
    }

    private void forgotDialog() {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("نسيت الباسورد"))
                .setMessage(Tr.t("هيمسح باسورد القسم وإعدادات الإدارة بس. منبهاتك وأصواتك وبياناتك مش هتتأثر، وهتبدأ من الأول بباسورد جديد."))
                .setPositiveButton(Tr.t("امسح وابدأ من جديد"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Admin.reset(AdminActivity.this);
                        gate();
                    }
                })
                .setNegativeButton(Tr.t("إلغاء"), null)
                .show();
    }

    /* ================= the section itself ================= */

    private void content() {
        body.removeAllViews();
        // which build he is actually running, right at the top of the section
        TextView ver = Ui.text(this, Tr.t("الإصدار ") + versionName(), 11, Ui.DIM);
        ver.setGravity(android.view.Gravity.CENTER);
        body.addView(ver);
        Ui.gap(this, body, 8);
        body.addView(soundsCard());
        Ui.gap(this, body, 12);
        body.addView(featuresCard());
        Ui.gap(this, body, 12);
        body.addView(prayerCard());
        Ui.gap(this, body, 12);
        body.addView(dhikrCard());
        Ui.gap(this, body, 12);
        body.addView(statsCard());
        Ui.gap(this, body, 12);
        body.addView(assistantCard());
        Ui.gap(this, body, 12);
        body.addView(accountCard());
    }

    private void preview(Uri uri) {
        stopPreview();
        try {
            mp = MediaPlayer.create(this, uri);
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

    private LinearLayout soundsCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.section(this, Tr.t("الأصوات")));
        Ui.gap(this, c, 6);
        c.addView(Ui.text(this, Tr.t("الأصوات دي بتتاح كأذان للتطبيق، وكل صوت بتضيفه بيظهر كمان في مكتبة نغمات المنبه."),
                12, Ui.DIM));
        Ui.gap(this, c, 10);

        String base = "android.resource://" + getPackageName() + "/raw/";
        String[][] bundled = {
                {base + "adhan", Tr.t("أذان كامل (مدمج)")},
                {base + "tone_soft", Tr.t("نغمة ناعمة")},
                {base + "tone_bell", Tr.t("جرس")},
                {base + "tone_alert", Tr.t("تنبيه")},
                {base + "quran_fatiha", Tr.t("سورة الفاتحة (تلاوة)")},
                {base + "quran_kahf", Tr.t("سورة الكهف (تلاوة كاملة)")},
        };
        for (int i = 0; i < bundled.length; i++) {
            final String uri = bundled[i][0];
            c.addView(soundRow(bundled[i][1], uri, null));
        }

        List<File> mine = Admin.userSounds(this);
        if (mine.isEmpty()) {
            c.addView(Ui.text(this, Tr.t("مفيش أصوات ضفتها لسه."), 12, Ui.DIM));
        }
        for (File f : mine) {
            c.addView(soundRow(Admin.label(this, f), Admin.fileUri(f), f));
        }

        Ui.gap(this, c, 10);
        Button add = Ui.button(this, Tr.t("ضيف صوت من الموبايل"));
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("audio/*");
                try {
                    startActivityForResult(i, REQ_SOUND);
                } catch (Throwable t) {
                    new AlertDialog.Builder(AdminActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                            .setMessage(Tr.t("مفيش تطبيق على الجهاز بيفتح ملفات الصوت."))
                            .setPositiveButton(Tr.t("تمام"), null).show();
                }
            }
        });
        c.addView(add);
        Ui.gap(this, c, 6);
        c.addView(Ui.text(this, Tr.t("الصوت بيتنسخ جوه مساحة التطبيق، فمش بيتأثر لو الملف الأصلي اتمسح."), 12, Ui.DIM));
        return c;
    }

    private View soundRow(String label, final String uri, final File file) {
        LinearLayout card = Ui.card(this);
        LinearLayout r = Ui.row(this);
        r.addView(Ui.text(this, label, 14, Ui.TEXT), Ui.lpW(1f));
        boolean isCurrent = uri.equals(Admin.adhanUriString(this));
        if (isCurrent) r.addView(Ui.text(this, Tr.t("أذان حالي ✔"), 12, Ui.ACCENT));
        card.addView(r);
        Ui.gap(this, card, 8);
        LinearLayout btns = Ui.row(this);
        Button play = Ui.ghost(this, "▶");
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                preview(Uri.parse(uri));
            }
        });
        btns.addView(play, Ui.lpW(0.5f));
        Button use = Ui.ghost(this, isCurrent ? Tr.t("مختار") : Tr.t("خليه أذان"));
        use.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Admin.setAdhanUri(AdminActivity.this, uri);
                Notify.ensureChannels(AdminActivity.this);
                PrayerScheduler.scheduleAll(AdminActivity.this);
                gate();
            }
        });
        btns.addView(use, Ui.lpW(1f));
        if (file != null) {
            Button del = Ui.ghost(this, Tr.t("احذف"));
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    deleteSound(file);
                }
            });
            btns.addView(del, Ui.lpW(0.6f));
        }
        card.addView(btns);
        Ui.gap(this, body, 8);
        return card;
    }

    private void deleteSound(final File f) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("تحذف الصوت؟"))
                .setMessage(Admin.label(this, f))
                .setPositiveButton(Tr.t("احذف"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String uri = Admin.fileUri(f);
                        // an alarm pointing at it falls back to the default sound
                        Store st = new Store(AdminActivity.this);
                        for (Alarm a : st.alarms()) {
                            if (uri.equals(a.sound)) {
                                a.sound = "";
                                st.upsert(a);
                                AlarmScheduler.schedule(AdminActivity.this, a);
                            }
                        }
                        if (uri.equals(Admin.adhanUriString(AdminActivity.this))) {
                            Admin.setAdhanUri(AdminActivity.this, Admin.defaultAdhan(AdminActivity.this));
                        }
                        f.delete();
                        gate();
                    }
                })
                .setNegativeButton(Tr.t("إلغاء"), null)
                .show();
    }

    private LinearLayout featuresCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.section(this, Tr.t("الميزات")));
        Ui.gap(this, c, 6);
        c.addView(Ui.text(this, Tr.t("اللي تقفله هنا بيختفي من التطبيق فعلاً: الأقسام بتتشال من الشريط العلوي وبتبقى مقفولة، والأجزاء جوه الشاشات بتتشال."),
                12, Ui.DIM));
        Ui.gap(this, c, 10);
        for (int i = 0; i < SECTIONS.length; i++) {
            final String key = SECTIONS[i][0];
            LinearLayout r = Ui.row(this);
            r.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
            r.addView(Ui.text(this, Tr.t(SECTIONS[i][1]), 15, Ui.TEXT), Ui.lpW(1f));
            Switch sw = new Switch(this);
            sw.setChecked(!Admin.hidden(this, key));
            sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton v, boolean checked) {
                    Admin.setHidden(AdminActivity.this, key, !checked);
                }
            });
            r.addView(sw);
            c.addView(r);
        }
        return c;
    }

    private LinearLayout prayerCard() {
        final LinearLayout c = Ui.card(this);
        c.addView(Ui.section(this, Tr.t("مواقيت الصلاة")));
        Ui.gap(this, c, 6);
        c.addView(Ui.text(this, Tr.t("التعديل هنا بيدخل على نفس الجدولة اللي التطبيق بيستخدمها، يعني الأذان والمنبهات المرتبطة بالصلاة بيتبعوه."),
                12, Ui.DIM));
        Ui.gap(this, c, 10);
        for (int i = 0; i < 6; i++) {
            final int idx = i;
            LinearLayout r = Ui.row(this);
            r.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            r.addView(Ui.text(this, PrayerTimes.name(i), 15, Ui.TEXT), Ui.lpW(1f));
            Button minus = Ui.ghost(this, "−");
            minus.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Admin.setOffset(AdminActivity.this, idx, Admin.offset(AdminActivity.this, idx) - 1);
                    PrayerScheduler.scheduleAll(AdminActivity.this);
                    AlarmScheduler.rescheduleAll(AdminActivity.this);
                    gate();
                }
            });
            r.addView(minus, new LinearLayout.LayoutParams(Ui.dp(this, 46), ViewGroup.LayoutParams.WRAP_CONTENT));
            final TextView val = Ui.num(this, String.valueOf(Admin.offset(this, i)), 15, Ui.ACCENT);
            val.setGravity(android.view.Gravity.CENTER);
            r.addView(val, new LinearLayout.LayoutParams(Ui.dp(this, 46), ViewGroup.LayoutParams.WRAP_CONTENT));
            Button plus = Ui.ghost(this, "+");
            plus.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Admin.setOffset(AdminActivity.this, idx, Admin.offset(AdminActivity.this, idx) + 1);
                    PrayerScheduler.scheduleAll(AdminActivity.this);
                    AlarmScheduler.rescheduleAll(AdminActivity.this);
                    gate();
                }
            });
            r.addView(plus, new LinearLayout.LayoutParams(Ui.dp(this, 46), ViewGroup.LayoutParams.WRAP_CONTENT));
            r.addView(Ui.text(this, Tr.t("د"), 12, Ui.DIM));
            c.addView(r);
        }
        Ui.gap(this, c, 10);

        LinearLayout mRow = Ui.row(this);
        mRow.addView(Ui.text(this, Tr.t("طريقة الحساب"), 15, Ui.TEXT), Ui.lpW(1f));
        Button mBtn = Ui.ghost(this, PrayerTimes.methodName(new Store(this).method()));
        mBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickMethod();
            }
        });
        mRow.addView(mBtn);
        c.addView(mRow);
        Ui.gap(this, c, 10);

        LinearLayout aRow = Ui.row(this);
        aRow.addView(Ui.text(this, Tr.t("صوت الأذان شغال"), 15, Ui.TEXT), Ui.lpW(1f));
        final Store st = new Store(this);
        Switch aSw = new Switch(this);
        aSw.setChecked(st.adhanOn());
        aSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                st.setAdhanOn(checked);
                PrayerScheduler.scheduleAll(AdminActivity.this);
            }
        });
        aRow.addView(aSw);
        c.addView(aRow);
        return c;
    }

    private void pickMethod() {
        final Store st = new Store(this);
        String[] names = PrayerTimes.methodNames();
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("طريقة الحساب"))
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        st.setMethod(which);
                        PrayerScheduler.scheduleAll(AdminActivity.this);
                        AlarmScheduler.rescheduleAll(AdminActivity.this);
                        gate();
                    }
                }).show();
    }

    private LinearLayout dhikrCard() {
        final LinearLayout c = Ui.card(this);
        c.addView(Ui.section(this, Tr.t("أذكار بعد الصلاة")));
        Ui.gap(this, c, 6);
        c.addView(Ui.text(this, Tr.t("إشعار قصير بالأذكار بعد كل صلاة، بييجي بعد الأذان بشوية عشان ميتلخبطش معاه."),
                12, Ui.DIM));
        Ui.gap(this, c, 10);
        LinearLayout masterRow = Ui.row(this);
        masterRow.addView(Ui.text(this, Tr.t("شغال"), 15, Ui.TEXT), Ui.lpW(1f));
        Switch master = new Switch(this);
        master.setChecked(Admin.dhikrMaster(this));
        master.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                Admin.setDhikrMaster(AdminActivity.this, checked);
                PrayerScheduler.scheduleAll(AdminActivity.this);
            }
        });
        masterRow.addView(master);
        c.addView(masterRow);
        Ui.gap(this, c, 6);
        for (int i = 0; i < 6; i++) {
            if (i == PrayerTimes.SUNRISE) continue;
            final int idx = i;
            LinearLayout r = Ui.row(this);
            r.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            r.addView(Ui.text(this, PrayerTimes.name(i), 14, Ui.TEXT), Ui.lpW(1f));
            Switch sw = new Switch(this);
            sw.setChecked(Admin.dhikrPrayer(this, i));
            sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton v, boolean checked) {
                    Admin.setDhikrPrayer(AdminActivity.this, idx, checked);
                    PrayerScheduler.scheduleAll(AdminActivity.this);
                }
            });
            r.addView(sw);
            c.addView(r);
        }
        Ui.gap(this, c, 8);
        LinearLayout minRow = Ui.row(this);
        minRow.addView(Ui.text(this, Tr.t("بعد الأذان بـ"), 14, Ui.TEXT), Ui.lpW(1f));
        Button minus = Ui.ghost(this, "−");
        minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Admin.setDhikrMin(AdminActivity.this, Admin.dhikrMin(AdminActivity.this) - 1);
                PrayerScheduler.scheduleAll(AdminActivity.this);
                gate();
            }
        });
        minRow.addView(minus, new LinearLayout.LayoutParams(Ui.dp(this, 44), ViewGroup.LayoutParams.WRAP_CONTENT));
        final TextView val = Ui.num(this, String.valueOf(Admin.dhikrMin(this)), 15, Ui.ACCENT);
        val.setGravity(android.view.Gravity.CENTER);
        minRow.addView(val, new LinearLayout.LayoutParams(Ui.dp(this, 44), ViewGroup.LayoutParams.WRAP_CONTENT));
        Button plus = Ui.ghost(this, "+");
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Admin.setDhikrMin(AdminActivity.this, Admin.dhikrMin(AdminActivity.this) + 1);
                PrayerScheduler.scheduleAll(AdminActivity.this);
                gate();
            }
        });
        minRow.addView(plus, new LinearLayout.LayoutParams(Ui.dp(this, 44), ViewGroup.LayoutParams.WRAP_CONTENT));
        minRow.addView(Ui.text(this, Tr.t("دقيقة"), 12, Ui.DIM));
        c.addView(minRow);
        return c;
    }

    private LinearLayout statsCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.section(this, Tr.t("إحصائيات")));
        Ui.gap(this, c, 8);
        Store st = new Store(this);
        c.addView(statRow(Tr.t("منبهات معمولة"), String.valueOf(st.alarmCount())));
        c.addView(statRow(Tr.t("منبهات رنّت"), String.valueOf(st.fireTotal())));
        c.addView(statRow(Tr.t("مرات تشغيل الأذان"), String.valueOf(Admin.adhanPlays(this))));
        Ui.gap(this, c, 8);
        c.addView(Ui.text(this, Tr.t("كل الأرقام دي محلية على الجهاز. مفيش نت ولا أي حاجة بتطلع منه."), 12, Ui.DIM));
        return c;
    }

    private View statRow(String label, String value) {
        LinearLayout r = Ui.row(this);
        r.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        r.addView(Ui.text(this, label, 14, Ui.DIM), Ui.lpW(1f));
        r.addView(Ui.num(this, value, 15, Ui.ACCENT));
        return r;
    }

    /** Where the Gemini key lives. It is never shown back in full. */
    private LinearLayout assistantCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.section(this, Tr.t("المساعد (Gemini)")));
        Ui.gap(this, c, 6);
        c.addView(Ui.text(this, Tr.t("حط مفتاح Gemini المجاني هنا. المفتاح بيتخزن مشفّر بمفتاح من Android Keystore، ومش بيظهر تاني كامل، ومش بيتبعت لأي حتة غير جوجل."),
                12, Ui.DIM));
        Ui.gap(this, c, 10);
        String masked = AiKey.masked(this);
        if (masked.length() > 0) {
            c.addView(Ui.text(this, Tr.t("المفتاح المحفوظ: ") + masked, 13, Ui.ACCENT));
            Ui.gap(this, c, 8);
            Button clear = Ui.ghost(this, Tr.t("امسح المفتاح"));
            clear.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    AiKey.clear(AdminActivity.this);
                    gate();
                }
            });
            c.addView(clear);
            Ui.gap(this, c, 8);
        }
        final EditText keyBox = field(Tr.t("الصق المفتاح هنا"), true);
        c.addView(keyBox);
        Ui.gap(this, c, 8);
        Button save = Ui.button(this, Tr.t("احفظ المفتاح"));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (AiKey.save(AdminActivity.this, keyBox.getText().toString())) {
                    gate();
                } else {
                    new AlertDialog.Builder(AdminActivity.this, android.R.style.Theme_Material_Dialog_Alert)
                            .setMessage(Tr.t("مش قادر أحفظ المفتاح على الجهاز ده."))
                            .setPositiveButton(Tr.t("تمام"), null).show();
                }
            }
        });
        c.addView(save);
        Ui.gap(this, c, 8);
        aiStatus = Ui.text(this, "", 12, Ui.DIM);
        Button tryIt = Ui.ghost(this, Tr.t("جرّب المفتاح"));
        tryIt.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (aiStatus == null) return;
                aiStatus.setTextColor(Ui.DIM);
                aiStatus.setText(Tr.t("بجرب…"));
                Ai.test(AdminActivity.this, new Ai.Callback() {
                    @Override
                    public void ok(String text) {
                        if (aiStatus == null) return;
                        aiStatus.setTextColor(Ui.ACCENT);
                        aiStatus.setText(Tr.t("المفتاح شغال ✔ ") + shortText(text));
                    }

                    @Override
                    public void fail(String arabicMessage, String technical, boolean canRetry) {
                        if (aiStatus == null) return;
                        aiStatus.setTextColor(Ui.RED);
                        aiStatus.setText(arabicMessage
                                + (technical == null || technical.length() == 0 ? "" : "\n" + technical));
                    }
                });
            }
        });
        c.addView(tryIt);
        c.addView(aiStatus);
        Ui.gap(this, c, 6);
        c.addView(Ui.text(this, Tr.t("من غيره تاب «المساعد» بيقولك إن مفيش مفتاح."), 11, Ui.DIM));
        return c;
    }

    private static String shortText(String t) {
        if (t == null) return "";
        String one = t.trim().replace('\n', ' ');
        return one.length() > 60 ? one.substring(0, 60) + "…" : one;
    }

    private LinearLayout accountCard() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.section(this, Tr.t("الحساب")));
        Ui.gap(this, c, 6);
        c.addView(Ui.text(this, Tr.t("القسم مفتوح من غير باسورد. لو عايز تقفله، شغّل الحماية وحدد باسورد — وساعتها بس هيتطلب منك تدخله."),
                12, Ui.DIM));
        Ui.gap(this, c, 10);
        LinearLayout row = Ui.row(this);
        row.addView(Ui.text(this, Tr.t("حماية القسم"), 15, Ui.TEXT), Ui.lpW(1f));
        Switch sw = new Switch(this);
        sw.setChecked(Admin.lockOn(this));
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                if (!checked) {
                    Admin.setLockOn(AdminActivity.this, false);
                    Admin.reset(AdminActivity.this);
                    gate();
                    return;
                }
                Admin.setLockOn(AdminActivity.this, true);
                if (!Admin.hasCustomPassword(AdminActivity.this)) changePassword();
                else gate();
            }
        });
        row.addView(sw);
        c.addView(row);
        if (Admin.lockOn(this)) {
            Ui.gap(this, c, 8);
            LinearLayout r2 = Ui.row(this);
            Button change = Ui.ghost(this, Tr.t("غيّر الباسورد"));
            change.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    changePassword();
                }
            });
            r2.addView(change, Ui.lpW(1f));
            Button lock = Ui.ghost(this, Tr.t("اقفل القسم"));
            lock.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Admin.lockSession();
                    gate();
                }
            });
            r2.addView(lock, Ui.lpW(1f));
            c.addView(r2);
        }
        return c;
    }

    private void changePassword() {
        final LinearLayout box = Ui.col(this);
        int pad = Ui.dp(this, 16);
        box.setPadding(pad, Ui.dp(this, 8), pad, 0);
        final EditText p1 = field(Tr.t("الباسورد الجديد"), true);
        box.addView(p1);
        Ui.gap(this, box, 8);
        final EditText p2 = field(Tr.t("تأكيد الباسورد"), true);
        box.addView(p2);
        final TextView err = Ui.text(this, "", 12, Ui.RED);
        Ui.gap(this, box, 6);
        box.addView(err);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("غيّر الباسورد"))
                .setView(box)
                .setPositiveButton(Tr.t("احفظ"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        if (!p1.getText().toString().equals(p2.getText().toString())) return;
                        Admin.setPassword(AdminActivity.this, p1.getText().toString());
                    }
                })
                .setNegativeButton(Tr.t("إلغاء"), null)
                .show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_SOUND || res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        String name = null;
        try {
            Cursor cur = getContentResolver().query(uri, null, null, null, null);
            if (cur != null) {
                int i = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0 && cur.moveToFirst()) name = cur.getString(i);
                cur.close();
            }
        } catch (Throwable ignored) {
        }
        String ext = ".ogg";
        String mime = null;
        try {
            mime = getContentResolver().getType(uri);
        } catch (Throwable ignored) {
        }
        if (mime != null) {
            if (mime.contains("mpeg")) ext = ".mp3";
            else if (mime.contains("mp4") || mime.contains("aac")) ext = ".m4a";
            else if (mime.contains("wav")) ext = ".wav";
            else if (mime.contains("ogg")) ext = ".ogg";
        }
        File saved = Admin.importSound(this, uri, name, ext);
        if (saved == null) {
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setMessage(Tr.t("مش قادر أقرا الملف ده. جرّب ملف تاني."))
                    .setPositiveButton(Tr.t("تمام"), null).show();
        }
        gate();
    }

    @Override
    protected void onPause() {
        stopPreview();
        super.onPause();
    }
}
