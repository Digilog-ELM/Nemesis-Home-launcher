package com.gen5w.launcher.ipc;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;

/**
 * CarPlay (DiPO) fixes for the media card.
 *
 * DiPO sends com.hkmc.dipoaudio.widgetupdate with the same extras as BT, but:
 *  - only the fields that changed: "playstate" is -1 when the update carries no play state, which the
 *    launcher stored as "not playing" (EQ stopped, source went stale);
 *  - no periodic updates, so after 4 s the CarPlay source counted as stale;
 *  - album art as JPEG bytes in "artwork_raw_image", not as a BT cover file.
 * This keeps the last real play state, keeps CarPlay current while it plays, and saves the art to a file
 * that the "bt.art" image binding shows while the source is carplay (or usb, which sends the same extra).
 */
public final class CarPlayFix {
    static final String DIPO = "com.hkmc.dipoaudio.widgetupdate";
    static final String USB = "com.hkmc.audio.usb.widgetupdate";
    static final File DIR = new File("/data/data/com.gen5w.launcher/cache");

    static volatile boolean carplayPlaying;
    static volatile String carplayArt = "";
    static volatile String usbArt = "";
    private static int seq;

    private CarPlayFix() {}

    // ---- play/pause for CarPlay -------------------------------------------------------------
    // The launcher sends KEYCODE_MEDIA_PLAY_PAUSE, which DiPO ignores (next/prev use the HKMC seek
    // keys and work). DiPO exports IRemoteCarPlayService (action REMOTE_CARPLAY_SERVICE, no
    // permission); its sendCommand(3, x) is the same play/pause toggle the stock split-screen widget uses.
    static final String REMOTE_ACTION = "android.intent.action.REMOTE_CARPLAY_SERVICE";
    static final String DIPO_PKG = "com.daudio.app.dipo";
    static final int CMD_PLAY_PAUSE = 3;
    private static volatile Object remote;
    private static volatile boolean binding, pendingToggle;

    private static final ServiceConnection CONN = new ServiceConnection() {
        public void onServiceConnected(ComponentName n, IBinder b) {
            try {
                Class<?> stub = Class.forName("com.hkmc.remote.media.IRemoteCarPlayService$Stub");
                remote = stub.getMethod("asInterface", IBinder.class).invoke(null, b);
            } catch (Throwable t) {
                remote = null;
            }
            binding = false;
            if (pendingToggle) {
                pendingToggle = false;
                sendToggle();
            }
        }

        public void onServiceDisconnected(ComponentName n) {
            remote = null;
            binding = false;
        }
    };

