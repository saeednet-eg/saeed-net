package com.saeed.monabbeh;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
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

/**
 * First-run screen. The exact-alarm switch here only ever shows the real
 * system state: tapping it opens the system page and then re-reads
 * canScheduleExactAlarms() when the screen comes back, so it can never sit
 * in a false "on" position.
 */
public class OnboardingActivity extends Activity {
    private Switch exSw;
    private TextView exState;
    private boolean syncing;
    private Button notifBtn;
    private TextView notifState;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);

        LinearLayout root = Ui.root(this);

        LinearLayout top = Ui.col(this);
        top.setPadding(Ui.dp(this, 20), Ui.dp(this, 22), Ui.dp(this, 20), Ui.dp(this, 4));
        TextView brand = Ui.text(this, Tr.t("منبّه"), 24, Ui.TEXT);
        brand.setTypeface(brand.getTypeface(), android.graphics.Typeface.BOLD);
        top.addView(brand);
        top.addView(Ui.text(this, Tr.t("خطوة واحدة قبل ما نبدأ"), 14, Ui.DIM));
        root.addView(top);

        ScrollView sc = new ScrollView(this);
        LinearLayout body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 24));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- exact alarm permission ----
        LinearLayout ex = Ui.card(this);
        ex.addView(Ui.section(this, Tr.t("إذن المنبهات والتذكيرات")));
        Ui.gap(this, ex, 6);
        ex.addView(Ui.text(this, Tr.t("عشان المنبه يرن في ميعاده بالظبط — حتى لو التليفون ساكن أو موفّر البطارية — لازم يكون مسموح للتطبيق يضبط منبهات وتذكيرات."),
                14, Ui.DIM));
        Ui.gap(this, ex, 12);

        LinearLayout exRow = Ui.row(this);
        exRow.addView(Ui.text(this, Tr.t("السماح بضبط المنبهات والتذكيرات"), 15, Ui.TEXT), Ui.lpW(1f));
        exSw = new Switch(this);
        exSw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton v, boolean checked) {
                if (syncing) return;
                // A tap is a request to open the system page, not a new state.
                sync();
                Perms.openExact(OnboardingActivity.this);
            }
        });
        exRow.addView(exSw);
        ex.addView(exRow);

        Ui.gap(this, ex, 6);
        exState = Ui.text(this, "", 13, Ui.DIM);
        ex.addView(exState);
        Ui.gap(this, ex, 10);
        Button exBtn = Ui.button(this, Tr.t("افتح صفحة الإذن"));
        exBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.openExact(OnboardingActivity.this);
            }
        });
        ex.addView(exBtn);
        body.addView(ex);
        Ui.gap(this, body, 12);

        // ---- fallbacks, for phones whose skin hides the page above ----
        LinearLayout fb = Ui.card(this);
        fb.addView(Ui.section(this, Tr.t("لو الصفحة مش بتفتح")));
        Ui.gap(this, fb, 6);
        fb.addView(Ui.text(this, Tr.t("بعض التليفونات (زي شاومي) بتخفي صفحة الإذن أو بتقفلها. الأزرار دي بتوصلك لنفس المكان من باب تاني — جرّب واحد واحد."),
                13, Ui.DIM));
        Ui.gap(this, fb, 10);

        Button b1 = Ui.ghost(this, Tr.t("إشعارات التطبيق"));
        b1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.openNotifications(OnboardingActivity.this);
            }
        });
        fb.addView(b1);
        Ui.gap(this, fb, 8);

        Button b2 = Ui.ghost(this, Tr.t("تحسين البطارية للتطبيق"));
        b2.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.openBattery(OnboardingActivity.this);
            }
        });
        fb.addView(b2);
        Ui.gap(this, fb, 8);

        Button b3 = Ui.ghost(this, Tr.t("صفحة التطبيق في إعدادات النظام"));
        b3.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.openAppDetails(OnboardingActivity.this);
            }
        });
        fb.addView(b3);

        if (Perms.hasAutostart(this)) {
            Ui.gap(this, fb, 8);
            Button b4 = Ui.ghost(this, Tr.t("بدء تلقائي / تشغيل في الخلفية"));
            b4.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Perms.openAutostart(OnboardingActivity.this);
                }
            });
            fb.addView(b4);
        }
        body.addView(fb);
        Ui.gap(this, body, 12);

        // ---- notifications ----
        LinearLayout nt = Ui.card(this);
        nt.addView(Ui.section(this, Tr.t("إشعارات التطبيق")));
        Ui.gap(this, nt, 6);
        nt.addView(Ui.text(this, Tr.t("الأذان والتذكيرات بتوصل كإشعار، فلازم الإشعارات تكون مسموحة."), 13, Ui.DIM));
        Ui.gap(this, nt, 10);
        notifBtn = Ui.ghost(this, Tr.t("اسمح بالإشعارات"));
        notifBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Perms.notifAction(OnboardingActivity.this, 11);
            }
        });
        nt.addView(notifBtn);
        Ui.gap(this, nt, 6);
        notifState = Ui.text(this, "", 12, Ui.DIM);
        nt.addView(notifState);
        body.addView(nt);
        Ui.gap(this, body, 16);

        Button start = Ui.button(this, Tr.t("ابدأ"));
        start.setTextSize(17);
        start.setPadding(Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16));
        start.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Without notifications the ring screen can never appear, so ask
                // here instead of leaving it to a button he has no reason to tap.
                if (!Perms.notifications(OnboardingActivity.this)) {
                    Perms.notifAction(OnboardingActivity.this, 11);
                    return;
                }
                finishOnboarding();
            }
        });
        body.addView(start);

        setContentView(root);
        Ui.insets(this, root);
        sync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Coming back from a system page: show what the system really says.
        sync();
    }

    private void sync() {
        boolean on = Perms.exact(this);
        syncing = true;
        exSw.setChecked(on);
        syncing = false;
        if (exState != null) {
            if (on) {
                exState.setText(Tr.t("الحالة: مفعّل ✔ — المنبه هيضبط في ميعاده بالظبط."));
                exState.setTextColor(Ui.ACCENT);
            } else {
                exState.setText(Tr.t("الحالة: مش مفعّل — افتح الصفحة وفعّل الإذن، وارجع هنا والتطبيق هيقرأ الحالة الحقيقية."));
                exState.setTextColor(Ui.RED);
            }
        }
        if (notifBtn != null) {
            boolean n = Perms.notifications(this);
            notifBtn.setText(n ? Tr.t("الإشعارات مسموحة ✔") : Tr.t("اسمح بالإشعارات"));
            if (notifState != null) {
                notifState.setText(n ? Tr.t("الإشعارات مسموحة.") : Perms.notifStatusText(this));
                notifState.setTextColor(n ? Ui.ACCENT : Ui.RED);
            }
        }
    }

    private void finishOnboarding() {
        SharedPreferences sp = getSharedPreferences("monabbeh", MODE_PRIVATE);
        sp.edit().putBoolean("onboarded", true).putBoolean("asked_exact", true).apply();
        finish();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == 11) {
            Perms.notifResult(this, res, req);
            finishOnboarding();
            return;
        }
        sync();
    }
}
