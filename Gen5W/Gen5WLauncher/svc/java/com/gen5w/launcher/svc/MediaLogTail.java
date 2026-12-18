package com.gen5w.launcher.svc;

import android.content.Intent;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Two things the stock media apps only announce in logcat (seen on a Sorento HEV, 2026-11-29):
 *
 * 1. Bluetooth cover art. The AVRCP controller fetches the phone's album art over BIP into
 *    /mnt/bt_cover_art/0/&lt;handle&gt;.jpg (300x300) and logs
 *    "BluetoothAvrcpCT: onGetImageRsp(target:.., filePath=/mnt/bt_cover_art/0/N.jpg, Status=4)".
 *    The stock app deletes the file a little later, so it is copied at once to a world-readable
 *    file the launcher can load, published as bt.art.
 *
 * 2. The stock right-side media popup (com.mobis.splitscreen.right) shown on each track change
 *    while our home screen is in front. Its BT audio view accepts
 *    ACTION_SPLITSCREEN_CONTROL + EXTRA_SPLITSCREEN_CONTROL_CANCEL_OSD=true and closes the popup
 *    immediately; it is sent only for media popups and only while com.gen5w.launcher is on top.
 */
final class MediaLogTail {
    private static final String OUR_PKG = "com.gen5w.launcher";
    private static final String ART_DIR = "/data/local/tmp";
    private static final long NO_ART_CLEAR_MS = 6000L;
    private static final long MEDIA_HINT_MS = 2500L;

    private static volatile String artPath;
    private static volatile long artSeq = 0;
    private static volatile String lastTitle;
    private static volatile long trackChangedAt = 0L;
    private static volatile long artAt = 0L;
    private static volatile long mediaHintAt = 0L;
    private static volatile int popupsClosed = 0;
    private static Thread thread;

    private MediaLogTail() {
    }

    private static volatile Boolean aaConnected;

