package com.shivarghya.worldnewspaper;

import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;

/**
 * The app's own voice typing (no Google pop-up, no extra key).
 * Fast (default): the phone's own Google speech engine, on the phone itself when it can (no upload), with the words
 * appearing while you speak and the text ready the moment you stop.
 * Bengali → English (Settings switch): records, then Gemini writes it in English. Also used if the phone has no
 * speech engine.
 */
final class Voice {
    interface Listener {
        void partial(String text);           // words so far (built-in recognizer only)

        void writing();                      // recording finished, the text is being written

        void done(String text);              // final text ("" = nothing heard)

        void failed(String why);

        /** Gemini could not write it: the phone listens again by itself (shown as a short note). */
        default void again(String why) { failed(why); }
    }

    private static final int RATE = 16000;
    private final Context ctx;
    private final Listener l;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean stopNow, running;
    private SpeechRecognizer sr;

    Voice(Context ctx, Listener l) {
        this.ctx = ctx.getApplicationContext();
        this.l = l;
    }

    boolean running() {
        return running;
    }

    void start() {
        Prefs pr = new Prefs(ctx);
        running = true;
        stopNow = false;
        said.setLength(0);
        lastPartial = "";
        boolean key = !pr.geminiKey().isEmpty();
        if (pr.voiceBengali() && key) recordForGemini(pr);
        else if (SpeechRecognizer.isRecognitionAvailable(ctx)) builtIn(true);
        else if (key) recordForGemini(pr);
        else finish(() -> l.failed("This phone has no speech engine. Install or update the Google app, or add a Gemini key in Settings."));
    }

    /** The second tap: stop listening and write everything that was said. */
    void stop() {
        if (stopNow) return;
        stopNow = true;
        if (sr != null) {                                   // the phone's engine
            ui.post(l::writing);
            if (listening) sr.stopListening();              // its last words arrive in a moment
            else ui.post(this::finishSaid);                 // between two listens: write now
            ui.postDelayed(() -> { if (running) finishSaid(); }, 2500);   // never wait longer than this
        }
    }

    // ---------------------------------------------------------------- with Gemini

    private void recordForGemini(Prefs pr) {
        new Thread(() -> {
            AudioRecord rec = open(MediaRecorder.AudioSource.MIC);          // normal loudness on Oppo and Samsung
            if (rec == null) rec = open(MediaRecorder.AudioSource.VOICE_RECOGNITION);
            if (rec == null) {
                finish(() -> l.failed("The microphone is busy or blocked. Close other apps using it and try again."));
                return;
            }
            ByteArrayOutputStream pcm = new ByteArrayOutputStream();
            short[] buf = new short[RATE / 10];                    // 100 ms
            long start = System.currentTimeMillis(), quietSince = start;
            boolean spoke = false;
            double floor = -1;                                        // the room's own noise, learnt in the first moments
            int loud = 0;
            rec.startRecording();
            try {
                while (!stopNow) {
                    int n = rec.read(buf, 0, buf.length);
                    if (n <= 0) break;
                    double sum = 0;
                    for (int i = 0; i < n; i++) {
                        sum += buf[i] * (double) buf[i];
                        pcm.write(buf[i] & 0xFF);
                        pcm.write((buf[i] >> 8) & 0xFF);
                    }
                    double rms = Math.sqrt(sum / n) / 32768.0;
                    long now = System.currentTimeMillis();
                    if (now - start < 400) {                          // first 0.4 s: measure the background
                        floor = floor < 0 ? rms : Math.min(floor, rms);
                        continue;
                    }
                    if (floor < 0) floor = rms;
                    double gate = Math.max(0.004, Math.min(0.03, floor * 2.5));
                    if (rms > gate) {
                        if (++loud >= 2) spoke = true;                // two loud moments in a row = speech, not a click
                        quietSince = now;
                    } else loud = 0;
                    if (now - start > 180000) break;                  // listens until the second tap (3 minutes at most)
                }
            } finally {
                rec.stop();
                rec.release();
            }
            if (!spoke && pcm.size() < RATE) {              // under half a second and silent: nothing to write
                finish(() -> l.done(""));
                return;
            }
            ui.post(l::writing);
            String b64 = Base64.getEncoder().encodeToString(wav(pcm.toByteArray()));
            String text = null;
            String why = "";
            java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();   // the main key, then the meanings key
            keys.add(pr.geminiKey());
            if (!pr.meaningKeyOwn().isEmpty()) keys.add(pr.meaningKeyOwn());
            for (String k : keys) {
                try {
                    text = Gemini.transcribe(k, "gemini-flash-lite-latest", b64, 20000, 2);   // the quickest model first
                    break;
                } catch (Gemini.KeyProblem e) {
                    why = "key";
                } catch (IOException e) {
                    why = "net";
                }
            }
            if (text != null) {
                String t = text;
                finish(() -> l.done(t));
                return;
            }
            // Gemini could not write it (busy, out of free use, or no internet): listen again with the phone's own recognizer
            String reason = why.equals("key") ? "Gemini refused the key" : "Gemini is busy right now";
            ui.post(() -> {
                if (SpeechRecognizer.isRecognitionAvailable(ctx)) {
                    l.again(reason + " \u2014 say it again, the phone is listening");
                    builtIn(false);
                } else finish(() -> l.failed(reason + ". Check the internet and try again."));
            });
        }, "voice").start();
    }

