package com.saeed.monabbeh;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * «المساعد»: a small chat inside the app. His Gemini key is entered right here
 * and kept in the phone's keystore, the conversation stays on this phone, and
 * every failure is one clear line of Arabic instead of a crash.
 */
public class AssistantActivity extends Activity {

    private static final String FILE = "monabbeh_chat";
    private static final String KEY = "history";
    private static final int MAX_TURNS = 40;

    private LinearLayout thread;
    private ScrollView scroll;
    private EditText box;
    private Button sendBtn;
    private boolean waiting;
    private int token;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("المساعد")));

        scroll = new ScrollView(this);
        thread = Ui.col(this);
        thread.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        scroll.addView(thread);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 12));
        box = new EditText(this);
        box.setHint(Tr.t("اكتب سؤالك…"));
        box.setHintTextColor(Ui.DIM);
        box.setTextColor(Ui.TEXT);
        box.setBackground(Ui.roundStroke(Ui.CARD2, Ui.dp(this, 14), 0xFF2A4038, Ui.dp(this, 1)));
        box.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        box.setMaxLines(4);
        bar.addView(box, Ui.lpW(1f));
        sendBtn = Ui.button(this, Tr.t("ابعت"));
        sendBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (waiting) {
                    cancel();
                } else {
                    send();
                }
            }
        });
        bar.addView(sendBtn);
        root.addView(bar);

        setContentView(Ui.swipe(this, 7, root));
        Ui.insets(this, root);
        paint();
        if (!AiKey.has(this)) {
            // a card, not a chat bubble: it is a setup step, not part of the conversation
            LinearLayout banner = Ui.card(this);
            banner.addView(Ui.text(this, Tr.t("لسه مفيش مفتاح للمساعد."), 14, Ui.TEXT));
            Ui.gap(this, banner, 4);
            banner.addView(Ui.text(this,
                    Tr.t("هات مفتاح Gemini من aistudio.google.com ← Get API key، والصقه هنا. المفتاح بيتحفظ في تشفير على الموبايل ومش بيطلع منه."),
                    12, Ui.DIM));
            Ui.gap(this, banner, 8);
            final EditText keyBox = new EditText(this);
            keyBox.setHint(Tr.t("مفتاح Gemini"));
            keyBox.setHintTextColor(Ui.DIM);
            keyBox.setTextColor(Ui.TEXT);
            keyBox.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            keyBox.setBackground(Ui.roundStroke(Ui.CARD2, Ui.dp(this, 14), Ui.STROKE, Ui.dp(this, 1)));
            keyBox.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            banner.addView(keyBox);
            Ui.gap(this, banner, 8);
            final TextView note = Ui.text(this, "", 12, Ui.RED);
            Button saveKey = Ui.button(this, Tr.t("احفظ المفتاح"));
            saveKey.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String k = keyBox.getText().toString().trim();
                    if (k.length() < 10) {
                        note.setText(Tr.t("المفتاح قصير — الصق المفتاح كامل."));
                        return;
                    }
                    if (AiKey.save(AssistantActivity.this, k)) {
                        recreate();
                    } else {
                        note.setText(Tr.t("مش قادر أحفظ المفتاح على الجهاز ده."));
                    }
                }
            });
            banner.addView(saveKey);
            banner.addView(note);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.setMargins(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), 0);
            root.addView(banner, 1, blp);
        }
    }

    /* ---------------- local history ---------------- */

    private JSONArray history() {
        try {
            String raw = getSharedPreferences(FILE, MODE_PRIVATE).getString(KEY, "");
            if (raw == null || raw.length() == 0) return new JSONArray();
            return new JSONArray(raw);
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    private void save(JSONArray arr) {
        try {
            while (arr.length() > MAX_TURNS) {
                arr.remove(0);
            }
            getSharedPreferences(FILE, MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    private void append(String role, String text) {
        try {
            JSONArray arr = history();
            arr.put(new JSONObject().put("r", role).put("t", text));
            save(arr);
        } catch (Throwable ignored) {
        }
    }

    /* ---------------- drawing ---------------- */

    private void paint() {
        thread.removeAllViews();
        JSONArray arr = history();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            addBubble(o.optString("t", ""), "u".equals(o.optString("r", "u")), false);
        }
        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    /** His messages sit on the right, the assistant's on the left. Absolute sides, so the
     *  bubbles stay put whether the interface is in Arabic or English. */
    private void addBubble(String text, boolean mine, boolean notice) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        TextView t = Ui.text(this, text, 15, notice ? Ui.DIM : Ui.TEXT);
        t.setLineSpacing(Ui.dp(this, 6), 1f);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        t.setBackground(Ui.round(notice ? 0x00000000 : (mine ? Ui.OK : Ui.CARD2), Ui.dp(this, 14)));
        t.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.78f));
        if (mine) {
            row.setGravity(Gravity.RIGHT);
            row.addView(t);
        } else {
            row.setGravity(Gravity.LEFT);
            row.addView(t);
        }
        thread.addView(row);
        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    /** The short technical line under a failure, so a screenshot tells the whole story. */
    private void addTechnical(String text) {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.LEFT);
        row.setPadding(0, 0, 0, Ui.dp(this, 4));
        TextView t = Ui.text(this, text, 10, Ui.DIM);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        t.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
        t.setBackground(Ui.round(Ui.CARD2, Ui.dp(this, 8)));
        t.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.9f));
        row.addView(t);
        thread.addView(row);
    }

    private void typing() {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.LEFT);
        row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        TextView t = Ui.text(this, Tr.t("بيكتب…"), 14, Ui.DIM);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        t.setBackground(Ui.round(Ui.CARD2, Ui.dp(this, 14)));
        row.addView(t);
        thread.addView(row);
        scroll.post(new Runnable() {
            @Override
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    /* ---------------- sending ---------------- */

    private void send() {
        final String text = box.getText().toString().trim();
        if (text.length() == 0) return;
        box.setText("");
        append("u", text);
        addBubble(text, true, false);
        startWaiting();
        final int myToken = ++token;
        Ai.ask(this, history(), text, new Ai.Callback() {
            @Override
            public void ok(String reply) {
                if (myToken != token) return;
                stopWaiting();
                append("a", reply);
                addBubble(reply, false, false);
            }

            @Override
            public void fail(String message, String technical, boolean canRetry) {
                if (myToken != token) return;
                stopWaiting();
                addBubble(message, false, true);
                if (technical != null && technical.length() > 0) addTechnical(technical);
            }
        });
    }

    private void startWaiting() {
        waiting = true;
        sendBtn.setText(Tr.t("إلغاء"));
        typing();
    }

    private void stopWaiting() {
        waiting = false;
        sendBtn.setText(Tr.t("ابعت"));
        // the "typing" bubble is dropped by repainting the thread
        paint();
    }

    private void cancel() {
        token++;
        stopWaiting();
        addBubble(Tr.t("اتلغى الطلب."), false, true);
    }

    @Override
    protected void onDestroy() {
        token++;
        super.onDestroy();
    }
}