    private static Context app() {
        try {
            return (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
        } catch (Throwable t) {
            return null;
        }
    }

    /** MainActivity.onResume binds early so the first play/pause tap already works. */
    public static void ensureBound() {
        if (remote != null || binding) return;
        Context c = app();
        if (c == null) return;
        try {
            Intent i = new Intent(REMOTE_ACTION).setPackage(DIPO_PKG);
            binding = c.bindService(i, CONN, Context.BIND_AUTO_CREATE);
        } catch (Throwable t) {
            binding = false;
        }
    }

    private static void sendToggle() {
        final Object r = remote;
        if (r == null) return;
        new Thread("cp-playpause") {
            public void run() {
                try {
                    r.getClass().getMethod("sendCommand", int.class, int.class).invoke(r, CMD_PLAY_PAUSE, 0);
                    carplayPlaying = !carplayPlaying;
                } catch (Throwable t) {
                    remote = null;
                }
            }
        }.start();
    }

    /** MainActivity.dispatchCarCommand: true when handled here (CarPlay play/pause). */
    public static boolean handleCenter(String cmd) {
        if (cmd == null || !"media_center".equalsIgnoreCase(cmd.trim())) return false;
        if (!"carplay".equals(MediaInfoStore.currentSource())) return false;
        if (remote != null) {
            sendToggle();
            return true;
        }
        pendingToggle = true;
        ensureBound();
        if (!binding) {
            pendingToggle = false;
            return false;   // could not bind: fall back to the launcher's own key
        }
        return true;
    }

    /** Called first in MediaInfoStore.handle(Intent). */
    public static void before(Intent intent) {
        if (intent == null) return;
        String a = intent.getAction();
        boolean dipo = DIPO.equals(a), usb = USB.equals(a);
        if (!dipo && !usb) return;
        try {
            if (dipo) {
                ensureBound();
                int ps = intent.getIntExtra("playstate", -1);
                if (intent.hasExtra("playstate") && ps < 0) intent.removeExtra("playstate");
                if (ps == 1) carplayPlaying = true;
                else if (ps >= 0) carplayPlaying = false;
                if (intent.hasExtra("valid_media") && !intent.getBooleanExtra("valid_media", true)) {
                    carplayPlaying = false;
                    carplayArt = replace(carplayArt, null, "cp");
                }
            }
            if (intent.hasExtra("artwork_raw_image")) {
                byte[] b = intent.getByteArrayExtra("artwork_raw_image");
                if (dipo) carplayArt = replace(carplayArt, b, "cp");
                else usbArt = replace(usbArt, b, "usb");
            }
            intent.removeExtra("artwork_raw_image");   // keep big bytes out of the raw extras map
        } catch (Throwable ignored) {
        }
    }

    /** MediaInfoStore.isStale: CarPlay sends nothing while a song plays, so it stays current while playing. */
    public static boolean keepFresh(String source) {
        return "carplay".equals(source) && carplayPlaying;
    }

    // ---- real CarPlay levels from EQ Engine --------------------------------------------------
    // EQ Engine's CarPlay watch runs inside the CarPlay app and writes /data/eqengine/cpw/live.bin
    // (0644, cpeq.h cpl_live): each buffer's RMS/peak, and a 48-band spectrum while its live view is
    // wanted. The launcher maps it read-only and draws those levels on its live EQ.
    static final String LIVE = "/data/eqengine/cpw/live.bin";
    static final File WANT = new File("/data/data/com.gen5w.launcher/files/eqlive.want");
    static final int CPL_MAGIC = 0x314c5043, NSPEC = 48, BANDS = 30;
    private static volatile Thread feed;
    private static volatile long freshAt;
    private static final float[] OUT = new float[BANDS];
    private static long wantWritten;
    private static volatile boolean active;

    /** MainActivity onResume(true)/onPause(false): the live view is asked for only while home shows. */
    public static void setActive(boolean on) {
        active = on;
        if (!on) {
            wantWritten = 0;
            new Thread("cp-eq-unwant") {
                public void run() {
                    writeWant(0);   // EqLiveKeeper stops keeping EQ Engine's live view on
                }
            }.start();
        }
    }

    /** true while EQ Engine delivered a CarPlay spectrum in the last 1.5 s. */
    public static boolean eqFresh() {
        return SystemClock.uptimeMillis() - freshAt < 1500;
    }

    /** Started by LiveAudioAnalyzer while CarPlay is the source. Reads EQ Engine's file only; no made-up levels. */
    public static synchronized void startEqFeed() {
        if (feed != null) return;
        feed = new Thread("cp-eq-feed") {
            public void run() {
                java.nio.MappedByteBuffer m = null;
                long mapTry = 0;
                int lastSpec = -1;
                while (true) {
                    try {
                        Thread.sleep(40);
                        if (!active || !"carplay".equals(MediaInfoStore.currentSource()) || !carplayPlaying) {
                            Thread.sleep(400);
                            continue;
                        }
                        long now = SystemClock.uptimeMillis();
                        if (now - wantWritten > 1000 && new File(LIVE).exists()) {
                            wantWritten = now;
                            writeWant(now);
                        }
                        if (m == null) {
                            if (now - mapTry < 3000) continue;
                            mapTry = now;
                            m = map();
                            if (m == null) continue;
                        }
                        m.order(java.nio.ByteOrder.LITTLE_ENDIAN);
                        int s1 = m.getInt(8);
                        if (m.getInt(0) != CPL_MAGIC || (s1 & 1) != 0) continue;
                        int specSeq = m.getInt(80), specMs = m.getInt(84);
                        float[] spec = new float[NSPEC];
                        for (int i = 0; i < NSPEC; i++) spec[i] = m.getInt(88 + i * 4) / 100f;
                        if (m.getInt(8) != s1) continue;
                        int nowi = (int) now;
                        boolean specFresh = specSeq != 0 && nowi - specMs < 600;
                        if (!specFresh) {
                            if (now - freshAt > 3000 && now - mapTry > 3000) m = null;   // live file made again
                            continue;
                        }
                        if (specSeq != lastSpec) {
                            lastSpec = specSeq;
                            for (int b = 0; b < BANDS; b++) {
                                double f = 50.0 * Math.pow(14000.0 / 50.0, b / (double) (BANDS - 1));
                                double pos = Math.log(f / 20.0) / Math.log(1000.0) * (NSPEC - 1);
                                int i0 = Math.max(0, Math.min(NSPEC - 2, (int) pos));
                                double t = pos - i0;
                                double db = spec[i0] * (1 - t) + spec[i0 + 1] * t;
                                put(b, (float) ((db + 66.0) / 54.0));
                            }
                        } else {
                            continue;
                        }
                        freshAt = now;
                        LiveAudioAnalyzer.pushExternalLevels(OUT);
                    } catch (InterruptedException e) {
                        return;
                    } catch (Throwable t) {
                        m = null;
                    }
                }
            }
        };
        feed.setDaemon(true);
        feed.start();
    }

    private static void put(int b, float v) {
        v = Math.max(0f, Math.min(1f, v));
        OUT[b] = v >= OUT[b] ? v : OUT[b] * 0.7f + v * 0.3f;
    }

    private static java.nio.MappedByteBuffer map() {
        java.io.RandomAccessFile f = null;
        try {
            f = new java.io.RandomAccessFile(LIVE, "r");
            if (f.length() < 4096) return null;
            return f.getChannel().map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, 4096);
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (f != null) f.close(); } catch (Throwable ignored) { }
        }
    }

    /** Tells the root keeper (svc eq-live) that the live spectrum is wanted now. */
    private static synchronized void writeWant(long now) {
        try {
            WANT.getParentFile().mkdirs();
            FileOutputStream o = new FileOutputStream(WANT);
            try {
                o.write(String.valueOf(now).getBytes());
            } finally {
                o.close();
            }
        } catch (Throwable ignored) {
        }
    }

    /** Value for an image binding: the CarPlay/USB art file in place of "bt.art" while that source plays. */
    public static String art(TelemetryModel.Snapshot s, String key, String raw) {
        if (key == null || !key.startsWith("bt.")) return raw;
        String src = s.getRaw("media.source");
        if ("carplay".equals(src)) return carplayArt.length() > 0 ? carplayArt : null;
        if ("usb".equals(src)) return usbArt.length() > 0 ? usbArt : null;
        return raw;
    }

    /** true when the binding may show its file (BT art needs source bt; CarPlay/USB art is already matched). */
    public static boolean show(TelemetryModel.Snapshot s, String key, String value) {
        if (value == null || !value.startsWith("/")) return false;
        if (key == null || !key.startsWith("bt.")) return true;
        String src = s.getRaw("media.source");
        return "bt".equals(src) || "carplay".equals(src) || "usb".equals(src);
    }

    private static synchronized String replace(String old, byte[] b, String tag) {
        if (old != null && old.length() > 0) new File(old).delete();
        if (b == null || b.length == 0) return "";
        try {
            DIR.mkdirs();
            seq++;
            File f = new File(DIR, tag + "-art-" + SystemClock.elapsedRealtime() + "-" + seq + ".jpg");
            FileOutputStream o = new FileOutputStream(f);
            try {
                o.write(b);
            } finally {
                o.close();
            }
            return f.getAbsolutePath();
        } catch (Throwable t) {
            return "";
        }
    }
}
