package com.shivarghya.worldnewspaper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Optional. With a free Gemini key (aistudio.google.com) the app asks Gemini to double-check that a
 * story is not political, and to write the useful part as short clear points plus one line to remember.
 * Without a key the app does the same job on the phone with its own rules.
 */
final class Gemini {
    private Gemini() {}

    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/models/";

    /** Tried in order; "latest" names follow Google's newest models. Fallbacks also cover used-up free quota. */
    static final String[] MODELS = {
            "gemini-flash-latest",
            "gemini-flash-lite-latest",
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
    };

    static final class Article {
        final int id;
        final String topic, title, source, text;
        Article(int id, String topic, String title, String source, String text) {
            this.id = id;
            this.topic = topic;
            this.title = title;
            this.source = source;
            this.text = text;
        }
    }

    static final class Result {
        boolean keep = true;
        String topic;
        List<String> points = new ArrayList<>();
        String gk = "";
    }

    static final class KeyProblem extends IOException {
        KeyProblem(String m) { super(m); }
    }

    private static final String SYSTEM =
            "You prepare a daily knowledge-news diary for a Class 12 science student in Kolkata, India. "
            + "He wants news that extends knowledge: space (ISRO, NASA), science discoveries, technology and inventions, "
            + "environment and nature, health research, and factual reports of incidents and disasters such as bridge or "
            + "building collapses, train or plane accidents, earthquakes, floods, landslides, cyclones, fires and explosions.\n"
            + "He does NOT want: politics of any kind (parties, elections, ministers' statements, blame games, protests, "
            + "government praise, diplomacy, wars), opinion pieces, entertainment, sports, share market or business, "
            + "gadget sales, and crime stories. Sports news is wanted only for articles whose topic is sports: then keep "
            + "results, scores, records, key performances and what comes next, and leave out gossip and controversies.\n"
            + "Also test that it is genuine news: keep=false for rumours, viral or social-media claims, unproven claims, "
            + "satire, fact-checks of fake news, predictions presented as facts, or reports that contradict each other.\n"
            + "For every article decide keep=true only if it is genuine and its main subject is wanted. If an incident story is mostly about "
            + "political reactions, keep it only if real facts of the incident remain.\n"
            + "For kept articles write the COMPLETE story the student reads instead of the article. Cover every important "
            + "fact so nothing about the incident or discovery is missing: what happened, where and when, how and why it "
            + "happened, the sequence of events, people affected and the toll, rescue or response, technical or scientific "
            + "details, background and history, and what happens next. The text may hold several newspapers' reports of the "
            + "same story: merge them into one story without repeating anything. Write 8 to 20 clear, factual English "
            + "sentences in time order; each item of points is one sentence. Keep the article's important wording. Leave out every "
            + "political statement, blame, compensation announcements, quotes from politicians, ads and unrelated parts. "
            + "Use only facts present in the article text; never invent numbers or names. "
            + "Also write gk: one line worth remembering for general knowledge or exams (empty string if nothing fits). "
            + "topic must be one of: space, science, tech, nature, incident, sports, health, mine (keep the given topic unless clearly wrong).\n"
            + "Reply with JSON only: {\"items\":[{\"id\":number,\"keep\":true,\"topic\":\"space\",\"points\":[\"...\"],\"gk\":\"...\"}]}";

