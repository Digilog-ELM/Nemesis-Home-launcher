package com.gen5w.launcher.svc;

import android.os.SystemClock;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/**
 * Root service (mod "services": eq-live). While the launcher shows CarPlay music it writes
 * /data/data/com.gen5w.launcher/files/eqlive.want (its uptime ms) once a second. Then this keeps
 * EQ Engine's CarPlay watch analysing (cpeq.h: control file [4] live_until), exactly as EQ Engine's own
 * live view does: only the header's live_until [4] changes; the EQ settings are copied
 * as they are. Nothing is written while the launcher doesn't ask, or when EQ Engine isn't there.
 */
public final class EqLiveKeeper {
    static final File WANT = new File("/data/data/com.gen5w.launcher/files/eqlive.want");
    static final File CTL = new File("/data/eqengine/share/cp_eq.bin");
    static final int CPE_MAGIC = 0x31455043;

    public static void main(String[] args) throws Exception {
        runLoop();
    }

    static void startBackground() {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    runLoop();
                } catch (InterruptedException ignored) {
                }
            }
        }, "home-switcher-eqlive");
        t.setDaemon(true);
        t.start();
    }

    private static void runLoop() throws InterruptedException {
        System.out.println("eq-live keeper started");
        long lastWrite = 0;
        while (true) {
            Thread.sleep(500);
            long now = SystemClock.uptimeMillis();
            long want = readWant();
            if (want <= 0 || now - want > 3000 || now - lastWrite < 1000) continue;
            if (keep(now)) lastWrite = now;
        }
    }

    static long readWant() {
        try {
            byte[] b = read(WANT, 64);
            return b == null ? 0 : Long.parseLong(new String(b).trim());
        } catch (Throwable t) {
            return 0;
        }
    }

    static boolean keep(long now) {
        try {
            byte[] b = read(CTL, 4096);
            if (b == null || b.length < 24 || b.length % 4 != 0 || getInt(b, 0) != CPE_MAGIC) return false;
            if (getInt(b, 16) - (int) now > 1500) return true;   // EQ Engine's own live view keeps it on
            putInt(b, 16, (int) (now + 3000));
            File tmp = new File(CTL.getParentFile(), "cp_eq.bin.eqlive");
            FileOutputStream o = new FileOutputStream(tmp);
            try {
                o.write(b);
            } finally {
                o.close();
            }
            tmp.setReadable(true, false);
            return tmp.renameTo(CTL);
        } catch (Throwable t) {
            return false;
        }
    }

    static byte[] read(File f, int max) throws Exception {
        if (!f.isFile() || f.length() > max) return null;
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] b = new byte[(int) f.length()];
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            return n == b.length ? b : null;
        } finally {
            in.close();
        }
    }

    static int getInt(byte[] b, int o) {
        return (b[o] & 0xff) | (b[o + 1] & 0xff) << 8 | (b[o + 2] & 0xff) << 16 | (b[o + 3] & 0xff) << 24;
    }

    static void putInt(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >> 8);
        b[o + 2] = (byte) (v >> 16);
        b[o + 3] = (byte) (v >> 24);
    }
}
