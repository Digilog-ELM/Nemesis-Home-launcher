package com.gen5w.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.util.Log;
import android.widget.Toast;

import com.gen5w.launcher.action.AppLauncher;
import com.gen5w.launcher.audio.SafeClickSoundPlayer;
import com.gen5w.launcher.ipc.SwitcherClient;
import com.gen5w.launcher.ipc.BtAvrcp;
import com.gen5w.launcher.ipc.DriveModeStore;
import com.gen5w.launcher.ipc.LiveAudioAnalyzer;
import com.gen5w.launcher.ipc.MediaInfoStore;
import com.gen5w.launcher.model.ShortcutSlots;
import com.gen5w.launcher.model.ThemePalettes;
import com.gen5w.launcher.ipc.TelemetryModel;
import com.gen5w.launcher.model.ActionSpec;
import com.gen5w.launcher.model.LayoutNode;
import com.gen5w.launcher.model.ThemePack;
import com.gen5w.launcher.model.WidgetSpec;
import com.gen5w.launcher.render.TransformTransition;
import com.gen5w.launcher.render.AssetResolver;
import com.gen5w.launcher.render.BackgroundHostView;
import com.gen5w.launcher.render.CenterClusterGaugeView;
import com.gen5w.launcher.render.LayoutEngine;
import com.gen5w.launcher.render.ThemePackLoader;
import com.gen5w.launcher.render.ThemePackManager;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Standalone Gen5W HOME / Launcher Activity (com.gen5w.launcher/.MainActivity).
 * Declared with android:disableSS="true" so HKMC RightScreenHome suppresses split-screen overlay.
 */
public final class MainActivity extends Activity implements TelemetryModel.Listener {
    private static final String PREFS = "gen5w_launcher_prefs";
    private static final String PREF_SHOW_BAR = "show_system_bar";
    private static final String PREF_BAR_PACK_KEY = "show_system_bar_pack_key";
    private static final String PREF_BAR_PACK_DEFAULT = "show_system_bar_pack_default";
    private static final String PREF_SOUND_MODE = "sound_mode";
    private static final String PREF_BG_OVERRIDE = "bg_override";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final TelemetryModel telemetry = new TelemetryModel();
    private BroadcastReceiver mediaInfoReceiver;

    private SharedPreferences prefs;
    private SafeClickSoundPlayer soundPlayer;
    private ThemePack currentPack;
    private AssetResolver assets;
    private boolean showSystemBar = true;
    private boolean appliedSystemBar = true;
    private boolean recreatePending = false;

    private FrameLayout rootFrame;
    /** Last drive mode seen (static: survives the restart a palette change causes). */
    private static String lastDriveMode;
    /** Set once per process (= per ignition): the first start picks the colour from the drive mode, not the last trip. */
    private static boolean bootPaletteDone;
    private BackgroundHostView backgroundHost;
    private FrameLayout packLayer;
    private LayoutEngine.Bindings bindings;
    private LinearLayout deadmanBanner;
    private TextView deadmanText;
    private AppDrawerOverlay appDrawer;
    private SwitcherOverlayDialog switcherDialog;
    private StockButtonsOverlay stockButtonsOverlay;
    private CarControlOverlayDialog carControlDialog;
    private ThemedSettingsLabOverlay themedSettingsLab;

    private SwitcherClient.Status latestSwitcherStatus = new SwitcherClient.Status();
    private int lastLayoutW = 0;
    private int lastLayoutH = 0;
    private int loadedPackChangeSeq = -1;
    private boolean resumed = false;

