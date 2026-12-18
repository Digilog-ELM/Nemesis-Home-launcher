package com.gen5w.launcher.ipc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Now-playing info from the stock Gen5W media apps.
 *
 * The stock BT audio, USB music and radio apps (and the stock HEV app) broadcast their
 * state to the stock home-screen widget. These broadcasts carry no permission, so the
 * launcher can listen to the same actions. Values are exposed to themes as telemetry keys:
 *
 *   media.source    bt | usb | radio | aa (Android Auto) | carplay
 *   media.title     song title (BT / USB)
 *   media.artist    artist
 *   media.album     album
 *   media.station   radio station / channel name
 *   media.freq      radio frequency or channel number, as sent by the radio app
 *   media.playstate play state as sent by the app
 *   media.now       one-line "what is playing": title, or the station name for radio
 *   media.playing   1 while music plays (radio: while not muted), else 0
 *   media.sub       second line: artist for music, frequency for radio
 *   media.progress  0..1000 position in the track (music only)
 *   media.time      "1:02 / 4:01" (music only)
 *   media.raw.<source>.<extra>  every simple extra as received (for theme debugging)
 *   hev.widget.<extra>          extras of the stock HEV widget broadcast
 *
 * Extra names come from the stock app code on a Kia Sorento HEV (KOR V039):
 *   BT / USB music (BTAudio, HKMC_USBMusic): filename (= song title), artist_name, playstate
 *   (1 = playing, 0 = paused), audio_current_time, audio_total_time.
 *   Radio (HKMC_RadioGE): broad_name (station), frq_total ("FM 89.1"), preset_num,
 *   radio_sound_off, prev_channel_name, next_channel_name.
 * Changes are logged under the "Gen5WMedia" tag so extras can be confirmed on other units.
 */
public final class MediaInfoStore {
    private static final String TAG = "Gen5WMedia";

    public static final String ACTION_BT = "com.hkmc.audio.btaudio.widgetupdate";
    public static final String ACTION_USB = "com.hkmc.audio.usb.widgetupdate";
    public static final String ACTION_RADIO = "com.hkmc.radio.widgetupdate";
    public static final String ACTION_AA = "com.hkmc.gpmaudio.widgetupdate";
    public static final String ACTION_CARPLAY = "com.hkmc.dipoaudio.widgetupdate";
    public static final String ACTION_DAB = "com.hkmc.radio.dab.widgetupdate";
    public static final String ACTION_HEV = "com.hkmc.intent.action.hev_update";
    public static final String ACTION_REQUEST_WIDGET = "com.hkmc.request.widgetupdate";
    public static final String ACTION_REQUEST_HEV = "com.hkmc.intent.action.request_hev_update";

    private static final long REFRESH_MIN_INTERVAL_MS = 10000L;
    private static final int MAX_RAW_EXTRAS = 40;
    private static final int MAX_VALUE_LEN = 160;

    /** A music source may take over from the current one only while playing, or once the current one went quiet. */
    private static final long SOURCE_STALE_MS = 4000L;

    private static final Map<String, String> VALUES = new ConcurrentHashMap<String, String>();
    private static final Map<String, Long> LAST_SEEN = new ConcurrentHashMap<String, Long>();
    private static volatile String lastLogged = "";
    private static volatile long lastRefreshMs = 0L;

    private MediaInfoStore() {
    }

    public static IntentFilter filter() {
        IntentFilter f = new IntentFilter();
        f.addAction(ACTION_BT);
        f.addAction(ACTION_USB);
        f.addAction(ACTION_RADIO);
        f.addAction(ACTION_AA);
        f.addAction(ACTION_CARPLAY);
        f.addAction(ACTION_DAB);
        f.addAction(ACTION_HEV);
        return f;
    }

