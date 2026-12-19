package com.shivarghya.worldnewspaper;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** All saved news, kept on the phone only, arranged by date (day = yyyy-MM-dd, Indian time). */
final class Db extends SQLiteOpenHelper {

    static final class News {
        long id;
        String ukey = "";
        String day = "";
        long time;
        long saved;
        String topic = "";
        String title = "";
        String source = "";
        String link = "";
        String points = "";     // one point per line
        String gk = "";
        boolean star;
        boolean ai;
        String grammar = "";    // "" = not checked yet, "OK" = no mistakes, else one fix per line
        String checked = "";    // how the story was tested as genuine, e.g. "Reported by The Hindu, NDTV"
        String math = "";       // formulas printed in the article: "formula\tsentence" per line; "-" = none; "" = not looked
        String pics = "";       // the article's pictures: "url\tcaption" per line; "-" = none; "" = not looked
        long mt;                // last change (for phone <-> PC sync)
        int del;                // 0 = shown, 1 = in the bin (can be restored), 2 = deleted for good

        List<String> pointList() {
            List<String> out = new ArrayList<>();
            for (String p : points.split("\n")) if (!p.trim().isEmpty()) out.add(p.trim());
            if (Topics.isPaper(topic)) return out;        // a newspaper article: every paragraph, as printed
            return Extract.cleanStory(title, out);       // no links, footers or other news's headlines
        }
    }

