package com.shivarghya.worldnewspaper;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Makes a replica of a newspaper: a hidden built-in browser reads the paper's own website (every section, every
 * article with its photo) and sets it as printed pages (replica.js). The pages are kept on the tablet like an e-paper,
 * so they open in the same reader with the same page curl. Only what the website shows for free is used.
 */
final class Replica {
    private Replica() {}

    interface Done {
        void progress(String text, int percent);
        void ready(Epaper.Issue issue);
        void failed(String why);
    }

    /** Is a replica being made now? (One at a time.) */
    private static WebView current;

    static void cancel(FrameLayout root) {
        if (current != null) {
            root.removeView(current);
            current.destroy();
            current = null;
        }
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    static void make(Activity a, FrameLayout root, Epaper.Edition e, JSONObject paper, String day, Done cb) {
        cancel(root);
        Handler ui = new Handler(Looper.getMainLooper());
        WebView w = new WebView(a);
        current = w;
        w.getSettings().setJavaScriptEnabled(true);
        w.getSettings().setAllowFileAccess(true);
        w.setAlpha(0f);                                  // never seen: it only works in the background
        w.setWillNotDraw(true);
        root.addView(w, 0, new FrameLayout.LayoutParams(1, 1));
        File dir = Epaper.dayDir(a, e, day);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        List<String[]> pages = new ArrayList<>();
        ExecutorService net = Executors.newFixedThreadPool(8);
        boolean[] over = {false};

        Object bridge = new Object() {
            /** The page asks for a feed, an article or a photo; the answer comes back to it by number. */
            @JavascriptInterface
            public void fetch(int id, String kind, String url) {
                net.execute(() -> {
                    String v = "";
                    try {
                        v = "image".equals(kind) ? image(url) : Epaper.text(url);
                    } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
                        // "" = could not be read
                    }
                    String js = "window.__answer(" + id + "," + JSONObject.quote(v) + ")";
                    ui.post(() -> { if (current == w) w.evaluateJavascript(js, null); });
                });
            }

            @JavascriptInterface
            public void page(int num, String section, String dataUrl, String stories) {
                try {
                    // where each story sits on the page (for double-tap: highlight and save a story)
                    if (stories != null && stories.startsWith("[")) {
                        try (FileOutputStream o = new FileOutputStream(new File(dir, num + ".map"))) {
                            o.write(stories.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        }
                    }
                    int comma = dataUrl.indexOf(',');
                    byte[] b = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT);
                    try (FileOutputStream o = new FileOutputStream(new File(dir, num + ".img"))) {
                        o.write(b);
                    }
                    synchronized (pages) {
                        pages.add(new String[]{String.valueOf(num), "r" + num, section == null ? "" : section});
                    }
                } catch (IOException | RuntimeException ignored) {
                    // a page that could not be kept is left out
                }
            }

            @JavascriptInterface
            public void progress(String text, int percent) {
                ui.post(() -> { if (current == w) cb.progress(text, percent); });
            }

            @JavascriptInterface
            public void done(boolean ok, String message) {
                ui.post(() -> {
                    if (over[0]) return;
                    over[0] = true;
                    net.shutdownNow();
                    if (current == w) cancel(root);
                    if (!ok || pages.isEmpty()) {
                        cb.failed(message == null || message.isEmpty() ? "The replica could not be made." : message);
                        return;
                    }
                    try {
                        StringBuilder sb = new StringBuilder();
                        synchronized (pages) {
                            pages.sort((x, y) -> Integer.compare(Integer.parseInt(x[0]), Integer.parseInt(y[0])));
                            for (String[] p : pages) sb.append(p[0]).append('\t').append(p[1]).append('\t').append(p[2]).append('\n');
                        }
                        try (FileOutputStream o = new FileOutputStream(new File(dir, "pages.txt"))) {
                            o.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                        }
                        cb.ready(Epaper.issue(a, e, day));
                    } catch (IOException x) {
                        cb.failed(x.getMessage());
                    }
                });
            }
        };
        w.addJavascriptInterface(bridge, "Native");
        String paperJson = paper.toString();
        w.setWebViewClient(new WebViewClient() {
            private boolean started;

            @Override
            public void onPageFinished(WebView v, String url) {
                if (started) return;
                started = true;
                v.evaluateJavascript("window.start(" + JSONObject.quote(paperJson) + "," + JSONObject.quote(day) + ")", null);
            }
        });
        w.loadUrl("file:///android_asset/replica/replica.html");
    }

    /** A photo for the replica, made smaller (it is drawn at most a page wide) and handed over as a data: address. */
    private static String image(String url) throws IOException {
        byte[] data = Epaper.bytes(url);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (o.outWidth <= 0) return "";
        int sample = 1;
        while (o.outWidth / sample > 1800) sample *= 2;          // at most 1800 wide: a whole paper of photos fits in memory
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (b == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 86, out);
        b.recycle();
        return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }
}
