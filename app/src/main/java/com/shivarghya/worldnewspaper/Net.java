package com.shivarghya.worldnewspaper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/** Downloads pages and feeds. Plain Java (HttpURLConnection). */
final class Net {
    private Net() {}

    static final String UA = "Mozilla/5.0 (Linux; Android 15; CPH2701) AppleWebKit/537.36 (KHTML, like Gecko) "
            + "Chrome/131.0.0.0 Mobile Safari/537.36";

    static final class Page {
        final String url;
        final String text;
        Page(String url, String text) {
            this.url = url;
            this.text = text;
        }
    }

    static Page get(String url, int maxBytes) throws IOException {
        String u = url;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                c.setRequestProperty("User-Agent", UA);
                c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml,application/rss+xml;q=0.9,*/*;q=0.8");
                c.setRequestProperty("Accept-Language", "en-IN,en;q=0.9");
                c.setRequestProperty("Accept-Encoding", "gzip");
                // Google asks Europeans for cookie consent; this cookie says "already answered".
                if (u.contains("google.com")) c.setRequestProperty("Cookie", "CONSENT=YES+cb; SOCS=CAI");
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) throw new IOException("Redirect without location");
                    u = new URL(new URL(u), loc).toString();
                    continue;
                }
                if (code != 200) throw new IOException("HTTP " + code);
                byte[] data = read(c, maxBytes);
                return new Page(u, decode(data, c.getContentType()));
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    static String postForm(String url, String body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setDoOutput(true);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");
            c.setRequestProperty("Cookie", "CONSENT=YES+cb; SOCS=CAI");
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(b.length);
            try (OutputStream os = c.getOutputStream()) {
                os.write(b);
            }
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            return new String(read(c, 1 << 20), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    /** Downloads a picture (follows redirects); refuses anything that is not an image. */
    static byte[] image(String url, int maxBytes) throws IOException {
        String u = url;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(15000);
                c.setReadTimeout(25000);
                c.setRequestProperty("User-Agent", UA);
                c.setRequestProperty("Accept", "image/avif,image/webp,image/jpeg,image/png,image/*;q=0.8");
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) throw new IOException("Redirect without location");
                    u = new URL(new URL(u), loc).toString();
                    continue;
                }
                if (code != 200) throw new IOException("HTTP " + code);
                String ct = c.getContentType();
                if (ct != null && !ct.toLowerCase(java.util.Locale.ROOT).startsWith("image/")) throw new IOException("Not a picture");
                return read(c, maxBytes);
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    private static byte[] read(HttpURLConnection c, int maxBytes) throws IOException {
        InputStream in = c.getInputStream();
        if ("gzip".equalsIgnoreCase(c.getContentEncoding())) in = new GZIPInputStream(in);
        try (InputStream is = in) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream(64 * 1024);
            byte[] buf = new byte[16 * 1024];
            int r;
            while ((r = is.read(buf)) > 0) {
                bo.write(buf, 0, r);
                if (bo.size() >= maxBytes) break;
            }
            return bo.toByteArray();
        }
    }

    private static final Pattern CT_CHARSET = Pattern.compile("(?i)charset=[\"']?([\\w\\-]+)");
    private static final Pattern META_CHARSET = Pattern.compile("(?i)<meta[^>]+charset=[\"']?([\\w\\-]+)|<\\?xml[^>]+encoding=[\"']([\\w\\-]+)");

    private static String decode(byte[] data, String contentType) {
        String cs = null;
        if (contentType != null) {
            Matcher m = CT_CHARSET.matcher(contentType);
            if (m.find()) cs = m.group(1);
        }
        if (cs == null) {
            String head = new String(data, 0, Math.min(data.length, 3000), StandardCharsets.ISO_8859_1);
            Matcher m = META_CHARSET.matcher(head);
            if (m.find()) cs = m.group(1) != null ? m.group(1) : m.group(2);
        }
        Charset charset = StandardCharsets.UTF_8;
        try {
            if (cs != null) charset = Charset.forName(cs);
        } catch (RuntimeException ignored) {
            // unknown name: stay with UTF-8
        }
        return new String(data, charset);
    }

    // ------------------------------------------------------------------ Google News links

    private static final Pattern GN_ID = Pattern.compile("/articles/([A-Za-z0-9_\\-]+)");
    private static final Pattern SIG = Pattern.compile("data-n-a-sg=\"([^\"]+)\"");
    private static final Pattern TS = Pattern.compile("data-n-a-ts=\"([^\"]+)\"");
    private static final Pattern RESULT = Pattern.compile("garturlres\\\\+\",\\\\+\"(.+?)\\\\+\"");

    static boolean isGoogleNews(String link) {
        return link != null && link.contains("news.google.com/") && link.contains("/articles/");
    }

    /**
     * Google News feeds link to news.google.com, not to the newspaper. This finds the newspaper's own
     * address so the article text can be read. Returns null if Google won't say.
     */
    static String resolveGoogleNews(String link) {
        Matcher im = GN_ID.matcher(link);
        if (!im.find()) return null;
        String id = im.group(1);

        // Old-style links carry the address inside the id itself.
        try {
            byte[] raw = Base64.getUrlDecoder().decode(padded(id));
            String s = new String(raw, StandardCharsets.ISO_8859_1);
            if (!s.contains("AU_yqL")) {
                int h = s.indexOf("http");
                if (h >= 0) {
                    int e = h;
                    while (e < s.length() && s.charAt(e) > 0x20 && s.charAt(e) < 0x7f) e++;
                    String u = s.substring(h, e);
                    if (u.length() > 12) return u;
                }
            }
        } catch (IllegalArgumentException ignored) {
            // not plain base64: new style
        }

        // New-style links: ask Google's own page for the signature, then ask its decoder.
        try {
            Page p = get("https://news.google.com/rss/articles/" + id + "?hl=en-IN&gl=IN&ceid=IN:en", 1 << 20);
            if (!isGoogleNews(p.url) && !p.url.contains("google.com")) return p.url;   // it redirected straight there
            Matcher sm = SIG.matcher(p.text);
            Matcher tm = TS.matcher(p.text);
            if (!sm.find() || !tm.find()) return null;
            String req = "[[[\"Fbv4je\",\"[\\\"garturlreq\\\",[[\\\"X\\\",\\\"X\\\",[\\\"X\\\",\\\"X\\\"],null,null,1,1,"
                    + "\\\"IN:en\\\",null,1,null,null,null,null,null,0,1],\\\"X\\\",\\\"X\\\",1,[1,1,1],1,1,null,0,0,null,0],"
                    + "\\\"" + id + "\\\"," + tm.group(1) + ",\\\"" + sm.group(1) + "\\\"]\",null,\"generic\"]]]";
            String resp = postForm("https://news.google.com/_/DotsSplashUi/data/batchexecute",
                    "f.req=" + URLEncoder.encode(req, "UTF-8"));
            return parseBatch(resp);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static String parseBatch(String resp) {
        if (resp == null) return null;
        Matcher rm = RESULT.matcher(resp);
        if (!rm.find()) return null;
        String u = Html.unescapeJson(rm.group(1));
        return u.startsWith("http") ? u : null;
    }

    private static String padded(String s) {
        int r = s.length() % 4;
        return r == 0 ? s : s + "====".substring(r);
    }
}
