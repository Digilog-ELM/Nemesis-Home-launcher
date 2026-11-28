package com.gen5w.launcher.ipc;

import android.media.audiofx.Visualizer;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Real-time spectrum of the head unit's output mix (Visualizer on session 0) for the live
 * equalizer. Runs only while the home screen is in front and music plays (call
 * {@link #setWanted} from the UI thread); otherwise the Visualizer is released. Read-only:
 * it never changes audio. On this unit BT music goes through Android, the radio does not.
 */
public final class LiveAudioAnalyzer {
    public interface Listener {
        /** levels: 0..1 per band, low to high (while LIVE). */
        void onLevels(float[] levels, boolean live);

        /** LIVE: real spectrum; IDLE: music stopped, bars sink and stay down; FALLBACK: use the frame animation. */
        void onState(int state);
    }

    public static final int STATE_FALLBACK = 0;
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
    private static int state = STATE_FALLBACK;
    private static boolean live;
    private static long lastSoundAt;
    private static float gain = 60f;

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
     * wanted: music that goes through Android is playing and the home screen shows;
     * playing: anything plays (radio included). Stopped or muted = IDLE (bars down);
     * playing but not capturable (radio, Visualizer unavailable) = FALLBACK.
     */
    public static void update(boolean wanted, boolean playing) {
        if (failed && SystemClock.elapsedRealtime() - failedAt > 10000L) {
            failed = false; // try again now and then instead of giving up for good
        }
        if (wanted && !LISTENERS.isEmpty()) {
            start();
        } else {
            stop();
        }
        int next = !playing ? STATE_IDLE : (visualizer != null ? STATE_LIVE : STATE_FALLBACK);
        if (next != state) {
            state = next;
            for (int i = 0; i < LISTENERS.size(); i++) {
                LISTENERS.get(i).onState(state);
            }
        }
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
            failed = true; // retried after 10 s; the frame animation stays meanwhile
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
        if (live) {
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
        float frameMax = 0f;
        float[] raw = new float[BANDS];
        for (int b = 0; b < BANDS; b++) {
            float f0 = (float) (MIN_HZ * Math.pow(MAX_HZ / MIN_HZ, b / (double) BANDS));
            float f1 = (float) (MIN_HZ * Math.pow(MAX_HZ / MIN_HZ, (b + 1) / (double) BANDS));
            int k0 = Math.max(1, (int) (f0 / hzPerBin));
            int k1 = Math.min(bins - 1, Math.max(k0, (int) (f1 / hzPerBin)));
            float peak = 0f;
            for (int k = k0; k <= k1; k++) {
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
        // slow automatic gain so quiet and loud songs both fill the bars
        gain = Math.max(8f, Math.max(frameMax, gain * 0.995f));
        for (int b = 0; b < BANDS; b++) {
            float target = Math.min(1f, (float) Math.sqrt(raw[b] / gain));
            float cur = LEVELS[b];
            LEVELS[b] = target > cur ? cur + (target - cur) * 0.6f : cur - (cur - target) * 0.18f;
        }
        live = nowLive;
        dispatch();
    }

    private static void dispatch() {
        for (int i = 0; i < LISTENERS.size(); i++) {
            LISTENERS.get(i).onLevels(LEVELS, live);
        }
    }
}
