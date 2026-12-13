package com.saeed.monabbeh;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A very small Gemini client: one HTTPS call per message, the key in the
 * x-goog-api-key header (never the URL, so it cannot leak into logs), and every
 * failure mapped to one clear Arabic line plus the technical line underneath it.
 */
public class Ai {

    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta";

    /**
     * Used when the models endpoint cannot be read. A discovery failure must
     * never stop a message from being sent.
     */
    static final String[] FALLBACK_MODELS = {"gemini-flash-lite-latest", "gemini-flash-latest"};

    private static final ExecutorService POOL = Executors.newSingleThreadExecutor();
    private static final Handler UI = new Handler(Looper.getMainLooper());

    /** Short, Arabic, and it does not pretend to give rulings. */
    public static final String SYSTEM = "انت مساعد مصري مهذب جوه تطبيق اسمه منبّه. "
            + "اتكلم بالمصري البسيط وباحترام، وخليك مختصر ومفيد. "
            + "متخترعش أحكام دينية ولا فتاوى: لو السؤال ديني ومحتاج حكم، قول إن الأحسن يسأل أهل العلم. "
            + "ولو مش عارف حاجة قول بصراحة إنك مش عارف.";

    public interface Callback {
        void ok(String text);

        /**
         * @param arabicMessage what he reads first
         * @param technical     one short line with the status and Google's own words
         * @param canRetry      whether sending again could help
         */
        void fail(String arabicMessage, String technical, boolean canRetry);
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("monabbeh_ai", Context.MODE_PRIVATE);
    }

    /** One clear Arabic line per HTTP failure, so a code never reaches the screen alone. */
    static String messageFor(int code) {
        if (code == 400 || code == 401 || code == 403) {
            return Tr.t("المفتاح مش صح أو مش مفعّل. راجع المفتاح في قسم الإدارة.");
        }
        if (code == 429) return Tr.t("وصلت لحد الاستخدام المجاني دلوقتي. استنى شوية وجرّب تاني.");
        if (code == 404) return Tr.t("الموديل اتغير. جرّب تاني وهحاول ألاقي الموديل الجديد.");
        return Tr.t("السيرفر رد بخطأ. جرّب تاني بعد شوية.");
    }

    /** True when the answer is worth another try (quota, empty reply, network). */
    static boolean retryable(int code) {
        return code != 400 && code != 401 && code != 403;
    }

    /** The message for a body Google sent back, before falling back to the status. */
    static String messageForBody(int code, String body) {
        String g = googleMessage(body);
        String low = g.toLowerCase();
        if (low.contains("user location is not supported")) {
            return Tr.t("جوجل مش بتسمح بالخدمة من البلد أو الشبكة اللي انت عليها دلوقتي. ده مش مشكلة مفتاح — مفيش مفتاح هيحلّه، جرّب شبكة تانية أو VPN.");
        }
        if (low.contains("api_key_service_blocked") || low.contains("access_token_type_unsupported")
                || low.contains("api key expired")) {
            return Tr.t("جوجل رفضت نوع المفتاح ده. لو المفتاح مظبوط، اعمل مفتاح Standard جديد من Google AI Studio والصقه هنا.");
        }
        if (low.contains("quota") || low.contains("rate limit") || low.contains("resource_exhausted")) {
            return Tr.t("وصلت لحد الاستخدام المجاني دلوقتي. استنى شوية وجرّب تاني.");
        }
        if (low.contains("no longer available") || (low.contains("model") && low.contains("not found"))) {
            return Tr.t("الموديل اتغير. جرّب تاني وهحاول ألاقي الموديل الجديد.");
        }
        if (low.contains("api key not valid") || code == 401 || code == 403) {
            return messageFor(code);
        }
        return messageFor(code);
    }

    static String googleMessage(String body) {
        if (body == null) return "";
        try {
            JSONObject err = new JSONObject(body).optJSONObject("error");
            if (err != null) {
                String m = err.optString("message", "");
                if (m.length() > 0) return m;
            }
        } catch (Throwable ignored) {
        }
        String t = body.trim().replace('\n', ' ');
        return t.length() > 200 ? t.substring(0, 200) : t;
    }

    /** The short technical line shown under the Arabic message. Never contains the key. */
    static String technical(int code, String body) {
        String g = googleMessage(body);
        String line = "HTTP " + code;
        if (g.length() > 0) line += " · " + g;
        return line.length() > 240 ? line.substring(0, 240) : line;
    }

