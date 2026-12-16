package com.saeed.monabbeh;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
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

import java.util.Calendar;
import java.util.List;

/**
 * «إرسال مني»: he writes the words himself — a dhikr, a line of prayer on the
 * Prophet, anything — and the app sends it back to him as a notification at the
 * time and repetition he chooses.
 */
public class SendMeActivity extends Activity {
    private LinearLayout body;

    private String formText = "";
    private int formH = 8;
    private int formM = 0;
    private String formRepeat = SendMe.DAILY;
    private int formDow = Calendar.FRIDAY;

    private static final int[] DAYS = {Calendar.SATURDAY, Calendar.SUNDAY, Calendar.MONDAY,
            Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY};

    private static final String[][] TEMPLATES = {
            {"الصلاة على النبي", "اللَّهُمَّ صَلِّ وَسَلِّمْ عَلَى نَبِيِّنَا مُحَمَّدٍ ﷺ"},
            {"أذكار الصباح", "أَصْبَحْنَا وَأَصْبَحَ الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لَا إِلَهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ"},
            {"أذكار المساء", "أَمْسَيْنَا وَأَمْسَى الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لَا إِلَهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ"},
            {"بعد الصلاة", "سُبْحَانَ اللَّهِ ٣٣ · الْحَمْدُ لِلَّهِ ٣٣ · اللَّهُ أَكْبَرُ ٣٤"}
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("إرسال مني")));
        ScrollView sc = new ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 30));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(Ui.swipe(this, 4, root));
        Ui.insets(this, root);
        rebuild();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (body != null) rebuild();
    }

    private void rebuild() {
        body.removeAllViews();
        body.addView(formCard());
        Ui.gap(this, body, 12);
        body.addView(listCard());
    }

    /* ---------------- the form ---------------- */

    private View formCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.section(this, Tr.t("رسالة جديدة")));
        Ui.gap(this, card, 6);
        card.addView(Ui.text(this, Tr.t("اكتب الذكر أو الرسالة، وحدد وقتها. هتوصلك إشعار في الوقت ده."),
                13, Ui.DIM));
        Ui.gap(this, card, 8);

        final EditText edit = new EditText(this);
        edit.setText(formText);
        edit.setHint(Tr.t("مثال: اللَّهُمَّ صَلِّ وَسَلِّمْ عَلَى نَبِيِّنَا مُحَمَّدٍ"));
        edit.setHintTextColor(Ui.DIM);
        edit.setTextColor(Ui.TEXT);
        edit.setTextSize(16);
        edit.setGravity(Gravity.TOP | (Tr.rtl() ? Gravity.RIGHT : Gravity.LEFT));
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        edit.setMinLines(3);
        edit.setBackground(Ui.roundStroke(Ui.CARD2, Ui.dp(this, 14), Ui.STROKE, Ui.dp(this, 1)));
        edit.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        edit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b2, int c2) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b2, int c2) {
                formText = s.toString();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        card.addView(edit);
        Ui.gap(this, card, 8);

        card.addView(Ui.text(this, Tr.t("جاهز من عندنا"), 12, Ui.DIM));
        Ui.gap(this, card, 6);
        LinearLayout t1 = Ui.row(this);
        LinearLayout t2 = Ui.row(this);
        for (int i = 0; i < TEMPLATES.length; i++) {
            final String fill = TEMPLATES[i][1];
            Button tb = Ui.ghost(this, Tr.t(TEMPLATES[i][0]));
            tb.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
            tb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    formText = fill;
                    edit.setText(fill);
                }
            });
            if (i < 2) t1.addView(tb, Ui.lpW(1f));
            else t2.addView(tb, Ui.lpW(1f));
        }
        card.addView(t1);
        Ui.gap(this, card, 4);
        card.addView(t2);
        Ui.gap(this, card, 10);

        Button time = Ui.ghost(this, Tr.t("الوقت: ") + Ui.fmt12(formH, formM));
        time.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickTime();
            }
        });
        card.addView(time);
        Ui.gap(this, card, 10);

        card.addView(Ui.text(this, Tr.t("التكرار"), 12, Ui.DIM));
        Ui.gap(this, card, 6);
        LinearLayout reps = Ui.row(this);
        final String[] keys = {SendMe.ONCE, SendMe.DAILY, SendMe.WEEKLY};
        final String[] labels = {Tr.t("مرة واحدة"), Tr.t("كل يوم"), Tr.t("كل أسبوع")};
        for (int i = 0; i < keys.length; i++) {
            final String key = keys[i];
            Button rb = key.equals(formRepeat) ? Ui.button(this, labels[i]) : Ui.ghost(this, labels[i]);
            rb.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
            rb.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    formRepeat = key;
                    rebuild();
                }
            });
            reps.addView(rb, Ui.lpW(1f));
        }
        card.addView(reps);

        if (SendMe.WEEKLY.equals(formRepeat)) {
            Ui.gap(this, card, 8);
            LinearLayout d1 = Ui.row(this);
            LinearLayout d2 = Ui.row(this);
            for (int i = 0; i < DAYS.length; i++) {
                final int dow = DAYS[i];
                Button db = dow == formDow ? Ui.button(this, dayName(dow)) : Ui.ghost(this, dayName(dow));
                db.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
                db.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        formDow = dow;
                        rebuild();
                    }
                });
                if (i < 4) d1.addView(db, Ui.lpW(1f));
                else d2.addView(db, Ui.lpW(1f));
            }
            card.addView(d1);
            Ui.gap(this, card, 4);
            card.addView(d2);
        }

        Ui.gap(this, card, 12);
        Button save = Ui.button(this, Tr.t("احفظ — هتوصلك في معادها"));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String text = formText.trim();
                if (text.length() == 0) {
                    Notify.ensureChannels(SendMeActivity.this);
                    toastNote(Tr.t("اكتب الرسالة الأول."));
                    return;
                }
                SendMe.Item it = new SendMe.Item();
                it.text = text;
                it.hh = formH;
                it.mm = formM;
                it.repeat = formRepeat;
                it.dow = formDow;
                it.on = true;
                SendMe.upsert(SendMeActivity.this, it);
                formText = "";
                rebuild();
            }
        });
        card.addView(save);

        if (!notificationsAllowed()) {
            Ui.gap(this, card, 8);
            card.addView(Ui.text(this, Tr.t("الإشعارات مقفولة للتطبيق ده — الرسالة مش هتوصل لحد ما تفتحها."),
                    12, Ui.RED));
            Button open = Ui.ghost(this, Tr.t("افتح إعدادات الإشعارات"));
            open.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openNotificationSettings();
                }
            });
            card.addView(open);
        }
        return card;
    }

    private void pickTime() {
        final TimePicker tp = new TimePicker(this);
        tp.setIs24HourView(Boolean.FALSE);
        tp.setHour(formH);
        tp.setMinute(formM);
        new AlertDialog.Builder(this)
                .setTitle(Tr.t("وقت الرسالة"))
                .setView(tp)
                .setPositiveButton(Tr.t("تم"), new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        formH = tp.getHour();
                        formM = tp.getMinute();
                        rebuild();
                    }
                })
                .setNegativeButton(Tr.t("إلغاء"), null)
                .show();
    }

    /* ---------------- the list ---------------- */

    private View listCard() {
        LinearLayout card = Ui.card(this);
        List<SendMe.Item> items = SendMe.list(this);
        card.addView(Ui.section(this, Tr.t("رسائلي")));
        Ui.gap(this, card, 6);
        if (items.isEmpty()) {
            card.addView(Ui.text(this, Tr.t("مفيش رسائل لسه. اكتب واحدة فوق واضغط احفظ."), 13, Ui.DIM));
            return card;
        }
        for (final SendMe.Item it : items) {
            Ui.gap(this, card, 10);
            LinearLayout row = Ui.row(this);
            row.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout col = Ui.col(this);
            TextView text = Ui.text(this, it.text, 15, it.on ? Ui.TEXT : Ui.DIM);
            text.setTypeface(text.getTypeface(), Typeface.NORMAL);
            text.setMaxLines(3);
            col.addView(text);
            Ui.gap(this, col, 4);
            col.addView(Ui.text(this, Ui.fmt12(it.hh, it.mm) + " · " + repeatLabel(it), 12,
                    it.on ? Ui.ACCENT : Ui.DIM));
            row.addView(col, Ui.lpW(1f));

            Switch on = new Switch(this);
            on.setChecked(it.on);
            on.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton b2, boolean v) {
                    SendMe.setOn(SendMeActivity.this, it.id, v);
                    rebuild();
                }
            });
            row.addView(on);
            card.addView(row);

            Button del = Ui.ghost(this, Tr.t("حذف"));
            del.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    SendMe.delete(SendMeActivity.this, it.id);
                    rebuild();
                }
            });
            card.addView(del);
        }
        return card;
    }

    private String repeatLabel(SendMe.Item it) {
        if (SendMe.ONCE.equals(it.repeat)) return Tr.t("مرة واحدة");
        if (SendMe.WEEKLY.equals(it.repeat)) return Tr.t("كل ") + dayShort(it.dow);
        return Tr.t("كل يوم");
    }

    private String dayShort(int dow) {
        switch (dow) {
            case Calendar.SATURDAY: return Tr.t("سبت");
            case Calendar.SUNDAY: return Tr.t("أحد");
            case Calendar.MONDAY: return Tr.t("اثنين");
            case Calendar.TUESDAY: return Tr.t("ثلاثاء");
            case Calendar.WEDNESDAY: return Tr.t("أربعاء");
            case Calendar.THURSDAY: return Tr.t("خميس");
            default: return Tr.t("جمعة");
        }
    }

    private String dayName(int dow) {
        switch (dow) {
            case Calendar.SATURDAY: return Tr.t("السبت");
            case Calendar.SUNDAY: return Tr.t("الأحد");
            case Calendar.MONDAY: return Tr.t("الاثنين");
            case Calendar.TUESDAY: return Tr.t("الثلاثاء");
            case Calendar.WEDNESDAY: return Tr.t("الأربعاء");
            case Calendar.THURSDAY: return Tr.t("الخميس");
            default: return Tr.t("الجمعة");
        }
    }

    private boolean notificationsAllowed() {
        if (Build.VERSION.SDK_INT < 24) return true;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        return nm != null && nm.areNotificationsEnabled();
    }

    private void openNotificationSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Throwable ignored) {
            }
        }
    }

    private void toastNote(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }
}
