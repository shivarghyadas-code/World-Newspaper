package com.shivarghya.worldnewspaper;

import android.content.Context;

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
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * Keeps the phone and the PC on ONE diary, through a private GitHub repository that only you can see.
 * Files: news/2026-12-16.json (that day's stories), words/2026-12.json (words saved that month), meta.json (when the
 * news was last collected). Each story and word carries the time it last changed; the newer change wins, and
 * deletions are kept as small "deleted" marks so they reach the other device too.
 */
final class Sync {
    private Sync() {}

    static volatile boolean running;
    private static final String API = "https://api.github.com/repos/";
    private static final Object LOCK = new Object();

    static boolean configured(Prefs pr) {
        return pr.syncRepo().contains("/") && !pr.syncToken().isEmpty();
    }

    static final class AuthProblem extends IOException {
        AuthProblem(String m) { super(m); }
    }

    /**
     * Downloads what the other device changed, then uploads what changed here.
     * @return how many stories/words changed on this device (so the screen can refresh), or -1 on failure
     */
    static int run(Context ctx) {
        Prefs pr = new Prefs(ctx);
        if (!configured(pr)) return 0;
        synchronized (LOCK) {
            running = true;
            try {
                int n = doRun(ctx, pr);
                pr.setSyncResult(System.currentTimeMillis(), "");
                return n;
            } catch (AuthProblem e) {
                pr.setSyncResult(pr.lastSync(), e.getMessage());
                return -1;
            } catch (IOException | JSONException | RuntimeException e) {
                pr.setSyncResult(pr.lastSync(), "Sync failed: " + e.getMessage());
                return -1;
            } finally {
                running = false;
            }
        }
    }

    private static int doRun(Context ctx, Prefs pr) throws IOException, JSONException {
        Db db = Db.get(ctx);
        String repo = pr.syncRepo().trim().replaceFirst("^https?://github\\.com/", "").replaceAll("/+$", "");
        String token = pr.syncToken().trim();
        if (!pr.syncedOnce()) db.markAllDirty();      // first time: send everything this device has

        // 0. battery and data saver: one tiny question first. If the shared diary has not changed since last time
        //    and nothing here waits to be sent, stop (no list download, no parsing).
        String head = headSha(repo, token);
        boolean waiting = pr.metaDirty() || !db.dirtyPaths().isEmpty();
        if (head != null && pr.syncedOnce() && !waiting && head.equals(pr.syncHead())) return 0;

        // 1. what is in the shared diary now
        Map<String, String> remote = tree(repo, token);

        // 2. take in the other device's changes (only files that changed since last time)
        int changed = 0;
        for (Map.Entry<String, String> e : remote.entrySet()) {
            String path = e.getKey(), sha = e.getValue();
            if (sha.equals(db.knownSha(path))) continue;
            String text = blob(repo, token, sha);
            if (path.equals("meta.json")) {
                JSONObject m = new JSONObject(text);
                if (m.optLong("lastTime", 0) > pr.lastTime()) {
                    pr.setLast(m.optString("lastDay", ""), m.optLong("lastTime", 0), m.optInt("lastCount", 0),
                            m.optString("lastNote", ""));
                    changed++;
                }
            } else if (path.startsWith("news/") || path.startsWith("words/")) {
                changed += db.mergeFile(path, new JSONObject(text));
            }
            db.setKnownSha(path, sha);
        }

        // 3. send this device's changes
        boolean sent = false;
        if (pr.metaDirty()) db.markDirty("meta.json");
        for (String path : db.dirtyPaths()) {
            String content;
            if (path.equals("meta.json")) {
                content = new JSONObject().put("lastDay", pr.lastDay()).put("lastTime", pr.lastTime())
                        .put("lastCount", pr.lastCount()).put("lastNote", pr.lastNote()).toString();
            } else {
                content = db.buildFile(path);
            }
            String sha = remote.get(path);
            try {
                String newSha = put(repo, token, path, content, sha);
                db.setKnownSha(path, newSha);
                db.clearDirty(path);
                sent = true;
                if (path.equals("meta.json")) pr.setMetaDirty(false);
            } catch (Conflict c) {
                // the other device changed this file at the same moment: it is taken in next time, then sent again
            }
        }
        pr.setSyncedOnce();
        // remember the version only when nothing was sent (after sending, the next sync looks at everything once)
        pr.setSyncHead(!sent && head != null && db.dirtyPaths().isEmpty() ? head : "");
        return changed;
    }