    static synchronized void ensureStarted() {
        if (thread != null) return;
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (true) {
                    Process p = null;
                    try {
                        p = Runtime.getRuntime().exec(new String[]{"logcat", "-v", "brief", "-s",
                                "BluetoothAvrcpCT:D", "BTA_BT_PLAYER_MANAGER:D", "SplitScreenViewBTAudio:D", "SplitScreen:D",
                                "AAProjection:I"});
                        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
                        String line;
                        while ((line = r.readLine()) != null) {
                            handle(line);
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        if (p != null) p.destroy();
                    }
                    try {
                        Thread.sleep(5000L); // logcat ended: start again
                    } catch (InterruptedException e) {
                        return;
                    }
                }
            }
        }, "media-log-tail");
        thread.setDaemon(true);
        thread.start();
    }

    static void handle(String line) {
        long now = SystemClock.elapsedRealtime();
        // Android Auto session up/down: "btcmSetupConnectivityConnectionStatus connectionStatus = true"
        int cs = line.indexOf("connectionStatus = ");
        if (cs >= 0 && line.contains("btcmSetupConnectivityConnectionStatus")) {
            aaConnected = line.startsWith("true", cs + 19) ? Boolean.TRUE : Boolean.FALSE;
            return;
        }
        if (line.contains("onGetImageRsp(") && line.contains("filePath=")) {
            String path = between(line, "filePath=", ",");
            if (path != null && path.startsWith("/")) copyArt(path, now);
            return;
        }
        int t = line.indexOf("entered OSD change");
        if (t >= 0) {
            mediaHintAt = now;
            int ti = line.indexOf(" title ", t);
            String title = ti >= 0 ? line.substring(ti + 7).trim() : "";
            if (!title.equals(lastTitle)) {
                lastTitle = title;
                trackChangedAt = now;
            }
            return;
        }
        if (line.contains("mOSDViewUpdate is true") || line.contains("onConnectivityStatusUpdate osd show")
                || line.contains("In showOSDView")
                // Android Auto: the connectivity view logs this 20-450 ms before each popup show
                || line.contains("Show OSD : mOsdPlayStatus")) {
            mediaHintAt = now;
            return;
        }
        if (line.contains("RightSideOsd ] show:")) {
            if (now - mediaHintAt <= MEDIA_HINT_MS && isOurLauncherOnTop()) {
                cancelPopup();
            }
        }
    }

    /** bt.art: path of the current Bluetooth cover art copy, absent when there is none. */
    static String currentArt() {
        String p = artPath;
        if (p == null) return null;
        long now = SystemClock.elapsedRealtime();
        // a new track whose art never arrived: drop the previous song's picture
        if (trackChangedAt > artAt && now - trackChangedAt > NO_ART_CLEAR_MS) {
            return null;
        }
        return p;
    }

    static int popupsClosed() {
        return popupsClosed;
    }

    /** phone.aa: "connected" / "disconnected" once Android Auto has said so, null before. */
    static String aaState() {
        Boolean c = aaConnected;
        if (c == null) return null;
        return c.booleanValue() ? "connected" : "disconnected";
    }

    private static void copyArt(String src, long now) {
        File in = new File(src);
        if (!in.isFile() || in.length() <= 0 || in.length() > 2_000_000L) return;
        long seq = ++artSeq;
        File out = new File(ART_DIR, "gen5w-btart-" + seq + ".jpg");
        FileInputStream fi = null;
        FileOutputStream fo = null;
        try {
            fi = new FileInputStream(in);
            fo = new FileOutputStream(out);
            byte[] buf = new byte[16384];
            int n;
            while ((n = fi.read(buf)) > 0) fo.write(buf, 0, n);
            fo.close();
            fo = null;
            out.setReadable(true, false);
            String old = artPath;
            artPath = out.getAbsolutePath();
            artAt = now;
            if (old != null && !old.equals(artPath)) new File(old).delete();
        } catch (Throwable t) {
            out.delete();
        } finally {
            try {
                if (fi != null) fi.close();
            } catch (Throwable ignored) {
            }
            try {
                if (fo != null) fo.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static Object am;
    private static Method getTasks;
    private static Method broadcastIntent;

    private static synchronized Object am() throws Exception {
        if (am == null) {
            Class<?> amn = Class.forName("android.app.ActivityManagerNative");
            am = amn.getMethod("getDefault").invoke(null);
            for (Method m : Class.forName("android.app.IActivityManager").getMethods()) {
                if ("getTasks".equals(m.getName()) && getTasks == null) getTasks = m;
                if ("broadcastIntent".equals(m.getName())) broadcastIntent = m;
            }
        }
        return am;
    }

    @SuppressWarnings("unchecked")
    static boolean isOurLauncherOnTop() {
        try {
            Object service = am();
            if (getTasks == null) return false;
            Class<?>[] pt = getTasks.getParameterTypes();
            Object[] args = new Object[pt.length];
            for (int i = 0; i < pt.length; i++) {
                if (pt[i] == int.class) args[i] = (i == 0) ? 1 : 0;
                else if (pt[i] == boolean.class) args[i] = false;
                else args[i] = null;
            }
            Object list = getTasks.invoke(service, args);
            if (!(list instanceof List) || ((List<Object>) list).isEmpty()) return false;
            Object info = ((List<Object>) list).get(0);
            Object top = info.getClass().getField("topActivity").get(info);
            if (top == null) return false;
            String pkg = (String) top.getClass().getMethod("getPackageName").invoke(top);
            return OUR_PKG.equals(pkg);
        } catch (Throwable t) {
            return false;
        }
    }

    private static void cancelPopup() {
        Intent i = new Intent("ACTION_SPLITSCREEN_CONTROL");
        i.putExtra("EXTRA_SPLITSCREEN_CONTROL_CANCEL_OSD", true);
        if (sendBroadcast(i)) {
            popupsClosed++;
            return;
        }
        try { // slower fallback
            Runtime.getRuntime().exec(new String[]{"/system/bin/am", "broadcast", "-a", "ACTION_SPLITSCREEN_CONTROL",
                    "--ez", "EXTRA_SPLITSCREEN_CONTROL_CANCEL_OSD", "true"});
            popupsClosed++;
        } catch (Throwable ignored) {
        }
    }

    /**
     * IActivityManager.broadcastIntent(caller, intent, resolvedType, resultTo, resultCode, resultData,
     * map, requiredPermission, appOp, serialized, sticky, userId) on Android 4.4; filled by type so a
     * slightly different signature still works: ints in order resultCode=0, appOp=-1 (none),
     * userId=-1 (all users).
     */
    private static boolean sendBroadcast(Intent intent) {
        try {
            Object service = am();
            if (broadcastIntent == null) return false;
            Class<?>[] pt = broadcastIntent.getParameterTypes();
            Object[] args = new Object[pt.length];
            int ints = 0;
            for (int i = 0; i < pt.length; i++) {
                if (pt[i] == Intent.class) args[i] = intent;
                else if (pt[i] == int.class) {
                    args[i] = ints == 0 ? 0 : -1;
                    ints++;
                } else if (pt[i] == boolean.class) args[i] = false;
                else args[i] = null;
            }
            broadcastIntent.invoke(service, args);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static String between(String s, String start, String end) {
        int a = s.indexOf(start);
        if (a < 0) return null;
        a += start.length();
        int b = s.indexOf(end, a);
        if (b < 0) b = s.indexOf(')', a);
        if (b < 0) b = s.length();
        return s.substring(a, b).trim();
    }
}
