package com.gen5w.launcher.ipc;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Drive mode (ECO / NORMAL / SPORT / SMART ...) as far as Android sees it. The stock
 * system keeps Settings.System "drivemode_notification" next to its drive-mode pop-up;
 * whether that holds the mode is still being confirmed, so every change is logged
 * (logcat tag Gen5WDrive and files/drivemode_log.txt) and only names it recognises are
 * reported as drive.mode. Read-only.
 */
public final class DriveModeStore {
    public interface Listener {
        void onDriveModeChanged(String mode);
    }

    private static final String TAG = "Gen5WDrive";
    public static final String SETTING = "drivemode_notification";
    private static final Map<String, String> VALUES = new HashMap<String, String>();
    private static ContentObserver observer;
    private static ContentResolver resolver;
    private static Listener listener;
    private static File logFile;

    private DriveModeStore() {
    }

    public static synchronized void start(Context context, Listener l) {
        listener = l;
        if (observer != null) return;
        resolver = context.getApplicationContext().getContentResolver();
        logFile = new File(context.getFilesDir(), "drivemode_log.txt");
        observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                read(true);
            }
        };
        try {
            Uri uri = Settings.System.getUriFor(SETTING);
            resolver.registerContentObserver(uri, false, observer);
        } catch (Throwable t) {
            Log.w(TAG, "cannot watch " + SETTING + ": " + t);
        }
        read(false);
    }

    public static synchronized void stop() {
        if (observer != null && resolver != null) {
            try {
                resolver.unregisterContentObserver(observer);
            } catch (Throwable ignored) {
            }
        }
        observer = null;
        listener = null;
    }

    private static void read(boolean changed) {
        String raw = null;
        try {
            raw = Settings.System.getString(resolver, SETTING);
        } catch (Throwable ignored) {
        }
        String mode = normalize(raw);
        String prev = VALUES.get("drive.mode");
        synchronized (VALUES) {
            if (raw != null) VALUES.put("drive.mode_raw", raw); else VALUES.remove("drive.mode_raw");
            if (mode != null) VALUES.put("drive.mode", mode); else VALUES.remove("drive.mode");
        }
        note((changed ? "change " : "start ") + SETTING + "=" + raw + " -> " + mode);
        Listener l = listener;
        if (changed && l != null && mode != null && !mode.equals(prev)) {
            l.onDriveModeChanged(mode);
        }
    }

    /** Known mode names (English or Korean) in any case; anything else stays unknown (null). */
    static String normalize(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toUpperCase(Locale.US);
        if (s.contains("ECO") || s.contains("에코")) return "ECO";
        if (s.contains("SPORT") || s.contains("스포츠")) return "SPORT";
        if (s.contains("SMART") || s.contains("스마트")) return "SMART";
        if (s.contains("NORMAL") || s.contains("노멀") || s.contains("COMFORT") || s.contains("컴포트")) return "NORMAL";
        if (s.contains("SNOW") || s.contains("스노우")) return "SNOW";
        return null;
    }

    /** Mode read at start / last change, or null if unknown. */
    public static String current() {
        synchronized (VALUES) {
            return VALUES.get("drive.mode");
        }
    }

    public static void mergeInto(Map<String, String> dst) {
        synchronized (VALUES) {
            dst.putAll(VALUES);
        }
    }

    private static void note(String line) {
        Log.i(TAG, line);
        File f = logFile;
        if (f == null) return;
        FileOutputStream out = null;
        try {
            if (f.length() > 64 * 1024) f.delete(); // keep it small
            out = new FileOutputStream(f, true);
            String stamp = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date());
            out.write((stamp + " " + line + "\n").getBytes("UTF-8"));
        } catch (Throwable ignored) {
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