    /** "a\nb" -> "1. a\n2. b" (one Bengali meaning per line, numbered when there are two or more). */
    static String numbered(String meaning) {
        List<String> ls = new ArrayList<>();
        for (String l : meaning.split("\n")) {
            l = l.trim().replaceFirst("^\\d+[.)]\\s*", "");
            if (!l.isEmpty()) ls.add(l);
        }
        if (ls.size() <= 1) return ls.isEmpty() ? "" : ls.get(0);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ls.size(); i++) {
            if (i > 0) sb.append("\n");
            sb.append(i + 1).append(". ").append(ls.get(i));
        }
        return sb.toString();
    }

    /** A word you didn't know, with its Bengali meaning(s), attached to the news it came from. */
    static final class Word {
        long id;
        long newsId;
        String word = "";
        String meaning = "";
        String sentence = "";
        String title = "";      // headline of the news (kept even if that news is deleted)
        long saved;
        int best = -1;          // which meaning line fits the story (highlighted yellow); -1 = not chosen
        String uid = "";        // the same on phone and PC
        String newsUid = "";    // ukey of the news it belongs to
    }

    private static Db instance;

    static synchronized Db get(Context c) {
        if (instance == null) instance = new Db(c.getApplicationContext());
        return instance;
    }

    private Db(Context c) {
        super(c, "news.db", null, 7);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE news (id INTEGER PRIMARY KEY AUTOINCREMENT, ukey TEXT UNIQUE, day TEXT, time INTEGER, "
                + "saved INTEGER, topic TEXT, title TEXT, source TEXT, link TEXT, points TEXT, gk TEXT, "
                + "star INTEGER DEFAULT 0, ai INTEGER DEFAULT 0, checked TEXT, grammar TEXT, mt INTEGER DEFAULT 0, "
                + "del INTEGER DEFAULT 0, math TEXT, pics TEXT)");
        db.execSQL("CREATE INDEX news_day ON news(day)");
        createWords(db);
        createSyncTables(db);
    }

    /** Which sync files changed here (to upload) and which version of each file we already have. */
    private static void createSyncTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS dirty (path TEXT PRIMARY KEY)");
        db.execSQL("CREATE TABLE IF NOT EXISTS synced (path TEXT PRIMARY KEY, sha TEXT)");
    }

    private static void createWords(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS words (id INTEGER PRIMARY KEY AUTOINCREMENT, news_id INTEGER, word TEXT, "
                + "meaning TEXT, sentence TEXT, title TEXT, saved INTEGER, best INTEGER DEFAULT -1, uid TEXT, news_uid TEXT, "
                + "mt INTEGER DEFAULT 0, del INTEGER DEFAULT 0)");
        db.execSQL("CREATE INDEX IF NOT EXISTS words_uid ON words(uid)");
        db.execSQL("CREATE INDEX IF NOT EXISTS words_news ON words(news_id)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        if (oldV < 4) db.execSQL("ALTER TABLE news ADD COLUMN checked TEXT");
        if (oldV < 5) db.execSQL("ALTER TABLE news ADD COLUMN grammar TEXT");
        if (oldV < 2) {
            createWords(db);
        } else {
            if (oldV < 3) db.execSQL("ALTER TABLE words ADD COLUMN best INTEGER DEFAULT -1");
            if (oldV < 6) {
                db.execSQL("ALTER TABLE words ADD COLUMN uid TEXT");
                db.execSQL("ALTER TABLE words ADD COLUMN news_uid TEXT");
                db.execSQL("ALTER TABLE words ADD COLUMN mt INTEGER DEFAULT 0");
                db.execSQL("ALTER TABLE words ADD COLUMN del INTEGER DEFAULT 0");
                db.execSQL("CREATE INDEX IF NOT EXISTS words_uid ON words(uid)");
            }
        }
        if (oldV < 6) {
            db.execSQL("ALTER TABLE news ADD COLUMN mt INTEGER DEFAULT 0");
            db.execSQL("ALTER TABLE news ADD COLUMN del INTEGER DEFAULT 0");
            db.execSQL("UPDATE news SET mt=saved");
            db.execSQL("UPDATE words SET uid=lower(hex(randomblob(16))) WHERE uid IS NULL OR uid=''");
            db.execSQL("UPDATE words SET news_uid=(SELECT ukey FROM news WHERE news.id=words.news_id), mt=saved");
            createSyncTables(db);
        }
        if (oldV < 7) {
            db.execSQL("ALTER TABLE news ADD COLUMN math TEXT");
            db.execSQL("ALTER TABLE news ADD COLUMN pics TEXT");
        }
    }

    static String dayOf(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(millis));
    }

    static String today() {
        return dayOf(System.currentTimeMillis());
    }

    static String daysAgo(int n) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, -n);
        return dayOf(c.getTimeInMillis());
    }

    boolean insert(News n) {
        ContentValues v = new ContentValues();
        v.put("ukey", n.ukey);
        v.put("day", n.day);
        v.put("time", n.time);
        v.put("saved", n.saved);
        v.put("topic", n.topic);
        v.put("title", n.title);
        v.put("source", n.source);
        v.put("link", n.link);
        v.put("points", n.points);
        v.put("gk", n.gk);
        v.put("ai", n.ai ? 1 : 0);
        v.put("checked", n.checked);
        v.put("grammar", n.grammar);
        v.put("math", n.math);
        v.put("pics", n.pics);
        v.put("mt", n.saved);
        boolean ok = getWritableDatabase().insertWithOnConflict("news", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1;
        if (ok) markDirty(newsPath(n.day));
        return ok;
    }

    /** id of the story with this key, or 0. */
    long idOf(String ukey) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT id FROM news WHERE ukey=? LIMIT 1", new String[]{ukey})) {
            return c.moveToFirst() ? c.getLong(0) : 0;
        }
    }

    boolean has(String ukey) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM news WHERE ukey=? LIMIT 1", new String[]{ukey})) {
            return c.moveToFirst();
        }
    }

    /** Headlines saved since the given day, to avoid saving the same story again. */
    List<String> titlesSince(String day) {
        List<String> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT title FROM news WHERE day>=?", new String[]{day})) {
            while (c.moveToNext()) out.add(c.getString(0));
        }
        return out;
    }

    int countFor(String day, String topic) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM news WHERE day=? AND topic=?",
                new String[]{day, topic})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    /** How many news of this topic were saved since the given moment (to keep the daily limit). */
    int savedSince(String topic, long millis) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM news WHERE topic=? AND saved>=?",
                new String[]{topic, String.valueOf(millis)})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    int countAll() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM news WHERE del=0", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    /**
     * News for the list, newest day first.
     * @param topic null for all
     * @param search null or words to look for in headline, points and source
     */
    List<News> list(String topic, String search, boolean starredOnly, int limit) {
        StringBuilder where = new StringBuilder("del=0");
        List<String> args = new ArrayList<>();
        if (topic != null) {
            where.append(" AND topic=?");
            args.add(topic);
        }
        if (starredOnly) where.append(" AND star=1");
        if (search != null && !search.trim().isEmpty()) {
            for (String w : search.trim().split("\\s+")) {
                where.append(" AND (title LIKE ? OR points LIKE ? OR source LIKE ? OR gk LIKE ?)");
                String like = "%" + w.replace("%", "").replace("_", "") + "%";
                args.add(like);
                args.add(like);
                args.add(like);
                args.add(like);
            }
        }
        List<News> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM news WHERE " + where
                + " ORDER BY day DESC, time DESC LIMIT " + limit, args.toArray(new String[0]))) {
            while (c.moveToNext()) out.add(read(c));
        }
        return out;
    }

    News one(long id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM news WHERE id=? AND del=0", new String[]{String.valueOf(id)})) {
            return c.moveToFirst() ? read(c) : null;
        }
    }

    /** {day, count} pairs, newest first. */
    List<String[]> days() {
        List<String[]> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT day, COUNT(*) FROM news WHERE del=0 GROUP BY day ORDER BY day DESC", null)) {
            while (c.moveToNext()) out.add(new String[]{c.getString(0), String.valueOf(c.getInt(1))});
        }
        return out;
    }

    /** After a grammar check: the corrected lines and what was fixed. */
    /** A developing story gets new facts from later reports of the same incident. */
    void updateStory(long id, List<String> lines, String source, String checked, String grammar, String pics, String math) {
        ContentValues v = new ContentValues();
        v.put("points", String.join("\n", lines));
        v.put("source", source);
        v.put("checked", checked);
        v.put("grammar", grammar);
        v.put("pics", pics);
        v.put("math", math);
        touchNews(id, v);
    }

        void setStory(long id, List<String> lines, String grammar) {
        ContentValues v = new ContentValues();
        v.put("points", String.join("\n", lines));
        v.put("grammar", grammar);
        touchNews(id, v);
    }

    /** Formulas and pictures found in the article (looked up again for a story saved before this was added). */
    void setMedia(long id, String math, String pics) {
        ContentValues v = new ContentValues();
        v.put("math", math);
        v.put("pics", pics);
        touchNews(id, v);
    }

    void setStar(long id, boolean on) {
        ContentValues v = new ContentValues();
        v.put("star", on ? 1 : 0);
        touchNews(id, v);
    }

    /**
     * Deleted news goes to the bin (🗑️ Deleted): it is hidden but kept, so you can restore it, and the "deleted" mark
     * reaches the other device too.
     */
    void delete(long id) {
        ContentValues v = new ContentValues();
        v.put("del", 1);
        touchNews(id, v);
    }

    /** Brings deleted news back (on the other device too). */
    void restore(long id) {
        ContentValues v = new ContentValues();
        v.put("del", 0);
        touchNews(id, v);
    }

    /** Words saved from a story that was joined into another move to that story (on the other device too). */
    void moveWords(long fromId, long toId, String toUkey) {
        List<Long> saved = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT saved FROM words WHERE news_id=?", new String[]{String.valueOf(fromId)})) {
            while (c.moveToNext()) saved.add(c.getLong(0));
        }
        if (saved.isEmpty()) return;
        ContentValues v = new ContentValues();
        v.put("news_id", toId);
        v.put("news_uid", toUkey);
        v.put("mt", System.currentTimeMillis());
        getWritableDatabase().update("words", v, "news_id=?", new String[]{String.valueOf(fromId)});
        for (long s : saved) markDirty(wordsPath(s));
    }

    /** Removes news from the bin for good (only a tiny "deleted" mark is kept for the sync). */
    void deleteForever(long id) {
        ContentValues v = new ContentValues();
        v.put("del", 2);
        v.put("points", "");
        v.put("gk", "");
        touchNews(id, v);
    }

    /** The bin: news you deleted that can still be restored, most recently deleted first. */
    List<News> deleted() {
        List<News> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM news WHERE del=1 ORDER BY mt DESC", null)) {
            while (c.moveToNext()) out.add(read(c));
        }
        return out;
    }

    /** One news, also when it is in the bin. */
    News anyOne(long id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM news WHERE id=?", new String[]{String.valueOf(id)})) {
            return c.moveToFirst() ? read(c) : null;
        }
    }

    /** Saves a change to one news and marks its day for upload. */
    private void touchNews(long id, ContentValues v) {
        v.put("mt", System.currentTimeMillis());
        getWritableDatabase().update("news", v, "id=?", new String[]{String.valueOf(id)});
        try (Cursor c = getReadableDatabase().rawQuery("SELECT day FROM news WHERE id=?", new String[]{String.valueOf(id)})) {
            if (c.moveToFirst()) markDirty(newsPath(c.getString(0)));
        }
    }

    /** Removes news older than keepDays (starred news always stays). 0 = keep forever. */
    int cleanup(int keepDays) {
        if (keepDays <= 0) return 0;
        // news with saved words is kept too, so each word keeps its story
        return getWritableDatabase().delete("news",
                "star=0 AND topic<>'research' AND day<? AND id NOT IN (SELECT news_id FROM words)", new String[]{daysAgo(keepDays)});
    }

    // ------------------------------------------------------------------ words

    long addWord(Word w) {
        ContentValues v = new ContentValues();
        long now = System.currentTimeMillis();
        if (w.uid.isEmpty()) w.uid = java.util.UUID.randomUUID().toString().replace("-", "");
        if (w.newsUid.isEmpty() && w.newsId != 0) {
            try (Cursor c = getReadableDatabase().rawQuery("SELECT ukey FROM news WHERE id=?", new String[]{String.valueOf(w.newsId)})) {
                if (c.moveToFirst()) w.newsUid = c.getString(0);
            }
        }
        v.put("uid", w.uid);
        v.put("news_uid", w.newsUid);
        v.put("mt", now);
        markDirty(wordsPath(now));
        v.put("news_id", w.newsId);
        v.put("word", w.word);
        v.put("meaning", w.meaning);
        v.put("sentence", w.sentence);
        v.put("title", w.title);
        v.put("best", w.best);
        v.put("saved", now);
        return getWritableDatabase().insert("words", null, v);
    }

    void updateWord(long id, String word, String meaning, int best) {
        ContentValues v = new ContentValues();
        v.put("word", word);
        v.put("meaning", meaning);
        v.put("best", best);
        touchWord(id, v);
    }

    /** Words saved before their meaning came (still waiting for one). */
    List<Word> pendingWords() {
        return words("del=0 AND best=" + Meanings.PENDING + " AND (meaning IS NULL OR meaning='')", null, "saved ASC");
    }

    /** Saves a meaning found in the background, only if the word is still waiting (not typed or deleted meanwhile). */
    synchronized boolean fillPendingWord(long id, String meaning, int best) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM words WHERE id=? AND del=0 AND best=? AND (meaning IS NULL OR meaning='')",
                new String[]{String.valueOf(id), String.valueOf(Meanings.PENDING)})) {
            if (!c.moveToFirst()) return false;
        }
        ContentValues v = new ContentValues();
        v.put("meaning", meaning);
        v.put("best", best);
        touchWord(id, v);
        return true;
    }

    void deleteWord(long id) {
        ContentValues v = new ContentValues();
        v.put("del", 1);
        touchWord(id, v);
    }

    private void touchWord(long id, ContentValues v) {
        v.put("mt", System.currentTimeMillis());
        getWritableDatabase().update("words", v, "id=?", new String[]{String.valueOf(id)});
        try (Cursor c = getReadableDatabase().rawQuery("SELECT saved FROM words WHERE id=?", new String[]{String.valueOf(id)})) {
            if (c.moveToFirst()) markDirty(wordsPath(c.getLong(0)));
        }
    }

    List<Word> wordsFor(long newsId) {
        return words("news_id=? AND del=0", new String[]{String.valueOf(newsId)}, "saved ASC");
    }

    /** All saved words, newest first; search looks in the word, its meaning and the headline. */
    List<Word> allWords(String search) {
        if (search == null || search.trim().isEmpty()) return words("del=0", null, "saved DESC");
        String like = "%" + search.trim().replace("%", "").replace("_", "") + "%";
        return words("del=0 AND (word LIKE ? OR meaning LIKE ? OR title LIKE ?)", new String[]{like, like, like}, "saved DESC");
    }

    int countWords() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM words WHERE del=0", null)) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    private List<Word> words(String where, String[] args, String order) {
        List<Word> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query("words", null, where, args, null, null, order)) {
            while (c.moveToNext()) {
                Word w = new Word();
                w.id = c.getLong(c.getColumnIndexOrThrow("id"));
                w.newsId = c.getLong(c.getColumnIndexOrThrow("news_id"));
                w.word = str(c, "word");
                w.meaning = str(c, "meaning");
                w.sentence = str(c, "sentence");
                w.title = str(c, "title");
                w.saved = c.getLong(c.getColumnIndexOrThrow("saved"));
                int bi = c.getColumnIndex("best");
                w.best = bi >= 0 && !c.isNull(bi) ? c.getInt(bi) : -1;
                w.uid = str(c, "uid");
                w.newsUid = str(c, "news_uid");
                out.add(w);
            }
        }
        return out;
    }

    private static News read(Cursor c) {
        News n = new News();
        n.id = c.getLong(c.getColumnIndexOrThrow("id"));
        n.ukey = str(c, "ukey");
        n.day = str(c, "day");
        n.time = c.getLong(c.getColumnIndexOrThrow("time"));
        n.saved = c.getLong(c.getColumnIndexOrThrow("saved"));
        n.topic = str(c, "topic");
        n.title = str(c, "title");
        n.source = str(c, "source");
        n.link = str(c, "link");
        n.points = str(c, "points");
        n.gk = str(c, "gk");
        n.star = c.getInt(c.getColumnIndexOrThrow("star")) != 0;
        n.ai = c.getInt(c.getColumnIndexOrThrow("ai")) != 0;
        int ci = c.getColumnIndex("checked");
        n.checked = ci >= 0 && !c.isNull(ci) ? c.getString(ci) : "";
        int gi = c.getColumnIndex("grammar");
        n.grammar = gi >= 0 && !c.isNull(gi) ? c.getString(gi) : "";
        int xi = c.getColumnIndex("math");
        n.math = xi >= 0 && !c.isNull(xi) ? c.getString(xi) : "";
        int pi = c.getColumnIndex("pics");
        n.pics = pi >= 0 && !c.isNull(pi) ? c.getString(pi) : "";
        int mi = c.getColumnIndex("mt");
        n.mt = mi >= 0 && !c.isNull(mi) ? c.getLong(mi) : n.saved;
        int di = c.getColumnIndex("del");
        n.del = di >= 0 && !c.isNull(di) ? c.getInt(di) : 0;
        return n;
    }

    private static String str(Cursor c, String col) {
        int i = c.getColumnIndex(col);
        String s = i >= 0 ? c.getString(i) : null;
        return s == null ? "" : s;
    }

    // ================================================================== phone <-> PC sync files
    // news/2026-12-16.json holds that day's news; words/2026-12.json holds the words saved that month.

    static String newsPath(String day) {
        return "news/" + day + ".json";
    }

    static String wordsPath(long saved) {
        return "words/" + new SimpleDateFormat("yyyy-MM", Locale.US).format(new Date(saved)) + ".json";
    }

    void markDirty(String path) {
        ContentValues v = new ContentValues();
        v.put("path", path);
        getWritableDatabase().insertWithOnConflict("dirty", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    List<String> dirtyPaths() {
        List<String> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT path FROM dirty ORDER BY path", null)) {
            while (c.moveToNext()) out.add(c.getString(0));
        }
        return out;
    }

    void clearDirty(String path) {
        getWritableDatabase().delete("dirty", "path=?", new String[]{path});
    }

    /** First sync: everything on this device is uploaded. */
    void markAllDirty() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT DISTINCT day FROM news", null)) {
            while (c.moveToNext()) markDirty(newsPath(c.getString(0)));
        }
        try (Cursor c = getReadableDatabase().rawQuery("SELECT saved FROM words", null)) {
            while (c.moveToNext()) markDirty(wordsPath(c.getLong(0)));
        }
    }

    String knownSha(String path) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT sha FROM synced WHERE path=?", new String[]{path})) {
            return c.moveToFirst() ? c.getString(0) : "";
        }
    }

    void setKnownSha(String path, String sha) {
        ContentValues v = new ContentValues();
        v.put("path", path);
        v.put("sha", sha);
        getWritableDatabase().insertWithOnConflict("synced", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** The JSON text of one sync file, built from this device (deleted marks included). */
    String buildFile(String path) throws org.json.JSONException {
        org.json.JSONArray arr = new org.json.JSONArray();
        if (path.startsWith("news/")) {
            String day = path.substring(5, path.length() - 5);
            try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM news WHERE day=?", new String[]{day})) {
                while (c.moveToNext()) {
                    News n = read(c);
                    org.json.JSONObject o = new org.json.JSONObject()
                            .put("ukey", n.ukey).put("day", n.day).put("time", n.time).put("saved", n.saved)
                            .put("topic", n.topic).put("title", n.title).put("source", n.source).put("link", n.link)
                            .put("points", new org.json.JSONArray(n.pointList())).put("gk", n.gk).put("star", n.star)
                            .put("ai", n.ai).put("checked", n.checked).put("grammar", n.grammar).put("mt", n.mt)
                            .put("math", n.math).put("pics", n.pics)
                            .put("del", c.getInt(c.getColumnIndexOrThrow("del")) != 0)
                            .put("gone", c.getInt(c.getColumnIndexOrThrow("del")) == 2);
                    arr.put(o);
                }
            }
            return new org.json.JSONObject().put("news", arr).toString();
        }
        String month = path.substring(6, path.length() - 5);
        long[] range = monthRange(month);
        try (Cursor c = getReadableDatabase().rawQuery("SELECT * FROM words WHERE saved>=? AND saved<?",
                new String[]{String.valueOf(range[0]), String.valueOf(range[1])})) {
            while (c.moveToNext()) {
                org.json.JSONObject o = new org.json.JSONObject()
                        .put("uid", str(c, "uid")).put("newsUid", str(c, "news_uid")).put("word", str(c, "word"))
                        .put("meaning", str(c, "meaning")).put("sentence", str(c, "sentence")).put("title", str(c, "title"))
                        .put("saved", c.getLong(c.getColumnIndexOrThrow("saved")))
                        .put("best", c.isNull(c.getColumnIndexOrThrow("best")) ? -1 : c.getInt(c.getColumnIndexOrThrow("best")))
                        .put("mt", c.getLong(c.getColumnIndexOrThrow("mt")))
                        .put("del", c.getInt(c.getColumnIndexOrThrow("del")) != 0);
                arr.put(o);
            }
        }
        return new org.json.JSONObject().put("words", arr).toString();
    }

    private static long[] monthRange(String month) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(Integer.parseInt(month.substring(0, 4)), Integer.parseInt(month.substring(5, 7)) - 1, 1, 0, 0, 0);
        long a = c.getTimeInMillis();
        c.add(Calendar.MONTH, 1);
        return new long[]{a, c.getTimeInMillis()};
    }

    /** Takes in a file from the other device: newer changes win. Returns how many things changed here. */
    int mergeFile(String path, org.json.JSONObject file) {
        int changed = 0;
        SQLiteDatabase db = getWritableDatabase();
        org.json.JSONArray news = file.optJSONArray("news");
        if (news != null) for (int i = 0; i < news.length(); i++) {
            org.json.JSONObject o = news.optJSONObject(i);
            if (o == null || o.optString("ukey", "").isEmpty()) continue;
            String uk = o.optString("ukey");
            long mt = o.optLong("mt", 0);
            ContentValues v = new ContentValues();
            v.put("ukey", uk);
            v.put("day", o.optString("day"));
            v.put("time", o.optLong("time"));
            v.put("saved", o.optLong("saved"));
            v.put("topic", o.optString("topic"));
            v.put("title", o.optString("title"));
            v.put("source", o.optString("source"));
            v.put("link", o.optString("link"));
            org.json.JSONArray ps = o.optJSONArray("points");
            List<String> pl = new ArrayList<>();
            if (ps != null) for (int k = 0; k < ps.length(); k++) pl.add(ps.optString(k));
            v.put("points", String.join("\n", pl));
            v.put("gk", o.optString("gk"));
            v.put("star", o.optBoolean("star") ? 1 : 0);
            v.put("ai", o.optBoolean("ai") ? 1 : 0);
            v.put("checked", o.optString("checked"));
            v.put("grammar", o.optString("grammar"));
            v.put("math", o.optString("math"));
            v.put("pics", o.optString("pics"));
            v.put("mt", mt);
            v.put("del", o.optBoolean("gone") ? 2 : o.optBoolean("del") ? 1 : 0);
            long localId = -1, localMt = 0;
            try (Cursor c = db.rawQuery("SELECT id, mt FROM news WHERE ukey=?", new String[]{uk})) {
                if (c.moveToFirst()) {
                    localId = c.getLong(0);
                    localMt = c.isNull(1) ? 0 : c.getLong(1);
                }
            }
            if (localId < 0) {
                long id = db.insertWithOnConflict("news", null, v, SQLiteDatabase.CONFLICT_IGNORE);
                if (id != -1) {
                    changed++;
                    ContentValues wv = new ContentValues();
                    wv.put("news_id", id);
                    db.update("words", wv, "news_uid=? AND (news_id IS NULL OR news_id=0)", new String[]{uk});
                }
            } else if (mt > localMt) {
                db.update("news", v, "id=?", new String[]{String.valueOf(localId)});
                changed++;
            }
        }
        org.json.JSONArray words = file.optJSONArray("words");
        if (words != null) for (int i = 0; i < words.length(); i++) {
            org.json.JSONObject o = words.optJSONObject(i);
            if (o == null || o.optString("uid", "").isEmpty()) continue;
            String uid = o.optString("uid");
            long mt = o.optLong("mt", 0);
            String nu = o.optString("newsUid", "");
            long newsId = 0;
            if (!nu.isEmpty()) try (Cursor c = db.rawQuery("SELECT id FROM news WHERE ukey=?", new String[]{nu})) {
                if (c.moveToFirst()) newsId = c.getLong(0);
            }
            ContentValues v = new ContentValues();
            v.put("uid", uid);
            v.put("news_uid", nu);
            v.put("news_id", newsId);
            v.put("word", o.optString("word"));
            v.put("meaning", o.optString("meaning"));
            v.put("sentence", o.optString("sentence"));
            v.put("title", o.optString("title"));
            v.put("saved", o.optLong("saved"));
            v.put("best", o.optInt("best", -1));
            v.put("mt", mt);
            v.put("del", o.optBoolean("del") ? 1 : 0);
            long localId = -1, localMt = 0;
            try (Cursor c = db.rawQuery("SELECT id, mt FROM words WHERE uid=?", new String[]{uid})) {
                if (c.moveToFirst()) {
                    localId = c.getLong(0);
                    localMt = c.isNull(1) ? 0 : c.getLong(1);
                }
            }
            if (localId < 0) {
                if (db.insert("words", null, v) != -1) changed++;
            } else if (mt > localMt) {
                db.update("words", v, "id=?", new String[]{String.valueOf(localId)});
                changed++;
            }
        }
        return changed;
    }

    /** Everything as a plain text diary, date by date (for the Export button). */
    String exportText() {
        StringBuilder sb = new StringBuilder();
        sb.append("KNOWLEDGE NEWS - saved news, date by date\n");
        sb.append("Exported ").append(new SimpleDateFormat("d MMM yyyy, h:mm a", Locale.ENGLISH).format(new Date())).append("\n");
        String lastDay = "";
        for (News n : list(null, null, false, 100000)) {
            if (!n.day.equals(lastDay)) {
                lastDay = n.day;
                sb.append("\n==============================\n").append(prettyDay(n.day)).append("\n==============================\n");
            }
            sb.append("\n[").append(Topics.shortName(n.topic)).append("] ").append(n.title).append("\n");
            if (!n.source.isEmpty()) sb.append("Source: ").append(n.source).append("\n");
            if (!n.checked.isEmpty()) sb.append("Checked: ").append(n.checked).append("\n");
            sb.append("  ").append(String.join(" ", n.pointList())).append("\n");
            if (!n.gk.isEmpty()) sb.append("  Remember: ").append(n.gk).append("\n");
            for (Word w : wordsFor(n.id)) {
                sb.append("  Word: ").append(w.word).append("\n");
                for (String l : numbered(w.meaning).split("\n")) sb.append("      ").append(l).append("\n");
            }
        }
        List<Word> all = allWords(null);
        if (!all.isEmpty()) {
            sb.append("\n==============================\nMY WORDS (").append(all.size()).append(")\n==============================\n");
            for (Word w : all) {
                sb.append("\n").append(w.word);
                if (!w.title.isEmpty()) sb.append("   (from: ").append(w.title).append(")");
                sb.append("\n");
                for (String l : numbered(w.meaning).split("\n")) sb.append("   ").append(l).append("\n");
            }
        }
        return sb.toString();
    }

    static String prettyDay(String day) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(day);
            return new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(d);
        } catch (Exception e) {
            return day;
        }
    }
}
