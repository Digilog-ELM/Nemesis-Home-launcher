package com.gen5w.launcher.ipc;

import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.util.Log;

import java.lang.reflect.Method;

/**
 * Bluetooth-audio play/pause through the head unit's Broadcom AVRCP controller, the same call
 * the stock home-screen BT widget (Launcher_WP3) makes: sendBTAudioCommand(4 = play, 5 = pause).
 * The BT music app itself ignores KEYCODE_MEDIA_PLAY_PAUSE. Everything is reflective, so on a
 * unit without com.broadcom.bt this simply reports "not available".
 */
public final class BtAvrcp {
    private static final String TAG = "Gen5WMedia";
    private static final String CLS = "com.broadcom.bt.avrcp.BluetoothAvrcpController";
    public static final int CMD_PLAY = 4;
    public static final int CMD_PAUSE = 5;

    private static volatile Object controller;
    private static Object listener;

    private BtAvrcp() {
    }

    public static synchronized void init(Context context) {
        if (controller != null || listener != null || context == null) {
            return;
        }
        try {
            final Class<?> c = Class.forName(CLS);
            listener = new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    if (proxy != null && c.isInstance(proxy)) {
                        controller = proxy;
                        Log.i(TAG, "AVRCP controller connected");
                    }
                }

                @Override
                public void onServiceDisconnected(int profile) {
                    controller = null;
                }
            };
            Method getProxy = c.getMethod("getProxy", Context.class, BluetoothProfile.ServiceListener.class);
            getProxy.invoke(null, context.getApplicationContext(), listener);
        } catch (Throwable t) {
            listener = null;
            Log.w(TAG, "AVRCP controller unavailable: " + t);
        }
    }

    /** Sends play when paused and pause when playing. Returns false when the controller is not usable. */
    public static boolean togglePlayPause(boolean playing) {
        Object ctl = controller;
        if (ctl == null) {
            Log.w(TAG, "AVRCP controller not connected; falling back");
            return false;
        }
        try {
            Method send = ctl.getClass().getMethod("sendBTAudioCommand", int.class, int.class);
            int cmd = playing ? CMD_PAUSE : CMD_PLAY;
            Object rc = send.invoke(ctl, Integer.valueOf(cmd), Integer.valueOf(0));
            Log.i(TAG, "AVRCP sendBTAudioCommand(" + cmd + ") -> " + rc);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "AVRCP send failed: " + t);
            return false;
        }
    }

    public static synchronized void release() {
        Object ctl = controller;
        controller = null;
        listener = null;
        if (ctl != null) {
            try {
                ctl.getClass().getMethod("closeProxy").invoke(ctl);
            } catch (Throwable ignored) {
            }
        }
    }
}