    /** Asks Gemini about up to ~6 articles at once. Returns results by id; missing ids mean "use the phone's own summary". */
    static java.util.Map<Integer, Result> review(String key, String preferred, List<Article> arts, String[] usedModel)
            throws IOException {
        JSONArray list = new JSONArray();
        try {
            for (Article a : arts) {
                list.put(new JSONObject()
                        .put("id", a.id)
                        .put("topic", a.topic)
                        .put("title", a.title)
                        .put("source", a.source)
                        .put("text", a.text.length() > 12000 ? a.text.substring(0, 12000) : a.text));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        String reply = generate(key, preferred, SYSTEM, "Articles:\n" + list, true, usedModel);
        java.util.Map<Integer, Result> out = new java.util.HashMap<>();
        try {
            JSONObject o = new JSONObject(stripFence(reply));
            JSONArray items = o.optJSONArray("items");
            if (items == null) return out;
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null || !it.has("id")) continue;
                Result r = new Result();
                r.keep = it.optBoolean("keep", true);
                r.topic = it.optString("topic", "");
                JSONArray ps = it.optJSONArray("points");
                if (ps != null) for (int k = 0; k < ps.length(); k++) {
                    String p = ps.optString(k, "").trim();
                    if (!p.isEmpty()) r.points.add(p);
                }
                r.gk = it.optString("gk", "").trim();
                out.put(it.optInt("id"), r);
            }
        } catch (JSONException e) {
            throw new IOException("Gemini sent an unreadable answer");
        }
        return out;
    }

