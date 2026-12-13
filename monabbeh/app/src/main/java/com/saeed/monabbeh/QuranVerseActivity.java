package com.saeed.monabbeh;

import android.app.Activity;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The verse, big and readable, when the reminder fires. */
public class QuranVerseActivity extends Activity {

    private MediaPlayer player;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.window(this);
        int idx = getIntent().getIntExtra("idx", 0);
        if (idx < 0 || idx >= QuranReminder.VERSES.length) idx = 0;
        QuranReminder.Verse v = QuranReminder.VERSES[idx];

        LinearLayout root = Ui.root(this);
        root.addView(Ui.header(this, Tr.t("تذكير قرآن")));
        ScrollView sc = new ScrollView(this);
        LinearLayout body = Ui.col(this);
        body.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 30));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout card = Ui.card(this);
        TextView text = Ui.text(this, v.text, 26, Ui.TEXT);
        text.setLineSpacing(Ui.dp(this, 10), 1f);
        text.setGravity(Gravity.CENTER);
        card.addView(text);
        Ui.gap(this, card, 12);
        TextView ref = Ui.text(this, v.ref(), 14, Ui.ACCENT);
        ref.setGravity(Gravity.CENTER);
        card.addView(ref);
        body.addView(card);
        Ui.gap(this, body, 14);

        Button close = Ui.button(this, Tr.t("تمام"));
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                finish();
            }
        });
        body.addView(close);

        setContentView(root);
        Ui.insets(this, root);
        play();
    }

    /** A short chime: no unverified recitation is bundled for these verses. */
    private void play() {
        try {
            player = MediaPlayer.create(this, R.raw.tone_bell);
            if (player != null) {
                player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                    @Override
                    public void onCompletion(MediaPlayer mp) {
                        try {
                            mp.release();
                        } catch (Throwable ignored) {
                        }
                        player = null;
                    }
                });
                player.start();
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        try {
            if (player != null) {
                player.release();
                player = null;
            }
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }
}
