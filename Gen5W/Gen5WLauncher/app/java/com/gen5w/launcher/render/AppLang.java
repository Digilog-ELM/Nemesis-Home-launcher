package com.gen5w.launcher.render;

import android.content.Context;
import android.content.SharedPreferences;

import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Korean / English localization for Home-Launcher (aligned with SideLauncher v0.9 AppLang).
 *  - Mode 0 (default): Auto-detect OS language (persist.sys.language -> Locale.getDefault()).
 *    Korean OS -> Korean; all other OS languages -> English.
 *  - Mode 1: Forced Korean.
 *  - Mode 2: Forced English.
 * Holding the top-right language pill switches between Korean and English and persists the choice.
 */
public final class AppLang {
    public static final int MODE_AUTO = 0;
    public static final int MODE_KO = 1;
    public static final int MODE_EN = 2;
    private static final String PREF_KEY = "lang_mode";

    private static volatile Boolean cachedKorean;

    private AppLang() {
    }

    public static void init(Context context) {
        if (context == null) return;
        isKorean(context);
    }

    public static String detectOsLanguage() {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            String prop = (String) get.invoke(null, "persist.sys.language", "");
            if (prop != null && !prop.trim().isEmpty()) {
                return prop.trim();
            }
        } catch (Throwable ignored) {
        }
        try {
            Locale loc = Locale.getDefault();
            if (loc != null && loc.getLanguage() != null && !loc.getLanguage().isEmpty()) {
                return loc.getLanguage();
            }
        } catch (Throwable ignored) {
        }
        return "en";
    }

    public static int getMode(Context context) {
        if (context == null) return MODE_AUTO;
        try {
            SharedPreferences p = context.getSharedPreferences(ClockMode.PREFS, Context.MODE_PRIVATE);
            int m = p.getInt(PREF_KEY, MODE_AUTO);
            return (m == MODE_KO || m == MODE_EN) ? m : MODE_AUTO;
        } catch (Throwable t) {
            return MODE_AUTO;
        }
    }

    public static boolean isKorean(Context context) {
        int mode = getMode(context);
        boolean ko = GaugeLogic.resolveIsKorean(mode, detectOsLanguage());
        cachedKorean = ko;
        return ko;
    }

    /** Fast lock-free read for helpers without a Context (ClockMode, MediaInfoStore, Bindings). */
    public static boolean isKorean() {
        Boolean c = cachedKorean;
        if (c != null) return c.booleanValue();
        boolean ko = GaugeLogic.resolveIsKorean(MODE_AUTO, detectOsLanguage());
        cachedKorean = ko;
        return ko;
    }

    /** Switches current effective language (KO <-> EN), persists it, and returns true if now Korean. */
    public static boolean toggle(Context context) {
        boolean nextKo = !isKorean(context);
        int nextMode = nextKo ? MODE_KO : MODE_EN;
        if (context != null) {
            try {
                context.getSharedPreferences(ClockMode.PREFS, Context.MODE_PRIVATE)
                        .edit().putInt(PREF_KEY, nextMode).apply();
            } catch (Throwable ignored) {
            }
        }
        cachedKorean = nextKo;
        return nextKo;
    }

    public static String paletteName(int index, boolean korean) {
        if (index < 0 || index >= CenterClusterGaugeView.PALETTE_NAMES.length) return "";
        if (korean) return CenterClusterGaugeView.PALETTE_NAMES[index];
        switch (index) {
            case 0: return "Teal";
            case 1: return "White";
            case 2: return "Blue";
            case 3: return "Red";
            case 4: return "Purple";
            default: return "";
        }
    }

    public static String styleName(int style, boolean korean) {
        int s = GaugeLogic.norm(style, GaugeLogic.STYLE_COUNT);
        if (korean) return CenterClusterGaugeView.STYLE_NAMES[s];
        switch (s) {
            case 0: return "1/4 Sporty Ring";
            case 1: return "2/4 Dual Arc HUD";
            case 2: return "3/4 Classic Needle";
            case 3: return "4/4 Big Digital";
            default: return "1/4 Sporty Ring";
        }
    }

    public static String modeName(int mode, boolean korean) {
        int m = GaugeLogic.norm(mode, GaugeLogic.MODE_COUNT);
        if (korean) return CenterClusterGaugeView.MODE_NAMES[m];
        switch (m) {
            case 0: return "Speed";
            case 1: return "RPM";
            case 2: return "Speed + RPM";
            default: return "Speed";
        }
    }

    /** Translates built-in Home-Launcher layout titles when English mode is active. */
    public static String localizeLayoutTitle(String title, boolean korean) {
        if (title == null || title.isEmpty() || korean) return title;
        if ("언어 · 한글".equals(title)) return "Lang · EN";
        if ("색상 · 청록".equals(title)) return "Color · Teal";
        if ("색상 · 화이트".equals(title)) return "Color · White";
        if ("색상 · 남색".equals(title)) return "Color · Blue";
        if ("색상 · 레드".equals(title)) return "Color · Red";
        if ("색상 · 퍼플".equals(title)) return "Color · Purple";
        if (title.startsWith("색상 · ")) return "Color · " + title.substring("색상 · ".length());
        if ("지금 재생 중".equals(title)) return "Now Playing";
        if (title.startsWith("배터리 ") && title.contains("주행 연비")) {
            return "Battery {hev.battery_level}/8 · Trip {hev.drive_fuel} km/L";
        }
        // Shortcuts (identical to SideLauncher v0.9 AppLang.shortcutTitle)
        if ("공조".equals(title)) return "Climate";
        if ("에어컨".equals(title)) return "A/C";
        if ("핸들 열선".equals(title)) return "Wheel Heat";
        if ("뒷유리 열선".equals(title)) return "Rear Defrost";
        if ("운전석 열선".equals(title)) return "Drv. Heat";
        if ("조수석 열선".equals(title)) return "Pass. Heat";
        if ("운전석 통풍".equals(title)) return "Drv. Vent";
        if ("조수석 통풍".equals(title)) return "Pass. Vent";
        if ("앞유리 성에".equals(title)) return "Front Defrost";
        if ("내기 순환".equals(title)) return "Recirc";
        if ("도어 잠금".equals(title)) return "Door Lock";
        // Bottom dock (6 buttons)
        if ("폰 프로젝션".equals(title)) return "Phone Projection";
        if ("하이브리드".equals(title)) return "Hybrid";
        if ("내비게이션".equals(title)) return "Navigation";
        if ("차량 설정".equals(title)) return "Vehicle Settings";
        if ("기본 홈".equals(title)) return "Stock Home";
        if ("홈 설정".equals(title)) return "Launcher Settings";
        return title;
    }
}