    private static AudioRecord open(int source) {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        try {
            AudioRecord r = new AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE * 2));
            if (r.getState() == AudioRecord.STATE_INITIALIZED) return r;
            r.release();
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    private static byte[] wav(byte[] pcm) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(pcm.length + 44);
        int len = pcm.length;
        writeStr(o, "RIFF");
        writeInt(o, 36 + len);
        writeStr(o, "WAVE");
        writeStr(o, "fmt ");
        writeInt(o, 16);
        writeShort(o, 1);
        writeShort(o, 1);
        writeInt(o, RATE);
        writeInt(o, RATE * 2);
        writeShort(o, 2);
        writeShort(o, 16);
        writeStr(o, "data");
        writeInt(o, len);
        o.write(pcm, 0, len);
        return o.toByteArray();
    }

    private static void writeStr(ByteArrayOutputStream o, String s) {
        for (int i = 0; i < s.length(); i++) o.write(s.charAt(i));
    }

    private static void writeInt(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
        o.write((v >> 8) & 0xFF);
        o.write((v >> 16) & 0xFF);
        o.write((v >> 24) & 0xFF);
    }

    private static void writeShort(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
        o.write((v >> 8) & 0xFF);
    }

    // ---------------------------------------------------------------- the phone's own recognizer, no pop-up

    private String lastPartial = "";
    private final StringBuilder said = new StringBuilder();   // everything heard so far in this session
    private volatile boolean listening;
    private int errorsInRow;
    private Intent listenIntent;

    private void finishSaid() {
        if (!running) return;
        String t = (said + " " + lastPartial).trim();
        if (sr != null) sr.cancel();
        finish(() -> l.done(t));
    }

    private void keep(String t) {
        if (t != null && !t.trim().isEmpty()) {
            if (said.length() > 0) said.append(' ');
            said.append(t.trim());
        }
        lastPartial = "";
    }

    /** Silence ended the engine's listen but you haven't tapped again: quietly listen on. */
    private void listenAgain(long delay) {
        ui.postDelayed(() -> {
            if (!running || sr == null) return;
            if (stopNow) { finishSaid(); return; }
            listening = true;
            try {
                sr.startListening(listenIntent);
            } catch (RuntimeException e) {
                listening = false;
                finishSaid();
            }
        }, delay);
    }

    /** Google's own speech engine when it is on the phone (the best and quickest), else the phone's default one. */
    private android.content.ComponentName googleEngine() {
        try {
            java.util.List<android.content.pm.ResolveInfo> list = ctx.getPackageManager()
                    .queryIntentServices(new Intent(android.speech.RecognitionService.SERVICE_INTERFACE), 0);
            String[] best = {"com.google.android.googlequicksearchbox", "com.google.android.tts", "com.google.android.as"};
            for (String pkg : best)
                for (android.content.pm.ResolveInfo r : list)
                    if (r.serviceInfo != null && pkg.equals(r.serviceInfo.packageName))
                        return new android.content.ComponentName(r.serviceInfo.packageName, r.serviceInfo.name);
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    /**
     * The phone's engine: listens until the second tap (pauses don't end it), nothing is written while you speak,
     * then the whole sentence is written at once.
     * @param offline first try on the phone itself (quickest); if that language isn't there, the same engine online
     */
    private void builtIn(boolean offline) {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            finish(() -> l.failed("This phone has no speech recognition. Add a Gemini key in Settings for voice typing."));
            return;
        }
        if (sr != null) {
            sr.destroy();
            sr = null;
        }
        lastPartial = "";
        errorsInRow = 0;
        android.content.ComponentName g = googleEngine();
        try {
            sr = g != null ? SpeechRecognizer.createSpeechRecognizer(ctx, g) : SpeechRecognizer.createSpeechRecognizer(ctx);
        } catch (RuntimeException e) {
            sr = SpeechRecognizer.createSpeechRecognizer(ctx);
        }
        long began = System.currentTimeMillis();
        sr.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle b) { }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float v) { }
            @Override public void onBufferReceived(byte[] b) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onEvent(int t, Bundle b) { }

            @Override
            public void onPartialResults(Bundle b) {
                ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (r != null && !r.isEmpty() && !r.get(0).trim().isEmpty()) lastPartial = r.get(0);   // kept, not shown
            }

            @Override
            public void onResults(Bundle b) {
                listening = false;
                errorsInRow = 0;
                ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                keep(r != null && !r.isEmpty() && !r.get(0).trim().isEmpty() ? r.get(0) : lastPartial);
                if (stopNow || System.currentTimeMillis() - began > 180000) finishSaid();
                else listenAgain(60);
            }

            @Override
            public void onError(int e) {
                listening = false;
                // 4 server, 11 disconnected, 12 language not supported, 13 language not downloaded, 14 can't check
                boolean offlineMissing = e == 4 || e == 11 || e == 12 || e == 13 || e == 14;
                if (offline && offlineMissing && said.length() == 0 && lastPartial.isEmpty() && !stopNow) {
                    ui.post(() -> builtIn(false));             // no offline English on this phone: the same engine online
                    return;
                }
                keep(lastPartial);
                if (stopNow) { finishSaid(); return; }
                if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    listenAgain(60);                           // just a pause: listen on
                    return;
                }
                if ((e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || e == SpeechRecognizer.ERROR_CLIENT) && ++errorsInRow <= 3) {
                    listenAgain(300);
                    return;
                }
                if (said.length() > 0) { finishSaid(); return; }   // it already heard you: write that
                Prefs pr = new Prefs(ctx);
                if (!pr.geminiKey().isEmpty() && e != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    if (sr != null) {
                        sr.destroy();
                        sr = null;
                    }
                    ui.post(() -> {                            // the phone's engine failed: Gemini instead
                        l.again("Say it again \u2014 listening another way");
                        recordForGemini(pr);
                    });
                    return;
                }
                if (e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT)
                    finish(() -> l.failed("Voice typing needs the internet on this phone."));
                else if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
                    finish(() -> l.failed("Allow the microphone for World Newspaper (and for the Google app) to use voice typing."));
                else if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || e == SpeechRecognizer.ERROR_CLIENT)
                    finish(() -> l.failed("The phone's voice typing is busy. Wait a moment and tap \uD83C\uDFA4 again."));
                else finish(() -> l.failed("Voice typing did not work (error " + e + "). Try again."));
            }
        });
        listenIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offline)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 10000L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 10000L)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.getPackageName());
        listening = true;
        sr.startListening(listenIntent);
    }

    private void finish(Runnable r) {
        ui.post(() -> {
            running = false;
            if (sr != null) {
                sr.destroy();
                sr = null;
            }
            r.run();
        });
    }
}
