package com.gen5w.launcher.model;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Leaf node representing a visual or interactive widget in a ThemePack.
 */
public final class WidgetSpec extends LayoutNode {
    public String kind = "tile"; // tile | ev_hero | soc_ring | ring_gauge | progress_bar | text | sensor | icon | image | telemetry_badge | clock | switcher_status | action_pill | page_indicator | label | divider | spacer
    public String title = "";
    public String subtitle = "";
    public String icon = "";
    public String bitmapAsset = "";
    public String animIcon = "";
    /** Optional telemetry key: the animIcon animation only runs while this key reads "1". */
    public String animPlayKey = "";
    /**
     * Optional: swap the animIcon frames by a telemetry value, e.g.
     * {"key": "hev.mode", "cases": [{"when": "2", "asset": "anim/flow_ev"}], "default": "anim/flow_idle"}.
     */
    /** Optional live spectrum over the frame animation: {"lowColor": "#..", "highColor": "#.."}. */
    public boolean liveEq = false;
    public int liveEqLowColor = 0xFF38BDF8;
    public int liveEqHighColor = 0xFFFBBF24;
    public String animSwitchKey = "";
    public String animSwitchDefault = "";
    public java.util.Map<String, String> animSwitchCases = new java.util.HashMap<String, String>();
    public String badgeText = "";
    public String telemetryKey = "";
    public String unit = "";
    public Double minValue;
    public Double maxValue;
    public String orientation = "horizontal"; // horizontal | vertical
    public boolean showText = false;
    public boolean wrapText = false;
    public int maxLines = 1;
    /** one line that scrolls right to left when it is wider than the widget */
    public boolean marquee = false;
    public String scaleType = "fit"; // fit | cover

    public static WidgetSpec fromJson(JSONObject obj) {
        WidgetSpec w = new WidgetSpec();
        if (obj == null) {
            return w;
        }
        w.parseCommon(obj);
        w.kind = obj.optString("kind", obj.optString("type", w.kind));
        w.title = obj.optString("title", "");
        w.subtitle = obj.optString("subtitle", "");
        w.icon = obj.optString("icon", "");
        w.bitmapAsset = obj.optString("bitmapAsset", "");
        w.animIcon = obj.optString("animIcon", "");
        w.animPlayKey = obj.optString("animPlayKey", "");
        JSONObject live = obj.optJSONObject("liveEq");
        if (live != null) {
            w.liveEq = true;
            w.liveEqLowColor = WidgetStyle.parseColor(live.optString("lowColor", null), w.liveEqLowColor);
            w.liveEqHighColor = WidgetStyle.parseColor(live.optString("highColor", null), w.liveEqHighColor);
        }
        JSONObject sw = obj.optJSONObject("animSwitch");
        if (sw != null) {
            w.animSwitchKey = sw.optString("key", "");
            w.animSwitchDefault = sw.optString("default", "");
            JSONArray cases = sw.optJSONArray("cases");
            if (cases != null) {
                for (int i = 0; i < cases.length(); i++) {
                    JSONObject c = cases.optJSONObject(i);
                    if (c != null && !c.optString("when", "").isEmpty() && !c.optString("asset", "").isEmpty()) {
                        w.animSwitchCases.put(c.optString("when", ""), c.optString("asset", ""));
                    }
                }
            }
            if (w.animIcon.isEmpty()) {
                w.animIcon = w.animSwitchDefault;
            }
        }
        w.badgeText = obj.optString("badgeText", "");
        w.telemetryKey = obj.optString("telemetryKey", "");
        w.unit = obj.optString("unit", "");
        if (obj.has("minValue") && !obj.isNull("minValue")) {
            w.minValue = Double.valueOf(obj.optDouble("minValue", 0.0));
        }
        if (obj.has("maxValue") && !obj.isNull("maxValue")) {
            w.maxValue = Double.valueOf(obj.optDouble("maxValue", 100.0));
        }
        w.orientation = obj.optString("orientation", w.orientation);
        w.showText = obj.optBoolean("showText", false);
        w.wrapText = obj.optBoolean("wrapText", false);
        w.maxLines = Math.max(1, obj.optInt("maxLines", w.wrapText ? 4 : 1));
        w.marquee = obj.optBoolean("marquee", false);
        w.scaleType = obj.optString("scaleType", w.scaleType);
        return w;
    }
}
