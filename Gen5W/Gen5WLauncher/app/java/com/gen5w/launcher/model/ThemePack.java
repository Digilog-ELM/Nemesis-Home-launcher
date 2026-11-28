package com.gen5w.launcher.model;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Top-level ThemePack v1/v2 contract authored by Gen5W Studio (Windows) or bundled default.
 */
public final class ThemePack {
    public int formatVersion = 2;
    public String id = "default";
    public String name = "Gen5W Default EV";
    public String author = "Gen5WLauncher";
    public String version = "0.2.0";
    public String description = "";
    public String sourceLabel = "assets";
    public String baseDir = "";
    public int referenceWidth = 1920;
    public int referenceHeight = 720;
    /** Number of palettes declared by the theme (0 = none) and the one in use. */
    public int paletteCount = 0;
    public int paletteIndex = 0;
    public String paletteName = "";
    /** Palette ids in order, and the palette each drive mode switches to ("driveModePalettes"). */
    public java.util.List<String> paletteIds = new java.util.ArrayList<String>();
    public java.util.List<String> paletteAccents = new java.util.ArrayList<String>();
    public java.util.Map<String, String> driveModePalettes = new java.util.HashMap<String, String>();
    /** Shortcut slots (see ShortcutSlots): slot order, the option in each, and what can go there. */
    public java.util.List<String> shortcutSlotIds = new java.util.ArrayList<String>();
    public java.util.Map<String, String> shortcutAssigned = new java.util.HashMap<String, String>();
    public java.util.List<ShortcutSlots.Option> shortcutOptions = new java.util.ArrayList<ShortcutSlots.Option>();
    public ThemeTokens tokens = new ThemeTokens();
    public BackgroundSpec background = new BackgroundSpec();
    public PanelSpec root = new PanelSpec();

    public static ThemePack fromJson(String jsonText, String sourceLabel, String baseDir) throws Exception {
        JSONObject obj = new JSONObject(jsonText);
        ThemePack pack = new ThemePack();
        JSONArray palettes = ThemePalettes.palettesOf(obj);
        if (palettes != null) {
            int idx = ThemePalettes.selectedIndex(obj.optString("id", ""), palettes.length());
            JSONObject pal = palettes.optJSONObject(idx);
            if (pal != null) {
                obj = new JSONObject(ThemePalettes.expand(jsonText, pal));
                pack.paletteCount = palettes.length();
                pack.paletteIndex = idx;
                pack.paletteName = pal.optString("name", pal.optString("id", ""));
            }
            for (int i = 0; i < palettes.length(); i++) {
                JSONObject p = palettes.optJSONObject(i);
                JSONObject colors = p == null ? null : p.optJSONObject("colors");
                pack.paletteIds.add(p == null ? "" : p.optString("id", ""));
                pack.paletteAccents.add(colors == null ? "" : colors.optString("accent", ""));
            }
            JSONArray modes = obj.optJSONArray("driveModePalettes");
            if (modes != null) {
                for (int i = 0; i < modes.length(); i++) {
                    JSONObject m = modes.optJSONObject(i);
                    if (m != null && !m.optString("mode", "").isEmpty()) {
                        pack.driveModePalettes.put(m.optString("mode", "").toUpperCase(java.util.Locale.US),
                                m.optString("palette", ""));
                    }
                }
            }
        }
        if (obj.optJSONArray("shortcutCatalog") != null) {
            String expanded = ShortcutSlots.expand(obj.toString(), obj, obj.optString("id", ""), pack);
            obj = new JSONObject(expanded);
        }
                pack.formatVersion = obj.optInt("formatVersion", 1);
        pack.id = obj.optString("id", pack.id);
        pack.name = obj.optString("name", pack.name);
        pack.author = obj.optString("author", pack.author);
        pack.version = obj.optString("version", pack.version);
        pack.description = obj.optString("description", "");
        pack.sourceLabel = sourceLabel;
        pack.baseDir = baseDir == null ? "" : baseDir;
        pack.referenceWidth = Math.max(320, obj.optInt("referenceWidth", 1920));
        pack.referenceHeight = Math.max(240, obj.optInt("referenceHeight", 720));
        pack.tokens = ThemeTokens.fromJson(obj.optJSONObject("tokens"));
        pack.background = BackgroundSpec.fromJson(obj.optJSONObject("background"));

        JSONObject rootObj = obj.optJSONObject("root");
        if (rootObj != null) {
            pack.root = PanelSpec.fromJson(rootObj);
        } else if (obj.has("pages")) {
            // Support v2 packs written as top-level "pages" array directly
            JSONArray pagesArr = obj.optJSONArray("pages");
            PanelSpec pager = new PanelSpec();
            pager.id = "root_pager";
            pager.layout = "pager";
            pager.style.transparent = true;
            if (pagesArr != null) {
                for (int i = 0; i < pagesArr.length(); i++) {
                    JSONObject pObj = pagesArr.optJSONObject(i);
                    if (pObj != null) {
                        pager.children.add(PanelSpec.fromJson(pObj));
                    }
                }
            }
            pack.root = pager;
        } else {
            throw new IllegalArgumentException("ThemePack missing root panel or pages");
        }
        return pack;
    }
}