    // ------------------------------------------------------------------ GitHub

    private static final class Conflict extends IOException {
        Conflict() { super("conflict"); }
    }

    /** The shared diary's current version (40 letters), or null if it can't be told (empty repository, error). */
    private static String headSha(String repo, String token) {
        try {
            String[] r = call("GET", API + repo + "/commits/HEAD", token, null, "application/vnd.github.sha");
            String s = r[1].trim();
            return r[0].equals("200") && s.matches("[0-9a-f]{40}") ? s : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** path -> version (sha) of every file in the repository. Empty when the repository has no files yet. */
    static Map<String, String> tree(String repo, String token) throws IOException, JSONException {
        Map<String, String> out = new HashMap<>();
        String[] r = call("GET", API + repo + "/git/trees/HEAD?recursive=1", token, null);
        int code = Integer.parseInt(r[0]);
        if (code == 409 || (code == 404 && r[1].contains("Git Repository is empty"))) return out;   // empty repository
        if (code == 404 || code == 403) {
            // a brand-new repository with no files also answers "not found" here: ask about the repository itself
            String[] rr = call("GET", API + repo, token, null);
            int rc = Integer.parseInt(rr[0]);
            if (rc == 200) return out;                       // it exists and is still empty: start it
            if (rc == 401) throw new AuthProblem("Sync: the GitHub token is not valid (or has expired).");
            throw new AuthProblem("Sync: repository \u201C" + repo + "\u201D not found for this token. Check the name "
                    + "(owner/name, same capital letters) and that the token's \u201COnly select repositories\u201D includes it.");
        }
        check(code, r[1]);
        JSONArray t = new JSONObject(r[1]).optJSONArray("tree");
        if (t != null) for (int i = 0; i < t.length(); i++) {
            JSONObject o = t.getJSONObject(i);
            if ("blob".equals(o.optString("type"))) out.put(o.getString("path"), o.getString("sha"));
        }
        return out;
    }

    private static String blob(String repo, String token, String sha) throws IOException, JSONException {
        String[] r = call("GET", API + repo + "/git/blobs/" + sha, token, null);
        check(Integer.parseInt(r[0]), r[1]);
        String b64 = new JSONObject(r[1]).optString("content", "");
        return new String(Base64.getMimeDecoder().decode(b64), StandardCharsets.UTF_8);
    }

    private static String put(String repo, String token, String path, String content, String sha)
            throws IOException, JSONException {
        JSONObject body = new JSONObject()
                .put("message", "World Newspaper sync: " + path)
                .put("content", Base64.getEncoder().encodeToString(content.getBytes(StandardCharsets.UTF_8)));
        if (sha != null) body.put("sha", sha);
        String[] r = call("PUT", API + repo + "/contents/" + path, token, body.toString());
        int code = Integer.parseInt(r[0]);
        if (code == 409 || code == 422) throw new Conflict();
        if (code == 403 || code == 404) {
            throw new AuthProblem("Sync: the token can read the repository but cannot save to it. In the token, set "
                    + "Repository permissions \u2192 Contents \u2192 \u201CRead and write\u201D.");
        }
        check(code, r[1]);
        return new JSONObject(r[1]).getJSONObject("content").getString("sha");
    }

    private static void check(int code, String body) throws IOException {
        if (code >= 200 && code < 300) return;
        if (code == 401) throw new AuthProblem("Sync: the GitHub token is not valid (or has expired).");
        if (code == 403 || code == 404) {
            throw new AuthProblem("Sync: cannot reach the repository. Check its name, and that the token has "
                    + "“Contents: Read and write” for it.");
        }
        throw new IOException("GitHub answered " + code);
    }

    /** {status code, body} */
    private static String[] call(String method, String url, String token, String body) throws IOException {
        return call(method, url, token, body, "application/vnd.github+json");
    }

    private static String[] call(String method, String url, String token, String body, String accept) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Accept", accept);
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            c.setRequestProperty("User-Agent", "WorldNewspaper");
            if (body != null) {
                byte[] b = body.getBytes(StandardCharsets.UTF_8);
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                c.setFixedLengthStreamingMode(b.length);
                try (OutputStream os = c.getOutputStream()) {
                    os.write(b);
                }
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = "";
            if (in != null) try (InputStream is = in) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
                text = bo.toString("UTF-8");
            }
            return new String[]{String.valueOf(code), text};
        } finally {
            c.disconnect();
        }
    }
}
