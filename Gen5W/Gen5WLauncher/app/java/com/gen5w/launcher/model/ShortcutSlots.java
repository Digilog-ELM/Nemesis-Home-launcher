package com.gen5w.launcher.model;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * User-arranged shortcut tiles. A theme lists the shortcuts it offers and which one sits in
 * each slot by default:
 * <pre>
 *   "shortcutCatalog": [{"id": "climate", "title": "...", "widget": {...tile...}}, ...],
 *   "shortcutSlots":   [{"slot": "s1", "option": "climate"}, ...]
 * </pre>
 * and puts the string "@@slot:s1@@" where the tile goes. The user's choice per slot is kept
 * in preferences; the placeholders are replaced in the layout text before it is parsed.
 */
public final class ShortcutSlots {
    private static final String PREF_PREFIX = "shortcut_slots_";
    private static SharedPreferences prefs;

    /** What a theme offers, for the editor. */
    public static final class Option {
        public final String id, title;

        Option(String id, String title) {
            this.id = id;
            this.title = title;
        }
    }

    private ShortcutSlots() {
    }

    public static void init(SharedPreferences p) {
        prefs = p;
    }

    /** Replaces the slot placeholders with the chosen tiles. Unchanged when the theme has no catalog. */
    static String expand(String jsonText, JSONObject layout, String themeId, ThemePack pack) {
        JSONArray catalog = layout.optJSONArray("shortcutCatalog");
        JSONArray slots = layout.optJSONArray("shortcutSlots");
        if (catalog == null || slots == null) return jsonText;
        Map<String, String> widgets = new HashMap<String, String>();
        for (int i = 0; i < catalog.length(); i++) {
            JSONObject o = catalog.optJSONObject(i);
            if (o == null || o.optJSONObject("widget") == null) continue;
            String id = o.optString("id", "");
            widgets.put(id, o.optJSONObject("widget").toString());
            pack.shortcutOptions.add(new Option(id, o.optString("title", id)));
        }
        Map<String, String> chosen = load(themeId);
        String out = jsonText;
        for (int i = 0; i < slots.length(); i++) {
            JSONObject s = slots.optJSONObject(i);
            if (s == null) continue;
            String slot = s.optString("slot", "");
            String opt = chosen.containsKey(slot) ? chosen.get(slot) : s.optString("option", "");
            if (!widgets.containsKey(opt)) opt = s.optString("option", "");
            String w = widgets.get(opt);
            if (slot.isEmpty() || w == null) continue;
            pack.shortcutSlotIds.add(slot);
            pack.shortcutAssigned.put(slot, opt);
            // the tile takes the slot as its id and remembers the slot for the long-press editor
            String tileJson;
            try {
                JSONObject tile = new JSONObject(w);
                tile.put("id", slot);
                tile.put("slot", slot);
                tileJson = tile.toString();
            } catch (Exception e) {
                continue;
            }
            out = out.replace("\"@@slot:" + slot + "@@\"", tileJson);
        }
        return out;
    }

    public static Map<String, String> load(String themeId) {
        Map<String, String> m = new HashMap<String, String>();
        SharedPreferences p = prefs;
        String raw = p == null ? "" : p.getString(PREF_PREFIX + (themeId == null ? "" : themeId), "");
        if (raw == null) return m;
        for (String part : raw.split(",")) {
            int eq = part.indexOf('=');
            if (eq > 0) m.put(part.substring(0, eq), part.substring(eq + 1));
        }
        return m;
    }

    /** Puts {@code option} into {@code slot}; if another slot had it, that slot gets this slot's old one. */
    public static void assign(ThemePack pack, String slot, String option) {
        Map<String, String> m = new HashMap<String, String>(pack.shortcutAssigned);
        String old = m.get(slot);
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (!e.getKey().equals(slot) && option.equals(e.getValue()) && old != null) {
                e.setValue(old);
                break;
            }
        }
        m.put(slot, option);
        save(pack.id, pack.shortcutSlotIds, m);
    }

    /** Swaps the tiles of two slots. */
    public static void swap(ThemePack pack, String a, String b) {
        Map<String, String> m = new HashMap<String, String>(pack.shortcutAssigned);
        String va = m.get(a), vb = m.get(b);
        if (va == null || vb == null) return;
        m.put(a, vb);
        m.put(b, va);
        save(pack.id, pack.shortcutSlotIds, m);
    }

    /** Back to the theme's own arrangement. */
    public static void reset(ThemePack pack) {
        SharedPreferences p = prefs;
        if (p != null) p.edit().remove(PREF_PREFIX + pack.id).commit();
    }

    private static void save(String themeId, List<String> order, Map<String, String> m) {
        StringBuilder sb = new StringBuilder();
        for (String slot : order) {
            if (!m.containsKey(slot)) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(slot).append('=').append(m.get(slot));
        }
        SharedPreferences p = prefs;
        if (p != null) p.edit().putString(PREF_PREFIX + themeId, sb.toString()).commit();
    }

    public static List<String> copy(List<String> in) {
        return new ArrayList<String>(in);
    }
}