    private final Runnable periodicTicker = new Runnable() {
        @Override
        public void run() {
            if (!resumed) {
                return;
            }
            if (bindings != null) {
                bindings.updateClock();
            }
            pollSwitcher("STATUS");
            LiveAudioAnalyzer.update(wantLiveEq(), MediaInfoStore.isPlayingNow());
            mainHandler.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        CrashRecorder.install(this);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        ThemePalettes.init(prefs);
        ShortcutSlots.init(prefs);
        BtAvrcp.init(this);
        DriveModeStore.start(this, new DriveModeStore.Listener() {
            @Override
            public void onDriveModeChanged(String mode) {
                applyDriveModePalette(mode);
            }
        });
        loadPackFromPrefs();
        if (!bootPaletteDone) {
            bootPaletteDone = true;
            String now = DriveModeStore.current(); // null when the car hasn't told us yet
            if (selectDriveModePalette(now != null ? now : "ECO")) {
                loadPackFromPrefs();
            }
        }
        showSystemBar = resolveEffectiveSystemBar();
        appliedSystemBar = showSystemBar;
        setTheme(showSystemBar ? R.style.LauncherTheme : R.style.LauncherTheme_Fullscreen);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        super.onCreate(savedInstanceState);
        com.gen5w.launcher.render.AppLang.init(this);
        soundPlayer = new SafeClickSoundPlayer(this);
        soundPlayer.setMode(prefs.getString(PREF_SOUND_MODE, currentPack.tokens.soundMode));

        applySystemBarMode();

        rootFrame = new FrameLayout(this) {
            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                if (w > 0 && h > 0 && (w != lastLayoutW || h != lastLayoutH)) {
                    final int vw = w;
                    final int vh = h;
                    post(new Runnable() {
                        @Override
                        public void run() {
                            rebuildPackView(vw, vh);
                        }
                    });
                }
            }
        };
        rootFrame.setFitsSystemWindows(false);

        backgroundHost = new BackgroundHostView(this);
        rootFrame.addView(backgroundHost, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        packLayer = new FrameLayout(this);
        rootFrame.addView(packLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        buildDeadmanBanner();
        applyBackgroundSpec();
        setContentView(rootFrame);
        applySystemBarMode();

        telemetry.setListener(this);
        try {
            mediaInfoReceiver = MediaInfoStore.newReceiver();
            registerReceiver(mediaInfoReceiver, MediaInfoStore.filter());
        } catch (Throwable t) {
            mediaInfoReceiver = null;
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        closeOverlays();
        pollSwitcher("STATUS");
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (ThemePackManager.getPackChangeSeq(this) != loadedPackChangeSeq) {
            reloadThemePack();
        }
        applySystemBarMode();
        syncHomeAnimationsAndOverlayState();
        telemetry.start();
        MediaInfoStore.requestRefresh(this);
        mainHandler.removeCallbacks(periodicTicker);
        mainHandler.post(periodicTicker);
        com.gen5w.launcher.ipc.CarPlayFix.ensureBound();
        com.gen5w.launcher.ipc.CarPlayFix.setActive(true);
        CenterClusterGaugeView.setPaletteHost(paletteHost);
    }

    /** Live equalizer only for music that goes through Android (not the tuner), while it plays. */
    private static boolean wantLiveEq() {
        String src = MediaInfoStore.currentSource();
        return src != null && !"radio".equals(src) && !"dab".equals(src) && MediaInfoStore.isPlayingNow();
    }

    @Override
    protected void onPause() {
        LiveAudioAnalyzer.setWanted(false);
        com.gen5w.launcher.ipc.CarPlayFix.setActive(false);
        resumed = false;
        mainHandler.removeCallbacks(periodicTicker);
        syncHomeAnimationsAndOverlayState();
        telemetry.stop();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        CenterClusterGaugeView.setPaletteHost(null);
        mainHandler.removeCallbacksAndMessages(null);
        BtAvrcp.release();
        DriveModeStore.stop();
        telemetry.setListener(null);
        if (mediaInfoReceiver != null) {
            try {
                unregisterReceiver(mediaInfoReceiver);
            } catch (Throwable ignored) {
            }
            mediaInfoReceiver = null;
        }
        telemetry.stop();
        if (bindings != null) {
            bindings.release();
        }
        if (backgroundHost != null) {
            backgroundHost.setPaused(true);
        }
        soundPlayer.release();
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applySystemBarMode();
        }
    }

    private String resolveActiveOverlayName() {
        if (carControlDialog != null && carControlDialog.getVisibility() == View.VISIBLE) return "car_controls";
        if (appDrawer != null && appDrawer.getVisibility() == View.VISIBLE) return "app_drawer";
        if (switcherDialog != null && switcherDialog.getVisibility() == View.VISIBLE) return "switcher";
        if (stockButtonsOverlay != null && stockButtonsOverlay.getVisibility() == View.VISIBLE) return "stock_tester";
        if (themedSettingsLab != null && themedSettingsLab.getVisibility() == View.VISIBLE) return "themed_settings";
        return "none";
    }

    private void syncHomeAnimationsAndOverlayState() {
        String ovl = resolveActiveOverlayName();
        boolean homeAnimActive = resumed && "none".equals(ovl);
        if (backgroundHost != null) {
            backgroundHost.setPaused(!homeAnimActive);
        }
        if (bindings != null) {
            bindings.setAnimationsActive(homeAnimActive);
        }
        syncTelemetryExtraKeys();
    }

    private void syncTelemetryExtraKeys() {
        Set<String> keys = LayoutEngine.collectTelemetryKeys(currentPack);
        if (carControlDialog != null && carControlDialog.getVisibility() == View.VISIBLE) {
            keys.addAll(Arrays.asList(CarControlOverlayDialog.REQUIRED_HMG_KEYS));
        }
        telemetry.setExtraKeys(keys);
    }

    @Override
    public void onBackPressed() {
        if (appDrawer != null && appDrawer.getVisibility() == View.VISIBLE && appDrawer.onBackPressed()) {
            return;
        }
        if (closeOverlays()) {
            return;
        }
        // Intentionally swallow Back at root HOME level just like stock Launcher.
    }

    @Override
    public void onTelemetryUpdated(TelemetryModel.Snapshot snapshot) {
        if (bindings != null) {
            bindings.updateTelemetry(snapshot);
        }
        if (snapshot != null) {
            com.gen5w.launcher.action.AppLauncher.phoneAa = snapshot.getRaw("phone.aa");
        }
        if (shortcutEditor != null && isMoving()) {
            // started driving while editing: close without changes (editing is for parked only)
            closeShortcutEditor(false);
            Toast.makeText(this,
                    com.gen5w.launcher.render.AppLang.isKorean(this)
                            ? "주행이 시작되어 숏컷 편집을 닫았어요"
                            : "Closed shortcut editor while driving",
                    Toast.LENGTH_SHORT).show();
        }
        String dm = snapshot == null ? null : snapshot.getRaw("drive.mode");
        if (dm != null && !dm.isEmpty() && !dm.equals(lastDriveMode)) {
            lastDriveMode = dm;
            applyDriveModePalette(dm); // also the first value: the colour follows the real mode, not the last trip
        }
        if (switcherDialog != null && switcherDialog.getVisibility() == View.VISIBLE) {
            switcherDialog.update(latestSwitcherStatus, snapshot);
        }
        if (carControlDialog != null && carControlDialog.getVisibility() == View.VISIBLE) {
            carControlDialog.update(snapshot);
        }
    }

    private void loadPackFromPrefs() {
        loadedPackChangeSeq = ThemePackManager.getPackChangeSeq(this);
        String sourceMode = prefs.getString(ThemePackLoader.PACK_PREF_SOURCE, "auto");
        currentPack = ThemePackLoader.load(this, sourceMode);
        assets = new AssetResolver(this, currentPack.baseDir);
        syncTelemetryExtraKeys();
        String bgOverride = prefs.getString(PREF_BG_OVERRIDE, "");
        if (!bgOverride.isEmpty()) {
            currentPack.background.type = bgOverride;
        }
    }

    private void applyBackgroundSpec() {
        if (backgroundHost != null && currentPack != null) {
            backgroundHost.setSpec(currentPack.background, assets);
            backgroundHost.setPaused(!(resumed && "none".equals(resolveActiveOverlayName())));
        }
    }

    private void rebuildPackView(int w, int h) {
        if (w <= 0 || h <= 0 || currentPack == null) {
            return;
        }
        lastLayoutW = w;
        lastLayoutH = h;
        if (bindings != null) {
            bindings.release();
            bindings = null;
        }
        packLayer.removeAllViews();

        LayoutEngine.Bindings[] out = new LayoutEngine.Bindings[1];
        View rendered = LayoutEngine.build(this, currentPack, assets, w, h,
                new LayoutEngine.ActionHandler() {
                    @Override
                    public void onAction(View view, LayoutNode node, ActionSpec action) {
                        handleWidgetAction(view, action);
                    }
                }, out);
        bindings = out[0];
        packLayer.addView(rendered);
        addSignature(w, h);

        if (TransformTransition.hasPending()) {
            packLayer.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    packLayer.getViewTreeObserver().removeOnPreDrawListener(this);
                    TransformTransition.playIfPending(rootFrame, packLayer);
                    return true;
                }
            });
        }

