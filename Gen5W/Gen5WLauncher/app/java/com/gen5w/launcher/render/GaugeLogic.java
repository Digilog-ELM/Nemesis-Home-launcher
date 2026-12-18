package com.gen5w.launcher.render;

/**
 * Plain-Java rules shared by the center cluster gauge and the fuel card (no Android classes,
 * so the host tests can check them): gesture classification, mode/design cycling, the 3 s
 * reading cache, and the valid ranges of the fuel signals.
 */
public final class GaugeLogic {
    public static final int STYLE_COUNT = 4;   // sporty ring, dual arc HUD, classic needle, big digital
    public static final int MODE_SPEED = 0;
    public static final int MODE_RPM = 1;
    public static final int MODE_COMBO = 2;
    public static final int MODE_COUNT = 3;

    public static final int GESTURE_NONE = 0;
    public static final int GESTURE_TAP = 1;
    public static final int GESTURE_NEXT_STYLE = 2;
    public static final int GESTURE_PREV_STYLE = 3;

    public static final float SWIPE_PX = 75f;
    public static final float TAP_SLOP_PX = 26f;
    public static final long CACHE_MS = 3000L;
    public static final float EV_RPM_BELOW = 50f;
    public static final int LOW_FUEL_PERCENT = 15;

    private GaugeLogic() {
    }

    public static int nextMode(int mode) {
        return norm(mode + 1, MODE_COUNT);
    }

    public static int norm(int v, int count) {
        return ((v % count) + count) % count;
    }

    /** dx/dy: finger movement from down to up, in screen px. Left swipe = next design. */
    public static int classify(float dx, float dy) {
        float ax = Math.abs(dx), ay = Math.abs(dy);
        if (ax >= SWIPE_PX && ax > ay * 1.25f) {
            return dx < 0 ? GESTURE_NEXT_STYLE : GESTURE_PREV_STYLE;
        }
        if (ax <= TAP_SLOP_PX && ay <= TAP_SLOP_PX) {
            return GESTURE_TAP;
        }
        return GESTURE_NONE;
    }

    public static int styleAfter(int style, int gesture) {
        if (gesture == GESTURE_NEXT_STYLE) return norm(style + 1, STYLE_COUNT);
        if (gesture == GESTURE_PREV_STYLE) return norm(style - 1, STYLE_COUNT);
        return norm(style, STYLE_COUNT);
    }

    /** A reading taken at {@code at} still counts at {@code now} (3 s cache across view rebuilds). */
    public static boolean cacheValid(long now, long at) {
        return at > 0 && now >= at && now - at < CACHE_MS;
    }

    /** Engine stopped (EV driving or idle stop) when the rpm reads below 50. */
    public static boolean engineStopped(float rpm) {
        return rpm < EV_RPM_BELOW;
    }

    public static boolean validSpeed(float v) {
        return !Float.isNaN(v) && v >= 0f && v < 400f;
    }

    public static boolean validRpm(float v) {
        return !Float.isNaN(v) && v >= 0f && v <= 12000f;
    }

    // ---- fuel (ITM_HSCANService, read only) ----
    public static boolean validFuelLevel(int pct) {
        return pct >= 0 && pct <= 100;
    }

    public static boolean validDistanceToEmpty(int km) {
        return km >= 1 && km <= 1999;
    }

    public static boolean validLowFuelFlag(int v) {
        return v == 0 || v == 1;
    }

    public static boolean validAvgFuel(float v) {
        return !Float.isNaN(v) && v >= 0.1f && v <= 99.9f;
    }

    /** Red when the car warns (flag 1) or the level is 15 % or less. level < 0 = unknown. */
    public static boolean lowFuel(int level, int lowFlag) {
        return lowFlag == 1 || (level >= 0 && level <= LOW_FUEL_PERCENT);
    }

    // ---- OS language resolution (mode: 0=auto, 1=ko, 2=en) ----
    public static boolean resolveIsKorean(int langMode, String osLang) {
        if (langMode == 1) return true;
        if (langMode == 2) return false;
        if (osLang == null) return false;
        String s = osLang.trim().toLowerCase(java.util.Locale.US);
        return s.equals("ko") || s.startsWith("ko_") || s.startsWith("ko-");
    }

    // ---- 5 HEV status wording & colour (KO <-> EN) ----
    public static String hevStatusText(String modeCode, String rawTextKo) {
        return hevStatusText(modeCode, rawTextKo, true);
    }

    public static String hevStatusText(String modeCode, String rawTextKo, boolean korean) {
        if ("ev".equals(modeCode)) return korean ? "EV 주행 중" : "EV Mode";
        if ("hybrid".equals(modeCode)) return korean ? "하이브리드 주행 중" : "Hybrid Mode";
        if ("engine".equals(modeCode) || "engine_brake".equals(modeCode)) {
            return korean ? "엔진 주행 중" : "Engine Mode";
        }
        if ("regen".equals(modeCode) || "engine_charge".equals(modeCode) || "charging".equals(modeCode)) {
            return korean ? "충전 중 (회생 제동)" : "Charging";
        }
        return korean ? "대기 (READY)" : "Ready";
    }

    public static int hevStatusColor(String modeCode) {
        if ("ev".equals(modeCode)) return 0xFF3DDC84;
        if ("hybrid".equals(modeCode)) return 0xFF2FD3C4;
        if ("engine".equals(modeCode) || "engine_brake".equals(modeCode)) return 0xFFFF9A3D;
        if ("regen".equals(modeCode) || "engine_charge".equals(modeCode) || "charging".equals(modeCode)) {
            return 0xFF4DA3FF;
        }
        return 0xFF8A96A3;
    }
}
