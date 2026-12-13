package com.saeed.monabbeh;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * «المنبه بالكلام»: say a sentence, see the alarm it understood, then save it.
 * Nothing is saved until he presses the button, so a misheard word costs one tap.
 */
public class VoiceActivity extends Activity {

    private final Voice voice = new Voice();
    private LinearLayout body;
    private TextView heard;
    private TextView understood;
    private Button mic;
    private EditText typed;
    private VoiceCommand parsed;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("المنبه بالكلام")));

        android.widget.ScrollView sc = new android.widget.ScrollView(this);
        body = Ui.col(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 24));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        Ui.insets(this, root);
        build();
    }

    private void build() {
        body.removeAllViews();

        LinearLayout card = Ui.card(this);
        card.addView(Ui.section(this, Tr.t("قول للمنبه")));
        Ui.gap(this, card, 6);
        card.addView(Ui.text(this, Tr.t("مثلاً: صحّيني الساعة ستة ونص الصبح. أو: منبه ٧:٣٠ كل يوم."),
                12, Ui.DIM));
        Ui.gap(this, card, 12);

        mic = Ui.button(this, Tr.t("🎙  اضغط واتكلم"));
        mic.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listen();
            }
        });
        card.addView(mic);
        Ui.gap(this, card, 10);

        heard = Ui.text(this, "", 15, Ui.TEXT);
        heard.setGravity(Gravity.CENTER);
        card.addView(heard);

        if (!Voice.available(this)) {
            Ui.gap(this, card, 8);
            card.addView(Ui.text(this, Tr.t("الموبايل ده مفيش فيه خدمة تعرف على الكلام. اكتب الجملة تحت وأنا هفهمها بنفس الطريقة."),
                    12, Ui.RED));
        } else if (!Voice.onDevice(this)) {
            Ui.gap(this, card, 8);
            card.addView(Ui.text(this, Tr.t("التعرف هنا بيستخدم خدمة جوجل على الموبايل، فممكن يحتاج إنترنت. لو عايز تشتغل أوفلاين نزّل حزمة العربي من إعدادات النظام ← اللغة."),
                    11, Ui.DIM));
        }
        body.addView(card);
        Ui.gap(this, body, 12);

        LinearLayout typeCard = Ui.card(this);
        typeCard.addView(Ui.section(this, Tr.t("أو اكتبها")));
        Ui.gap(this, typeCard, 8);
        typed = new EditText(this);
        typed.setHint(Tr.t("صحّيني ٦:٣٠ الصبح"));
        typed.setTextColor(Ui.TEXT);
        typed.setHintTextColor(Ui.DIM);
        typed.setBackground(Ui.roundStroke(Ui.CARD2, Ui.dp(this, 14), Ui.STROKE, Ui.dp(this, 1)));
        typed.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        typeCard.addView(typed);
        Ui.gap(this, typeCard, 8);
        Button read = Ui.ghost(this, Tr.t("افهم الجملة"));
        read.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                understand(typed.getText().toString());
            }
        });
        typeCard.addView(read);
        body.addView(typeCard);
        Ui.gap(this, body, 12);

        LinearLayout result = Ui.card(this);
        result.addView(Ui.section(this, Tr.t("اللي فهمته")));
        Ui.gap(this, result, 6);
        understood = Ui.text(this, Tr.t("لسه مفيش حاجة."), 16, Ui.TEXT);
        understood.setLineSpacing(Ui.dp(this, 6), 1f);
        result.addView(understood);
        Ui.gap(this, result, 10);
        Button save = Ui.button(this, Tr.t("احفظ المنبه"));
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                save();
            }
        });
        result.addView(save);
        body.addView(result);
    }

    private void listen() {
        heard.setText(Tr.t("بسمعك…"));
        understood.setText(Tr.t("بسمعك…"));
        voice.start(this, new Voice.Callback() {
            @Override
            public void partial(String text) {
                heard.setText(text);
            }

            @Override
            public void result(String text) {
                heard.setText(text);
                understand(text);
            }

            @Override
            public void error(String arabic, boolean fatal) {
                heard.setText(arabic);
                understood.setText(arabic);
                if (fatal) {
                    typed.requestFocus();
                }
            }
        });
    }

    private void understand(String text) {
        parsed = VoiceCommand.parse(text);
        if (parsed.ok) {
            understood.setTextColor(Ui.TEXT);
            understood.setText(parsed.summary());
        } else {
            understood.setTextColor(Ui.RED);
            understood.setText(parsed.error);
        }
    }

    private void save() {
        if (parsed == null || !parsed.ok) {
            understand(typed.getText().toString());
            if (parsed == null || !parsed.ok) return;
        }
        Alarm a = parsed.toAlarm();
        Store s = new Store(this);
        a.id = System.currentTimeMillis();
        s.upsert(a);
        AlarmScheduler.schedule(this, a);
        ClockWidget.refresh(this);
        understood.setTextColor(Ui.ACCENT);
        understood.setText(Tr.t("اتحفظ: ") + parsed.summary());
        finish();
    }

    @Override
    protected void onPause() {
        voice.stop();
        super.onPause();
    }
}
