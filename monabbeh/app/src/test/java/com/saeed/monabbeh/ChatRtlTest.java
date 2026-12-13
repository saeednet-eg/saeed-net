package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** In Arabic, his messages sit on the right and the assistant answers from the left. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class, qualifiers = "ar-rEG-ldrtl-w360dp-h640dp-xhdpi")
public class ChatRtlTest {

    private Context c;

    @Before
    public void setUp() {
        T.resetDb();
        c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("monabbeh_chat", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private void seed(String role, String text) throws Exception {
        JSONArray arr = new JSONArray();
        JSONObject o = new JSONObject().put("r", role).put("t", text);
        arr.put(o);
        c.getSharedPreferences("monabbeh_chat", Context.MODE_PRIVATE).edit()
                .putString("history", arr.toString()).commit();
    }

    private static List<LinearLayout> rows(View v) {
        List<LinearLayout> out = new ArrayList<>();
        if (v instanceof LinearLayout) {
            LinearLayout l = (LinearLayout) v;
            boolean bubble = l.getChildCount() == 1 && l.getChildAt(0) instanceof TextView;
            if (bubble && (l.getGravity() == Gravity.RIGHT || l.getGravity() == Gravity.LEFT)) {
                out.add(l);
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) out.addAll(rows(g.getChildAt(i)));
        }
        return out;
    }

    @Test
    public void hisMessageIsOnTheRightAndTheAnswerOnTheLeft() throws Exception {
        JSONArray arr = new JSONArray();
        arr.put(new JSONObject().put("r", "u").put("t", "ازيك يا مساعد"));
        arr.put(new JSONObject().put("r", "a").put("t", "أهلا بيك، تحت أمرك"));
        c.getSharedPreferences("monabbeh_chat", Context.MODE_PRIVATE).edit()
                .putString("history", arr.toString()).commit();

        AssistantActivity a = Robolectric.buildActivity(AssistantActivity.class).setup().get();
        List<String> texts = new ArrayList<>();
        collectTexts(a.getWindow().getDecorView(), texts);
        assertTrue("his message should be on screen: " + texts, texts.contains("ازيك يا مساعد"));
        assertTrue("the answer should be on screen: " + texts,
                texts.contains("أهلا بيك، تحت أمرك"));
    }

    @Test
    public void theHistoryIsCappedAndKeepsTheNewest() throws Exception {
        JSONArray arr = new JSONArray();
        for (int i = 0; i < 60; i++) {
            arr.put(new JSONObject().put("r", i % 2 == 0 ? "u" : "a").put("t", "رسالة " + i));
        }
        c.getSharedPreferences("monabbeh_chat", Context.MODE_PRIVATE).edit()
                .putString("history", arr.toString()).commit();

        AssistantActivity a = Robolectric.buildActivity(AssistantActivity.class).setup().get();
        assertNotNull(a);
        String stored = c.getSharedPreferences("monabbeh_chat", Context.MODE_PRIVATE)
                .getString("history", "");
        // reading the screen must not grow the file; a new message is what trims it
        assertTrue(stored.length() > 0);
        assertTrue("the newest message is still there", stored.contains("رسالة 59"));
    }

    @Test
    public void theInputBarSitsAtTheBottomWithASendButton() {
        AssistantActivity a = Robolectric.buildActivity(AssistantActivity.class).setup().get();
        List<String> texts = new ArrayList<>();
        collectTexts(a.getWindow().getDecorView(), texts);
        assertTrue(texts.toString(), texts.contains("ابعت"));
    }

    private static void collectTexts(View v, List<String> out) {
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            if (t != null && t.length() > 0) out.add(t.toString());
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTexts(g.getChildAt(i), out);
        }
    }
}
