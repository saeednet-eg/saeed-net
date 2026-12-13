package com.saeed.monabbeh;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.TimePicker;

import java.io.File;

public class EditAlarmActivity extends Activity {
    private Store store;
    private Alarm alarm;
    private boolean isNew;
    private TextView timeText;
    private TextView repeatText;
    private EditText labelBox;
    private LinearLayout daysRow;
    private TextView voiceLabel;
    private MediaRecorder rec;
    private MediaPlayer player;
    private boolean recording;
    private boolean customDays;
    private TextView soundName;
    private TextView dateLabel;
    private TextView geoLabel;
    private LinearLayout prayerBox;
    private Button[] modeBtns;
    private Button[] prayerBtns;
    private TextView offsetVal;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        store = new Store(this);
        long id = getIntent().getLongExtra("id", 0);
        alarm = id > 0 ? store.find(id) : null;
        isNew = alarm == null;
        if (isNew) {
            alarm = new Alarm();
            // a time handed over from the sleep dial, so "set an alarm for then" is one tap
            int presetHour = getIntent().getIntExtra("hour", -1);
            int presetMinute = getIntent().getIntExtra("minute", -1);
            if (presetHour >= 0 && presetMinute >= 0) {
                alarm.hour = presetHour;
                alarm.minute = presetMinute;
                alarm.enabled = true;
            }
            alarm.id = System.currentTimeMillis();
            alarm.hour = 7;
            alarm.minute = 0;
        }

