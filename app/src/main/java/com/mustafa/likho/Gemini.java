package com.mustafa.likho;

import android.content.Context;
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
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Same prompts/model/streaming as Mac Likho. User's own free Gemini key. */
public class Gemini {
    public static final String DEFAULT_MODEL = "gemini-3.5-flash-lite";
    public enum Action { TRANSLATE, GRAMMAR, REWRITE }

    /** Explicit translate direction — user chip choice beats auto-detect. */
    public enum Direction { BN_TO_EN, EN_TO_BN }

    /** Same 4 rewrite tones as Mac Likho (Models.swift), same instructions. */
    public enum Tone {
        PROFESSIONAL("Professional", "clear, confident and professional, suitable for work messages and email"),
        FRIENDLY("Friendly", "warm, natural and friendly, like a helpful colleague chatting"),
        CONCISE("Concise", "as short as possible while keeping every important detail"),
        FORMAL("Formal", "polite and formal, suitable for official letters and senior people");
        public final String title, instruction;
        Tone(String t, String i) { title = t; instruction = i; }
        public static Tone from(String name) {
            try { return valueOf(name); } catch (Exception e) { return PROFESSIONAL; }
        }
    }

    public interface Callback {
        void onPartial(String text);
        void onDone(String text);
        void onError(String message);
    }

    private static final Map<String, String> CACHE = new HashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** true if mostly Bengali script -> translate to English, else to Bangla. */
    public static boolean isBangla(String text) {
        int bn = 0, letters = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (Character.isLetter(ch)) {
                letters++;
                if (ch >= 0x0980 && ch <= 0x09FF) bn++;
            }
        }
        return letters > 0 && (double) bn / letters > 0.3;
    }

    private static String prompt(String text, Action action, Tone tone, Direction dir) {
        switch (action) {
            case GRAMMAR:
                return "Fix grammar, spelling and punctuation. Keep meaning, tone, names, numbers, formatting. Return ONLY the corrected text.";
            case REWRITE:
                return "Rewrite so it sounds " + tone.instruction + ". Bangla input -> English output. Keep meaning, names, numbers. Return ONLY the rewritten text.";
            default:
                return (dir != null ? dir == Direction.BN_TO_EN : isBangla(text))
                    ? "Translate the Bangla/mixed text into natural professional English. Keep names, numbers, intent. Return ONLY the translation."
                    : "Translate the English text into natural, easy Bangla (Bengali script) that a Bangladeshi reader understands at once. Keep names, numbers, intent and tone. Technical terms with no common Bangla equivalent may stay in English. Return ONLY the translation.";
        }
    }

    public static void process(Context ctx, String text, Action action, Callback cb) {
        process(ctx, text, action, Tone.PROFESSIONAL, cb);
    }

    public static void process(Context ctx, String text, Action action, Tone tone, Callback cb) {
        process(ctx, text, action, tone, null, cb);
    }

    public static void process(Context ctx, String text, Action action, Tone tone,
                               Direction dir, Callback cb) {
        final String apiKey = Prefs.key(ctx);
        if (apiKey == null || apiKey.isEmpty()) {
            cb.onError("আগে লিখো অ্যাপ খুলে আপনার free Gemini API key বসান।");
            return;
        }
        final String model = Prefs.model(ctx);
        final String cacheKey = model + "|" + action + "|" + tone + "|"
                + (dir != null ? dir : (isBangla(text) ? Direction.BN_TO_EN : Direction.EN_TO_BN))
                + "|" + text;
        synchronized (CACHE) {
            String hit = CACHE.get(cacheKey);
            if (hit != null) { cb.onPartial(hit); cb.onDone(hit); return; }
        }
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/"
                        + model + ":streamGenerateContent?alt=sse");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("x-goog-api-key", apiKey);
                conn.setDoOutput(true);

                JSONObject body = new JSONObject();
                body.put("systemInstruction", new JSONObject().put("parts",
                        new JSONArray().put(new JSONObject().put("text", prompt(text, action, tone, dir)))));
                body.put("contents", new JSONArray().put(new JSONObject().put("parts",
                        new JSONArray().put(new JSONObject().put("text", text)))));
                JSONObject cfg = new JSONObject();
                cfg.put("temperature", 0.1);
                cfg.put("maxOutputTokens", Math.min(1024, Math.max(160, text.length() * 2)));
                if (model.contains("gemini-3")) {
                    cfg.put("thinkingConfig", new JSONObject().put("thinkingLevel", "minimal"));
                } else if (model.contains("2.5")) {
                    cfg.put("thinkingConfig", new JSONObject().put("thinkingBudget", 0));
                }
                body.put("generationConfig", cfg);

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                int code = conn.getResponseCode();
                if (code != 200) {
                    String err = readAll(conn.getErrorStream());
                    String msg = friendly(code);
                    try {
                        JSONObject e = new JSONObject(err).optJSONObject("error");
                        if (e != null && e.optString("message").length() > 0)
                            msg += "\n" + e.optString("message");
                    } catch (Exception ignored) {}
                    final String m = msg;
                    MAIN.post(() -> cb.onError(m));
                    return;
                }
                StringBuilder full = new StringBuilder();
                long lastSent = 0;
                try (BufferedReader br = new BufferedReader(new InputStreamReader(
                        conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (!line.startsWith("data:")) continue;
                        String json = line.substring(5).trim();
                        if (json.isEmpty()) continue;
                        try {
                            JSONArray cand = new JSONObject(json).optJSONArray("candidates");
                            if (cand == null || cand.length() == 0) continue;
                            JSONObject content = cand.getJSONObject(0).optJSONObject("content");
                            if (content == null) continue;
                            JSONArray parts = content.optJSONArray("parts");
                            if (parts == null) continue;
                            for (int i = 0; i < parts.length(); i++) {
                                full.append(parts.getJSONObject(i).optString("text"));
                            }
                        } catch (Exception ignored) {}
                        long now = System.currentTimeMillis();
                        if (now - lastSent > 50 && full.length() > 0) {
                            lastSent = now;
                            final String snap = full.toString();
                            MAIN.post(() -> cb.onPartial(snap));
                        }
                    }
                }
                final String result = full.toString().trim();
                if (result.isEmpty()) {
                    MAIN.post(() -> cb.onError("Gemini খালি উত্তর দিল। আবার চেষ্টা করুন।"));
                    return;
                }
                synchronized (CACHE) {
                    if (CACHE.size() > 100) CACHE.clear();
                    CACHE.put(cacheKey, result);
                }
                MAIN.post(() -> { cb.onPartial(result); cb.onDone(result); });
            } catch (Exception e) {
                final String m = "সমস্যা হলো: " + e.getMessage();
                MAIN.post(() -> cb.onError(m));
            } finally {
                if (conn != null) conn.disconnect();
            }
        }).start();
    }

    private static String readAll(InputStream in) {
        if (in == null) return "";
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String l;
            while ((l = br.readLine()) != null) sb.append(l);
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    private static String friendly(int code) {
        switch (code) {
            case 400: return "Gemini request নিল না (400)। Settings-এ model-এর নাম check করুন।";
            case 403: return "Key কাজ করছে না (403)। Key ঠিক আছে কিনা দেখুন, দরকারে aistudio.google.com/apikey থেকে নতুন free key নিন।";
            case 404: return "Model পাওয়া গেল না (404)। Google নাম বদলে থাকতে পারে — Settings-এ model বদলান।";
            case 429: return "Free limit শেষ এখনকার মতো (429)। এক মিনিট পর, বা কাল আবার চেষ্টা করুন।";
            default: return "Gemini error " + code;
        }
    }
}
