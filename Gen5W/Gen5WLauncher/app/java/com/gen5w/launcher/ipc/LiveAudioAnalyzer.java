package com.gen5w.launcher.ipc;

import android.media.audiofx.Visualizer;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Live equalizer levels, two states only: LIVE (real levels) and IDLE (bars sink and stay down).
 * BT/USB and other Android audio: Visualizer on session 0 while the home screen shows and music plays.
 * CarPlay: levels from EQ Engine's live file (CarPlayFix) only when it is there, otherwise IDLE.
 * Radio/DAB: always IDLE. No made-up animation. Read-only: it never changes audio.
 * All state changes go through {@link #setState}; outside levels arrive through
 * {@link #pushExternalLevels} on the one static main-thread Handler.
 */
public final class LiveAudioAnalyzer {
    public interface Listener {
        /** levels: 0..1 per band, low to high (while LIVE). */
        void onLevels(float[] levels, boolean live);

        /** LIVE: real levels; IDLE: no levels (stopped, tuner, or nothing to capture). */
        void onState(int state);
    }

    public static final int STATE_LIVE = 1;
    public static final int STATE_IDLE = 2;

    private static final String TAG = "Gen5WViz";
    public static final int BANDS = 30;
    private static final float MIN_HZ = 50f;
    private static final float MAX_HZ = 14000f;
    private static final long SILENCE_MS = 1500L;

    private static final List<Listener> LISTENERS = new ArrayList<Listener>();
    private static final float[] LEVELS = new float[BANDS];
    private static Visualizer visualizer;
    private static boolean failed;
    private static long failedAt;
    private static int state = STATE_IDLE;
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    private static boolean live;
    private static long lastSoundAt;
    private static float gain = 60f;
    /** each band's own recent peak, so treble moves as much as bass */
    private static final float[] BAND_PEAK = new float[BANDS];
    /** each band's recent average level, to make beats stand out */
    private static final float[] BAND_AVG = new float[BANDS];
    private static int[] edges;
    private static float edgesHzPerBin;
    private static int edgesBins;

    private LiveAudioAnalyzer() {
    }

    public static void addListener(Listener l) {
        if (l != null && !LISTENERS.contains(l)) LISTENERS.add(l);
    }

    public static void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    public static void clearListeners() {
        LISTENERS.clear();
    }

    /** Start or stop capture. Cheap to call every second. */
    public static void setWanted(boolean wanted) {
        update(wanted, wanted);
    }

    /**
     * wanted: the home screen shows and Android music (not the tuner) plays; playing: anything plays.
     * Called from the UI thread about once a second.
     */
    public static void update(boolean wanted, boolean playing) {
        if (failed && SystemClock.elapsedRealtime() - failedAt > 10000L) {
            failed = false; // try again now and then instead of giving up for good
        }
        String src = MediaInfoStore.currentSource();
        boolean carplay = "carplay".equals(src);
        boolean tuner = "radio".equals(src) || "dab".equals(src);
        if (wanted && !carplay && !tuner && !LISTENERS.isEmpty()) {
            start();
        } else {
            stop();
        }
        if (carplay && wanted) CarPlayFix.startEqFeed();
        boolean liveNow = playing && !tuner && (carplay ? CarPlayFix.eqFresh() : visualizer != null);
        setState(liveNow ? STATE_LIVE : STATE_IDLE);
    }

    /** The only place the state changes. */
    private static void setState(int next) {
        if (next == state) return;
        state = next;
        for (int i = 0; i < LISTENERS.size(); i++) {
            LISTENERS.get(i).onState(state);
        }
    }

    /** Levels measured outside the Visualizer (CarPlay via EQ Engine), from any thread. */
    public static void pushExternalLevels(float[] levels) {
        final float[] copy = levels.clone();
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (!"carplay".equals(MediaInfoStore.currentSource())) return;
                System.arraycopy(copy, 0, LEVELS, 0, Math.min(copy.length, BANDS));
                live = true;
                setState(STATE_LIVE);
                dispatch();
            }
        });
    }

    public static int state() {
        return state;
    }

    private static void start() {
        if (visualizer != null || failed) return;
        try {
            Visualizer v = new Visualizer(0);
            int[] range = Visualizer.getCaptureSizeRange();
            v.setCaptureSize(Math.max(range[0], Math.min(1024, range[1])));
            int rate = Math.min(Visualizer.getMaxCaptureRate(), 20000);
            v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override
                public void onWaveFormDataCapture(Visualizer vis, byte[] waveform, int samplingRate) {
                }

                @Override
                public void onFftDataCapture(Visualizer vis, byte[] fft, int samplingRate) {
                    process(fft, samplingRate);
                }
            }, rate, false, true);
            v.setEnabled(true);
            visualizer = v;
            Log.i(TAG, "live eq started, capture " + v.getCaptureSize() + " @ " + rate + " mHz");
        } catch (Throwable t) {
            failed = true; // retried after 10 s; the bars stay down (IDLE) meanwhile
            failedAt = SystemClock.elapsedRealtime();
            Log.w(TAG, "live eq unavailable: " + t);
        }
    }

    private static void stop() {
        Visualizer v = visualizer;
        visualizer = null;
        if (v != null) {
            try {
                v.setEnabled(false);
            } catch (Throwable ignored) {
            }
            try {
                v.release();
            } catch (Throwable ignored) {
            }
        }
        if (v != null && live) {
            live = false;
            java.util.Arrays.fill(LEVELS, 0f);
            dispatch();
        }
    }

    /** fft: [re0, reN/2, re1, im1, re2, im2, ...]; samplingRate in mHz. */
    static void process(byte[] fft, int samplingRateMilliHz) {
        if (fft == null || fft.length < 8) return;
        int bins = fft.length / 2;
        float hzPerBin = (samplingRateMilliHz / 1000f) / fft.length;
        if (hzPerBin <= 0f) return;
        int[] e = bandEdges(bins, hzPerBin);
        float frameMax = 0f;
        float[] raw = new float[BANDS];
        for (int b = 0; b < BANDS; b++) {
            float peak = 0f;
            for (int k = e[b]; k < e[b + 1]; k++) {
                float re = fft[2 * k];
                float im = fft[2 * k + 1];
                float mag = (float) Math.sqrt(re * re + im * im);
                if (mag > peak) peak = mag;
            }
            raw[b] = peak;
            if (peak > frameMax) frameMax = peak;
        }
        long now = SystemClock.elapsedRealtime();
        if (frameMax >= 2f) lastSoundAt = now;
        boolean nowLive = now - lastSoundAt < SILENCE_MS;
        // overall loudness, only used to ignore hiss in bands that carry almost nothing
        gain = Math.max(8f, Math.max(frameMax, gain * 0.995f));
        float hiss = Math.max(1.5f, gain * 0.025f);
        for (int b = 0; b < BANDS; b++) {
            // per-band automatic gain (half-life about 4 s at 20 frames/s): treble is judged
            // against treble, bass against bass, so the whole row moves instead of the left side
            BAND_PEAK[b] = Math.max(raw[b], BAND_PEAK[b] * 0.992f);
            float ref = Math.max(BAND_PEAK[b], hiss);
            float lvl = raw[b] <= 0f ? 0f : (float) ((20.0 * Math.log10(raw[b] / ref) + 30.0) / 30.0); // 30 dB window
            lvl = Math.max(0f, Math.min(1f, lvl));
            // beats: push rises above the band's own recent average
            BAND_AVG[b] += (lvl - BAND_AVG[b]) * 0.08f;
            float target = Math.max(0f, Math.min(1f, lvl + (lvl - BAND_AVG[b]) * 0.8f));
            float cur = LEVELS[b];
            LEVELS[b] = target > cur ? cur + (target - cur) * 0.7f : cur - (cur - target) * 0.3f;
        }
        live = nowLive;
        dispatch();
    }

    /** Log-spaced band edges in FFT bins, at least one bin per band so no two bars share a bin. */
    private static int[] bandEdges(int bins, float hzPerBin) {
        if (edges != null && edgesBins == bins && edgesHzPerBin == hzPerBin) return edges;
        int[] e = new int[BANDS + 1];
        int last = bins - 1;
        e[0] = Math.max(1, Math.round(MIN_HZ / hzPerBin));
        for (int i = 1; i <= BANDS; i++) {
            int k = Math.round((float) (MIN_HZ * Math.pow(MAX_HZ / MIN_HZ, i / (double) BANDS)) / hzPerBin);
            e[i] = Math.min(last, Math.max(e[i - 1] + 1, k));
        }
        // a coarse FFT can run out of bins at the top: pull the edges back so every band keeps one
        for (int i = BANDS; i >= 1; i--) {
            int maxHere = last - (BANDS - i);
            if (e[i] > maxHere) e[i] = maxHere;
            if (e[i - 1] >= e[i]) e[i - 1] = e[i] - 1;
        }
        if (e[0] < 1) return fallbackEdges(bins);
        edges = e;
        edgesBins = bins;
        edgesHzPerBin = hzPerBin;
        return e;
    }

    private static int[] fallbackEdges(int bins) {
        int[] e = new int[BANDS + 1];
        for (int i = 0; i <= BANDS; i++) e[i] = 1 + (int) ((long) (bins - 2) * i / BANDS);
        return e;
    }

    private static void dispatch() {
        for (int i = 0; i < LISTENERS.size(); i++) {
            LISTENERS.get(i).onLevels(LEVELS, live);
        }
    }
}
