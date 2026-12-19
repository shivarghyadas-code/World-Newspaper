package com.shivarghya.worldnewspaper;

import android.content.Context;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bengali meanings of words, and words saved before their meaning came.
 * While reading you can save a word at once; it is marked "meaning pending" (best = -2) and its meanings are found
 * here in the background and saved into the word. A meaning you typed yourself is never replaced. Words still
 * without a meaning (no internet) are tried again when the app is opened and after each news collection.
 * The PC app does the same, so whichever device gets there first fills it in (the mark is synced).
 */
final class Meanings {
    private Meanings() {
    }

    static final int PENDING = -2;
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    private static volatile boolean again;

    interface Filled {
        void filled(String word);
    }

    /** {joined meanings (one per line), index of the one that fits the sentence}. Runs on a background thread. */
    @SuppressWarnings("unchecked")
    static Object[] find(Prefs pr, String word, String sentence) {
        // Google's dictionary is asked at the same time as Gemini, so a slow Gemini never holds the meanings back
        List<String>[] gooBox = new List[]{new ArrayList<String>()};
        Thread gt = new Thread(() -> {
            try {
                gooBox[0] = Translate.lines(Translate.bengali(word));
            } catch (IOException | RuntimeException ignored) {
                gooBox[0] = new ArrayList<>();
            }
        });
        gt.start();
        // Gemini (when you have a key) reads the sentence: its meanings come first, with the one that fits
        String gemKey = pr.meaningKey();          // the word-meanings key (or the main key when it is empty)
        List<String> gem = new ArrayList<>();
        int gemBest = -1;
        if (!gemKey.isEmpty()) {
            try {
                String[] r = Gemini.meanings(gemKey, pr.model(), word, sentence);
                gem = Translate.lines(r[0]);
                gemBest = Integer.parseInt(r[1]);
            } catch (IOException | RuntimeException ignored) {
                gem = new ArrayList<>();
                gemBest = -1;
            }
        }
        try {
            gt.join(25000);
        } catch (InterruptedException ignored) {
            // use what came
        }
        // Google's dictionary meanings are added after Gemini's (no repeats, no "word in Bengali letters")
        List<String> goo = gooBox[0];
        List<String> all = new ArrayList<>(gem);
        for (String g : goo) if (!all.contains(g) && all.size() < 6) all.add(g);
        int fit = gemBest >= 0 && gemBest < all.size() ? gemBest : -1;
        if (fit < 0 && all.size() >= 2 && sentence != null && !sentence.isEmpty()) {
            // no Gemini: find the meaning inside Google's Bengali translation of the whole sentence
            try {
                fit = Translate.bestIndex(all, Translate.sentence(sentence));
            } catch (IOException ignored) {
                fit = -1;
            }
        }
        return new Object[]{String.join("\n", all), Math.max(0, fit)};
    }

    /** Finds the meanings of all words still waiting for one (on a background thread). */
    static void fillPending(Context ctx, Filled onFilled) {
        if (!RUNNING.compareAndSet(false, true)) {
            again = true;
            return;
        }
        new Thread(() -> {
            try {
                fill(ctx, onFilled);
            } finally {
                RUNNING.set(false);
            }
        }).start();
    }

    /** Same, on the calling thread (the collection job already runs in the background); skipped if already running. */
    static void fillNow(Context ctx, Filled onFilled) {
        if (!RUNNING.compareAndSet(false, true)) return;
        try {
            fill(ctx, onFilled);
        } finally {
            RUNNING.set(false);
        }
    }

    private static void fill(Context ctx, Filled onFilled) {
        Db db = Db.get(ctx);
        Prefs pr = new Prefs(ctx);
        do {
            again = false;
            for (Db.Word w : db.pendingWords()) {
                Object[] r;
                try {
                    r = find(pr, w.word, w.sentence);
                } catch (RuntimeException e) {
                    continue;
                }
                String got = (String) r[0];
                if (got.isEmpty()) continue;                      // tried again later
                if (!db.fillPendingWord(w.id, got, (Integer) r[1])) continue;   // you changed it meanwhile
                if (onFilled != null) onFilled.filled(w.word);
                try {
                    Thread.sleep(1500);                           // gently, one word after another
                } catch (InterruptedException e) {
                    return;
                }
            }
        } while (again);
    }
}
