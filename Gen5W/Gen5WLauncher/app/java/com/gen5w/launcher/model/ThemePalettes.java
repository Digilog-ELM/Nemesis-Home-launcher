package com.gen5w.launcher.model;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Optional colour palettes inside one theme.
 *
 * A layout.json may declare
 * <pre>
 *   "palettes": [
 *     {"id": "teal", "name": "Teal", "colors": {"accent": "#FF2DD4BF", "card": "#E60C2226", ...}},
 *     {"id": "red",  "name": "Red", "colors": {...}}
 *   ]
 * </pre>
 * and then use {@code "@{accent}"} wherever a colour string is expected, {@code {palette}} inside
 * asset paths (e.g. {@code "icons/{palette}/seat.svg"}) and {@code {palette_name}} in titles.
 * The tokens are expanded in the layout text before it is parsed, so every widget type and
 * asset reference works without further changes. The selection is remembered per theme id;
 * the theme action {@code {"type": "cycle_palette"}} steps to the next palette.
 */
public final class ThemePalettes {
    private static final String PREF_PREFIX = "palette_index_";
    private static final Pattern TOKEN = Pattern.compile("@\\{([A-Za-z0-9_]+)\\}");
    private static final Map<String, Integer> SELECTED = new ConcurrentHashMap<String, Integer>();
    private static volatile SharedPreferences prefs;

    private ThemePalettes() {
    }

    public static void init(SharedPreferences p) {
        prefs = p;
    }

    public static int selectedIndex(String themeId, int count) {
        if (count <= 0) {
            return 0;
        }
        String key = themeId == null ? "" : themeId;
        Integer idx = SELECTED.get(key);
        if (idx == null) {
            SharedPreferences p = prefs;
            idx = Integer.valueOf(p != null ? p.getInt(PREF_PREFIX + key, 0) : 0);
            SELECTED.put(key, idx);
        }
        int i = idx.intValue();
        return (i >= 0 && i < count) ? i : 0;
    }

    /** Steps to the next palette and returns its index. */
    public static int cycle(String themeId, int count) {
        if (count <= 1) {
            return 0;
        }
        int next = (selectedIndex(themeId, count) + 1) % count;
        String key = themeId == null ? "" : themeId;
        SELECTED.put(key, Integer.valueOf(next));
        SharedPreferences p = prefs;
        if (p != null) {
            p.edit().putInt(PREF_PREFIX + key, next).commit(); // survives the activity restart that follows
        }
        return next;
    }

    /** Selects a palette by index (e.g. for a drive mode) and saves it. */
    public static void select(String themeId, int index) {
        String key = themeId == null ? "" : themeId;
        SELECTED.put(key, Integer.valueOf(index));
        SharedPreferences p = prefs;
        if (p != null) {
            p.edit().putInt(PREF_PREFIX + key, index).commit();
        }
    }

    /** Expands palette tokens in a layout text. Returns the text unchanged when it declares no palettes. */
    static String expand(String jsonText, JSONObject palette) {
        if (palette == null) {
            return jsonText;
        }
        String out = jsonText;
        JSONObject colors = palette.optJSONObject("colors");
        if (colors != null) {
            // Replace each "@{name}" token with the palette's value for name (tokens without a value stay).
            Matcher m = TOKEN.matcher(out);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                String value = colors.optString(m.group(1), "");
                m.appendReplacement(sb, Matcher.quoteReplacement(value.isEmpty() ? m.group(0) : value));
            }
            m.appendTail(sb);
            out = sb.toString();
        }
        out = out.replace("{palette}", safeId(palette.optString("id", "p")));
        out = out.replace("{palette_name}", jsonEscape(palette.optString("name", palette.optString("id", ""))));
        return out;
    }

    static JSONArray palettesOf(JSONObject layout) {
        JSONArray arr = layout.optJSONArray("palettes");
        return (arr != null && arr.length() > 0) ? arr : null;
    }

    private static String safeId(String id) {
        String s = id == null ? "" : id.replaceAll("[^A-Za-z0-9_-]", "");
        return s.isEmpty() ? "p" : s;
    }

    private static String jsonEscape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
