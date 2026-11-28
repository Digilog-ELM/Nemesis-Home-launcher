package com.gen5w.launcher.svc;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Drive mode from the head unit's SystemService, which logs every SYS_DRIVE_MODE_DATA
 * (0x8140) frame: "SYS_DRIVE_MODE_DATA_M_RESP: 0x0f 0x01 0xNN ...". Byte 2 is the mode for
 * ~100 ms after the knob turns, then 0x00, so the frames are followed live from logcat
 * instead of polled. Seen on a Sorento MQ4 HEV (2026-11-28): 02 ECO, 03 SPORT, 05 SMART.
 * Read-only.
 */
final class DriveModeTail {
    private static final String MARK = "SYS_DRIVE_MODE_DATA_M_RESP:";
    private static volatile int lastCode = -1;
    private static volatile long seq = 0;
    private static Thread thread;

    private DriveModeTail() {
    }

    static synchronized void ensureStarted() {
        if (thread != null) return;
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (true) {
                    Process p = null;
                    try {
                        p = Runtime.getRuntime().exec(new String[]{"logcat", "-v", "brief", "-s", "SystemService:D"});
                        BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
                        String line;
                        while ((line = r.readLine()) != null) {
                            int i = line.indexOf(MARK);
                            if (i < 0) continue;
                            int code = parseThirdByte(line.substring(i + MARK.length()));
                            if (code > 0) {
                                lastCode = code;
                                seq++;
                            }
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
        }, "drive-mode-tail");
        thread.setDaemon(true);
        thread.start();
    }

    static int parseThirdByte(String bytes) {
        String[] parts = bytes.trim().split("\\s+");
        if (parts.length < 3) return -1;
        try {
            String b = parts[2];
            if (b.startsWith("0x") || b.startsWith("0X")) b = b.substring(2);
            return Integer.parseInt(b, 16);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    static String name(int code) {
        switch (code) {
            case 1: return "NORMAL";
            case 2: return "ECO";
            case 3: return "SPORT";
            case 5: return "SMART";
            default: return null;
        }
    }

    static int lastCode() {
        return lastCode;
    }
}