    /** Sends one turn with the recent conversation in front of it. */
    public static void ask(Context ctx, final JSONArray history, final String userText,
                           final Callback cb) {
        final Context c = ctx.getApplicationContext();
        final String key = AiKey.get(c);
        if (key.length() == 0) {
            cb.fail(Tr.t("مفيش مفتاح لسه. افتح قسم الإدارة ← المساعد وحط مفتاح Gemini بتاعك."),
                    "no key saved", false);
            return;
        }
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                String answer = null;
                String err = null;
                String tech = null;
                boolean retry = false;
                try {
                    JSONObject body = requestBody(history, userText);
                    String lastTech = null;
                    for (String model : models(c, key)) {
                        tuneThinking(body, model);
                        String url = BASE + "/models/" + model + ":generateContent";
                        Resp r = post(url, key, body.toString());
                        if (r.code == 200) {
                            JSONObject o = new JSONObject(r.body);
                            JSONArray cands = o.optJSONArray("candidates");
                            String finish = "";
                            if (cands != null && cands.length() > 0) {
                                JSONObject cand = cands.getJSONObject(0);
                                finish = cand.optString("finishReason", "");
                                JSONObject content = cand.optJSONObject("content");
                                JSONArray ps = content == null ? null : content.optJSONArray("parts");
                                if (ps != null) {
                                    StringBuilder sb = new StringBuilder();
                                    for (int i = 0; i < ps.length(); i++) {
                                        JSONObject part = ps.optJSONObject(i);
                                        if (part == null || part.has("thought")) continue;
                                        sb.append(part.optString("text", ""));
                                    }
                                    answer = sb.toString();
                                }
                            }
                            remember(c, model);
                            if (answer == null || answer.trim().length() == 0) {
                                String pf = "";
                                JSONObject promptFeedback = o.optJSONObject("promptFeedback");
                                if (promptFeedback != null) {
                                    pf = promptFeedback.optString("blockReason", "");
                                }
                                err = Tr.t("الرد رجع فاضي. جرّب تسأل بطريقة تانية.");
                                tech = "HTTP 200 · model " + model
                                        + (finish.length() > 0 ? " · finishReason " + finish : "")
                                        + (pf.length() > 0 ? " · blocked " + pf : "")
                                        + " · 0 chars";
                                retry = true;
                                lastTech = tech;
                                // an empty answer from one model is worth trying on the next
                                if ("MAX_TOKENS".equals(finish) || finish.length() == 0
                                        || "OTHER".equals(finish)) {
                                    answer = null;
                                    err = null;
                                    continue;
                                }
                                break;
                            }
                            break;
                        }
                        lastTech = technical(r.code, r.body);
                        if (r.code == 404) {
                            // this model is gone for this key: try the next one
                            sp(c).edit().remove("model").apply();
                            err = Tr.t("الموديل اتغير. جرّب تاني وهحاول ألاقي الموديل الجديد.");
                            tech = lastTech;
                            retry = true;
                            continue;
                        }
                        err = messageForBody(r.code, r.body);
                        tech = lastTech;
                        retry = retryable(r.code);
                        break;
                    }
                    if (answer == null && err == null) {
                        err = Tr.t("مفيش موديل رد. جرّب تاني بعد شوية.");
                        tech = lastTech;
                        retry = true;
                    }
                } catch (java.net.SocketTimeoutException t) {
                    err = Tr.t("الرد اتأخر. ممكن تكمل تستنى أو تبعت تاني.");
                    tech = "timeout";
                    retry = true;
                } catch (java.net.UnknownHostException t) {
                    err = Tr.t("مفيش إنترنت. اتأكد من الشبكة وجرّب تاني.");
                    tech = "UnknownHostException";
                    retry = true;
                } catch (java.io.IOException t) {
                    err = Tr.t("مش قادر أوصل للسيرفر. اتأكد من النت وجرّب تاني.");
                    tech = t.getClass().getSimpleName();
                    retry = true;
                } catch (Throwable t) {
                    err = Tr.t("حصلت مشكلة وأنا بجهز الرد. جرّب تاني.");
                    tech = t.getClass().getSimpleName();
                    retry = true;
                }
                final String a = answer;
                final String e = err;
                final String te = tech;
                final boolean canRetry = retry;
                UI.post(new Runnable() {
                    @Override
                    public void run() {
                        if (a != null && a.trim().length() > 0) cb.ok(a.trim());
                        else cb.fail(e == null ? Tr.t("حصلت مشكلة. جرّب تاني.") : e,
                                te == null ? "" : te, canRetry);
                    }
                });
            }
        });
    }

    /** The JSON body: history, the new turn, and settings that suit a chat. */
    static JSONObject requestBody(JSONArray history, String userText) throws Exception {
        JSONObject body = new JSONObject();
        JSONArray contents = new JSONArray();
        if (history != null) {
            int from = Math.max(0, history.length() - 12);
            for (int i = from; i < history.length(); i++) {
                JSONObject h = history.optJSONObject(i);
                if (h == null) continue;
                String t = h.optString("t", "");
                if (t.length() == 0) continue;
                JSONObject turn = new JSONObject();
                turn.put("role", "u".equals(h.optString("r", "u")) ? "user" : "model");
                turn.put("parts", new JSONArray().put(new JSONObject().put("text", t)));
                contents.put(turn);
            }
        }
        JSONObject turn = new JSONObject();
        turn.put("role", "user");
        turn.put("parts", new JSONArray().put(new JSONObject().put("text", userText)));
        contents.put(turn);
        body.put("contents", contents);
        JSONObject sys = new JSONObject();
        sys.put("parts", new JSONArray().put(new JSONObject().put("text", SYSTEM)));
        body.put("systemInstruction", sys);
        JSONObject cfg = new JSONObject();
        cfg.put("temperature", 0.6);
        // 2.5-flash spends output tokens on thinking; a small budget used to come
        // back as an empty answer, so the budget is larger and thinking is off.
        cfg.put("maxOutputTokens", 2048);
        body.put("generationConfig", cfg);
        return body;
    }

    /** Adds the thinking switch for the models that have one. */
    static void tuneThinking(JSONObject body, String model) {
        try {
            JSONObject cfg = body.optJSONObject("generationConfig");
            if (cfg == null) return;
            if (model.contains("2.5")) {
                JSONObject thinking = new JSONObject();
                thinking.put("thinkingBudget", 0);
                cfg.put("thinkingConfig", thinking);
            }
        } catch (Throwable ignored) {
        }
    }

    /** "gemini-3.8-flash" -> 3.8, "gemini-flash-latest" -> 0. */
    static double version(String id) {
        if (id == null) return -1;
        int i = id.indexOf("gemini-");
        if (i != 0) return -1;
        int j = 7;
        StringBuilder num = new StringBuilder();
        while (j < id.length()) {
            char ch = id.charAt(j);
            if (Character.isDigit(ch) || ch == '.') {
                num.append(ch);
                j++;
            } else {
                break;
            }
        }
        if (num.length() == 0) return 0;
        try {
            return Double.parseDouble(num.toString());
        } catch (Throwable t) {
            return 0;
        }
    }

    /** One tiny message, so he can confirm the key and the model before chatting. */
    public static void test(Context c, Callback cb) {
        ask(c, null, "اكتب كلمة: تمام", cb);
    }

    private static class Resp {
        int code;
        String body;
    }

    private static Resp post(String url, String key, String body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("x-goog-api-key", key);
            OutputStream os = conn.getOutputStream();
            os.write(body.getBytes("UTF-8"));
            os.flush();
            os.close();
            Resp r = new Resp();
            r.code = conn.getResponseCode();
            InputStream in = r.code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            StringBuilder sb = new StringBuilder();
            if (in != null) {
                BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
            }
            r.body = sb.toString();
            return r;
        } finally {
            conn.disconnect();
        }
    }

    /** A stable alias first, then the other alias, then the newest discovered flash. */
    static List<String> models(Context c, String key) {
        List<String> out = new ArrayList<String>();
        String cached = sp(c).getString("model", "");
        if (cached.length() > 0) out.add(cached);
        for (String m : FALLBACK_MODELS) {
            if (!out.contains(m)) out.add(m);
        }
        String newest = discover(key);
        if (newest != null && !out.contains(newest)) out.add(newest);
        return out;
    }

    /** Remembers the model that actually answered, so the next message goes straight to it. */
    static void remember(Context c, String model) {
        sp(c).edit().putString("model", model).putLong("model_at", System.currentTimeMillis()).apply();
    }

    /**
     * The free-tier flash model, discovered from the models endpoint instead of
     * guessed, and cached for a week. A failure here is not fatal: the caller
     * falls back to {@link #FALLBACK_MODELS}.
     */
    static String model(Context c, String key) {
        SharedPreferences p = sp(c);
        String cached = p.getString("model", "");
        long at = p.getLong("model_at", 0);
        if (cached.length() > 0 && System.currentTimeMillis() - at < 7L * 24 * 3600 * 1000) {
            return cached;
        }
        String found = discover(key);
        if (found != null) {
            p.edit().putString("model", found).putLong("model_at", System.currentTimeMillis()).apply();
            return found;
        }
        return cached.length() > 0 ? cached : null;
    }

    static String discover(String key) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(BASE + "/models?pageSize=100").openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("x-goog-api-key", key);
            if (conn.getResponseCode() != 200) return null;
            BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            JSONObject o = new JSONObject(sb.toString());
            JSONArray list = o.optJSONArray("models");
            if (list == null) return null;
            String best = null;
            for (int i = 0; i < list.length(); i++) {
                JSONObject m = list.getJSONObject(i);
                String name = m.optString("name", "");
                JSONArray methods = m.optJSONArray("supportedGenerationMethods");
                boolean gen = false;
                if (methods != null) {
                    for (int j = 0; j < methods.length(); j++) {
                        if ("generateContent".equals(methods.optString(j))) gen = true;
                    }
                }
                if (!gen || !name.contains("flash") || name.contains("preview")) continue;
                String id = name.startsWith("models/") ? name.substring(7) : name;
                if (version(id) > version(best)) best = id;
                else if (version(id) == version(best) && best != null
                        && best.contains("lite") && !id.contains("lite")) best = id;
            }
            return best;
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
