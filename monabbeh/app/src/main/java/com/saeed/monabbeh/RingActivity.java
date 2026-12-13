package com.saeed.monabbeh;

import android.app.Activity;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Random;

public class RingActivity extends Activity implements SensorEventListener {
    private long id = -1;
    private Alarm alarm;
    private TextView status;
    private TextView stepText;
    private EditText answerBox;
    private int a1, a2, answer;
    private SensorManager sm;
    private int stepBase = -1;
    private int steps = 0;
    private boolean dismissed = false;
    private TextView hint;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private int shakeTarget = 15;
    private int shakes = 0;
    private long lastShake = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this, true);
        Ui.window(this);
        id = getIntent().getLongExtra("id", -1);
        alarm = new Store(this).find(id);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);

        LinearLayout root = Ui.root(this);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(Ui.dp(this, 20), Ui.dp(this, 40), Ui.dp(this, 20), Ui.dp(this, 24));

        int hour = alarm != null ? alarm.hour : 7;
        int minute = alarm != null ? alarm.minute : 0;
        TextView clock = Ui.text(this, Ui.fmt12(hour, minute), 56, Ui.ACCENT);
        clock.setTypeface(clock.getTypeface(), android.graphics.Typeface.BOLD);
        clock.setGravity(Gravity.CENTER);
        root.addView(clock);

        if (alarm != null && alarm.label.length() > 0) {
            TextView lab = Ui.text(this, alarm.label, 20, Ui.TEXT);
            lab.setGravity(Gravity.CENTER);
            root.addView(lab);
        }
        status = Ui.text(this, "", 15, Ui.DIM);
        status.setGravity(Gravity.CENTER);
        root.addView(status);
        Ui.gap(this, root, 24);

        int ch = alarm != null ? alarm.challenge : 0;
        int lvl = alarm != null ? alarm.difficulty : 1;
        if (ch == 1) {
            buildMath(root);
        } else if (ch == 2) {
            buildSteps(root);
        } else if (ch == 3) {
            buildMemory(root, lvl);
        } else if (ch == 4) {
            buildOrder(root, lvl);
        } else if (ch == 5) {
            buildSequence(root, lvl);
        } else if (ch == 6) {
            buildShake(root, lvl);
        } else if (ch == 7) {
            buildQr(root);
        } else if (ch == 8) {
            buildPhoto(root);
        } else {
            buildStop(root, Tr.t("إيقاف المنبه"));
        }

        addSnooze(root);
        addEmergencyExit(root);

        ScrollView sc = new ScrollView(this);
        sc.addView(root);
        setContentView(sc);
        Ui.insets(this, root);
    }

    /** A clear way out if a challenge is impossible on his phone. */
    private void addEmergencyExit(final LinearLayout root) {
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (dismissed) return;
                Button b = Ui.ghost(RingActivity.this, Tr.t("إيقاف طارئ"));
                b.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        new android.app.AlertDialog.Builder(RingActivity.this,
                                android.R.style.Theme_Material_Dialog_Alert)
                                .setTitle(Tr.t("إيقاف طارئ"))
                                .setMessage(Tr.t("هيتوقف المنبه دلوقتي. متأجلش تاني؟"))
                                .setPositiveButton(Tr.t("أوقف"), new android.content.DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(android.content.DialogInterface d, int w) {
                                        dismiss();
                                    }
                                })
                                .setNegativeButton(Tr.t("إلغاء"), null)
                                .show();
                    }
                });
                LinearLayout.LayoutParams p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                p.topMargin = Ui.dp(RingActivity.this, 16);
                root.addView(b, p);
            }
        }, 90000);
    }

    private void addSnooze(LinearLayout root) {
        if (alarm == null || alarm.snoozeMin <= 0) return;
        int max = alarm.snoozeMax <= 0 ? 99 : alarm.snoozeMax;
        int used = getSharedPreferences("monabbeh", MODE_PRIVATE).getInt("snooze_" + alarm.id, 0);
        if (used >= max) return;
        Button sn = Ui.ghost(this, Tr.t("تأجيل") + " " + alarm.snoozeMin + " " + Tr.t("دقيقة"));
        sn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent i = new Intent(RingActivity.this, RingService.class);
                    i.setAction(RingService.ACTION_SNOOZE);
                    i.putExtra("id", id);
                    startService(i);
                } catch (Exception ignored) {
                }
                finishAndRemoveTask();
            }
        });
        LinearLayout.LayoutParams p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(this, 12);
        root.addView(sn, p);
    }

    private void buildStop(LinearLayout root, String label) {
        Button stop = Ui.button(this, label);
        stop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
            }
        });
        LinearLayout.LayoutParams p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(this, 24);
        root.addView(stop, p);
    }

    private void buildMath(LinearLayout root) {
        Random r = new Random();
        a1 = 3 + r.nextInt(9);
        a2 = 2 + r.nextInt(8);
        answer = a1 + a2;

        LinearLayout card = Ui.card(this);
        TextView q = Ui.title(this, Tr.t("أجب ليتوقف المنبه"));
        card.addView(q);
        Ui.gap(this, card, 10);
        TextView sum = Ui.text(this, a1 + " + " + a2 + Tr.t(" = ؟"), 30, Ui.TEXT);
        sum.setGravity(Gravity.CENTER);
        card.addView(sum);
        Ui.gap(this, card, 12);

        answerBox = new EditText(this);
        answerBox.setInputType(InputType.TYPE_CLASS_NUMBER);
        answerBox.setTextColor(Ui.TEXT);
        answerBox.setTextSize(24);
        answerBox.setGravity(Gravity.CENTER);
        answerBox.setBackground(Ui.roundStroke(Ui.CARD2, Ui.dp(this, 12), 0xFF2A4038, Ui.dp(this, 1)));
        card.addView(answerBox, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 56)));
        Ui.gap(this, card, 12);

        Button check = Ui.button(this, Tr.t("تحقق"));
        check.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String s = answerBox.getText().toString().trim();
                boolean ok = false;
                try {
                    ok = s.length() > 0 && Integer.parseInt(s) == answer;
                } catch (NumberFormatException ignored) {
                }
                if (ok) {
                    dismiss();
                } else {
                    status.setText(Tr.t("الإجابة غير صحيحة، جرّب تاني"));
                    status.setTextColor(Ui.RED);
                    answerBox.setText("");
                }
            }
        });
        card.addView(check);
        root.addView(card);
    }

    private void buildSteps(LinearLayout root) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.title(this, Tr.t("امشِ 10 خطوات ليتوقف المنبه")));
        Ui.gap(this, card, 8);
        stepText = Ui.num(this, "0 / 10", 30, Ui.TEXT);
        stepText.setGravity(Gravity.CENTER);
        card.addView(stepText);
        Ui.gap(this, card, 6);
        card.addView(Ui.text(this, Tr.t("امسك الموبايل وامشي، هيعدّ الخطوات لوحده."), 13, Ui.DIM));
        root.addView(card);

        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        Sensor step = sm != null ? sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) : null;
        boolean perm = checkSelfPermission("android.permission.ACTIVITY_RECOGNITION") == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (step == null || !perm) {
            TextView note = Ui.text(this, step == null
                    ? Tr.t("المستشعر مش موجود على الجهاز، استخدم الزر.")
                    : Tr.t("إذن النشاط البدني مش ممنوح، استخدم الزر."), 13, Ui.RED);
            Ui.gap(this, root, 10);
            root.addView(note);
            buildStop(root, Tr.t("إيقاف المنبه"));
        }
    }

    /** shows "wrong, try again" style feedback */
    private void feedback(String text, int color) {
        if (hint != null) {
            hint.setText(text);
            hint.setTextColor(color);
        }
    }

    private void buildMemory(LinearLayout root, int lvl) {
        int digits = lvl == 0 ? 3 : (lvl == 1 ? 4 : 5);
        StringBuilder sb = new StringBuilder();
        Random r = new Random();
        for (int i = 0; i < digits; i++) sb.append(r.nextInt(10));
        final String code = sb.toString();

        LinearLayout card = Ui.card(this);
        card.addView(Ui.title(this, Tr.t("احفظ الأرقام")));
        Ui.gap(this, card, 10);
        final TextView shown = Ui.num(this, code, 40, Ui.ACCENT);
        shown.setGravity(Gravity.CENTER);
        card.addView(shown);
        Ui.gap(this, card, 8);
        hint = Ui.text(this, Tr.t("هتختفي بعد 4 ثواني"), 13, Ui.DIM);
        hint.setGravity(Gravity.CENTER);
        card.addView(hint);
        Ui.gap(this, card, 10);

        final EditText box = new EditText(this);
        box.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.setTextColor(Ui.TEXT);
        box.setTextSize(24);
        box.setGravity(Gravity.CENTER);
        box.setVisibility(View.INVISIBLE);
        box.setBackground(Ui.roundStroke(Ui.CARD2, Ui.dp(this, 12), Ui.STROKE, Ui.dp(this, 1)));
        card.addView(box, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 56)));
        Ui.gap(this, card, 10);
        final Button check = Ui.button(this, Tr.t("تحقق"));
        check.setVisibility(View.INVISIBLE);
        check.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (code.equals(box.getText().toString().trim())) {
                    dismiss();
                } else {
                    feedback(Tr.t("الأرقام غلط، جرّب تاني"), Ui.RED);
                    box.setText("");
                }
            }
        });
        card.addView(check);
        root.addView(card);

        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                shown.setText("• • •");
                shown.setTextColor(Ui.DIM);
                box.setVisibility(View.VISIBLE);
                check.setVisibility(View.VISIBLE);
                feedback(Tr.t("اكتب الأرقام اللي شفتها"), Ui.DIM);
            }
        }, 4000);
    }

    private void buildOrder(LinearLayout root, int lvl) {
        final int n = lvl == 0 ? 4 : (lvl == 1 ? 5 : 6);
        LinearLayout card = Ui.card(this);
        card.addView(Ui.title(this, Tr.t("اضغط الأرقام بالترتيب")));
        Ui.gap(this, card, 6);
        hint = Ui.text(this, Tr.t("من الأصغر للأكبر"), 13, Ui.DIM);
        card.addView(hint);
        Ui.gap(this, card, 10);

        Integer[] nums = new Integer[n];
        for (int i = 0; i < n; i++) nums[i] = i + 1;
        java.util.List<Integer> list = java.util.Arrays.asList(nums);
        java.util.Collections.shuffle(list);

        final int[] next = {1};
        final LinearLayout grid = Ui.row(this);
        for (int i = 0; i < n; i++) {
            final int val = list.get(i);
            Button b = Ui.ghost(this, String.valueOf(val));
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 20);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (val == next[0]) {
                        v.setEnabled(false);
                        v.setAlpha(0.35f);
                        next[0]++;
                        if (next[0] > n) dismiss();
                    } else {
                        feedback(Tr.t("الترتيب غلط، من الأول"), Ui.RED);
                        next[0] = 1;
                        for (int k = 0; k < grid.getChildCount(); k++) {
                            grid.getChildAt(k).setEnabled(true);
                            grid.getChildAt(k).setAlpha(1f);
                        }
                    }
                }
            });
            grid.addView(b, Ui.lpW(1f));
        }
        card.addView(grid);
        root.addView(card);
    }

    private void buildSequence(LinearLayout root, int lvl) {
        final int len = lvl == 0 ? 3 : (lvl == 1 ? 4 : 5);
        LinearLayout card = Ui.card(this);
        card.addView(Ui.title(this, Tr.t("كرر التسلسل")));
        Ui.gap(this, card, 6);
        hint = Ui.text(this, Tr.t("استنى التسلسل وبعدين كرره"), 13, Ui.DIM);
        card.addView(hint);
        Ui.gap(this, card, 10);

        final int[] seq = new int[len];
        Random r = new Random();
        for (int i = 0; i < len; i++) seq[i] = r.nextInt(4);

        final LinearLayout pad = Ui.row(this);
        final Button[] pads = new Button[4];
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            Button b = Ui.ghost(this, "●");
            b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    tapSequence(idx);
                }
            });
            pads[i] = b;
            pad.addView(b, Ui.lpW(1f));
        }
        card.addView(pad);
        root.addView(card);
        this.seq = seq;
        this.pads = pads;
        this.seqPos = 0;
        this.seqShowing = true;
        playSequence(0);
    }

    private int[] seq;
    private Button[] pads;
    private int seqPos = 0;
    private boolean seqShowing = true;

    private void playSequence(final int at) {
        if (at >= seq.length) {
            seqShowing = false;
            feedback(Tr.t("دورك"), Ui.ACCENT);
            return;
        }
        final Button b = pads[seq[at]];
        b.setBackground(Ui.round(Ui.ACCENT, Ui.dp(this, 14)));
        b.setTextColor(Ui.ON_ACCENT);
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                b.setBackground(Ui.roundStroke(Ui.CARD2, Ui.dp(RingActivity.this, 14), Ui.STROKE,
                        Ui.dp(RingActivity.this, 1)));
                b.setTextColor(Ui.TEXT);
                ui.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        playSequence(at + 1);
                    }
                }, 220);
            }
        }, 520);
    }

    private void tapSequence(int idx) {
        if (seqShowing) return;
        if (idx == seq[seqPos]) {
            seqPos++;
            if (seqPos >= seq.length) dismiss();
        } else {
            feedback(Tr.t("غلط، هنعيد من الأول"), Ui.RED);
            seqPos = 0;
            seqShowing = true;
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    playSequence(0);
                }
            }, 700);
        }
    }

    private void buildShake(LinearLayout root, int lvl) {
        shakeTarget = lvl == 0 ? 10 : (lvl == 1 ? 15 : 25);
        shakes = 0;
        LinearLayout card = Ui.card(this);
        card.addView(Ui.title(this, Tr.t("هز الموبايل")));
        Ui.gap(this, card, 8);
        final TextView count = Ui.num(this, "0 / " + shakeTarget, 30, Ui.TEXT);
        count.setGravity(Gravity.CENTER);
        card.addView(count);
        Ui.gap(this, card, 6);
        hint = Ui.text(this, Tr.t("هز الموبايل بقوة لحد ما يوصل للرقم"), 13, Ui.DIM);
        hint.setGravity(Gravity.CENTER);
        card.addView(hint);
        root.addView(card);
        this.shakeCount = count;

        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        Sensor acc = sm != null ? sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
        if (acc == null) {
            hint.setText(Tr.t("مفيش حساس حركة على الجهاز، استخدم الزر."));
            hint.setTextColor(Ui.RED);
            buildStop(root, Tr.t("إيقاف المنبه"));
        }
    }

    private TextView shakeCount;

    private void buildQr(LinearLayout root) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.title(this, Tr.t("امسح أي كود")));
        Ui.gap(this, card, 8);
        hint = Ui.text(this, Tr.t("افتح الكاميرا وامسح أي كود عشان المنبه يقف."), 13, Ui.DIM);
        card.addView(hint);
        Ui.gap(this, card, 12);
        Button scan = Ui.button(this, Tr.t("افتح الماسح"));
        scan.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startQr();
            }
        });
        card.addView(scan);
        root.addView(card);
    }

    private void startQr() {
        try {
            com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions opts =
                    new com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions.Builder().build();
            com.google.mlkit.vision.codescanner.GmsBarcodeScanner scanner =
                    com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(this, opts);
            scanner.startScan()
                    .addOnSuccessListener(new com.google.android.gms.tasks.OnSuccessListener<Object>() {
                        @Override
                        public void onSuccess(Object barcode) {
                            dismiss();
                        }
                    })
                    .addOnCanceledListener(new com.google.android.gms.tasks.OnCanceledListener() {
                        @Override
                        public void onCanceled() {
                            feedback(Tr.t("اتلغى المسح، جرّب تاني"), Ui.RED);
                        }
                    })
                    .addOnFailureListener(new com.google.android.gms.tasks.OnFailureListener() {
                        @Override
                        public void onFailure(Exception e) {
                            feedback(Tr.t("الماسح مش متاح على الجهاز، استخدم إيقاف طارئ."), Ui.RED);
                        }
                    });
        } catch (Throwable t) {
            feedback(Tr.t("الماسح مش متاح على الجهاز، استخدم إيقاف طارئ."), Ui.RED);
        }
    }

    private void buildPhoto(LinearLayout root) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.title(this, Tr.t("صوّر حاجة")));
        Ui.gap(this, card, 8);
        hint = Ui.text(this, Tr.t("صوّر أي حاجة حواليّك — الصورة بتتسجل عندك ومابتتبعتش."), 13, Ui.DIM);
        card.addView(hint);
        Ui.gap(this, card, 12);
        Button shot = Ui.button(this, Tr.t("افتح الكاميرا"));
        shot.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                takePhoto();
            }
        });
        card.addView(shot);
        root.addView(card);
    }

    private void takePhoto() {
        try {
            java.io.File dir = new java.io.File(getCacheDir(), "shots");
            if (!dir.exists()) dir.mkdirs();
            java.io.File f = new java.io.File(dir, "alarm_" + System.currentTimeMillis() + ".jpg");
            android.net.Uri out = androidx.core.content.FileProvider.getUriForFile(this, "com.saeed.monabbeh.files", f);
            Intent i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, out);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, 7101);
        } catch (Exception e) {
            feedback(Tr.t("الكاميرا مش متاحة على الجهاز، استخدم إيقاف طارئ."), Ui.RED);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 7101 && res == RESULT_OK) dismiss();
    }

    private void dismiss() {
        if (dismissed) return;
        dismissed = true;
        try {
            Intent i = new Intent(this, RingService.class);
            i.setAction(RingService.ACTION_DISMISS);
            i.putExtra("id", id);
            startService(i);
        } catch (Exception ignored) {
        }
        finishAndRemoveTask();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (alarm != null && alarm.challenge == 6) {
            if (sm == null) sm = (SensorManager) getSystemService(SENSOR_SERVICE);
            Sensor acc = sm != null ? sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
            if (acc != null) sm.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME);
        }
        if (alarm != null && alarm.challenge == 2 && sm != null) {
            Sensor step = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
            if (step != null) sm.registerListener(this, step, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sm != null) sm.unregisterListener(this);
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (e.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            if (alarm == null || alarm.challenge != 6) return;
            float x = e.values[0], y = e.values[1], z = e.values[2];
            double mag = Math.sqrt(x * x + y * y + z * z);
            long now = System.currentTimeMillis();
            if (mag > 16 && now - lastShake > 350) {
                lastShake = now;
                shakes++;
                if (shakeCount != null) shakeCount.setText(shakes + " / " + shakeTarget);
                if (shakes >= shakeTarget) dismiss();
            }
            return;
        }
        if (e.sensor.getType() != Sensor.TYPE_STEP_COUNTER) return;
        float v = e.values[0];
        if (stepBase < 0) {
            stepBase = (int) v;
            return;
        }
        steps = (int) v - stepBase;
        if (steps < 0) steps = 0;
        if (stepText != null) stepText.setText(steps + " / 10");
        if (steps >= 10) dismiss();
    }

    @Override
    public void onAccuracyChanged(Sensor s, int acc) {
    }

    @Override
    public void onBackPressed() {
        // back does not silence the alarm
    }
}