    public static BroadcastReceiver newReceiver() {
        return new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                try {
                    handle(intent);
                } catch (Throwable t) {
                    Log.w(TAG, "could not read broadcast " + (intent == null ? "null" : intent.getAction()) + ": " + t);
                }
            }
        };
    }

    /** Ask the stock apps to re-send their current state (throttled). */
    public static void requestRefresh(Context context) {
        long now = SystemClock.elapsedRealtime();
        if (lastRefreshMs != 0L && (now - lastRefreshMs) < REFRESH_MIN_INTERVAL_MS) {
            return;
        }
        lastRefreshMs = now;
        try {
            context.sendBroadcast(new Intent(ACTION_REQUEST_WIDGET));
            context.sendBroadcast(new Intent(ACTION_REQUEST_HEV));
        } catch (Throwable t) {
            Log.w(TAG, "refresh request failed: " + t);
        }
    }

    /** Copy the current media values into a telemetry map, dropping media keys that are gone. */
    public static void mergeInto(Map<String, String> dst) {
        Iterator<Map.Entry<String, String>> it = dst.entrySet().iterator();
        while (it.hasNext()) {
            String k = it.next().getKey();
            if ((k.startsWith("media.") || k.startsWith("hev.widget.")) && !VALUES.containsKey(k)) {
                it.remove();
            }
        }
        dst.putAll(VALUES);
        boolean radio = isRadioSource();
        boolean ko = com.gen5w.launcher.render.AppLang.isKorean();
        if (ko) {
            dst.put("media.prev_label", radio ? "\uc774\uc804 \ucc44\ub110" : "\uc774\uc804\uace1");
            dst.put("media.center_label", radio ? "\uc74c\uc18c\uac70" : "\uc7ac\uc0dd/\uc815\uc9c0");
            dst.put("media.next_label", radio ? "\ub2e4\uc74c \ucc44\ub110" : "\ub2e4\uc74c\uace1");
        } else {
            dst.put("media.prev_label", radio ? "Prev Ch" : "Prev");
            dst.put("media.center_label", radio ? "Mute" : "Play / Pause");
            dst.put("media.next_label", radio ? "Next Ch" : "Next");
        }
        dst.put("media.playing", isPlaying(dst.get("audio.muted")) ? "1" : "0");
    }

    static boolean isPlaying(String audioMuted) {
        String src = VALUES.get("media.source");
        if (src == null) {
            return false;
        }
        if ("radio".equals(src)) {
            boolean muted = "1".equals(audioMuted) || "MUTED".equalsIgnoreCase(audioMuted)
                    || truthy(VALUES.get("media.raw.radio.radio_sound_off"));
            return !muted;
        }
        return truthy(VALUES.get("media.playstate"));
    }

    static boolean truthy(String v) {
        if (v == null) return false;
        String t = v.trim();
        return "1".equals(t) || "true".equalsIgnoreCase(t) || "play".equalsIgnoreCase(t) || "playing".equalsIgnoreCase(t);
    }

    public static String currentSource() {
        return VALUES.get("media.source");
    }

    public static boolean isPlayingNow() {
        return truthy(VALUES.get("media.playstate"));
    }

    static boolean isRadioSource() {
        return "radio".equals(VALUES.get("media.source"));
    }

    /**
     * Theme command "media_center": play/pause for music sources, mute toggle for radio
     * (broadcast radio cannot pause). Other commands pass through unchanged.
     */
    public static String resolveCarCommand(String cmd) {
        if (cmd != null && "media_center".equalsIgnoreCase(cmd.trim())) {
            return isRadioSource() ? "volume_mute_toggle" : "media_play_pause";
        }
        return cmd;
    }

    private static void handle(Intent intent) {
        CarPlayFix.before(intent);
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        Bundle b = intent.getExtras();
        if (action == null || b == null) {
            return;
        }
        Map<String, String> extras = readSimpleExtras(b);

        if (ACTION_HEV.equals(action)) {
            clearPrefix("hev.widget.");
            for (Map.Entry<String, String> e : extras.entrySet()) {
                VALUES.put("hev.widget." + e.getKey(), e.getValue());
            }
            return;
        }

        String source = sourceOf(action);
        if (source == null) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        String current = VALUES.get("media.source");
        LAST_SEEN.put(source, now);
        if (!source.equals(current) && current != null) {
            boolean takeOver = "radio".equals(source)
                    || truthy(firstOf(extras, "playstate", "play_state", "play"))
                    || isStale(current, now);
            if (!takeOver) {
                return; // e.g. a paused BT phone still sending position updates while the radio plays
            }
        }
        if (!source.equals(current)) {
            clearPrefix("media.");
        }
        clearPrefix("media.raw." + source + ".");
        for (Map.Entry<String, String> e : extras.entrySet()) {
            VALUES.put("media.raw." + source + "." + e.getKey(), e.getValue());
        }
        VALUES.put("media.source", source);

        putFirst("media.title", extras, "filename", "title_name", "title", "song_title", "song_name", "track_name");
        putFirst("media.artist", extras, "artist_name", "artist");
        putFirst("media.album", extras, "album_name", "album");
        putFirst("media.station", extras, "broad_name", "channel_name", "station_name", "ps_name", "dab_ps_name", "mb_channel_name");
        putFirst("media.freq", extras, "frq_total", "frequency", "freq", "frq", "channel_no");
        putFirst("media.playstate", extras, "playstate", "play_state", "play");
        putFirst("media.pos_raw", extras, "audio_current_time", "current_time", "position");
        putFirst("media.dur_raw", extras, "audio_total_time", "total_time", "duration");
        updateProgress("radio".equals(source));
        String sub = "radio".equals(source)
                ? firstNonEmpty(VALUES.get("media.freq"), null)
                : firstNonEmpty(VALUES.get("media.artist"), VALUES.get("media.album"));
        if (sub != null) {
            VALUES.put("media.sub", sub);
        } else {
            VALUES.remove("media.sub");
        }

        String nowText = "radio".equals(source)
                ? firstNonEmpty(VALUES.get("media.station"), VALUES.get("media.freq"))
                : firstNonEmpty(VALUES.get("media.title"), VALUES.get("media.station"));
        if (nowText != null) {
            VALUES.put("media.now", nowText);
        } else {
            VALUES.remove("media.now");
        }

        String summary = source + "|" + VALUES.get("media.now") + "|" + VALUES.get("media.artist") + "|" + VALUES.get("media.playstate");
        if (!summary.equals(lastLogged)) {
            lastLogged = summary;
            Log.i(TAG, action + " " + extras);
        }
    }

    /** Track position from the stock widget extras; values above 10 hours are taken as milliseconds. */
    static void updateProgress(boolean radio) {
        long pos = parseLong(VALUES.get("media.pos_raw"));
        long dur = parseLong(VALUES.get("media.dur_raw"));
        if (radio || dur <= 0 || pos < 0) {
            VALUES.put("media.progress", "0");
            VALUES.put("media.time", " "); // blank label instead of the "--" placeholder
            return;
        }
        boolean millis = dur > 36000L;
        long posS = millis ? pos / 1000L : pos;
        long durS = millis ? dur / 1000L : dur;
        if (posS > durS) posS = durS;
        VALUES.put("media.progress", String.valueOf(durS == 0 ? 0 : (posS * 1000L) / durS));
        VALUES.put("media.time", clock(posS) + " / " + clock(durS));
    }

    static String clock(long sec) {
        long h = sec / 3600L, m = (sec % 3600L) / 60L, s = sec % 60L;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s)
                : String.format(java.util.Locale.US, "%d:%02d", m, s);
    }

    private static long parseLong(String v) {
        if (v == null) return -1;
        try {
            return Long.parseLong(v.trim());
        } catch (NumberFormatException e) {
            try {
                return (long) Double.parseDouble(v.trim());
            } catch (NumberFormatException e2) {
                return -1;
            }
        }
    }

    private static String sourceOf(String action) {
        if (ACTION_BT.equals(action)) return "bt";
        if (ACTION_USB.equals(action)) return "usb";
        if (ACTION_RADIO.equals(action) || ACTION_DAB.equals(action)) return "radio";
        if (ACTION_AA.equals(action)) return "aa";
        if (ACTION_CARPLAY.equals(action)) return "carplay";
        return null;
    }

    /**
     * "aa" or "carplay": whichever phone projection sent media info most recently in this
     * session, or null if neither has (no phone projected since the launcher started).
     */
    public static String lastProjectionSource() {
        Long aa = LAST_SEEN.get("aa");
        Long cp = LAST_SEEN.get("carplay");
        if (aa == null && cp == null) return null;
        if (cp == null) return "aa";
        if (aa == null) return "carplay";
        return cp.longValue() > aa.longValue() ? "carplay" : "aa";
    }

    private static boolean isStale(String source, long now) {
        if (CarPlayFix.keepFresh(source)) return false;
        Long seen = LAST_SEEN.get(source);
        return seen == null || (now - seen.longValue()) > SOURCE_STALE_MS;
    }

    private static String firstOf(Map<String, String> extras, String... names) {
        for (String n : names) {
            String v = extras.get(n);
            if (v != null && !v.isEmpty()) return v;
        }
        return null;
    }

    private static Map<String, String> readSimpleExtras(Bundle b) {
        Map<String, String> out = new java.util.LinkedHashMap<String, String>();
        int n = 0;
        for (String key : b.keySet()) {
            if (n >= MAX_RAW_EXTRAS) {
                break;
            }
            Object v = b.get(key);
            if (v instanceof CharSequence || v instanceof Number || v instanceof Boolean || v instanceof Character) {
                String s = String.valueOf(v).trim();
                if (s.length() > MAX_VALUE_LEN) {
                    s = s.substring(0, MAX_VALUE_LEN);
                }
                out.put(key, s);
                n++;
            }
        }
        return out;
    }

    private static void putFirst(String dstKey, Map<String, String> extras, String... names) {
        for (String name : names) {
            String v = extras.get(name);
            if (v != null && !v.isEmpty() && !"null".equalsIgnoreCase(v)) {
                VALUES.put(dstKey, v);
                return;
            }
        }
    }

    private static String firstNonEmpty(String a, String b) {
        if (a != null && !a.isEmpty()) return a;
        if (b != null && !b.isEmpty()) return b;
        return null;
    }

    private static void clearPrefix(String prefix) {
        for (String k : VALUES.keySet()) {
            if (k.startsWith(prefix)) {
                VALUES.remove(k);
            }
        }
    }
}
