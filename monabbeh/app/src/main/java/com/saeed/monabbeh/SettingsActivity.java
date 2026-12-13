package com.saeed.monabbeh;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import android.widget.TimePicker;

import java.util.List;
import java.util.Locale;

public class SettingsActivity extends Activity {
    private Store store;
    private LinearLayout body;
    private boolean syncSwitch;
    private LocationManager lm;
    private LocationListener locListener;
    private final Handler locTimeout = new Handler(Looper.getMainLooper());
    private Runnable locTimeoutR;

    private static final String[][] CITIES = {
            {Tr.t("مطوبس، كفر الشيخ"), "31.28", "30.52"},
            {Tr.t("كفر الشيخ"), "31.1107", "30.9388"},
            {Tr.t("القاهرة"), "30.0444", "31.2357"},
            {Tr.t("الإسكندرية"), "31.2001", "29.9187"},
            {Tr.t("طنطا"), "30.7865", "31.0004"},
            {Tr.t("المنصورة"), "31.0409", "31.3785"},
            {Tr.t("دمياط"), "31.4165", "31.8133"},
            {Tr.t("بنها"), "30.4660", "31.1848"},
            {Tr.t("الزقازيق"), "30.5877", "31.5020"},
            {Tr.t("دمنهور"), "31.0341", "30.4682"},
            {Tr.t("بورسعيد"), "31.2653", "32.3019"},
            {Tr.t("الإسماعيلية"), "30.5965", "32.2715"},
            {Tr.t("الفيوم"), "29.3084", "30.8428"},
            {Tr.t("المنيا"), "28.1099", "30.7503"},
            {Tr.t("أسيوط"), "27.1809", "31.1837"},
            {Tr.t("سوهاج"), "26.5591", "31.6957"},
            {Tr.t("الأقصر"), "25.6872", "32.6396"},
            {Tr.t("أسوان"), "24.0889", "32.8998"},
            {Tr.t("الغردقة"), "27.2579", "33.8116"},
            {Tr.t("شرم الشيخ"), "27.9158", "34.3300"},
            {Tr.t("مرسى مطروح"), "31.3543", "27.2373"},
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        store = new Store(this);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("الإعدادات")));
        ScrollView sc = new ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 30));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(Ui.swipe(this, 3, root));
        Ui.insets(this, root);
        rebuild();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Perms.notifRecheck(this);
        rebuild();
    }

    private void rebuild() {
        body.removeAllViews();

        LinearLayout place = Ui.card(this);
        place.addView(Ui.section(this, Tr.t("المدينة والمواقيت")));
        Ui.gap(this, place, 6);
        place.addView(Ui.title(this, store.city()));
        place.addView(Ui.text(this, Tr.t("خط العرض ") + String.format(java.util.Locale.US, "%.4f", store.lat())
                + Tr.t("  •  خط الطول ") + String.format(java.util.Locale.US, "%.4f", store.lon()), 12, Ui.DIM));
        Ui.gap(this, place, 4);
        place.addView(Ui.text(this, Tr.t("طريقة الحساب: ") + PrayerTimes.methodName(store.method()), 13, Ui.TEXT));
        Ui.gap(this, place, 10);
        LinearLayout r1 = Ui.row(this);
        Button city = Ui.ghost(this, Tr.t("تغيير المدينة"));
        city.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickCity();
            }
        });
        r1.addView(city, Ui.lpW(1f));
        Button method = Ui.ghost(this, Tr.t("طريقة الحساب"));
        method.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickMethod();
            }
        });
        r1.addView(method, Ui.lpW(1f));
        place.addView(r1);
        Ui.gap(this, place, 8);
        LinearLayout r2 = Ui.row(this);
        Button gps = Ui.ghost(this, Tr.t("استخدم موقعي"));
        gps.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                useMyLocation();
            }
        });
        r2.addView(gps, Ui.lpW(1f));
        Button manual = Ui.ghost(this, Tr.t("إحداثيات يدوية"));
        manual.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                manualCoords();
            }
        });
        r2.addView(manual, Ui.lpW(1f));
        place.addView(r2);
        Ui.gap(this, place, 6);
        place.addView(Ui.text(this, Tr.t("لو مفيش إذن موقع، المواقيت بتتحسب على إحداثيات المدينة المختارة."), 12, Ui.DIM));
        body.addView(place);
        Ui.gap(this, body, 12);

        LinearLayout adh = Ui.card(this);
        adh.addView(Ui.section(this, Tr.t("تذكير الأذكار")));
        Ui.gap(this, adh, 8);
        LinearLayout am = Ui.row(this);
        am.addView(Ui.text(this, Tr.t("أذكار الصباح"), 15, Ui.TEXT), Ui.lpW(1f));
        Button amTime = Ui.ghost(this, store.amTime());
        amTime.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickTime(store.amTime(), true);
            }
        });
        am.addView(amTime);
        Switch amSw = new Switch(this);
        amSw.setChecked(store.amOn());
        amSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                store.setAmOn(checked);
                AdhkarScheduler.scheduleAll(SettingsActivity.this);
            }
        });
        am.addView(amSw);
        adh.addView(am);
        Ui.gap(this, adh, 6);
        LinearLayout pm = Ui.row(this);
        pm.addView(Ui.text(this, Tr.t("أذكار المساء"), 15, Ui.TEXT), Ui.lpW(1f));
        Button pmTime = Ui.ghost(this, store.pmTime());
        pmTime.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickTime(store.pmTime(), false);
            }
        });
        pm.addView(pmTime);
        Switch pmSw = new Switch(this);
        pmSw.setChecked(store.pmOn());
        pmSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                store.setPmOn(checked);
                AdhkarScheduler.scheduleAll(SettingsActivity.this);
            }
        });
        pm.addView(pmSw);
        adh.addView(pm);
        body.addView(adh);
        Ui.gap(this, body, 12);

        LinearLayout perms = Ui.card(this);
        perms.addView(Ui.section(this, Tr.t("أذونات مهمة")));
        Ui.gap(this, perms, 6);
        perms.addView(Ui.text(this, Tr.t("المنبه محتاج إذن المنبهات الدقيقة، والشاشة الكاملة، وإنه يفضل شغال في الخلفية."), 13, Ui.DIM));
        Ui.gap(this, perms, 8);
        boolean exactOn = Perms.exact(this);
        LinearLayout exRow = Ui.row(this);
        exRow.addView(Ui.text(this, Tr.t("السماح بضبط المنبهات والتذكيرات"), 15, Ui.TEXT), Ui.lpW(1f));
        if (Perms.exactAuto(this)) {
            // Android 13+ grants USE_EXACT_ALARM at install: a switch here would
            // look broken, so show the real state as text instead.
            exRow.addView(Ui.text(this, exactOn ? Tr.t("مفعّل تلقائيًا ✔") : Tr.t("بيحاول النظام"),
                    12, exactOn ? Ui.ACCENT : Ui.RED));
        } else {
            Switch exSw = new Switch(this);
            exSw.setChecked(exactOn);
            exSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton v, boolean checked) {
                    if (syncSwitch) return;
                    syncSwitch = true;
                    v.setChecked(Perms.exact(SettingsActivity.this));
                    syncSwitch = false;
                    Perms.openExact(SettingsActivity.this);
                }
            });
            exRow.addView(exSw);
        }
        perms.addView(exRow);
        Ui.gap(this, perms, 4);
        perms.addView(Ui.text(this, exactOn
                        ? Tr.t("مفعّل ✔ — المنبه بيضبط في ميعاده بالظبط.")
                        : (Perms.exactAuto(this)
                                ? Tr.t("النظام بيدي الإذن ده تلقائيًا للتطبيق على النسخة دي، فمفيش مفتاح تفعّله. لو صفحة النظام باينة مقفولة، سيبك منها.")
                                : Tr.t("مش مفعّل — التطبيق هيضبط المنبه على أقرب وقت ممكن وهيرن على أي حال.")),
                12, exactOn ? Ui.ACCENT : Ui.RED));
        Ui.gap(this, perms, 10);
        Button e1 = Ui.ghost(this, Tr.t("إذن المنبهات الدقيقة"));
        e1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent i = new Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM");
                    i.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                } catch (Exception ignored) {
                }
            }
        });
        perms.addView(e1);
        Ui.gap(this, perms, 6);
        Button eNotif = Ui.ghost(this, Tr.t("الإشعارات"));
        eNotif.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.notifAction(SettingsActivity.this, 3004);
            }
        });
        perms.addView(eNotif);
        Ui.gap(this, perms, 4);
        perms.addView(Ui.text(this, Perms.notifStatusText(this), 12,
                Perms.notifications(this) ? Ui.ACCENT : Ui.RED));
        Ui.gap(this, perms, 6);
        Button e2 = Ui.ghost(this, Tr.t("تحسين البطارية"));
        e2.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent("android.settings.IGNORE_BATTERY_OPTIMIZATION_SETTINGS"));
                } catch (Exception ignored) {
                }
            }
        });
        perms.addView(e2);
        if (Build.VERSION.SDK_INT >= 34) {
            Ui.gap(this, perms, 6);
            Button e3 = Ui.ghost(this, Tr.t("الشاشة الكاملة (فوق القفل)"));
            e3.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Perms.openFullScreen(SettingsActivity.this);
                }
            });
            perms.addView(e3);
        }
        Ui.gap(this, perms, 6);
        Button e5 = Ui.ghost(this, Tr.t("إذن النشاط البدني (عدّاد الخطوات)"));
        e5.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestPermissions(new String[]{"android.permission.ACTIVITY_RECOGNITION"}, 3002);
            }
        });
        perms.addView(e5);
        Ui.gap(this, perms, 6);
        Button e6 = Ui.ghost(this, Tr.t("إذن الميكروفون (الرسالة الصوتية)"));
        e6.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, 3003);
            }
        });
        perms.addView(e6);
        Ui.gap(this, perms, 6);
        Button e4 = Ui.ghost(this, Tr.t("إذن التقويم للبريف"));
        e4.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestPermissions(new String[]{"android.permission.READ_CALENDAR"}, 3001);
            }
        });
        perms.addView(e4);
        Ui.gap(this, perms, 6);
        Button e7 = Ui.ghost(this, Tr.t("صوت الجهاز (للبريف الصوتي)"));
        e7.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.openTts(SettingsActivity.this);
            }
        });
        perms.addView(e7);
        body.addView(perms);
        Ui.gap(this, body, 12);

        LinearLayout look = Ui.card(this);
        look.addView(Ui.section(this, Tr.t("المظهر واللغة")));
        Ui.gap(this, look, 8);
        LinearLayout themeRow = Ui.row(this);
        themeRow.addView(Ui.text(this, Tr.t("المظهر"), 15, Ui.TEXT), Ui.lpW(1f));
        Button themeBtn = Ui.ghost(this, Theme.label(this));
        themeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickTheme();
            }
        });
        themeRow.addView(themeBtn);
        look.addView(themeRow);
        Ui.gap(this, look, 8);
        LinearLayout langRow = Ui.row(this);
        langRow.addView(Ui.text(this, Tr.t("اللغة"), 15, Ui.TEXT), Ui.lpW(1f));
        Button langBtn = Ui.ghost(this, Tr.rtl() ? Tr.t("العربية") : "English");
        langBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickLanguage();
            }
        });
        langRow.addView(langBtn);
        look.addView(langRow);
        body.addView(look);
        Ui.gap(this, body, 12);

        /* ---- holiday mode ---- */
        LinearLayout hol = Ui.card(this);
        LinearLayout holRow = Ui.row(this);
        holRow.addView(Ui.section(this, Tr.t("وضع الإجازة")), Ui.lpW(1f));
        Switch holSw = new Switch(this);
        holSw.setChecked(store.isHoliday());
        holSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                if (checked) {
                    store.setHolidayUntil(System.currentTimeMillis() + 24L * 60 * 60 * 1000);
                } else {
                    store.setHolidayUntil(0L);
                }
                AlarmScheduler.rescheduleAll(SettingsActivity.this);
                PrayerScheduler.scheduleAll(SettingsActivity.this);
                rebuild();
            }
        });
        holRow.addView(holSw);
        hol.addView(holRow);
        Ui.gap(this, hol, 6);
        if (store.isHoliday()) {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d MMM HH:mm", new Locale("ar"));
            hol.addView(Ui.text(this, Tr.t("المنبهات والأذان واقفين لحد ") + f.format(new java.util.Date(store.holidayUntil())),
                    13, Ui.ACCENT));
        } else {
            hol.addView(Ui.text(this, Tr.t("بيوقف المنبهات والأذان لفترة من غير ما تمسحها."), 13, Ui.DIM));
        }
        Ui.gap(this, hol, 8);
        final int[] days = {1, 3, 7};
        final String[] dayNames = {"يوم", "3 أيام", "أسبوع"};
        LinearLayout dayRow = Ui.row(this);
        for (int i = 0; i < days.length; i++) {
            final int d = days[i];
            Button b = Ui.ghost(this, Tr.t(dayNames[i]));
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    store.setHolidayUntil(System.currentTimeMillis() + d * 24L * 60 * 60 * 1000);
                    AlarmScheduler.rescheduleAll(SettingsActivity.this);
                    PrayerScheduler.scheduleAll(SettingsActivity.this);
                    rebuild();
                }
            });
            dayRow.addView(b, Ui.lpW(1f));
        }
        hol.addView(dayRow);
        body.addView(hol);
        Ui.gap(this, body, 12);

        /* ---- clock + colour ---- */
        LinearLayout clockCard = Ui.card(this);
        clockCard.addView(Ui.section(this, Tr.t("الساعة والألوان")));
        Ui.gap(this, clockCard, 8);
        LinearLayout h24Row = Ui.row(this);
        h24Row.addView(Ui.text(this, Tr.t("نظام 24 ساعة"), 15, Ui.TEXT), Ui.lpW(1f));
        Switch h24 = new Switch(this);
        h24.setChecked(store.hour24());
        h24.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                store.setHour24(checked);
            }
        });
        h24Row.addView(h24);
        clockCard.addView(h24Row);
        Ui.gap(this, clockCard, 8);
        LinearLayout secRow = Ui.row(this);
        secRow.addView(Ui.text(this, Tr.t("الثواني في الساعة"), 15, Ui.TEXT), Ui.lpW(1f));
        Switch secSw = new Switch(this);
        secSw.setChecked(store.showSeconds());
        secSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                store.setShowSeconds(checked);
            }
        });
        secRow.addView(secSw);
        clockCard.addView(secRow);
        Ui.gap(this, clockCard, 10);
        clockCard.addView(Ui.text(this, Tr.t("لون التطبيق"), 14, Ui.TEXT));
        Ui.gap(this, clockCard, 8);
        final int[] accents = {0, 1, 2, 3};
        final int[] swatch = {0xFF2EBD85, 0xFF4FA3F7, 0xFF9B7BF0, 0xFFE0A34C};
        LinearLayout accentRow = Ui.row(this);
        for (int i = 0; i < accents.length; i++) {
            final int idx = accents[i];
            Button b = Ui.ghost(this, "●");
            b.setTextColor(swatch[i]);
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 20);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    store.setAccent(idx);
                    Ui.init(SettingsActivity.this);
                    recreate();
                }
            });
            accentRow.addView(b, Ui.lpW(1f));
        }
        clockCard.addView(accentRow);
        body.addView(clockCard);
        Ui.gap(this, body, 12);

        /* ---- backup and restore ---- */
        LinearLayout bak = Ui.card(this);
        bak.addView(Ui.section(this, Tr.t("نسخ احتياطي واستعادة")));
        Ui.gap(this, bak, 6);
        bak.addView(Ui.text(this, Tr.t("ملف واحد فيه منبهاتك وإعداداتك. بيتحفظ على تليفونك انت اللي بتختار مكانه."),
                13, Ui.DIM));
        Ui.gap(this, bak, 10);
        LinearLayout bakRow = Ui.row(this);
        Button exp = Ui.ghost(this, Tr.t("احفظ نسخة"));
        exp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/json");
                i.putExtra(Intent.EXTRA_TITLE, "monabbeh-backup.json");
                try {
                    startActivityForResult(i, 6001);
                } catch (Exception ignored) {
                }
            }
        });
        bakRow.addView(exp, Ui.lpW(1f));
        Button imp = Ui.ghost(this, Tr.t("استرجع نسخة"));
        imp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                try {
                    startActivityForResult(i, 6002);
                } catch (Exception ignored) {
                }
            }
        });
        bakRow.addView(imp, Ui.lpW(1f));
        bak.addView(bakRow);
        body.addView(bak);
        Ui.gap(this, body, 12);

        /* periodic Qur'an reminder */
        LinearLayout qr = Ui.card(this);
        qr.addView(Ui.section(this, Tr.t("تذكير قرآن")));
        Ui.gap(this, qr, 6);
        qr.addView(Ui.text(this, Tr.t("آية كل فترة في إشعار، وبتظهر على الشاشة بخط كبير. بيقف لوحده وقت المكالمات ووقت ما منبه بيرن، ومش بيشتغل في ساعات نومك."),
                12, Ui.DIM));
        Ui.gap(this, qr, 10);
        LinearLayout qOnRow = Ui.row(this);
        qOnRow.addView(Ui.text(this, Tr.t("شغال"), 15, Ui.TEXT), Ui.lpW(1f));
        Switch qSw = new Switch(this);
        qSw.setChecked(QuranReminder.on(this));
        qSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                QuranReminder.setOn(SettingsActivity.this, checked);
                rebuild();
            }
        });
        qOnRow.addView(qSw);
        qr.addView(qOnRow);
        if (QuranReminder.on(this)) {
            Ui.gap(this, qr, 10);
            qr.addView(Ui.text(this, Tr.t("كل قد إيه"), 14, Ui.TEXT));
            Ui.gap(this, qr, 6);
            final int[] iv = {1, 2, 3, 4};
            LinearLayout iRow = Ui.row(this);
            for (int i = 0; i < iv.length; i++) {
                final int hours = iv[i];
                boolean on = "interval".equals(QuranReminder.mode(this))
                        && QuranReminder.intervalHours(this) == hours;
                Button b = Ui.ghost(this, hours + Tr.t(" ساعة"));
                b.setBackground(on ? Ui.round(Ui.ACCENT, Ui.dp(this, 14))
                        : Ui.roundStroke(Ui.CARD2, Ui.dp(this, 14), 0xFF2A4038, Ui.dp(this, 1)));
                b.setTextColor(on ? Ui.ON_ACCENT : Ui.TEXT);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        QuranReminder.setMode(SettingsActivity.this, "interval");
                        QuranReminder.setIntervalHours(SettingsActivity.this, hours);
                        rebuild();
                    }
                });
                iRow.addView(b, Ui.lpW(1f));
            }
            qr.addView(iRow);
            Ui.gap(this, qr, 6);
            Button hoursBtn = Ui.ghost(this, Tr.t("ساعات محددة"));
            hoursBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pickQuranHours();
                }
            });
            qr.addView(hoursBtn);
            Ui.gap(this, qr, 10);
            LinearLayout quietRow = Ui.row(this);
            quietRow.addView(Ui.text(this, Tr.t("ساعات الهدوء"), 14, Ui.TEXT), Ui.lpW(1f));
            Button from = Ui.ghost(this, Ui.fmt12(QuranReminder.quietFrom(this), 0));
            from.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    new TimePickerDialog(SettingsActivity.this, new TimePickerDialog.OnTimeSetListener() {
                        @Override
                        public void onTimeSet(TimePicker view, int h, int m) {
                            QuranReminder.setQuiet(SettingsActivity.this, h, QuranReminder.quietTo(SettingsActivity.this));
                            rebuild();
                        }
                    }, QuranReminder.quietFrom(SettingsActivity.this), 0, false).show();
                }
            });
            quietRow.addView(from);
            quietRow.addView(Ui.text(this, "←", 14, Ui.DIM));
            Button to = Ui.ghost(this, Ui.fmt12(QuranReminder.quietTo(this), 0));
            to.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    new TimePickerDialog(SettingsActivity.this, new TimePickerDialog.OnTimeSetListener() {
                        @Override
                        public void onTimeSet(TimePicker view, int h, int m) {
                            QuranReminder.setQuiet(SettingsActivity.this, QuranReminder.quietFrom(SettingsActivity.this), h);
                            rebuild();
                        }
                    }, QuranReminder.quietTo(SettingsActivity.this), 0, false).show();
                }
            });
            quietRow.addView(to);
            qr.addView(quietRow);
        }
        Ui.gap(this, qr, 8);
        qr.addView(Ui.text(this, Tr.t("الآية الافتراضية: الفرقان ٦٤. بتظهر بنصها مع نغمة قصيرة — مفيش تلاوة صوتية مدمجة للآية دي لأن مفيش تسجيل بترخيص موثّق."),
                11, Ui.DIM));
        body.addView(qr);
        Ui.gap(this, body, 12);

        LinearLayout about = Ui.card(this);
        about.addView(Ui.section(this, Tr.t("عن التطبيق")));
        Ui.gap(this, about, 6);
        about.addView(Ui.text(this, Tr.t("منبّه — تطبيق شخصي.\nمنبهات دقيقة، أذان ومواقيت محسوبة على الجهاز، وأذكار بعدّاد يومي."),
                13, Ui.DIM));
        Ui.gap(this, about, 8);
        about.addView(Ui.text(this, Tr.t("أذان التطبيق: تسجيل «Beautiful adhan» — مجال عام (CC0 1.0)، من ويكيميديا كومنز.\n"
                + "المصدر: commons.wikimedia.org/wiki/File:Beautiful_adhan.ogg\n"
                + "النغمات القصيرة من صنع التطبيق نفسه."), 12, Ui.DIM));
        Ui.gap(this, about, 6);
        about.addView(Ui.text(this, Tr.t("تلاوة سورة الفاتحة: «Chapter 1, Al-Fatiha (Murattal)» بصوت عاقب عزيز — مجال عام (CC0 1.0)، من ويكيميديا كومنز.\n"
                + "المصدر: commons.wikimedia.org/wiki/File:Chapter_1,_Al-Fatiha_(Murattal)_-_Recitation_of_the_Holy_Qur%27an.mp3"), 12, Ui.DIM));
        Ui.gap(this, about, 6);
        about.addView(Ui.text(this, Tr.t("تلاوة سورة الكهف كاملة: «Chapter 18, Al-Kahf (Murattal)» بصوت عاقب عزيز — مجال عام (CC0 1.0)، من ويكيميديا كومنز.\n"
                + "المصدر: commons.wikimedia.org/wiki/File:Chapter_18,_Al-Kahf_(Murattal)_-_Recitation_of_the_Holy_Qur%27an.mp3"), 12, Ui.DIM));
        Ui.gap(this, about, 10);
        String ver = "2.4";
        try {
            ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable ignored) {
        }
        about.addView(Ui.text(this, Tr.t("الإصدار ") + ver, 13, Ui.DIM));
        body.addView(about);
    }

    private void pickQuranHours() {
        final String[] labels = new String[24];
        final boolean[] checked = new boolean[24];
        for (int h = 0; h < 24; h++) {
            labels[h] = Ui.fmt12(h, 0);
            checked[h] = QuranReminder.hourChosen(this, h);
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("ساعات التذكير"))
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                })
                .setPositiveButton(Tr.t("احفظ"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        for (int h = 0; h < 24; h++) QuranReminder.setHourChosen(SettingsActivity.this, h, checked[h]);
                        QuranReminder.setMode(SettingsActivity.this, "custom");
                        rebuild();
                    }
                })
                .setNegativeButton(Tr.t("إلغاء"), null)
                .show();
    }

    private void pickTheme() {
        final String[] keys = {Theme.SYSTEM, Theme.LIGHT, Theme.DARK};
        String[] names = {Tr.t("حسب النظام"), Tr.t("فاتح"), Tr.t("غامق")};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("المظهر"))
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Theme.setMode(SettingsActivity.this, keys[which]);
                        Ui.init(SettingsActivity.this);
                        recreate();
                    }
                }).show();
    }

    private void pickLanguage() {
        final String[] keys = {Tr.AR, Tr.EN};
        String[] names = {"العربية", "English"};
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("اللغة"))
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Tr.set(SettingsActivity.this, keys[which]);
                        Ui.init(SettingsActivity.this);
                        recreate();
                    }
                }).show();
    }

    private void pickCity() {
        final String[] names = new String[CITIES.length + 1];
        for (int i = 0; i < CITIES.length; i++) names[i] = Tr.t(CITIES[i][0]);
        names[CITIES.length] = Tr.t("مدينة تانية (إحداثيات يدوية)");
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("اختار المدينة"))
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == CITIES.length) {
                            manualCoords();
                            return;
                        }
                        store.setPlace(CITIES[which][0], Double.parseDouble(CITIES[which][1]),
                                Double.parseDouble(CITIES[which][2]));
                        PrayerScheduler.scheduleAll(SettingsActivity.this);
                        rebuild();
                    }
                }).show();
    }

    private void pickMethod() {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("طريقة الحساب"))
                .setItems(PrayerTimes.methodNames(), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        store.setMethod(which);
                        PrayerScheduler.scheduleAll(SettingsActivity.this);
                        rebuild();
                    }
                }).show();
    }

    private void manualCoords() {
        LinearLayout box = Ui.col(this);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), 0);
        final EditText name = new EditText(this);
        name.setHint(Tr.t("اسم المدينة"));
        name.setTextColor(Ui.TEXT);
        name.setHintTextColor(Ui.DIM);
        final EditText lat = new EditText(this);
        lat.setHint(Tr.t("خط العرض، مثال 31.28"));
        lat.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        lat.setTextColor(Ui.TEXT);
        lat.setHintTextColor(Ui.DIM);
        final EditText lon = new EditText(this);
        lon.setHint(Tr.t("خط الطول، مثال 30.52"));
        lon.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        lon.setTextColor(Ui.TEXT);
        lon.setHintTextColor(Ui.DIM);
        box.addView(name);
        box.addView(lat);
        box.addView(lon);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("إحداثيات المدينة"))
                .setView(box)
                .setPositiveButton(Tr.t("احفظ"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        try {
                            double la = Double.parseDouble(lat.getText().toString().trim());
                            double lo = Double.parseDouble(lon.getText().toString().trim());
                            String n = name.getText().toString().trim();
                            if (n.length() == 0) n = Tr.t("مدينتي");
                            store.setPlace(n, la, lo);
                            PrayerScheduler.scheduleAll(SettingsActivity.this);
                            rebuild();
                        } catch (Exception ignored) {
                        }
                    }
                })
                .setNegativeButton(Tr.t("إلغاء"), null)
                .show();
    }

    private void useMyLocation() {
        if (checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.ACCESS_COARSE_LOCATION"}, 4001);
            return;
        }
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (lm == null) {
            showLocError(Tr.t("خدمة الموقع مش متاحة على الجهاز. اختار المدينة من القائمة."));
            return;
        }

        Location cached = null;
        try {
            for (String p : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (cached == null || l.getTime() > cached.getTime())) cached = l;
            }
        } catch (Exception ignored) {
        }
        if (cached != null && System.currentTimeMillis() - cached.getTime() < 10 * 60 * 1000L) {
            applyPlace(cached);
            return;
        }

        String provider = null;
        try {
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) provider = LocationManager.NETWORK_PROVIDER;
            else if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) provider = LocationManager.GPS_PROVIDER;
        } catch (Exception ignored) {
        }
        if (provider == null) {
            if (cached != null) {
                applyPlace(cached);
                return;
            }
            showLocError(Tr.t("خدمة الموقع مقفولة في الجهاز. فعّلها، أو اختار المدينة من القائمة."));
            return;
        }

        final boolean[] done = {false};
        locListener = new LocationListener() {
            @Override
            public void onLocationChanged(Location loc) {
                if (done[0] || loc == null) return;
                done[0] = true;
                stopLocUpdates();
                applyPlace(loc);
            }

            @Override
            public void onStatusChanged(String provider, int status, Bundle extras) {
            }

            @Override
            public void onProviderEnabled(String provider) {
            }

            @Override
            public void onProviderDisabled(String provider) {
            }
        };
        try {
            lm.requestLocationUpdates(provider, 0L, 0f, locListener, Looper.getMainLooper());
        } catch (Exception e) {
            if (cached != null) {
                applyPlace(cached);
                return;
            }
            showLocError(Tr.t("مش قادر أطلب الموقع من الجهاز."));
            return;
        }
        locTimeoutR = new Runnable() {
            @Override
            public void run() {
                if (done[0]) return;
                done[0] = true;
                stopLocUpdates();
                showLocError(Tr.t("مقدرتش أجيب موقعك في 15 ثانية. جرّب تاني، أو اختار المدينة من القائمة."));
            }
        };
        locTimeout.postDelayed(locTimeoutR, 15000L);
    }

    private void stopLocUpdates() {
        if (locTimeoutR != null) {
            locTimeout.removeCallbacks(locTimeoutR);
            locTimeoutR = null;
        }
        if (lm != null && locListener != null) {
            try {
                lm.removeUpdates(locListener);
            } catch (Exception ignored) {
            }
        }
        locListener = null;
    }

    private void applyPlace(final Location loc) {
        final double la = loc.getLatitude();
        final double lo = loc.getLongitude();
        final String coords = String.format(Locale.US, Tr.t("%.3f، %.3f"), la, lo);
        store.setPlace(Tr.t("موقعي الحالي"), la, lo);
        PrayerScheduler.scheduleAll(this);
        rebuild();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String name = null;
                try {
                    Geocoder g = new Geocoder(SettingsActivity.this, new Locale("ar"));
                    List<Address> list = g.getFromLocation(la, lo, 1);
                    if (list != null && !list.isEmpty()) {
                        Address ad = list.get(0);
                        StringBuilder sb = new StringBuilder();
                        if (ad.getLocality() != null) sb.append(ad.getLocality());
                        else if (ad.getSubAdminArea() != null) sb.append(ad.getSubAdminArea());
                        if (ad.getAdminArea() != null) {
                            if (sb.length() > 0) sb.append(Tr.t("، "));
                            sb.append(ad.getAdminArea());
                        }
                        if (sb.length() > 0) name = sb.toString();
                    }
                } catch (Exception ignored) {
                }
                final String finalName = name != null ? name : Tr.t("موقعي الحالي (") + coords + ")";
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        store.setPlace(finalName, la, lo);
                        rebuild();
                    }
                });
            }
        }).start();
    }

    private void showLocError(String msg) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(Tr.t("الموقع"))
                .setMessage(msg)
                .setPositiveButton(Tr.t("إعدادات التطبيق"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        Perms.openAppDetails(SettingsActivity.this);
                    }
                })
                .setNegativeButton(Tr.t("تمام"), null)
                .show();
    }

    private void pickTime(String current, final boolean morning) {
        int h = 7, m = 0;
        try {
            String[] p = current.split(":");
            h = Integer.parseInt(p[0].trim());
            m = Integer.parseInt(p[1].trim());
        } catch (Exception ignored) {
        }
        new TimePickerDialog(this, new TimePickerDialog.OnTimeSetListener() {
            @Override
            public void onTimeSet(TimePicker view, int hourOfDay, int minute) {
                String v = String.format(java.util.Locale.US, "%02d:%02d", hourOfDay, minute);
                if (morning) store.setAmTime(v);
                else store.setPmTime(v);
                AdhkarScheduler.scheduleAll(SettingsActivity.this);
                rebuild();
            }
        }, h, m, true).show();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        if (req == 6001) {
            try {
                java.io.OutputStream os = getContentResolver().openOutputStream(data.getData());
                String json = store.exportJson();
                byte[] bytes = (json == null ? "{}" : json).getBytes("UTF-8");
                os.write(bytes);
                os.close();
                toast(Tr.t("اتحفظت النسخة ✔"));
            } catch (Exception e) {
                toast(Tr.t("الحفظ فشل: ") + e.getClass().getSimpleName());
            }
        } else if (req == 6002) {
            try {
                java.io.InputStream is = getContentResolver().openInputStream(data.getData());
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
                is.close();
                int count = store.importJson(new String(bo.toByteArray(), "UTF-8"));
                if (count < 0) {
                    toast(Tr.t("الملف مش نسخة صالحة"));
                } else {
                    AlarmScheduler.rescheduleAll(this);
                    PrayerScheduler.scheduleAll(this);
                    AdhkarScheduler.scheduleAll(this);
                    toast(Tr.t("اترجعت ") + count + Tr.t(" منبه ✔"));
                    Ui.init(this);
                    rebuild();
                }
            } catch (Exception e) {
                toast(Tr.t("الاستعادة فشلت: ") + e.getClass().getSimpleName());
            }
        }
    }

    private void toast(String msg) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setMessage(msg)
                .setPositiveButton(Tr.t("تمام"), null)
                .show();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == 3004) {
            Perms.notifResult(this, res, req);
            rebuild();
            return;
        }
        if (req == 4001) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
                useMyLocation();
            } else {
                showLocError(Tr.t("من غير إذن الموقع مش هقدر أجيب مكانك. اختار المدينة من القائمة — المواقيت هتتحسب على إحداثياتها."));
            }
        }
    }

    @Override
    protected void onDestroy() {
        stopLocUpdates();
        super.onDestroy();
    }
}