        if (bindings != null) {
            bindings.setAnimationsActive(resumed && "none".equals(resolveActiveOverlayName()));
            bindings.updateClock();
            bindings.updateTelemetry(telemetry.getLatest());
            bindings.updateSwitcher(latestSwitcherStatus);
            syncQuickToggleLabels();
        }
    }

    /** "Digilog-ELM" with an accent dot at the top-left (reference x 48, y 14..36), above the clock. */
    private void addSignature(int w, int h) {
        float sx = w / (float) currentPack.referenceWidth;
        float sy = h / (float) currentPack.referenceHeight;
        final int accent = paletteAccent(currentPack.paletteIndex);
        final float dot = 5f * Math.min(sx, sy);
        TextView sig = new TextView(this) {
            @Override
            protected void onDraw(android.graphics.Canvas c) {
                android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                p.setColor(accent);
                c.drawCircle(dot, getHeight() * 0.5f, dot, p);
                super.onDraw(c);
            }
        };
        sig.setText("Digilog-ELM");
        sig.setSingleLine(true);
        sig.setIncludeFontPadding(false);
        sig.setGravity(Gravity.CENTER_VERTICAL);
        sig.setTextColor(0x99E8EDF2);
        sig.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 17f * sy);
        sig.setTypeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD));
        sig.setPadding(Math.round(dot * 2f + 8f * sx), 0, 0, 0);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(22f * sy));
        lp.leftMargin = Math.round(48f * sx);
        lp.topMargin = Math.round(14f * sy);
        packLayer.addView(sig, lp);
    }

    private void syncQuickToggleLabels() {
        if (bindings == null) {
            return;
        }
        if (bindings.barToggleSub != null) {
            bindings.barToggleSub.setText(showSystemBar ? "Bar Shown (630p)" : "Full 1920x720");
        }
        if (bindings.soundToggleSub != null) {
            bindings.soundToggleSub.setText(soundPlayer.getModeDisplayLabel());
        }
    }

    private void handleWidgetAction(View view, ActionSpec action) {
        soundPlayer.playClick(view);
        if (action == null) {
            return;
        }
        String t = action.type;
        if ("open_car_controls".equals(t)
                || ("preset".equals(t) && "car_controls_popup".equalsIgnoreCase(action.cmd))) {
            openCarControlOverlay();
        } else if ("edit_shortcut".equals(t)) {
            openShortcutEditor(action.cmd);
        } else if ("cycle_palette".equals(t)) {
            cycleThemePalette();
        } else if ("toggle_language_tap".equals(t)) {
            Toast.makeText(this,
                    com.gen5w.launcher.render.AppLang.isKorean(this)
                            ? "길게 누르면 언어가 변경됩니다"
                            : "Hold to switch language",
                    Toast.LENGTH_SHORT).show();
        } else if ("toggle_language_hold".equals(t)) {
            boolean nowKo = com.gen5w.launcher.render.AppLang.toggle(this);
            Toast.makeText(this, nowKo ? "언어: 한국어" : "Language: English", Toast.LENGTH_SHORT).show();
            requestWindowModeRecreate();
        } else if ("car_cmd".equals(t)) {
            dispatchCarCommand(action.cmd, action.extraVal);
        } else if ("preset".equals(t) && action.cmd != null
                && action.cmd.toLowerCase(Locale.US).startsWith("car_cmd:")) {
            dispatchCarCommand(action.cmd.substring("car_cmd:".length()), action.extraVal);
        } else if ("preset".equals(t) || "launch".equals(t) || "launch_climate".equals(t) || "launch_projection".equals(t)
                || "broadcast".equals(t) || "root_broadcast".equals(t) || "root_start".equals(t) || "root_service".equals(t)) {
            AppLauncher.launchAction(this, action);
        } else if ("goto_page".equals(t)) {
            if (bindings != null) {
                bindings.navigateToPage(action.cmd);
            }
        } else if ("open_drawer".equals(t) || "open_all_apps".equals(t)) {
            openAppDrawer();
        } else if ("home_chooser".equals(t)) {
            // clears the default home and shows Android's chooser: Home-Launcher or the stock home
            pollSwitcher("PROMPT_CHOOSER");
        } else if ("open_switcher".equals(t) || "open_themes".equals(t) || "open_theme_store".equals(t)) {
            openSwitcherOverlay();
        } else if ("open_stock_tester".equals(t)) {
            openStockTesterOverlay();
        } else if ("switcher_cmd".equals(t)) {
            pollSwitcher(action.cmd);
        } else if ("toggle_bar".equals(t)) {
            showSystemBar = !showSystemBar;
            persistBarChoice(showSystemBar);
            applySystemBarMode();
            syncQuickToggleLabels();
            if (showSystemBar != appliedSystemBar) {
                requestWindowModeRecreate();
            }
        } else if ("cycle_sound".equals(t)) {
            String next = soundPlayer.cycleMode();
            prefs.edit().putString(PREF_SOUND_MODE, next).apply();
            syncQuickToggleLabels();
            Toast.makeText(this, "Click audio: " + soundPlayer.getModeDisplayLabel(), Toast.LENGTH_SHORT).show();
        } else if ("toggle_bg".equals(t)) {
            cycleBackgroundMode();
        } else if ("launch_stock".equals(t) || "launch_stock_home".equals(t)) {
            AppLauncher.launchStockHome(this);
        } else if ("reload_pack".equals(t)) {
            reloadThemePack();
        }
    }

    private void cycleBackgroundMode() {
        String cur = currentPack.background.type;
        String next;
        if ("animated_aurora".equals(cur)) next = "animated_grid";
        else if ("animated_grid".equals(cur)) next = "animated_mesh";
        else if ("animated_mesh".equals(cur)) next = "animated_frames";
        else if ("animated_frames".equals(cur)) next = "gradient";
        else if ("gradient".equals(cur)) next = "solid";
        else next = "animated_aurora";

        if ("animated_frames".equals(next) && currentPack.background.framesDir.isEmpty()) {
            currentPack.background.framesDir = "anim/wave";
        }
        currentPack.background.type = next;
        prefs.edit().putString(PREF_BG_OVERRIDE, next).apply();
        applyBackgroundSpec();
        Toast.makeText(this, "Backdrop: " + next, Toast.LENGTH_SHORT).show();
    }

    private void cycleThemePalette() {
        if (currentPack == null || currentPack.paletteCount <= 1) {
            return;
        }
        int next = (currentPack.paletteIndex + 1) % currentPack.paletteCount;
        TransformTransition.capture(packLayer, null, paletteAccent(next), !isMoving());
        ThemePalettes.cycle(currentPack.id, currentPack.paletteCount);
        requestWindowModeRecreate();
    }

    private FrameLayout shortcutEditor;

    /**
     * Long-press on a shortcut tile: swap it with another slot or put a different shortcut in it.
     * Parked only. Saved per theme (ShortcutSlots); the screen rebuilds with the new layout.
     */
    private void openShortcutEditor(final String slot) {
        if (currentPack == null || currentPack.shortcutSlotIds.isEmpty() || shortcutEditor != null) {
            return;
        }
        final boolean ko = com.gen5w.launcher.render.AppLang.isKorean(this);
        if (isMoving()) {
            Toast.makeText(this,
                    ko ? "\uc815\ucc28 \uc911\uc5d0\ub9cc \uc20f\ucef7\uc744 \ud3b8\uc9d1\ud560 \uc218 \uc788\uc5b4\uc694"
                            : "Edit shortcuts while parked only",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        final java.util.List<String> slots = currentPack.shortcutSlotIds;
        final int slotNo = slots.indexOf(slot) + 1;
        final String current = currentPack.shortcutAssigned.get(slot);
        int accent = paletteAccent(currentPack.paletteIndex);

        shortcutEditor = new FrameLayout(this);
        shortcutEditor.setBackgroundColor(0xCC000000);
        shortcutEditor.setClickable(true);
        shortcutEditor.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeShortcutEditor(false);
            }
        });
        android.widget.LinearLayout panel = new android.widget.LinearLayout(this);
        panel.setOrientation(android.widget.LinearLayout.VERTICAL);
        panel.setPadding(36, 28, 36, 28);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xF0101318);
        bg.setCornerRadius(28f);
        bg.setStroke(2, accent);
        panel.setBackground(bg);
        panel.setClickable(true);

        TextView title = new TextView(this);
        title.setText(ko ? (slotNo + "\ubc88 \uc20f\ucef7 \ud3b8\uc9d1") : ("Edit Shortcut #" + slotNo));
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 34f);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        panel.addView(title);

        panel.addView(editorLabel(ko ? "\uc790\ub9ac \ubc14\uafb8\uae30 (\ub204\ub978 \uce78\uacfc \uc704\uce58 \uad50\uccb4)" : "Swap Position (tap a slot)"));
        android.widget.LinearLayout swapRow = new android.widget.LinearLayout(this);
        for (int i = 0; i < slots.size(); i++) {
            final String other = slots.get(i);
            boolean self = other.equals(slot);
            TextView b = editorChip(String.valueOf(i + 1), self, accent);
            if (!self) {
                b.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        ShortcutSlots.swap(currentPack, slot, other);
                        closeShortcutEditor(true);
                    }
                });
            }
            swapRow.addView(b, editorChipLp(90));
        }
        panel.addView(swapRow);

        panel.addView(editorLabel(ko ? "\ub2e4\ub978 \uc20f\ucef7\uc73c\ub85c \uad50\uccb4" : "Replace With"));
        android.widget.GridLayout grid = new android.widget.GridLayout(this);
        grid.setColumnCount(4);
        for (final ShortcutSlots.Option o : currentPack.shortcutOptions) {
            String usedIn = "";
            for (String sl : slots) {
                if (o.id.equals(currentPack.shortcutAssigned.get(sl)) && !sl.equals(slot)) {
                    usedIn = "  (" + (slots.indexOf(sl) + 1) + ")";
                }
            }
            String optTitle = com.gen5w.launcher.render.AppLang.localizeLayoutTitle(o.title, ko);
            TextView b = editorChip(optTitle + usedIn, o.id.equals(current), accent);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!o.id.equals(current)) {
                        ShortcutSlots.assign(currentPack, slot, o.id);
                        closeShortcutEditor(true);
                    }
                }
            });
            grid.addView(b, editorChipLp(300));
        }
        panel.addView(grid);

        android.widget.LinearLayout bottom = new android.widget.LinearLayout(this);
        bottom.setGravity(Gravity.RIGHT);
        TextView reset = editorChip(ko ? "\uae30\ubcf8 \ubc30\uce58\ub85c" : "Reset Defaults", false, accent);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ShortcutSlots.reset(currentPack);
                closeShortcutEditor(true);
            }
        });
        TextView done = editorChip(ko ? "\ub2eb\uae30" : "Done", true, accent);
        done.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeShortcutEditor(false);
            }
        });
        bottom.addView(reset, editorChipLp(220));
        bottom.addView(done, editorChipLp(160));
        panel.addView(bottom);

        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        shortcutEditor.addView(panel, plp);
        rootFrame.addView(shortcutEditor, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void closeShortcutEditor(boolean changed) {
        if (shortcutEditor != null) {
            rootFrame.removeView(shortcutEditor);
            shortcutEditor = null;
        }
        if (changed) {
            requestWindowModeRecreate(); // the layout text is rebuilt with the new slots
        }
    }

    private TextView editorLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(0xFF9AA4B2);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 22f);
        t.setPadding(4, 22, 4, 8);
        return t;
    }

    private TextView editorChip(String text, boolean selected, int accent) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 24f);
        t.setTextColor(selected ? 0xFF0B0D12 : 0xFFE5E9F0);
        t.setPadding(18, 16, 18, 16);
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setCornerRadius(16f);
        d.setColor(selected ? accent : 0xFF1E232C);
        d.setStroke(2, selected ? accent : 0xFF39414E);
        t.setBackground(d);
        t.setSoundEffectsEnabled(false);
        return t;
    }

    private android.widget.LinearLayout.LayoutParams editorChipLp(int width) {
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(width, 72);
        lp.setMargins(6, 6, 6, 6);
        return lp;
    }

    private static final String PREF_DRIVE_PALETTE_SYNC = "drive_palette_sync";

    private boolean driveModeSyncOn() {
        return prefs == null || prefs.getBoolean(PREF_DRIVE_PALETTE_SYNC, true);
    }

    /** Center gauge hold-menu: the 5 home palettes and the drive-mode colour sync. */
    private final CenterClusterGaugeView.PaletteHost paletteHost = new CenterClusterGaugeView.PaletteHost() {
        @Override
        public int selectedPalette() {
            if (currentPack == null || currentPack.paletteIndex < 0
                    || currentPack.paletteIndex >= currentPack.paletteIds.size()) {
                return -1;
            }
            return java.util.Arrays.asList(CenterClusterGaugeView.PALETTE_IDS)
                    .indexOf(currentPack.paletteIds.get(currentPack.paletteIndex));
        }

        @Override
        public boolean driveModeSync() {
            return driveModeSyncOn();
        }

        @Override
        public void pickPalette(int index) {
            if (currentPack == null || index < 0 || index >= CenterClusterGaugeView.PALETTE_IDS.length) {
                return;
            }
            int idx = currentPack.paletteIds.indexOf(CenterClusterGaugeView.PALETTE_IDS[index]);
            if (idx < 0) {
                return;
            }
            prefs.edit().putBoolean(PREF_DRIVE_PALETTE_SYNC, false).apply(); // a picked colour stays
            boolean ko = com.gen5w.launcher.render.AppLang.isKorean(MainActivity.this);
            String pName = com.gen5w.launcher.render.AppLang.paletteName(index, ko);
            Toast.makeText(MainActivity.this,
                    ko ? ("색상: " + pName + " (주행모드 연동 OFF)")
                            : ("Color: " + pName + " (Drive Mode Sync OFF)"),
                    Toast.LENGTH_SHORT).show();
            if (idx == currentPack.paletteIndex) {
                return;
            }
            TransformTransition.capture(packLayer, null, paletteAccent(idx), !isMoving());
            ThemePalettes.select(currentPack.id, idx);
            requestWindowModeRecreate();
        }

        @Override
        public void setDriveModeSync(boolean on) {
            prefs.edit().putBoolean(PREF_DRIVE_PALETTE_SYNC, on).apply();
            if (on) {
                String dm = lastDriveMode != null ? lastDriveMode : DriveModeStore.current();
                applyDriveModePalette(dm != null ? dm : "ECO");
            }
        }
    };

    /** Drive mode changed: switch to the palette the theme assigns to it ("driveModePalettes"). */
    private void applyDriveModePalette(String mode) {
        if (!driveModeSyncOn()) {
            return;
        }
        int idx = driveModePaletteIndex(mode);
        if (idx < 0) {
            return;
        }
        TransformTransition.capture(packLayer, mode, paletteAccent(idx), !isMoving());
        ThemePalettes.select(currentPack.id, idx);
        requestWindowModeRecreate();
    }

    /** Before any view exists (first start): just store the palette. True if it changed. */
    private boolean selectDriveModePalette(String mode) {
        if (!driveModeSyncOn()) {
            return false;
        }
        int idx = driveModePaletteIndex(mode);
        if (idx < 0) {
            return false;
        }
        ThemePalettes.select(currentPack.id, idx);
        return true;
    }

    /** Palette index the theme assigns to this mode, or -1 if none / already showing. */
    private int driveModePaletteIndex(String mode) {
        if (currentPack == null || currentPack.paletteCount <= 1 || mode == null) {
            return -1;
        }
        String target = currentPack.driveModePalettes.get(mode);
        int idx = target == null ? -1 : currentPack.paletteIds.indexOf(target);
        return idx == currentPack.paletteIndex ? -1 : idx;
    }

    private int paletteAccent(int idx) {
        String c = idx >= 0 && idx < currentPack.paletteAccents.size() ? currentPack.paletteAccents.get(idx) : "";
        return com.gen5w.launcher.model.WidgetStyle.parseColor(c, 0xFF6EA8FF);
    }

    /** Over walking pace: keep the switch to a short fade instead of the full effect. */
    private boolean isMoving() {
        try {
            String v = telemetry.getLatest().getRaw("speed");
            return v != null && Float.parseFloat(v.trim()) > 3f;
        } catch (Throwable t) {
            return false;
        }
    }

    private void reloadThemePack() {
        loadPackFromPrefs();
        boolean nextBar = resolveEffectiveSystemBar();
        if (nextBar != appliedSystemBar) {
            showSystemBar = nextBar;
            applySystemBarMode();
            requestWindowModeRecreate();
            return;
        }
        applyBackgroundSpec();
        if (lastLayoutW > 0 && lastLayoutH > 0) {
            rebuildPackView(lastLayoutW, lastLayoutH);
        }
        if (themedSettingsLab != null) {
            themedSettingsLab.updateActiveThemePack(currentPack);
        }
        Toast.makeText(this, "Loaded pack (" + currentPack.sourceLabel + ")", Toast.LENGTH_SHORT).show();
    }

    private static String packIdentity(ThemePack pack) {
        if (pack == null) {
            return "default";
        }
        return (pack.id == null ? "" : pack.id) + "|" + (pack.sourceLabel == null ? "" : pack.sourceLabel);
    }

    private boolean resolveEffectiveSystemBar() {
        String packKey = packIdentity(currentPack);
        boolean packDefault = currentPack == null || currentPack.tokens == null || currentPack.tokens.showSystemBar;
        boolean samePack = prefs.contains(PREF_BAR_PACK_KEY)
                && packKey.equals(prefs.getString(PREF_BAR_PACK_KEY, ""))
                && prefs.contains(PREF_BAR_PACK_DEFAULT)
                && prefs.getBoolean(PREF_BAR_PACK_DEFAULT, packDefault) == packDefault;
        if (!samePack || !prefs.contains(PREF_SHOW_BAR)) {
            prefs.edit()
                    .putString(PREF_BAR_PACK_KEY, packKey)
                    .putBoolean(PREF_BAR_PACK_DEFAULT, packDefault)
                    .putBoolean(PREF_SHOW_BAR, packDefault)
                    .apply();
            return packDefault;
        }
        return prefs.getBoolean(PREF_SHOW_BAR, packDefault);
    }

    private void persistBarChoice(boolean showBar) {
        String packKey = packIdentity(currentPack);
        boolean packDefault = currentPack == null || currentPack.tokens == null || currentPack.tokens.showSystemBar;
        prefs.edit()
                .putString(PREF_BAR_PACK_KEY, packKey)
                .putBoolean(PREF_BAR_PACK_DEFAULT, packDefault)
                .putBoolean(PREF_SHOW_BAR, showBar)
                .apply();
    }

    private void requestWindowModeRecreate() {
        if (recreatePending || isFinishing()) {
            return;
        }
        recreatePending = true;
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                recreatePending = false;
                if (!isFinishing()) {
                    recreate();
                }
            }
        });
    }

    private void applySystemBarMode() {
        Window win = getWindow();
        View decor = win.getDecorView();
        if (showSystemBar) {
            win.addFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN);
            win.clearFlags(
                    WindowManager.LayoutParams.FLAG_FULLSCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        } else {
            // Recreate uses LauncherTheme.Fullscreen (windowFullscreen=true, matching stock Launcher_WP3);
            // clearing FLAG_LAYOUT_INSET_DECOR with FLAG_LAYOUT_IN_SCREEN forces KitKat PhoneWindowManager
            // to lay out pf/df/cf across the entire 1920x720 display instead of reserving a 90px top band.
            win.clearFlags(
                    WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR);
            win.addFlags(
                    WindowManager.LayoutParams.FLAG_FULLSCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
            decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
        if (rootFrame != null) {
            rootFrame.setPadding(0, 0, 0, 0);
            rootFrame.requestLayout();
        }
    }

    private void openAppDrawer() {
        if (appDrawer == null) {
            appDrawer = new AppDrawerOverlay(this, soundPlayer, new AppDrawerOverlay.Listener() {
                @Override
                public void onCloseRequested() {
                    if (appDrawer != null) {
                        appDrawer.setVisibility(View.GONE);
                    }
                    syncHomeAnimationsAndOverlayState();
                }

                @Override
                public void onOpenCarControlsRequested() {
                    if (appDrawer != null) {
                        appDrawer.setVisibility(View.GONE);
                    }
                    openCarControlOverlay();
                }

                @Override
                public void onOpenThemedSettingsLabRequested() {
                    if (appDrawer != null) {
                        appDrawer.setVisibility(View.GONE);
                    }
                    openThemedSettingsLabOverlay();
                }
            });
            rootFrame.addView(appDrawer, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            appDrawer.reload();
        }
        appDrawer.setVisibility(View.VISIBLE);
        appDrawer.bringToFront();
        syncHomeAnimationsAndOverlayState();
    }

    private void openSwitcherOverlay() {
        if (switcherDialog == null) {
            switcherDialog = new SwitcherOverlayDialog(this, soundPlayer, new SwitcherOverlayDialog.Actions() {
                @Override
                public void onSendSwitcherCmd(String cmd) {
                    pollSwitcher(cmd);
                }

                @Override
                public void onSwitchPackSourceAndReload() {
                    String cur = prefs.getString(ThemePackLoader.PACK_PREF_SOURCE, "auto");
                    String next = "auto".equals(cur) ? "usb" : ("usb".equals(cur) ? "default" : "auto");
                    ThemePackManager.setActivePack(MainActivity.this, ThemePackManager.getActivePackId(MainActivity.this), next);
                    reloadThemePack();
                    if (switcherDialog != null) {
                        switcherDialog.update(latestSwitcherStatus, telemetry.getLatest());
                    }
                }

                @Override
                public void onOpenThemesRequested() {
                }

                @Override
                public void onOpenStockTesterRequested() {
                    openStockTesterOverlay();
                }

                @Override
                public void onCloseRequested() {
                    if (switcherDialog != null) {
                        switcherDialog.setVisibility(View.GONE);
                    }
                    syncHomeAnimationsAndOverlayState();
                }

                @Override
                public String getPackSourceMode() {
                    return prefs.getString(ThemePackLoader.PACK_PREF_SOURCE, "auto");
                }

                @Override
                public ThemePack getCurrentPack() {
                    return currentPack;
                }
            });
            rootFrame.addView(switcherDialog, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        switcherDialog.setVisibility(View.VISIBLE);
        switcherDialog.bringToFront();
        switcherDialog.update(latestSwitcherStatus, telemetry.getLatest());
        syncHomeAnimationsAndOverlayState();
    }

    private void openStockTesterOverlay() {
        if (stockButtonsOverlay == null) {
            stockButtonsOverlay = new StockButtonsOverlay(this, soundPlayer, new StockButtonsOverlay.Listener() {
                @Override
                public void onCloseRequested() {
                    if (stockButtonsOverlay != null) {
                        stockButtonsOverlay.setVisibility(View.GONE);
                    }
                    syncHomeAnimationsAndOverlayState();
                }

                @Override
                public void onOpenThemedSettingsLabRequested() {
                    if (stockButtonsOverlay != null) {
                        stockButtonsOverlay.setVisibility(View.GONE);
                    }
                    openThemedSettingsLabOverlay();
                }
            });
            rootFrame.addView(stockButtonsOverlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            stockButtonsOverlay.reload();
        }
        stockButtonsOverlay.setVisibility(View.VISIBLE);
        stockButtonsOverlay.bringToFront();
        syncHomeAnimationsAndOverlayState();
    }

    private void openThemedSettingsLabOverlay() {
        if (themedSettingsLab == null) {
            themedSettingsLab = new ThemedSettingsLabOverlay(this, soundPlayer, new ThemedSettingsLabOverlay.Listener() {
                @Override
                public void onCloseRequested() {
                    if (themedSettingsLab != null) {
                        themedSettingsLab.setVisibility(View.GONE);
                    }
                    syncHomeAnimationsAndOverlayState();
                }
            });
            rootFrame.addView(themedSettingsLab, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        themedSettingsLab.updateActiveThemePack(currentPack);
        themedSettingsLab.reload();
        themedSettingsLab.setVisibility(View.VISIBLE);
        themedSettingsLab.bringToFront();
        syncHomeAnimationsAndOverlayState();
    }

    private void openCarControlOverlay() {
        if (carControlDialog == null) {
            carControlDialog = new CarControlOverlayDialog(this, soundPlayer, new CarControlOverlayDialog.Listener() {
                @Override
                public void onCloseRequested() {
                    if (carControlDialog != null) {
                        carControlDialog.setVisibility(View.GONE);
                    }
                    syncHomeAnimationsAndOverlayState();
                }

                @Override
                public void onCommandDispatched() {
                    telemetry.requestImmediateRefresh();
                }
            });
            rootFrame.addView(carControlDialog, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        carControlDialog.setVisibility(View.VISIBLE);
        carControlDialog.bringToFront();
        syncHomeAnimationsAndOverlayState();
        carControlDialog.update(telemetry.getLatest());
        telemetry.requestImmediateRefresh();
    }

    private void dispatchCarCommand(final String cmd, final String arg) {
        if (cmd == null || cmd.trim().isEmpty()) {
            return;
        }
        String effective = cmd.trim();
        if ("media_center".equalsIgnoreCase(effective)) {
            Log.i("Gen5WMedia", "media_center source=" + MediaInfoStore.currentSource()
                    + " playing=" + MediaInfoStore.isPlayingNow());
        }
        if ("media_center".equalsIgnoreCase(effective) && "bt".equals(MediaInfoStore.currentSource())) {
            if (BtAvrcp.togglePlayPause(MediaInfoStore.isPlayingNow())) {
                return;
            }
            effective = "volume_mute_toggle";
        }
        if (com.gen5w.launcher.ipc.CarPlayFix.handleCenter(effective)) {
            return;
        }
        final String cleanCmd = MediaInfoStore.resolveCarCommand(effective);
        final String cleanArg = arg == null ? "" : arg.trim();
        SwitcherClient.sendCarCommandAsync(cleanCmd, cleanArg, new SwitcherClient.SimpleCallback() {
            @Override
            public void onResult(boolean ok, String message) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                telemetry.requestImmediateRefresh();
                if (!ok && message != null && !message.isEmpty()) {
                    Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private boolean closeOverlays() {
        boolean closed = false;
        if (appDrawer != null && appDrawer.getVisibility() == View.VISIBLE) {
            appDrawer.setVisibility(View.GONE);
            closed = true;
        }
        if (switcherDialog != null && switcherDialog.getVisibility() == View.VISIBLE) {
            switcherDialog.setVisibility(View.GONE);
            closed = true;
        }
        if (stockButtonsOverlay != null && stockButtonsOverlay.getVisibility() == View.VISIBLE) {
            stockButtonsOverlay.setVisibility(View.GONE);
            closed = true;
        }
        if (carControlDialog != null && carControlDialog.getVisibility() == View.VISIBLE) {
            carControlDialog.setVisibility(View.GONE);
            closed = true;
        }
        if (themedSettingsLab != null && themedSettingsLab.getVisibility() == View.VISIBLE) {
            themedSettingsLab.setVisibility(View.GONE);
            closed = true;
        }
        if (closed) {
            syncHomeAnimationsAndOverlayState();
        }
        return closed;
    }

    private void pollSwitcher(final String command) {
        SwitcherClient.sendAsync(command, new SwitcherClient.Callback() {
            @Override
            public void onResult(SwitcherClient.Status status) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                latestSwitcherStatus = status;
                if (bindings != null) {
                    bindings.updateSwitcher(status);
                }
                updateDeadmanBanner(status);
                if (switcherDialog != null && switcherDialog.getVisibility() == View.VISIBLE) {
                    switcherDialog.update(status, telemetry.getLatest());
                }
                if (!"STATUS".equals(command) && !status.message.isEmpty()) {
                    Toast.makeText(MainActivity.this, status.message, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void buildDeadmanBanner() {
        deadmanBanner = new LinearLayout(this);
        deadmanBanner.setOrientation(LinearLayout.HORIZONTAL);
        deadmanBanner.setGravity(Gravity.CENTER_VERTICAL);
        deadmanBanner.setPadding(24, 14, 24, 14);
        deadmanBanner.setVisibility(View.GONE);

        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0xF01C1408);
        gd.setCornerRadius(18f);
        gd.setStroke(3, 0xFFF59E0B);
        deadmanBanner.setBackground(gd);

        deadmanText = new TextView(this);
        deadmanText.setTextColor(0xFFFDE68A);
        deadmanText.setTypeface(Typeface.DEFAULT_BOLD);
        deadmanText.setTextSize(TypedValue.COMPLEX_UNIT_PX, 21f);
        deadmanBanner.addView(deadmanText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView confirm = makeBannerBtn("CONFIRM CUSTOM HOME", 0xFF059669, 0xFF34D399);
        confirm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                soundPlayer.playClick(v);
                pollSwitcher("CONFIRM");
            }
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.rightMargin = 14;
        deadmanBanner.addView(confirm, cp);

        TextView revert = makeBannerBtn("REVERT TO STOCK", 0xFFB91C1C, 0xFFF87171);
        revert.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                soundPlayer.playClick(v);
                pollSwitcher("REVERT");
            }
        });
        deadmanBanner.addView(revert);

        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        bp.setMargins(28, 0, 28, 20);
        rootFrame.addView(deadmanBanner, bp);
    }

    private void updateDeadmanBanner(SwitcherClient.Status st) {
        if (deadmanBanner == null) {
            return;
        }
        if (st.serviceReachable && st.deadmanRemainingSec > 0) {
            deadmanBanner.setVisibility(View.VISIBLE);
            deadmanBanner.bringToFront();
            deadmanText.setText("DEADMAN SAFETY TEST: Auto-reverting to Stock Home in " + st.deadmanRemainingSec + "s");
        } else {
            deadmanBanner.setVisibility(View.GONE);
        }
    }

    private TextView makeBannerBtn(String label, int fill, int border) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(0xFFFFFFFF);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 19f);
        tv.setPadding(22, 12, 22, 12);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadius(12f);
        gd.setStroke(2, border);
        tv.setBackground(gd);
        return tv;
    }
}
