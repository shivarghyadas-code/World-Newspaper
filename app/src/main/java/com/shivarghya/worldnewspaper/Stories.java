package com.shivarghya.worldnewspaper;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Rect;
import android.graphics.RectF;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stories on a page, and the stories your sir saved.
 *
 * Where each story sits on a page: a replica knows it (the app set the page itself and wrote it down next to the page,
 * as N.map); The Telegraph's e-paper marks every story on its own web page of each printed page, with its place on the
 * page in percent, so the app reads it from there the first time.
 *
 * A saved story is cut out of the printed page (every part of it, with its pictures) and kept apart from the papers,
 * so it stays when old papers are deleted.
 */
final class Stories {
    private Stories() {}

    /** One story on a page: its id, its headline (may be empty) and the boxes it covers, in fractions of the page. */
    static final class Story {
        final String id, title;
        final RectF[] boxes;
        Story(String id, String title, RectF[] boxes) { this.id = id; this.title = title; this.boxes = boxes; }
    }

    // ------------------------------------------------------------------ where the stories sit on a page

    static File mapFile(Context c, Epaper.Issue is, Epaper.Page p) {
        return new File(Epaper.dayDir(c, is.edition, is.day), p.num + ".map");
    }

    /** The stories on one page. fetch: read The Telegraph's page from the internet when it has not been read yet. */
    static List<Story> onPage(Context c, Epaper.Issue is, Epaper.Page p, boolean fetch) {
        File f = mapFile(c, is, p);
        if (!f.exists() && fetch && !is.edition.replica()) {
            try { fetchTelegraph(is, p, f); } catch (IOException | RuntimeException ignored) { /* no map: no stories */ }
        }
        List<Story> out = new ArrayList<>();
        if (!f.exists()) return out;
        try {
            JSONArray a = new JSONArray(read(f));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                JSONArray r = o.getJSONArray("r");
                RectF[] boxes = new RectF[r.length()];
                for (int k = 0; k < r.length(); k++) {
                    JSONArray b = r.getJSONArray(k);
                    float x = (float) b.getDouble(0), y = (float) b.getDouble(1), w = (float) b.getDouble(2), h = (float) b.getDouble(3);
                    boxes[k] = new RectF(x, y, x + w, y + h);
                }
                if (boxes.length > 0) out.add(new Story(o.optString("id"), o.optString("t"), boxes));
            }
        } catch (IOException | JSONException ignored) { /* an unreadable map: no stories */ }
        return out;
    }

    private static final Pattern LAYER = Pattern.compile("<div[^>]*class=\"article-layer art\"[^>]*>");

    /** The Telegraph: each story of a printed page is a box on the e-paper's page, "top: 7.52%; left: 2.09%; ...". */
    static void fetchTelegraph(Epaper.Issue is, Epaper.Page p, File into) throws IOException {
        String html = Epaper.text(Epaper.SITE + "/" + is.edition.path + "/" + is.day + "/page-" + p.num + ".html");
        JSONArray out = new JSONArray();
        Matcher m = LAYER.matcher(html);
        try {
            while (m.find()) {
                String tag = m.group();
                String id = attr(tag, "data-article-id"), style = attr(tag, "style");
                float top = pct(style, "top"), left = pct(style, "left"), w = pct(style, "width"), h = pct(style, "height");
                if (id.isEmpty() || w <= 0 || h <= 0) continue;
                JSONArray box = new JSONArray().put(left).put(top).put(w).put(h);
                out.put(new JSONObject().put("id", id).put("t", attr(tag, "title")).put("r", new JSONArray().put(box)));
            }
        } catch (JSONException e) {
            throw new IOException(e);
        }
        write(into, out.toString());
    }

    private static String attr(String tag, String name) {
        Matcher m = Pattern.compile("\\s" + Pattern.quote(name) + "=\"([^\"]*)\"").matcher(tag);
        if (!m.find()) return "";
        return m.group(1).replace("&quot;", "\"").replace("&#39;", "'").replace("&#039;", "'").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&amp;", "&").trim();
    }

    private static float pct(String style, String name) {
        Matcher m = Pattern.compile("(?:^|;|\\s)" + name + "\\s*:\\s*([0-9.]+)%").matcher(style);
        return m.find() ? Float.parseFloat(m.group(1)) / 100f : 0f;
    }

    /** The story under a point of the page (the smallest box that holds it), or null. */
    static Story at(List<Story> list, float fx, float fy) {
        Story best = null, near = null;
        float bestArea = Float.MAX_VALUE, nearDist = 0.015f;          // a tap in a narrow gap: the nearest story
        for (Story s : list) {
            for (RectF b : s.boxes) {
                if (fx >= b.left - 0.004f && fx <= b.right + 0.004f && fy >= b.top - 0.004f && fy <= b.bottom + 0.004f) {
                    float area = b.width() * b.height();
                    if (area < bestArea) { bestArea = area; best = s; }
                }
                float dx = Math.max(Math.max(b.left - fx, 0), fx - b.right), dy = Math.max(Math.max(b.top - fy, 0), fy - b.bottom);
                float d = (float) Math.hypot(dx, dy);
                if (d < nearDist) { nearDist = d; near = s; }
            }
        }
        return best != null ? best : near;
    }

    // ------------------------------------------------------------------ saved stories

    static File root(Context c) { return new File(c.getFilesDir(), "stories"); }

    static String key(Epaper.Issue is, String storyId) {
        return (is.edition.id + "_" + is.day + "_" + Integer.toHexString(storyId.hashCode())).replaceAll("[^A-Za-z0-9_-]", "_");
    }

    static boolean saved(Context c, Epaper.Issue is, String storyId) {
        return new File(new File(root(c), key(is, storyId)), "info.json").exists();
    }

    /** The saved stories on a page, to show highlighted. */
    static List<RectF[]> marks(Context c, Epaper.Issue is, Epaper.Page p) {
        List<RectF[]> out = new ArrayList<>();
        for (Story s : onPage(c, is, p, false)) if (saved(c, is, s.id)) out.add(s.boxes);
        return out;
    }

    static String paperName(Epaper.Issue is) {
        return is.edition.replica() ? is.edition.name : "The Telegraph \u2022 " + is.edition.name + " edition";
    }

    /**
     * Saves a story: every part of it on the pages of this paper that are on the tablet (a replica's story may go on
     * over the page), cut out of the printed page at full size, pictures and all.
     */
    static int save(Context c, Epaper.Issue is, Story story, int tappedPage) throws IOException {
        File dir = new File(root(c), key(is, story.id));
        File tmp = new File(dir.getPath() + ".part");
        deleteDir(tmp);
        if (!tmp.mkdirs()) throw new IOException("could not save the story");
        int parts = 0;
        JSONArray pages = new JSONArray();
        String title = story.title;
        for (int i = 0; i < is.pages.size(); i++) {
            Epaper.Page p = is.pages.get(i);
            List<Story> on = i == tappedPage ? Collections.singletonList(story) : (is.edition.replica() ? onPage(c, is, p, false) : Collections.emptyList());
            for (Story s : on) {
                if (!s.id.equals(story.id) || !Epaper.have(c, is, p)) continue;
                File img = Epaper.pageFile(c, is, p);
                for (RectF b : s.boxes) {
                    if (cut(img, b, new File(tmp, "part-" + (parts + 1) + ".jpg"))) {
                        parts++;
                        if (pages.length() == 0 || pages.optInt(pages.length() - 1) != p.num) pages.put(p.num);
                    }
                }
                if (title.isEmpty()) title = s.title;
            }
        }
        if (parts == 0) { deleteDir(tmp); throw new IOException("the page is not on the tablet"); }
        if (title.isEmpty()) title = "Story on page " + is.pages.get(tappedPage).num;
        try {
            JSONObject info = new JSONObject().put("title", title).put("paper", paperName(is)).put("edition", is.edition.id)
                    .put("day", is.day).put("pages", pages).put("parts", parts).put("time", System.currentTimeMillis()).put("story", story.id);
            write(new File(tmp, "info.json"), info.toString());
        } catch (JSONException e) {
            throw new IOException(e);
        }
        deleteDir(dir);
        if (!tmp.renameTo(dir)) throw new IOException("could not save the story");
        return parts;
    }

    static void unsave(Context c, Epaper.Issue is, String storyId) {
        deleteDir(new File(root(c), key(is, storyId)));
    }

    /** Cuts one box out of a page picture, at full size, a little margin round it. */
    private static boolean cut(File img, RectF b, File to) {
        BitmapRegionDecoder d = null;
        try {
            //noinspection deprecation
            d = BitmapRegionDecoder.newInstance(img.getPath(), false);
            int W = d.getWidth(), H = d.getHeight();
            float pad = 0.004f;
            Rect r = new Rect(Math.max(0, Math.round((b.left - pad) * W)), Math.max(0, Math.round((b.top - pad) * H)),
                    Math.min(W, Math.round((b.right + pad) * W)), Math.min(H, Math.round((b.bottom + pad) * H)));
            if (r.width() < 8 || r.height() < 8) return false;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap part = d.decodeRegion(r, o);
            if (part == null) return false;
            try (FileOutputStream out = new FileOutputStream(to)) {
                part.compress(Bitmap.CompressFormat.JPEG, 90, out);
            } finally {
                part.recycle();
            }
            return true;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return false;
        } finally {
            if (d != null) d.recycle();
        }
    }

    /** One saved story, as kept on the tablet. */
    static final class Clip {
        final File dir;
        final String title, paper, day;
        final int parts;
        final long time;
        final String pages;
        Clip(File dir, JSONObject o) {
            this.dir = dir;
            title = o.optString("title");
            paper = o.optString("paper");
            day = o.optString("day");
            parts = o.optInt("parts", 1);
            time = o.optLong("time");
            JSONArray p = o.optJSONArray("pages");
            StringBuilder sb = new StringBuilder();
            if (p != null) for (int i = 0; i < p.length(); i++) sb.append(i == 0 ? "" : ", ").append(p.optInt(i));
            pages = sb.toString();
        }
        File part(int k) { return new File(dir, "part-" + k + ".jpg"); }
    }

    /** Every saved story, newest first. */
    static List<Clip> all(Context c) {
        List<Clip> out = new ArrayList<>();
        File[] dirs = root(c).listFiles();
        if (dirs == null) return out;
        for (File d : dirs) {
            File info = new File(d, "info.json");
            if (!d.isDirectory() || !info.exists()) continue;
            try { out.add(new Clip(d, new JSONObject(read(info)))); } catch (IOException | JSONException ignored) { }
        }
        Collections.sort(out, (a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    static void delete(Clip clip) { deleteDir(clip.dir); }

    // ------------------------------------------------------------------ files

    private static String read(File f) throws IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0;
            while (n < b.length) {
                int k = in.read(b, n, b.length - n);
                if (k < 0) break;
                n += k;
            }
            return new String(b, 0, n, StandardCharsets.UTF_8);
        }
    }

    private static void write(File f, String s) throws IOException {
        File parent = f.getParentFile();
        if (parent != null) //noinspection ResultOfMethodCallIgnored
            parent.mkdirs();
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(s.getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(f)) throw new IOException("could not save");
    }

    private static void deleteDir(File d) {
        File[] k = d.listFiles();
        if (k != null) for (File x : k) {
            if (x.isDirectory()) deleteDir(x);
            else //noinspection ResultOfMethodCallIgnored
                x.delete();
        }
        //noinspection ResultOfMethodCallIgnored
        d.delete();
    }
}
