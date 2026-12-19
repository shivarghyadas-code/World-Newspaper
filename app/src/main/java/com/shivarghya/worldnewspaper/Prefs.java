package com.shivarghya.worldnewspaper;

import android.content.Context;
import android.content.SharedPreferences;

/** The app's settings. */
final class Prefs {
    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getApplicationContext().getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    boolean topicOn(String id) {
        // films, business, crime and Kolkata use the turned-round switches in Settings (on = saved)
        switch (id) {
            case Topics.FILMS: return !blockEntertainment();
            case Topics.BUSINESS: return !blockBusiness();
            case Topics.CRIME: return !blockCrime();
            case Topics.KOLKATA: return bengal();
            default: return p.getBoolean("topic_" + id, Topics.defaultOn(id));
        }
    }
    void setTopicOn(String id, boolean on) { p.edit().putBoolean("topic_" + id, on).apply(); }

    boolean bengal() { return p.getBoolean("bengal", true); }
    void setBengal(boolean on) { p.edit().putBoolean("bengal", on).apply(); }

    /** 🎤 Off (default): the phone's own fast voice typing, words appear as you speak. On: Gemini (Bengali speech → English). */
    boolean voiceBengali() { return p.getBoolean("voice_bengali", false); }
    void setVoiceBengali(boolean on) { p.edit().putBoolean("voice_bengali", on).apply(); }

    boolean blockSports() { return p.getBoolean("b_sports", true); }
    boolean blockEntertainment() { return p.getBoolean("b_ent", true); }
    boolean blockBusiness() { return p.getBoolean("b_biz", true); }
    boolean blockCrime() { return p.getBoolean("b_crime", true); }
    void setBlock(String key, boolean on) { p.edit().putBoolean(key, on).apply(); }

    String myWords() { return p.getString("my_words", "Chandrayaan, Gaganyaan, black hole"); }
    void setMyWords(String s) { p.edit().putString("my_words", s).apply(); }

    String blockedWords() { return p.getString("blocked_words", ""); }
    void setBlockedWords(String s) { p.edit().putString("blocked_words", s).apply(); }

    int hour() { return p.getInt("hour", 7); }
    int minute() { return p.getInt("minute", 0); }
    void setTime(int h, int m) { p.edit().putInt("hour", h).putInt("minute", m).apply(); }

    int maxPerTopic() { return p.getInt("max_per_topic", 40); }
    void setMaxPerTopic(int n) { p.edit().putInt("max_per_topic", n).apply(); }

    /** 0 = keep forever */
    int keepDays() { return p.getInt("keep_days", 30); }
    void setKeepDays(int n) { p.edit().putInt("keep_days", n).apply(); }

    /** Size of the word meanings: 1 = normal (0.8 to 2.5). */
    float wordZoom() { return p.getFloat("word_zoom", 1f); }
    void setWordZoom(float z) { p.edit().putFloat("word_zoom", z).apply(); }

    /** Size of the story text: 1 = normal (0.7 to 2.5). */
    float storyZoom() { return p.getFloat("story_zoom", 1f); }
    void setStoryZoom(float z) { p.edit().putFloat("story_zoom", z).apply(); }

    /** "system", "light" or "dark" */
    String theme() { return p.getString("theme", "system"); }
    void setTheme(String t) { p.edit().putString("theme", t).apply(); }

    boolean notifyOn() { return p.getBoolean("notify", true); }
    void setNotify(boolean on) { p.edit().putBoolean("notify", on).apply(); }

    String geminiKey() { return p.getString("gemini_key", "").trim(); }
    void setGeminiKey(String k) { p.edit().putString("gemini_key", k == null ? "" : k.trim()).apply(); }
    /** A separate Gemini key used only for finding word meanings (empty: the main key is used). */
    String meaningKeyOwn() { return p.getString("meaning_key", "").trim(); }
    String meaningKey() { String k = meaningKeyOwn(); return k.isEmpty() ? geminiKey() : k; }
    void setMeaningKey(String k) { p.edit().putString("meaning_key", k == null ? "" : k.trim()).apply(); }

    String model() { return p.getString("model", ""); }
    void setModel(String m) { p.edit().putString("model", m == null ? "" : m).apply(); }

    String lastDay() { return p.getString("last_day", ""); }
    long lastTime() { return p.getLong("last_time", 0); }
    int lastCount() { return p.getInt("last_count", 0); }
    String lastNote() { return p.getString("last_note", ""); }
    void setLast(String day, long time, int count, String note) {
        p.edit().putString("last_day", day).putLong("last_time", time).putInt("last_count", count)
                .putString("last_note", note == null ? "" : note).apply();
    }

    // ---------------------------------------------------------------- phone <-> PC sync
    String syncRepo() { return p.getString("sync_repo", "shivarghyadas-code/World-Newspaper-Data"); }
    void setSyncRepo(String s) { p.edit().putString("sync_repo", s == null ? "" : s.trim()).apply(); }
    String syncToken() { return p.getString("sync_token", "").trim(); }
    void setSyncToken(String s) { p.edit().putString("sync_token", s == null ? "" : s.trim()).putBoolean("synced_once", false).apply(); }
    boolean syncedOnce() { return p.getBoolean("synced_once", false); }
    void setSyncedOnce() { p.edit().putBoolean("synced_once", true).apply(); }
    long lastSync() { return p.getLong("last_sync", 0); }

    /** The shared diary's version at the last sync that sent nothing ("" = unknown: look at everything). */
    String syncHead() { return p.getString("sync_head", ""); }
    void setSyncHead(String s) { p.edit().putString("sync_head", s).apply(); }

    /** Stories already written as one smooth story from several newspapers (today's only). */
    boolean smoothed(String ukey) {
        return Db.today().equals(p.getString("smooth_day", "")) && p.getStringSet("smooth_keys", new java.util.HashSet<>()).contains(ukey);
    }
    void setSmoothed(String ukey) {
        java.util.Set<String> s = Db.today().equals(p.getString("smooth_day", ""))
                ? new java.util.HashSet<>(p.getStringSet("smooth_keys", new java.util.HashSet<>())) : new java.util.HashSet<>();
        s.add(ukey);
        p.edit().putString("smooth_day", Db.today()).putStringSet("smooth_keys", s).apply();
    }

    /** Daytime refresh passes (for developing stories): how many ran today. */
    int refreshesToday() { return Db.today().equals(p.getString("refresh_day", "")) ? p.getInt("refresh_count", 0) : 0; }
    void addRefresh() { p.edit().putString("refresh_day", Db.today()).putInt("refresh_count", refreshesToday() + 1).apply(); }

    /** Background syncs per day while the app is closed: 0 (off), 4, 7 or 12. */
    int syncTimes() { return p.getInt("sync_times", 4); }
    void setSyncTimes(int n) { p.edit().putInt("sync_times", n).apply(); }
    String syncNote() { return p.getString("sync_note", ""); }
    void setSyncResult(long time, String note) { p.edit().putLong("last_sync", time).putString("sync_note", note == null ? "" : note).apply(); }
    /** The "news collected" record changed here and must be sent to the other device. */
    boolean metaDirty() { return p.getBoolean("meta_dirty", false); }
    void setMetaDirty(boolean on) { p.edit().putBoolean("meta_dirty", on).apply(); }

    Filter filter() {
        Filter f = new Filter();
        f.blockSports = blockSports();
        f.blockEntertainment = blockEntertainment();
        f.blockBusiness = blockBusiness();
        f.blockCrime = blockCrime();
        f.setExtraWords(blockedWords());
        return f;
    }
}