        LinearLayout root = Ui.root(this);
        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 8));
        TextView title = Ui.title(this, isNew ? Tr.t("منبه جديد") : Tr.t("تعديل المنبه"));
        top.addView(title, Ui.lpW(1f));
        root.addView(top);

        ScrollView sc = new ScrollView(this);
        LinearLayout body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 30));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        /* time */
        LinearLayout timeCard = Ui.card(this);
        timeText = Ui.text(this, Ui.fmt12(alarm.hour, alarm.minute), 40, Ui.ACCENT);
        timeText.setTypeface(timeText.getTypeface(), android.graphics.Typeface.BOLD);
        timeText.setGravity(Gravity.CENTER);
        timeCard.addView(timeText);
        timeCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickTime();
            }
        });
        body.addView(timeCard);
        Ui.gap(this, body, 12);

        /* how the time is decided: a clock, a prayer, or Fajr mode */
        LinearLayout modeCard = Ui.card(this);
        modeCard.addView(Ui.section(this, Tr.t("إزاي يتحدد الوقت")));
        Ui.gap(this, modeCard, 8);
        Button mClock = Ui.ghost(this, Tr.t("ساعة محددة"));
        Button mPrayer = Ui.ghost(this, Tr.t("مرتبط بصلاة"));
        Button mFajr = Ui.ghost(this, Tr.t("وضع الفجر"));
        modeBtns = new Button[]{mClock, mPrayer, mFajr};
        LinearLayout modeRow = Ui.row(this);
        modeRow.addView(mClock, Ui.lpW(1f));
        modeRow.addView(mPrayer, Ui.lpW(1f));
        modeRow.addView(mFajr, Ui.lpW(1f));
        modeCard.addView(modeRow);
        Ui.gap(this, modeCard, 8);

        prayerBox = Ui.col(this);
        prayerBox.addView(Ui.text(this, Tr.t("الصلاة اللي المنبه يتبعها"), 13, Ui.DIM));
        Ui.gap(this, prayerBox, 6);
        prayerBtns = new Button[6];
        for (int row = 0; row < 2; row++) {
            LinearLayout pr = Ui.row(this);
            for (int col = 0; col < 3; col++) {
                final int pi = row * 3 + col;
                Button pb = Ui.ghost(this, PrayerTimes.name(pi));
                prayerBtns[pi] = pb;
                pb.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        alarm.prayer = pi + 1;
                        alarm.fajrMode = false;
                        paintTiming();
                        refreshTimeText();
                    }
                });
                pr.addView(pb, Ui.lpW(1f));
            }
            prayerBox.addView(pr);
        }
        Ui.gap(this, prayerBox, 8);
        LinearLayout offRow = Ui.row(this);
        Button minus = Ui.ghost(this, "−5");
        minus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alarm.prayerOffsetMin = Math.max(-120, alarm.prayerOffsetMin - 5);
                paintTiming();
                refreshTimeText();
            }
        });
        offsetVal = Ui.num(this, "", 15, Ui.ACCENT);
        offsetVal.setGravity(Gravity.CENTER);
        Button plus = Ui.ghost(this, "+5");
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alarm.prayerOffsetMin = Math.min(120, alarm.prayerOffsetMin + 5);
                paintTiming();
                refreshTimeText();
            }
        });
        offRow.addView(minus, Ui.lpW(0.6f));
        offRow.addView(offsetVal, Ui.lpW(1f));
        offRow.addView(plus, Ui.lpW(0.6f));
        prayerBox.addView(offRow);
        Ui.gap(this, prayerBox, 6);
        prayerBox.addView(Ui.text(this, Tr.t("الوقت بيتحسب كل يوم من مواقيت المكان اللي في الإعدادات، فلو سافرت أو اتغير التوقيت الصيفي بيتظبط لوحده."),
                12, Ui.DIM));
        modeCard.addView(prayerBox);

        mClock.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alarm.prayer = 0;
                alarm.fajrMode = false;
                paintTiming();
                refreshTimeText();
            }
        });
        mPrayer.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alarm.fajrMode = false;
                if (alarm.prayer <= 0) alarm.prayer = PrayerTimes.FAJR + 1;
                paintTiming();
                refreshTimeText();
            }
        });
        mFajr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alarm.fajrMode = true;
                alarm.prayer = 0;
                paintTiming();
                refreshTimeText();
            }
        });
        body.addView(modeCard);
        Ui.gap(this, body, 12);

        /* repeat */
        LinearLayout repCard = Ui.card(this);
        repCard.addView(Ui.section(this, Tr.t("التكرار")));
        Ui.gap(this, repCard, 8);
        repeatText = Ui.text(this, alarm.repeatText(), 15, Ui.TEXT);
        repCard.addView(repeatText);
        Ui.gap(this, repCard, 8);
        LinearLayout repRow = Ui.row(this);
        Button once = Ui.ghost(this, Tr.t("مرة واحدة"));
        once.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alarm.repeat = 0;
                customDays = false;
                refreshRepeat();
            }
        });
        Button every = Ui.ghost(this, Tr.t("كل يوم"));
        every.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alarm.repeat = 0x7F;
                customDays = false;
                refreshRepeat();
            }
        });
        Button custom = Ui.ghost(this, Tr.t("أيام محددة"));
        custom.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Open the day chips: "every day" is the starting point, then he
                // turns off the days he does not want.
                customDays = true;
                if (alarm.repeat == 0) alarm.repeat = 0x7F;
                refreshRepeat();
            }
        });
        repRow.addView(once, Ui.lpW(1f));
        repRow.addView(every, Ui.lpW(1f));
        repRow.addView(custom, Ui.lpW(1f));
        repCard.addView(repRow);
        Ui.gap(this, repCard, 8);

        daysRow = Ui.row(this);
        daysRow.setWeightSum(7f);
        for (int i = 0; i < 7; i++) {
            final int idx = i;
            final TextView d = Ui.text(this, Alarm.dayName(i).substring(0, 2), 13, Ui.DIM);
            d.setGravity(Gravity.CENTER);
            d.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            d.setLayoutParams(p);
            d.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    alarm.repeat ^= Alarm.maskFor(idx);
                    customDays = true;
                    refreshRepeat();
                }
            });
            daysRow.addView(d);
        }
        repCard.addView(daysRow);
        Ui.gap(this, repCard, 8);
        dateLabel = Ui.text(this, dateText(), 13, Ui.DIM);
        repCard.addView(dateLabel);
        Ui.gap(this, repCard, 6);
        LinearLayout dateRow = Ui.row(this);
        Button pickDate = Ui.ghost(this, Tr.t("تاريخ محدد"));
        pickDate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickDate();
            }
        });
        dateRow.addView(pickDate, Ui.lpW(1f));
        Button clearDate = Ui.ghost(this, Tr.t("بدون تاريخ"));
        clearDate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alarm.date = 0;
                dateLabel.setText(dateText());
            }
        });
        dateRow.addView(clearDate, Ui.lpW(1f));
        repCard.addView(dateRow);
        body.addView(repCard);
        Ui.gap(this, body, 12);

        /* place alarm */
        LinearLayout geoCard = Ui.card(this);
        geoCard.addView(Ui.section(this, Tr.t("منبه مكان")));
        Ui.gap(this, geoCard, 6);
        geoCard.addView(Ui.text(this, Tr.t("بيرن لما توصل مكان أو تسيبه، بدل ميعاد ثابت. بيستخدم خدمة تحديد المواقع في الموبايل، فلازم تسمح بالموقع. لو التطبيق مقفول من البطارية أو الموبايل بيقلل التحديث، ممكن يتأخر شوية — وده بيختلف من موبايل لموبايل."),
                12, Ui.DIM));
        Ui.gap(this, geoCard, 8);
        geoLabel = Ui.text(this, geoText(), 14, Ui.TEXT);
        geoCard.addView(geoLabel);
        Ui.gap(this, geoCard, 8);
        LinearLayout geoModeRow = Ui.row(this);
        Button gOff = Ui.ghost(this, Tr.t("مقفول"));
        Button gIn = Ui.ghost(this, Tr.t("لما أوصل"));
        Button gOut = Ui.ghost(this, Tr.t("لما أسيب"));
        gOff.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alarm.geoMode = 0;
                geoLabel.setText(geoText());
            }
        });
        gIn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alarm.geoMode = 1;
                geoLabel.setText(geoText());
            }
        });
        gOut.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                alarm.geoMode = 2;
                geoLabel.setText(geoText());
            }
        });
        geoModeRow.addView(gOff, Ui.lpW(1f));
        geoModeRow.addView(gIn, Ui.lpW(1f));
        geoModeRow.addView(gOut, Ui.lpW(1f));
        geoCard.addView(geoModeRow);
        Ui.gap(this, geoCard, 8);
        LinearLayout geoBtnRow = Ui.row(this);
        Button gPick = Ui.ghost(this, Tr.t("اختار المكان"));
        gPick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickPlace();
            }
        });
        geoBtnRow.addView(gPick, Ui.lpW(1f));
        Button gMap = Ui.ghost(this, Tr.t("شوف على الخريطة"));
        gMap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOnMap();
            }
        });
        geoBtnRow.addView(gMap, Ui.lpW(1f));
        geoCard.addView(geoBtnRow);
        Ui.gap(this, geoCard, 8);
        geoCard.addView(Ui.text(this, geoTextNote(), 12, Ui.DIM));
        body.addView(geoCard);
        Ui.gap(this, body, 12);

        /* label */
        LinearLayout labelCard = Ui.card(this);
        labelCard.addView(Ui.section(this, Tr.t("اسم المنبه (اختياري)")));
        Ui.gap(this, labelCard, 8);
        labelBox = new EditText(this);
        labelBox.setText(alarm.label);
        labelBox.setHint(Tr.t("مثال: الشغل"));
        labelBox.setHintTextColor(Ui.DIM);
        labelBox.setTextColor(Ui.TEXT);
        labelBox.setSingleLine(true);
        labelBox.setBackground(Ui.roundStroke(Ui.CARD2, Ui.dp(this, 12), 0xFF2A4038, Ui.dp(this, 1)));
        labelBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        labelCard.addView(labelBox);
        body.addView(labelCard);
        Ui.gap(this, body, 12);

        /* sound */
        LinearLayout sndCard = Ui.card(this);
        sndCard.addView(Ui.section(this, Tr.t("الصوت")));
        Ui.gap(this, sndCard, 8);
        Button pick = Ui.ghost(this, Tr.t("اختر نغمة المنبه"));
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, Tr.t("نغمة المنبه"));
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
                i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
                if (alarm.sound.length() > 0) {
                    i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(alarm.sound));
                }
                try {
                    startActivityForResult(i, 1001);
                } catch (Exception ignored) {
                }
            }
        });
        sndCard.addView(pick);
        Ui.gap(this, sndCard, 8);
        soundName = Ui.text(this, soundText(), 13, Ui.DIM);
        sndCard.addView(soundName);
        Ui.gap(this, sndCard, 8);
        Button fileBtn = Ui.ghost(this, Tr.t("نغمة من ملفات الموبايل"));
        fileBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("audio/*");
                try {
                    startActivityForResult(i, 1002);
                } catch (Exception ignored) {
                }
            }
        });
        sndCard.addView(fileBtn);
        Ui.gap(this, sndCard, 10);
        sndCard.addView(Ui.text(this, Tr.t("أصوات جاهزة"), 14, Ui.TEXT));
        Ui.gap(this, sndCard, 6);
        final String[] libKeys = {"", "tone_soft", "tone_bell", "tone_alert", "quran_fatiha", "quran_kahf"};
        final String[] libNames = {Tr.t("النغمة الافتراضية"), Tr.t("ناعم"), Tr.t("جرس"), Tr.t("تنبيه"),
                Tr.t("الفاتحة (تلاوة)"), Tr.t("الكهف (تلاوة)")};
        LinearLayout libRow = Ui.row(this);
        for (int i = 0; i < libKeys.length; i++) {
            final String key = libKeys[i];
            Button lb = Ui.ghost(this, libNames[i]);
            lb.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
            lb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    alarm.sound = key.length() == 0 ? ""
                            : "android.resource://" + getPackageName() + "/raw/" + key;
                    if (soundName != null) soundName.setText(soundText());
                }
            });
            libRow.addView(lb, Ui.lpW(1f));
        }
        sndCard.addView(libRow);

        // sounds he added from the admin section, plus the bundled recitation
        if (!Admin.hidden(this, Admin.SEC_SOUNDS)) {
            java.util.List<File> mine = Admin.userSounds(this);
            if (!mine.isEmpty()) {
                Ui.gap(this, sndCard, 8);
                sndCard.addView(Ui.text(this, Tr.t("أصواتي"), 14, Ui.TEXT));
                Ui.gap(this, sndCard, 6);
                LinearLayout myRow = Ui.row(this);
                int shown = 0;
                for (final File f : mine) {
                    Button mb = Ui.ghost(this, Admin.label(this, f));
                    mb.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
                    mb.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            alarm.sound = Admin.fileUri(f);
                            if (soundName != null) soundName.setText(soundText());
                        }
                    });
                    myRow.addView(mb, Ui.lpW(1f));
                    shown++;
                    if (shown % 2 == 0) {
                        sndCard.addView(myRow);
                        myRow = Ui.row(this);
                    }
                }
                if (shown % 2 != 0) sndCard.addView(myRow);
            }
        }
        body.addView(sndCard);
        Ui.gap(this, body, 12);

        /* voice */
        LinearLayout voiceCard = Ui.card(this);
        voiceCard.addView(Ui.section(this, Tr.t("رسالة صوتية بدل النغمة")));
        Ui.gap(this, voiceCard, 6);
        voiceCard.addView(Ui.text(this, Tr.t("سجّل رسالة قصيرة (حتى 30 ثانية) وهتلاقيها هي اللي ترن بدل النغمة."), 13, Ui.DIM));
        Ui.gap(this, voiceCard, 8);
        voiceLabel = Ui.text(this, alarm.voice.length() > 0 ? Tr.t("في رسالة مسجلة ✔") : Tr.t("مفيش رسالة مسجلة"), 13,
                alarm.voice.length() > 0 ? Ui.ACCENT : Ui.DIM);
        voiceCard.addView(voiceLabel);
        Ui.gap(this, voiceCard, 8);
        LinearLayout vRow = Ui.row(this);
        final Button recBtn = Ui.ghost(this, Tr.t("● سجّل"));
        recBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (recording) stopRecording();
                else startRecording();
                recBtn.setText(recording ? Tr.t("■ وقّف التسجيل") : Tr.t("● سجّل"));
            }
        });
        vRow.addView(recBtn, Ui.lpW(1f));
        Button playBtn = Ui.ghost(this, Tr.t("▶ اسمع"));
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                playVoice();
            }
        });
        vRow.addView(playBtn, Ui.lpW(1f));
        Button delBtn = Ui.ghost(this, Tr.t("احذف"));
        delBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                deleteVoice();
            }
        });
        vRow.addView(delBtn, Ui.lpW(1f));
        voiceCard.addView(vRow);
        body.addView(voiceCard);
        Ui.gap(this, body, 12);

        /* smart wake */
        LinearLayout smartCard = Ui.card(this);
        LinearLayout smartRow = Ui.row(this);
        smartRow.addView(Ui.section(this, Tr.t("الاستيقاظ الذكي")), Ui.lpW(1f));
        Switch smartSw = new Switch(this);
        smartSw.setChecked(alarm.smart);
        smartCard.addView(smartRow);
        smartRow.addView(smartSw);
        Ui.gap(this, smartCard, 6);
        smartCard.addView(Ui.text(this, Tr.t("بيرن أول ما يحس بحركة في نافذة قبل الميعاد بدل الميعاد بالظبط. لو محسّش بحركة، بيرن في الميعاد عادي. بيعتمد على حساسات الموبايل بس."), 13, Ui.DIM));
        Ui.gap(this, smartCard, 8);
        final LinearLayout winRow = Ui.row(this);
        final Button[] wins = new Button[3];
        final int[] vals = {10, 20, 30};
        for (int i = 0; i < 3; i++) {
            final int minutes = vals[i];
            final Button wb = Ui.ghost(this, minutes + Tr.t(" دقيقة"));
            wb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    alarm.window = minutes;
                    paintWindow(wins, vals, alarm.window);
                }
            });
            wins[i] = wb;
            winRow.addView(wb, Ui.lpW(1f));
        }
        smartCard.addView(winRow);
        paintWindow(wins, vals, alarm.window);
        smartSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                alarm.smart = checked;
                winRow.setVisibility(checked ? View.VISIBLE : View.GONE);
            }
        });
        winRow.setVisibility(alarm.smart ? View.VISIBLE : View.GONE);
        body.addView(smartCard);
        Ui.gap(this, body, 12);

        /* challenge */
        boolean showChallenges = !Admin.hidden(this, Admin.SEC_CHALLENGES);
        if (!showChallenges) alarm.challenge = 0;
        LinearLayout chCard = Ui.card(this);
        chCard.addView(Ui.section(this, Tr.t("تحدي الإيقاف")));
        Ui.gap(this, chCard, 8);
        final int[] chv = {0, 1, 2, 3, 4, 5, 6, 7, 8};
        final String[] chn = {Tr.t("بدون"), Tr.t("مسألة حساب"), Tr.t("10 خطوات"),
                Tr.t("حفظ أرقام"), Tr.t("ترتيب أرقام"), Tr.t("تكرار تسلسل"),
                Tr.t("هز الموبايل"), Tr.t("مسح كود"), Tr.t("صورة")};
        final Button[] chs = new Button[chv.length];
        LinearLayout chRow = null;
        for (int i = 0; i < chv.length; i++) {
            if (i % 3 == 0) {
                chRow = Ui.row(this);
                chCard.addView(chRow);
                Ui.gap(this, chCard, 6);
            }
            final int v2 = chv[i];
            final Button cb = Ui.ghost(this, chn[i]);
            cb.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
            cb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    alarm.challenge = v2;
                    paintSelected(chs, chv, alarm.challenge);
                    if (v2 == 2 && checkSelfPermission("android.permission.ACTIVITY_RECOGNITION")
                            != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{"android.permission.ACTIVITY_RECOGNITION"}, 2101);
                    }
                }
            });
            chs[i] = cb;
            chRow.addView(cb, Ui.lpW(1f));
        }
        paintSelected(chs, chv, alarm.challenge);
        Ui.gap(this, chCard, 10);
        chCard.addView(Ui.text(this, Tr.t("الصعوبة"), 14, Ui.TEXT));
        Ui.gap(this, chCard, 6);
        final int[] lvVals = {0, 1, 2};
        final String[] lvNames = {Tr.t("سهل"), Tr.t("متوسط"), Tr.t("صعب")};
        chCard.addView(chipRow(lvVals, lvNames, alarm.difficulty, new IntSetter() {
            @Override
            public void set(int v) {
                alarm.difficulty = v;
            }
        }));
        Ui.gap(this, chCard, 6);
        chCard.addView(Ui.text(this, Tr.t("تحدي الخطوات محتاج إذن \"النشاط البدني\" وحساس خطوات في الموبايل. لو مش متاح، هيظهرلك زر إيقاف."), 13, Ui.DIM));
        body.addView(chCard);
        Ui.gap(this, body, 12);

        /* brief */
        LinearLayout briefCard = Ui.card(this);
        LinearLayout briefRow = Ui.row(this);
        briefRow.addView(Ui.section(this, Tr.t("بريف صوتي بعد الإيقاف")), Ui.lpW(1f));
        Switch briefSw = new Switch(this);
        briefSw.setChecked(alarm.brief);
        briefSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                alarm.brief = checked;
                if (checked && checkSelfPermission("android.permission.READ_CALENDAR")
                        != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{"android.permission.READ_CALENDAR"}, 2102);
                }
            }
        });
        briefRow.addView(briefSw);
        briefCard.addView(briefRow);
        Ui.gap(this, briefCard, 6);
        briefCard.addView(Ui.text(this, Tr.t("بيقولك الساعة كام، وأحداث اليوم من التقويم (لو الإذن ممنوح)، والجو من Open-Meteo (محتاج نت)."), 13, Ui.DIM));
        body.addView(briefCard);
        Ui.gap(this, body, 18);

        /* gradual volume */
        LinearLayout gradCard = Ui.card(this);
        LinearLayout gradRow = Ui.row(this);
        gradRow.addView(Ui.section(this, Tr.t("صوت متدرج")), Ui.lpW(1f));
        Switch gradSw = new Switch(this);
        gradSw.setChecked(alarm.gradual);
        gradSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                alarm.gradual = checked;
            }
        });
        gradRow.addView(gradSw);
        gradCard.addView(gradRow);
        Ui.gap(this, gradCard, 6);
        gradCard.addView(Ui.text(this, Tr.t("يبدأ واطي ويعلى بالتدريج."), 13, Ui.DIM));
        Ui.gap(this, gradCard, 8);
        final int[] gradVals = {15, 30, 60};
        final String[] gradNames = {"15 " + Tr.t("ثانية"), "30 " + Tr.t("ثانية"), "60 " + Tr.t("ثانية")};
        gradCard.addView(chipRow(gradVals, gradNames, alarm.gradualSeconds, new IntSetter() {
            @Override
            public void set(int v) {
                alarm.gradualSeconds = v;
            }
        }));
        body.addView(gradCard);
        Ui.gap(this, body, 12);

        /* vibration + snooze */
        LinearLayout miscCard = Ui.card(this);
        LinearLayout vibRow = Ui.row(this);
        vibRow.addView(Ui.text(this, Tr.t("اهتزاز"), 15, Ui.TEXT), Ui.lpW(1f));
        Switch vibSw = new Switch(this);
        vibSw.setChecked(alarm.vibrate);
        vibSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                alarm.vibrate = checked;
            }
        });
        vibRow.addView(vibSw);
        miscCard.addView(vibRow);
        Ui.gap(this, miscCard, 10);
        miscCard.addView(Ui.section(this, Tr.t("التأجيل")));
        Ui.gap(this, miscCard, 6);
        miscCard.addView(Ui.text(this, Tr.t("مدة التأجيل"), 14, Ui.TEXT));
        Ui.gap(this, miscCard, 6);
        final int[] snVals = {5, 10, 15, 20};
        final String[] snNames = {"5 " + Tr.t("دقيقة"), "10 " + Tr.t("دقيقة"),
                "15 " + Tr.t("دقيقة"), "20 " + Tr.t("دقيقة")};
        miscCard.addView(chipRow(snVals, snNames, alarm.snoozeMin, new IntSetter() {
            @Override
            public void set(int v) {
                alarm.snoozeMin = v;
            }
        }));
        Ui.gap(this, miscCard, 8);
        miscCard.addView(Ui.text(this, Tr.t("عدد مرات التأجيل"), 14, Ui.TEXT));
        Ui.gap(this, miscCard, 6);
        final int[] cntVals = {1, 3, 5};
        final String[] cntNames = {"1", "3", "5"};
        miscCard.addView(chipRow(cntVals, cntNames, alarm.snoozeMax, new IntSetter() {
            @Override
            public void set(int v) {
                alarm.snoozeMax = v;
            }
        }));
        body.addView(miscCard);
        Ui.gap(this, body, 12);

        /* backup alarm */
        LinearLayout bkCard = Ui.card(this);
        LinearLayout bkRow = Ui.row(this);
        bkRow.addView(Ui.section(this, Tr.t("منبه احتياطي")), Ui.lpW(1f));
        Switch bkSw = new Switch(this);
        bkSw.setChecked(alarm.backup);
        bkSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                alarm.backup = checked;
            }
        });
        bkRow.addView(bkSw);
        bkCard.addView(bkRow);
        Ui.gap(this, bkCard, 6);
        bkCard.addView(Ui.text(this, Tr.t("لو المنبه رن ومااتقفلش، هيرن تاني لوحده."), 13, Ui.DIM));
        Ui.gap(this, bkCard, 8);
        final int[] bkVals = {3, 5, 10};
        final String[] bkNames = {"3 " + Tr.t("دقيقة"), "5 " + Tr.t("دقيقة"), "10 " + Tr.t("دقيقة")};
        bkCard.addView(chipRow(bkVals, bkNames, alarm.backupMin, new IntSetter() {
            @Override
            public void set(int v) {
                alarm.backupMin = v;
            }
        }));
        body.addView(bkCard);
        Ui.gap(this, body, 12);

        /* category */
        LinearLayout catCard = Ui.card(this);
        catCard.addView(Ui.section(this, Tr.t("التصنيف")));
        Ui.gap(this, catCard, 8);
        final String[] cats = {"", Tr.t("شغل"), Tr.t("شخصي"), Tr.t("صحة"), Tr.t("دراسة")};
        LinearLayout catRow = Ui.row(this);
        for (int i = 0; i < cats.length; i++) {
            final String cat = cats[i];
            Button cb2 = Ui.ghost(this, cat.length() == 0 ? Tr.t("بدون") : cat);
            cb2.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
            cb2.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    alarm.category = cat;
                    rebuildCats(catRow, cats, cat);
                }
            });
            catRow.addView(cb2, Ui.lpW(1f));
        }
        catCard.addView(catRow);
        rebuildCats(catRow, cats, alarm.category);
        body.addView(catCard);
        Ui.gap(this, body, 12);

        paintTiming();
        refreshTimeText();

        Button save = Ui.button(this, isNew ? Tr.t("أضف المنبه") : Tr.t("احفظ التعديلات"));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        });
        body.addView(save);

        if (!isNew) {
            Ui.gap(this, body, 10);
            Button del = Ui.ghost(this, Tr.t("احذف المنبه"));
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    AlarmScheduler.cancel(EditAlarmActivity.this, alarm);
                    store.delete(alarm.id);
                    finish();
                }
            });
            body.addView(del);
        }

        setContentView(root);
        Ui.insets(this, root);
        refreshRepeat();
    }

    private interface IntSetter {
        void set(int v);
    }

    /** A row of chips where exactly one is selected. */
    private LinearLayout chipRow(final int[] vals, final String[] names, final int current,
                                 final IntSetter setter) {
        final LinearLayout row = Ui.row(this);
        final Button[] btns = new Button[vals.length];
        for (int i = 0; i < vals.length; i++) {
            final int v = vals[i];
            final Button b = Ui.ghost(this, names[i]);
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    setter.set(v);
                    for (int k = 0; k < vals.length; k++) {
                        boolean on = vals[k] == v;
                        btns[k].setBackground(on ? Ui.round(Ui.ACCENT, Ui.dp(EditAlarmActivity.this, 14))
                                : Ui.roundStroke(Ui.CARD2, Ui.dp(EditAlarmActivity.this, 14), Ui.STROKE,
                                Ui.dp(EditAlarmActivity.this, 1)));
                        btns[k].setTextColor(on ? Ui.ON_ACCENT : Ui.TEXT);
                    }
                }
            });
            btns[i] = b;
            row.addView(b, Ui.lpW(1f));
        }
        for (int k = 0; k < vals.length; k++) {
            boolean on = vals[k] == current;
            btns[k].setBackground(on ? Ui.round(Ui.ACCENT, Ui.dp(this, 14))
                    : Ui.roundStroke(Ui.CARD2, Ui.dp(this, 14), Ui.STROKE, Ui.dp(this, 1)));
            btns[k].setTextColor(on ? Ui.ON_ACCENT : Ui.TEXT);
        }
        return row;
    }

    private void rebuildCats(LinearLayout row, String[] cats, String current) {
        for (int i = 0; i < row.getChildCount() && i < cats.length; i++) {
            View v = row.getChildAt(i);
            if (!(v instanceof Button)) continue;
            boolean on = cats[i].equals(current == null ? "" : current);
            v.setBackground(on ? Ui.round(Ui.ACCENT, Ui.dp(this, 14))
                    : Ui.roundStroke(Ui.CARD2, Ui.dp(this, 14), Ui.STROKE, Ui.dp(this, 1)));
            ((Button) v).setTextColor(on ? Ui.ON_ACCENT : Ui.TEXT);
        }
    }

    private String soundText() {
        if (alarm.sound == null || alarm.sound.length() == 0) return Tr.t("النغمة الافتراضية");
        String s = alarm.sound;
        int cut = s.lastIndexOf('/');
        if (cut >= 0 && cut < s.length() - 1) s = s.substring(cut + 1);
        return Tr.t("النغمة: ") + s;
    }

    private String dateText() {
        if (alarm.date <= 0) return Tr.t("من غير تاريخ — بيتكرر حسب التكرار.");
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d MMM yyyy", new java.util.Locale("ar"));
        return Tr.t("مرة واحدة يوم ") + f.format(new java.util.Date(alarm.date));
    }

    private void pickDate() {
        final java.util.Calendar c = java.util.Calendar.getInstance();
        if (alarm.date > 0) c.setTimeInMillis(alarm.date);
        new android.app.DatePickerDialog(this, new android.app.DatePickerDialog.OnDateSetListener() {
            @Override
            public void onDateSet(android.widget.DatePicker view, int year, int month, int day) {
                java.util.Calendar t = java.util.Calendar.getInstance();
                t.set(year, month, day, 0, 0, 0);
                t.set(java.util.Calendar.MILLISECOND, 0);
                alarm.date = t.getTimeInMillis();
                alarm.repeat = 0;
                customDays = false;
                refreshRepeat();
                if (dateLabel != null) dateLabel.setText(dateText());
            }
        }, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH),
                c.get(java.util.Calendar.DAY_OF_MONTH)).show();
    }

    private void paintWindow(Button[] wins, int[] vals, int cur) {
        for (int i = 0; i < wins.length; i++) {
            boolean on = vals[i] == cur;
            wins[i].setBackground(on ? Ui.round(Ui.ACCENT, Ui.dp(this, 14))
                    : Ui.roundStroke(Ui.CARD2, Ui.dp(this, 14), 0xFF2A4038, Ui.dp(this, 1)));
            wins[i].setTextColor(on ? 0xFF06120E : Ui.TEXT);
        }
    }

    private void paintSelected(Button[] btns, int[] vals, int cur) {
        for (int i = 0; i < btns.length; i++) {
            boolean on = vals[i] == cur;
            btns[i].setBackground(on ? Ui.round(Ui.ACCENT, Ui.dp(this, 14))
                    : Ui.roundStroke(Ui.CARD2, Ui.dp(this, 14), 0xFF2A4038, Ui.dp(this, 1)));
            btns[i].setTextColor(on ? 0xFF06120E : Ui.TEXT);
        }
    }

    private void refreshRepeat() {
        repeatText.setText(alarm.repeatText());
        boolean showDays = customDays || (alarm.repeat != 0 && alarm.repeat != 0x7F);
        daysRow.setVisibility(showDays ? View.VISIBLE : View.GONE);
        if (daysRow.getChildCount() == 7) {
            for (int i = 0; i < 7; i++) {
                TextView d = (TextView) daysRow.getChildAt(i);
                boolean on = (alarm.repeat & Alarm.maskFor(i)) != 0;
                d.setTextColor(on ? Ui.ACCENT : Ui.DIM);
                d.setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            }
        }
    }

    private void pickTime() {
        new TimePickerDialog(this, new TimePickerDialog.OnTimeSetListener() {
            @Override
            public void onTimeSet(TimePicker view, int hourOfDay, int minute) {
                alarm.hour = hourOfDay;
                alarm.minute = minute;
                timeText.setText(Ui.fmt12(alarm.hour, alarm.minute));
            }
        }, alarm.hour, alarm.minute, true).show();
    }

    private void startRecording() {
        if (checkSelfPermission("android.permission.RECORD_AUDIO") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, 2001);
            return;
        }
        try {
            File f = new File(getFilesDir(), "voice_" + alarm.id + ".m4a");
            rec = new MediaRecorder();
            rec.setAudioSource(MediaRecorder.AudioSource.MIC);
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            rec.setOutputFile(f.getAbsolutePath());
            rec.prepare();
            rec.start();
            recording = true;
            voiceLabel.setText(Tr.t("جاري التسجيل…"));
            voiceLabel.setTextColor(Ui.RED);
            h.postDelayed(stopRec, 30000);
        } catch (Exception e) {
            recording = false;
            voiceLabel.setText(Tr.t("التسجيل مش متاح على الجهاز."));
            voiceLabel.setTextColor(Ui.RED);
        }
    }

    private final Runnable stopRec = new Runnable() {
        @Override
        public void run() {
            if (recording) stopRecording();
        }
    };

    private void stopRecording() {
        h.removeCallbacks(stopRec);
        recording = false;
        try {
            if (rec != null) {
                rec.stop();
                rec.release();
            }
        } catch (Exception ignored) {
        }
        rec = null;
        File f = new File(getFilesDir(), "voice_" + alarm.id + ".m4a");
        if (f.exists() && f.length() > 1000) {
            alarm.voice = f.getAbsolutePath();
            voiceLabel.setText(Tr.t("في رسالة مسجلة ✔"));
            voiceLabel.setTextColor(Ui.ACCENT);
        } else {
            voiceLabel.setText(Tr.t("التسجيل فشل، جرّب تاني."));
            voiceLabel.setTextColor(Ui.RED);
        }
    }

    private void playVoice() {
        try {
            if (player != null) {
                player.release();
                player = null;
            }
            String path = alarm.voice.length() > 0 ? alarm.voice
                    : new File(getFilesDir(), "voice_" + alarm.id + ".m4a").getAbsolutePath();
            File f = new File(path);
            if (!f.exists()) {
                voiceLabel.setText(Tr.t("مفيش تسجيل تسمعه."));
                return;
            }
            player = new MediaPlayer();
            player.setDataSource(f.getAbsolutePath());
            player.prepare();
            player.start();
        } catch (Exception e) {
            voiceLabel.setText(Tr.t("مش قادر أشغّل التسجيل."));
        }
    }

    private void deleteVoice() {
        try {
            new File(getFilesDir(), "voice_" + alarm.id + ".m4a").delete();
        } catch (Exception ignored) {
        }
        alarm.voice = "";
        voiceLabel.setText(Tr.t("مفيش رسالة مسجلة"));
        voiceLabel.setTextColor(Ui.DIM);
    }

    /** Highlights which timing mode and which prayer are in use. */
    private void paintTiming() {
        if (modeBtns == null) return;
        boolean clock = alarm.prayer <= 0 && !alarm.fajrMode;
        boolean prayer = alarm.prayer > 0 && !alarm.fajrMode;
        boolean fajr = alarm.fajrMode;
        paintMode(modeBtns[0], clock);
        paintMode(modeBtns[1], prayer);
        paintMode(modeBtns[2], fajr);
        if (prayerBox != null) prayerBox.setVisibility(clock ? View.GONE : View.VISIBLE);
        if (prayerBtns != null) {
            for (int i = 0; i < prayerBtns.length; i++) {
                paintMode(prayerBtns[i], prayer && alarm.prayer == i + 1);
            }
        }
        if (offsetVal != null) {
            int v = alarm.prayerOffsetMin;
            offsetVal.setText((v > 0 ? "+" : "") + v);
        }
    }

    private void paintMode(Button btn, boolean on) {
        if (btn == null) return;
        btn.setBackground(on ? Ui.round(Ui.ACCENT, Ui.dp(this, 14))
                : Ui.roundStroke(Ui.CARD2, Ui.dp(this, 14), 0xFF2A4038, Ui.dp(this, 1)));
        btn.setTextColor(on ? Ui.ON_ACCENT : Ui.TEXT);
    }

    /** The big time line: a clock time, or the prayer this alarm follows. */
    private void refreshTimeText() {
        if (timeText == null) return;
        if (alarm.fajrMode) {
            timeText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22);
            timeText.setText(Tr.t("فجر + سحور"));
        } else if (alarm.prayer > 0) {
            timeText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22);
            timeText.setText(alarm.prayerText());
        } else {
            timeText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 40);
            timeText.setText(Ui.fmt12(alarm.hour, alarm.minute));
        }
    }

    private String geoText() {
        if (alarm.geoMode <= 0) return Tr.t("منبه المكان مقفول");
        String mode = alarm.geoMode == 2 ? Tr.t("لما أسيب ") : Tr.t("لما أوصل ");
        String place = alarm.geoName.length() > 0 ? alarm.geoName
                : (alarm.geoLat == 0 && alarm.geoLon == 0 ? Tr.t("مفيش مكان متسجل") : "📍");
        return mode + place + " · " + alarm.geoRadius + " " + Tr.t("متر");
    }

    private String geoTextNote() {
        if (!Geo.hasLocation(this)) return Tr.t("محتاج تسمح بإذن الموقع عشان منبه المكان يشتغل.");
        if (!Geo.hasBackground(this)) {
            return Tr.t("عشان يشتغل والتطبيق مقفول، محتاج إذن الموقع «طول الوقت» من إعدادات النظام. من غير كده ممكن يتأخر.");
        }
        return Tr.t("إذن الموقع تمام. جرّبه مرة قبل ما تعتمد عليه.");
    }

    private void pickPlace() {
        final String[] items = {Tr.t("مكاني الحالي"), Tr.t("إحداثيات يدوي"), Tr.t("مسافة الردوند")};
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("المكان"))
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) useMyLocation();
                        else if (which == 1) manualCoords();
                        else pickRadius();
                    }
                }).show();
    }

    private void pickRadius() {
        final int[] vals = {100, 200, 500, 1000};
        String[] names = {"100 " + Tr.t("متر"), "200 " + Tr.t("متر"),
                "500 " + Tr.t("متر"), "1 " + Tr.t("كم")};
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("مسافة التنبيه"))
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        alarm.geoRadius = vals[which];
                        geoLabel.setText(geoText());
                    }
                }).show();
    }

    private void manualCoords() {
        LinearLayout box = Ui.col(this);
        int pad = Ui.dp(this, 16);
        box.setPadding(pad, Ui.dp(this, 8), pad, 0);
        final EditText lat = new EditText(this);
        lat.setHint("Latitude · 30.0444");
        lat.setText(alarm.geoLat == 0 ? "" : String.valueOf(alarm.geoLat));
        lat.setTextColor(Ui.TEXT);
        lat.setHintTextColor(Ui.DIM);
        lat.setSingleLine(true);
        box.addView(lat);
        final EditText lon = new EditText(this);
        lon.setHint("Longitude · 31.2357");
        lon.setText(alarm.geoLon == 0 ? "" : String.valueOf(alarm.geoLon));
        lon.setTextColor(Ui.TEXT);
        lon.setHintTextColor(Ui.DIM);
        lon.setSingleLine(true);
        Ui.gap(this, box, 6);
        box.addView(lon);
        final EditText name = new EditText(this);
        name.setHint(Tr.t("اسم المكان (اختياري)"));
        name.setText(alarm.geoName);
        name.setTextColor(Ui.TEXT);
        name.setHintTextColor(Ui.DIM);
        name.setSingleLine(true);
        Ui.gap(this, box, 6);
        box.addView(name);
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("إحداثيات المكان"))
                .setView(box)
                .setPositiveButton(Tr.t("احفظ"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        try {
                            alarm.geoLat = Double.parseDouble(lat.getText().toString().trim());
                            alarm.geoLon = Double.parseDouble(lon.getText().toString().trim());
                            alarm.geoName = name.getText().toString().trim();
                            geoLabel.setText(geoText());
                        } catch (Throwable t) {
                            geoLabel.setText(Tr.t("الإحداثيات مش مفهومة."));
                        }
                    }
                })
                .setNegativeButton(Tr.t("إلغاء"), null)
                .show();
    }

    private void useMyLocation() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION}, 2201);
            return;
        }
        android.location.Location best = null;
        try {
            android.location.LocationManager lm =
                    (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
            for (String p : new String[]{android.location.LocationManager.GPS_PROVIDER,
                    android.location.LocationManager.NETWORK_PROVIDER}) {
                android.location.Location l = lm == null ? null : lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
        } catch (Throwable ignored) {
        }
        if (best == null) {
            geoLabel.setText(Tr.t("مفيش قراءة موقع حديثة. افتح تطبيق الخرايط شوية وجرّب تاني، أو اكتب الإحداثيات يدوي."));
            return;
        }
        alarm.geoLat = best.getLatitude();
        alarm.geoLon = best.getLongitude();
        alarm.geoName = Tr.t("مكاني الحالي");
        geoLabel.setText(geoText());
    }

    private void openOnMap() {
        if (alarm.geoLat == 0 && alarm.geoLon == 0) {
            geoLabel.setText(Tr.t("اختار مكان الأول."));
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("geo:" + alarm.geoLat + "," + alarm.geoLon
                            + "?q=" + alarm.geoLat + "," + alarm.geoLon));
            startActivity(i);
        } catch (Throwable t) {
            geoLabel.setText(Tr.t("مفيش تطبيق خرايط على الجهاز."));
        }
    }

    private void save() {
        alarm.label = labelBox.getText().toString().trim();
        if (alarm.repeat == 0 && alarm.smart) {
            // fine, once with smart wake
        }
        alarm.enabled = true;
        store.upsert(alarm);
        AlarmScheduler.schedule(this, alarm);
        Geo.syncAll(this);
        finish();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 1001 && res == RESULT_OK && data != null) {
            Uri u = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            alarm.sound = u != null ? u.toString() : "";
            if (soundName != null) soundName.setText(soundText());
        }
        if (req == 1002 && res == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }
            alarm.sound = u.toString();
            if (soundName != null) soundName.setText(soundText());
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == 2001 && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
            startRecording();
        }
        if (req == 2201) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) useMyLocation();
            else geoLabel.setText(Tr.t("من غير إذن الموقع مش هقدر أسجل المكان."));
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (recording) stopRecording();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacks(stopRec);
        if (recording) stopRecording();
        try {
            if (player != null) {
                player.release();
                player = null;
            }
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }
}
