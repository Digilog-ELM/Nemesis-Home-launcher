package com.gen5w.launcher;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Keeps the last uncaught crash in files/last_crash.txt (read-only probes can copy it to USB),
 * then hands the crash to the previous handler unchanged.
 */
final class CrashRecorder implements Thread.UncaughtExceptionHandler {
    private final File out;
    private final Thread.UncaughtExceptionHandler previous;

    private CrashRecorder(File out, Thread.UncaughtExceptionHandler previous) {
        this.out = out;
        this.previous = previous;
    }

    static void install(Context context) {
        Thread.UncaughtExceptionHandler cur = Thread.getDefaultUncaughtExceptionHandler();
        if (cur instanceof CrashRecorder) {
            return;
        }
        Thread.setDefaultUncaughtExceptionHandler(
                new CrashRecorder(new File(context.getFilesDir(), "last_crash.txt"), cur));
    }

    @Override
    public void uncaughtException(Thread thread, Throwable ex) {
        try {
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            pw.println(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())
                    + " thread=" + thread.getName());
            ex.printStackTrace(pw);
            pw.flush();
            FileOutputStream fos = new FileOutputStream(out, false);
            try {
                fos.write(sw.toString().getBytes("UTF-8"));
            } finally {
                fos.close();
            }
            out.setReadable(true, false);
        } catch (Throwable ignored) {
        }
        if (previous != null) {
            previous.uncaughtException(thread, ex);
        }
    }
}
