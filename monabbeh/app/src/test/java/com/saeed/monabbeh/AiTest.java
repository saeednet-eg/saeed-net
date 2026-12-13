package com.saeed.monabbeh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** The assistant's failure paths: what he reads, and the technical line under it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = MonabbehApp.class)
public class AiTest {

    private static final String RETIRED_MODEL_BODY = "{\"error\":{\"code\":404,\"message\":"
            + "\"This model models/gemini-2.5-flash is no longer available to new users. Please "
            + "update your code to use models/gemini-3.5-flash-lite\",\"status\":\"NOT_FOUND\"}}";
    private static final String BAD_KEY_BODY = "{\"error\":{\"code\":400,\"message\":"
            + "\"API key not valid. Please pass a valid API key.\",\"status\":\"INVALID_ARGUMENT\"}}";
    private static final String REGION_BODY = "{\"error\":{\"code\":400,\"message\":"
            + "\"User location is not supported for the API use.\",\"status\":\"FAILED_PRECONDITION\"}}";

    private Context c;

    @Before
    public void setUp() {
        c = RuntimeEnvironment.getApplication();
        AiKey.clear(c);
        c.getSharedPreferences("monabbeh_ai", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test
    public void aRetiredModelIsNotBlamedOnTheKey() {
        String m = Ai.messageForBody(404, RETIRED_MODEL_BODY);
        assertTrue("should talk about the model: " + m, m.contains("الموديل"));
        assertFalse("a 404 must never say the key is wrong: " + m, m.contains("المفتاح"));
    }

    @Test
    public void aBadKeyIsStillBlamedOnTheKey() {
        String m = Ai.messageForBody(400, BAD_KEY_BODY);
        assertTrue(m, m.contains("المفتاح"));
        assertFalse(m, m.contains("الموديل"));
        assertEquals(Ai.messageFor(400), m);
    }

    @Test
    public void aBlockedCountrySaysNoKeyWillHelp() {
        String m = Ai.messageForBody(400, REGION_BODY);
        assertTrue("should name the region problem: " + m, m.contains("البلد أو الشبكة"));
        assertTrue("should say a key will not fix it: " + m, m.contains("مفيش مفتاح"));
    }

    @Test
    public void theQuotaLimitIsItsOwnMessage() {
        assertTrue(Ai.messageFor(429).contains("الاستخدام المجاني"));
        assertTrue("quota is worth retrying later", Ai.retryable(429));
        assertFalse("a bad key is not worth retrying", Ai.retryable(400));
    }

    @Test
    public void theTechnicalLineCarriesTheStatusAndGooglesWords() {
        String t = Ai.technical(404, RETIRED_MODEL_BODY);
        assertTrue(t, t.startsWith("HTTP 404"));
        assertTrue(t, t.contains("no longer available"));
        assertTrue("it stays short enough to read on a phone", t.length() <= 240);
        assertFalse("it must never echo a key", t.contains("AIza"));
    }

    @Test
    public void theFirstModelsTriedAreTheStableAliases() {
        List<String> models = Ai.models(c, "INVALID-TEST-KEY-NOT-REAL");
        assertNotNull(models);
        assertTrue("there is always something to try: " + models, models.size() >= 2);
        assertEquals("gemini-flash-lite-latest", models.get(0));
        assertEquals("gemini-flash-latest", models.get(1));
    }

    @Test
    public void discoveryFailureStillLeavesAModelToSendTo() {
        // a made-up key makes the models call fail; the send path must still have a name
        assertTrue(Ai.models(c, "INVALID-TEST-KEY-NOT-REAL").size() >= 2);
    }

    @Test
    public void modelVersionsAreOrdered() {
        assertTrue(Ai.version("gemini-3.8-flash") > Ai.version("gemini-3.5-flash"));
        assertTrue(Ai.version("gemini-3.5-flash") > Ai.version("gemini-2.5-flash"));
        assertTrue(Ai.version("gemini-flash-latest") < Ai.version("gemini-3.5-flash"));
        assertEquals(3.8, Ai.version("gemini-3.8-flash"), 0.001);
    }

    @Test
    public void theRequestBodyIsWhatTheApiExpects() throws Exception {
        org.json.JSONArray hist = new org.json.JSONArray();
        hist.put(new org.json.JSONObject().put("r", "u").put("t", "سؤال"));
        hist.put(new org.json.JSONObject().put("r", "a").put("t", "رد"));
        org.json.JSONObject body = Ai.requestBody(hist, "سؤال تاني");
        assertEquals("user", body.getJSONArray("contents").getJSONObject(0).getString("role"));
        assertEquals("model", body.getJSONArray("contents").getJSONObject(1).getString("role"));
        assertEquals("user", body.getJSONArray("contents").getJSONObject(2).getString("role"));
        assertNotNull(body.optJSONObject("systemInstruction"));
        assertTrue(body.getJSONObject("generationConfig").getInt("maxOutputTokens") >= 1024);
        assertTrue("Arabic system prompt", body.getJSONObject("systemInstruction")
                .getJSONArray("parts").getJSONObject(0).getString("text").contains("مساعد"));
    }

    @Test
    public void withNoKeyTheTabSaysWhereToPutIt() throws Exception {
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicReference<String> msg = new AtomicReference<>();
        Ai.ask(c, null, "ازيك", new Ai.Callback() {
            @Override
            public void ok(String text) {
                msg.set("UNEXPECTED OK: " + text);
                done.countDown();
            }

            @Override
            public void fail(String arabicMessage, String technical, boolean canRetry) {
                msg.set(arabicMessage);
                done.countDown();
            }
        });
        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertTrue(msg.get(), msg.get().contains("مفيش مفتاح"));
    }

    /** The live endpoint with a key that is deliberately invalid: Google says 400. */
    @Test
    public void theRealEndpointRejectsAnInvalidKeyWith400() throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-lite-latest:generateContent")
                .openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        conn.setRequestProperty("x-goog-api-key", "INVALID-TEST-KEY-NOT-REAL");
        conn.getOutputStream().write(
                "{\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":\"hi\"}]}]}".getBytes("UTF-8"));
        int code = conn.getResponseCode();
        InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        StringBuilder sb = new StringBuilder();
        if (in != null) {
            int b;
            while ((b = in.read()) >= 0) sb.append((char) b);
            in.close();
        }
        conn.disconnect();

        assertEquals("Google should reject a made-up key", 400, code);
        assertTrue(sb.toString(), sb.toString().contains("API key not valid"));
        assertEquals("and the app shows exactly this", "المفتاح مش صح أو مش مفعّل. راجع المفتاح في قسم الإدارة.",
                Ai.messageForBody(code, sb.toString()));
    }

    @Test
    public void aKeyThatCannotBeDecryptedCountsAsNoKey() {
        assertFalse(AiKey.has(c));
        assertEquals("", AiKey.get(c));
        assertEquals("", AiKey.masked(c));
    }
}