    /**
     * Several reports of ONE incident, joined: Gemini writes them as one smooth story, each fact once, nothing added.
     */
    static List<String> story(String key, String preferred, String title, List<String> lines) throws IOException {
        String sys = "You are given what several newspapers reported about ONE incident or discovery. Read all of it "
                + "carefully, understand the whole event, then write ONE new, smooth, well-connected story in your own "
                + "words for a Class 12 student, as a good reporter would. Do NOT copy the first report and then the "
                + "second: mix the information together so the story flows naturally from start to end (what happened, "
                + "where and when, who was affected, the rescue or response, the cause, what officials said, the latest "
                + "status). Cover ALL the information: every number, name, place, time and statement must be in your "
                + "story; a fact told by several papers is written once. Use ONLY facts from the reports: never add a "
                + "fact, number, name or guess. Leave out anything that is not about this event (headlines of other news "
                + "the page carried). Plain, correct English, one sentence per item. No headings, bullets, links or "
                + "hashtags. Reply as JSON: {\"lines\": [\"sentence\", ...]}.";
        StringBuilder u = new StringBuilder("Headline: ").append(title).append("\nLines:\n");
        for (String l : lines) u.append("- ").append(l).append('\n');
        String txt = stripFence(generate(key, preferred, sys, u.toString(), true, null));
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(txt).getJSONArray("lines");
            for (int i = 0; i < a.length(); i++) {
                String s = a.optString(i, "").trim();
                if (!s.isEmpty()) out.add(s);
            }
        } catch (JSONException e) {
            throw new IOException("Gemini sent an unreadable answer");
        }
        return out;
    }

    /** Bengali meaning of an English word as used in a sentence (for the word notebook). */
    static String meaning(String key, String preferred, String word, String sentence) throws IOException {
        String sys = "You help a Bengali-speaking Class 12 student in Kolkata learn English words. Give the Bengali meaning "
                + "of the word as it is used in the sentence: 1 to 4 Bengali words in Bengali script, then, if useful, a very "
                + "short note in brackets. No English explanation. Reply with the meaning only.";
        String user = "Word: " + word + "\nSentence: " + (sentence == null ? "" : sentence);
        return generate(key, preferred, sys, user, false, null).trim();
    }

    /**
     * Bengali meanings of a word (real meanings, not the word written in Bengali letters) and which one fits the
     * sentence. Returns {meanings one per line, index of the fitting one as text ("-1" if none)}.
     */
    static String[] meanings(String key, String preferred, String word, String sentence) throws IOException {
        String sys = "You help a Bengali-speaking Class 12 student in Kolkata learn English words. Give 2 to 4 common "
                + "Bengali meanings of the English word, in Bengali script, one per line, most common first. Never write "
                + "the English word in Bengali letters (for \"drag\" do not write \"\u09A1\u09CD\u09B0\u09CD\u09AF\u09BE\u0997\"); "
                + "give real Bengali meanings only. The meaning that fits the sentence must be one of the lines. "
                + "After the meanings write one last line: BEST: n (n = the line number that fits the sentence). "
                + "No numbering, no English, no explanations.";
        String user = "Word: " + word + "\nSentence: " + (sentence == null ? "" : sentence);
        // a word's meaning must come quickly: at most 20 s per try and only 2 models (not 2 minutes each)
        String r = generate(key, preferred, sys, user, false, null, 20000, 2);
        List<String> lines = new ArrayList<>();
        int best = -1;
        for (String l : r.split("\n")) {
            l = l.trim().replaceFirst("^[-*\u2022\\d.)\\s]+", "").trim();
            if (l.isEmpty()) continue;
            if (l.toUpperCase(Locale.ROOT).startsWith("BEST")) {
                String n = l.replaceAll("[^0-9]", "");
                if (!n.isEmpty()) best = Integer.parseInt(n.substring(0, Math.min(2, n.length()))) - 1;
                continue;
            }
            if (l.matches(".*[A-Za-z].*") || lines.contains(l) || Translate.soundsLike(l, word)) continue;
            lines.add(l);
        }
        if (best >= lines.size()) best = -1;
        return new String[]{String.join("\n", lines), String.valueOf(best)};
    }

    /** Which of these Bengali meanings fits the word in this sentence: its index, or -1. */
    static int chooseMeaning(String key, String preferred, String word, String sentence, List<String> meanings)
            throws IOException {
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < meanings.size(); i++) list.append(i + 1).append(". ").append(meanings.get(i)).append("\n");
        String sys = "You help a Bengali-speaking student. Pick the Bengali meaning that fits the English word as it is "
                + "used in the sentence. Reply with the number only.";
        String user = "Word: " + word + "\nSentence: " + sentence + "\nMeanings:\n" + list;
        String r = generate(key, preferred, sys, user, false, null).replaceAll("[^0-9]", "");
        try {
            int n = Integer.parseInt(r.isEmpty() ? "0" : r.substring(0, Math.min(2, r.length())));
            return n >= 1 && n <= meanings.size() ? n - 1 : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Quick check for the Settings screen. Returns the model that answered. */
    /**
     * Voice typing: writes down what was said in a short 16 kHz WAV recording. Bengali or Hindi speech comes back in
     * English, so it can search English news.
     */
    static String transcribe(String key, String preferred, String wavBase64) throws IOException {
        return transcribe(key, preferred, wavBase64, 120000, 99);
    }

    /** Voice typing: a short wait per model, so the 🎤 button never hangs for minutes. */
    static String transcribe(String key, String preferred, String wavBase64, int readMs, int maxModels) throws IOException {
        JSONObject body;
        try {
            body = new JSONObject()
                    .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text",
                            "You are a voice-typing tool. Write exactly what the speaker said, as plain text, with normal "
                                    + "capital letters and punctuation. If they spoke Bengali, Hindi or another language, write it "
                                    + "in natural English instead. Keep names and numbers exact. Reply with only the text. If "
                                    + "nothing was said, reply with an empty line."))))
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", new JSONArray()
                            .put(new JSONObject().put("inlineData", new JSONObject().put("mimeType", "audio/wav").put("data", wavBase64)))
                            .put(new JSONObject().put("text", "Write what was said.")))))
                    .put("generationConfig", new JSONObject().put("temperature", 0));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        List<String> models = new ArrayList<>();
        if (preferred != null && !preferred.isEmpty()) models.add(preferred);
        for (String m : MODELS) if (!models.contains(m)) models.add(m);
        IOException last = null;
        int tried = 0;
        for (String m : models) {
            if (tried++ >= maxModels) break;
            try {
                return call(key, m, body, readMs).trim().replaceAll("^[\"“]|[\"”]$", "");
            } catch (KeyProblem e) {
                throw e;
            } catch (IOException e) {
                last = e;
            }
        }
        throw last != null ? last : new IOException("No Gemini model answered");
    }

    static String test(String key) throws IOException {
        String[] used = new String[1];
        generate(key, null, "Reply with the single word OK.", "Say OK", false, used);
        return used[0];
    }

    private static String generate(String key, String preferred, String system, String user, boolean json,
                                   String[] usedModel) throws IOException {
        return generate(key, preferred, system, user, json, usedModel, 120000, 99);
    }

    private static String generate(String key, String preferred, String system, String user, boolean json,
                                   String[] usedModel, int readMs, int maxModels) throws IOException {
        JSONObject body;
        try {
            JSONObject cfg = new JSONObject().put("temperature", 0.2);
            if (json) cfg.put("responseMimeType", "application/json");
            body = new JSONObject()
                    .put("systemInstruction", new JSONObject().put("parts",
                            new JSONArray().put(new JSONObject().put("text", system))))
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                            .put("parts", new JSONArray().put(new JSONObject().put("text", user)))))
                    .put("generationConfig", cfg);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        List<String> models = new ArrayList<>();
        if (preferred != null && !preferred.isEmpty()) models.add(preferred);
        for (String m : MODELS) if (!models.contains(m)) models.add(m);

        IOException last = null;
        int tried = 0;
        for (String m : models) {
            if (tried++ >= maxModels) break;
            try {
                String text = call(key, m, body, readMs);
                if (usedModel != null) usedModel[0] = m;
                return text;
            } catch (KeyProblem e) {
                throw e;
            } catch (IOException e) {
                last = e;     // model missing, busy or out of free quota: try the next one
            }
        }
        throw last != null ? last : new IOException("No Gemini model answered");
    }

    private static String call(String key, String model, JSONObject body, int readMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + model + ":generateContent").openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(Math.min(20000, readMs));
            c.setReadTimeout(readMs);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("x-goog-api-key", key);
            byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try (OutputStream os = c.getOutputStream()) {
                os.write(data);
            }
            int code = c.getResponseCode();
            String resp = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            if (code != 200) {
                String msg = resp;
                try {
                    msg = new JSONObject(resp).getJSONObject("error").optString("message", resp);
                } catch (JSONException ignored) { }
                String low = msg.toLowerCase(Locale.ROOT);
                if (code == 401 || (code == 400 && (low.contains("api key") || low.contains("api_key")))) {
                    throw new KeyProblem("Gemini key is not valid");
                }
                throw new IOException("Gemini " + code + ": " + msg);
            }
            JSONObject o = new JSONObject(resp);
            JSONArray cands = o.optJSONArray("candidates");
            if (cands == null || cands.length() == 0) throw new IOException("Gemini gave no answer");
            JSONObject content = cands.getJSONObject(0).optJSONObject("content");
            if (content == null) throw new IOException("Gemini gave no answer");
            JSONArray parts = content.optJSONArray("parts");
            StringBuilder sb = new StringBuilder();
            if (parts != null) for (int i = 0; i < parts.length(); i++) {
                JSONObject p = parts.getJSONObject(i);
                if (p.optBoolean("thought", false)) continue;
                sb.append(p.optString("text", ""));
            }
            if (sb.length() == 0) throw new IOException("Gemini gave an empty answer");
            return sb.toString();
        } catch (JSONException e) {
            throw new IOException("Gemini sent an unreadable answer");
        } finally {
            c.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream is = in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = is.read(buf)) > 0) bo.write(buf, 0, r);
            return bo.toString("UTF-8");
        }
    }

    private static String stripFence(String s) {
        String t = s.trim();
        if (t.startsWith("```")) {
            int nl = t.indexOf('\n');
            if (nl > 0) t = t.substring(nl + 1);
            if (t.endsWith("```")) t = t.substring(0, t.length() - 3);
        }
        int a = t.indexOf('{');
        int b = t.lastIndexOf('}');
        return a >= 0 && b > a ? t.substring(a, b + 1) : t;
    }
}
