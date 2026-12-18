package com.gen5w.launcher.render;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import com.gen5w.launcher.ipc.TelemetryModel;
import com.gen5w.launcher.model.LayoutNode;
import com.gen5w.launcher.model.PanelSpec;
import com.gen5w.launcher.model.WidgetSpec;

import java.util.Locale;

/**
 * hev_card (636,418 568x170): a tap switches the card between the hybrid view (hev.*) and a fuel
 * view (fuel.level / fuel.dte / fuel.low, average economy). The choice is kept (home_ui / hev_card_fuel).
 * While the fuel view shows, the card's own hev.* bindings are skipped so they cannot overwrite it.
 * Low fuel (car warning or 15 % or less) turns the line and the bar red.
 */
final class HevFuelCardController {
    static final String CARD_ID = "hev_card";
    private static final String MODE_ID = "hev_mode";
    private static final String BAR_ID = "hev_bar";
    private static final String INFO_ID = "hev_info";
    private static final int RED = 0xFFFF5A4E;

    private final SharedPreferences prefs;
    private final View card;
    private final PanelSpec panel;
    private boolean fuel;
    private TextView modeText;
    private TextView infoText;
    private LayoutEngine.LinearGaugeView bar;
    private ImageView icon;
    private Drawable hybridIcon;
    private Drawable fuelIcon;
    private int modeColor;
    private TelemetryModel.Snapshot last;

    HevFuelCardController(Context context, View card, PanelSpec panel) {
        this.card = card;
        this.panel = panel;
        this.prefs = context.getSharedPreferences(ClockMode.PREFS, Context.MODE_PRIVATE);
        this.fuel = prefs.getBoolean("hev_card_fuel", false);
    }

    /** After the whole screen is built: find the card's views through the bindings. */
    void bind(LayoutEngine.Bindings b, AssetResolver assets) {
        for (LayoutEngine.DynamicTextBinding dt : b.dynamicTexts) {
            if (MODE_ID.equals(dt.spec.id)) modeText = dt.titleView;
            if (INFO_ID.equals(dt.spec.id)) infoText = dt.titleView;
        }
        for (LayoutEngine.ProgressBarBinding pb : b.progressBars) {
            if (BAR_ID.equals(pb.spec.id)) bar = pb.bar;
        }
        if (modeText != null) modeColor = modeText.getCurrentTextColor();
        icon = firstImage(card);
        WidgetSpec ic = findIcon(panel);
        if (icon != null && ic != null && ic.icon != null && ic.icon.endsWith("hybrid.svg")) {
            hybridIcon = icon.getDrawable();
            Drawable d = assets.loadDrawable(ic.icon.substring(0, ic.icon.length() - "hybrid.svg".length()) + "fuel.svg");
            if (d != null) {
                fuelIcon = d.mutate();
                if (ic.style.iconTint != 0) fuelIcon.setColorFilter(ic.style.iconTint, PorterDuff.Mode.SRC_IN);
            }
        }
        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggle();
            }
        });
        applyIcon();
    }

    boolean isFuel() {
        return fuel;
    }

    /** true for bindings this card owns while it shows fuel (their hev.* updates are skipped). */
    boolean blocks(String specId) {
        return fuel && (MODE_ID.equals(specId) || BAR_ID.equals(specId) || INFO_ID.equals(specId));
    }

    void toggle() {
        fuel = !fuel;
        prefs.edit().putBoolean("hev_card_fuel", fuel).apply();
        card.playSoundEffect(android.view.SoundEffectConstants.CLICK);
        applyIcon();
        if (!fuel) {
            if (modeText != null) modeText.setTextColor(modeColor);
            if (bar != null) bar.setOverrideColor(0);
            if (modeText != null) modeText.setText("");   // the next update writes the hybrid text again
            if (infoText != null) infoText.setText("");
        }
        if (last != null) update(last);
    }

    private void applyIcon() {
        if (icon == null) return;
        Drawable d = fuel ? fuelIcon : hybridIcon;
        if (d != null && icon.getDrawable() != d) icon.setImageDrawable(d);
    }

    void update(TelemetryModel.Snapshot s) {
        last = s;
        if (!fuel || s == null) return;
        int level = parseInt(s.getRaw("fuel.level"));
        if (!GaugeLogic.validFuelLevel(level)) level = -1;
        int dte = parseInt(s.getRaw("fuel.dte"));
        int low = parseInt(s.getRaw("fuel.low"));
        if (!GaugeLogic.validLowFuelFlag(low)) low = -1;
        float avg = parseFloat(s.getRaw("hev.avg_fuel"));
        if (!GaugeLogic.validAvgFuel(avg)) avg = parseFloat(s.getRaw("fuel.avg"));
        boolean isLow = GaugeLogic.lowFuel(level, low);

        boolean ko = AppLang.isKorean(card.getContext());
        String head;
        if (ko) {
            head = level < 0 ? "연료 --%" : ("연료 " + level + "%");
            if (isLow) head = head + "  · 연료 부족";
        } else {
            head = level < 0 ? "Fuel --%" : ("Fuel " + level + "%");
            if (isLow) head = head + "  · Low Fuel";
        }
        StringBuilder info = new StringBuilder(ko ? "주행가능 " : "Range ");
        info.append(GaugeLogic.validDistanceToEmpty(dte) ? dte + " km" : "-- km");
        info.append(ko ? " · 평균 연비 " : " · Avg ");
        info.append(GaugeLogic.validAvgFuel(avg) ? String.format(Locale.US, "%.1f", avg) + " km/L" : "-- km/L");

        if (modeText != null) {
            setText(modeText, head);
            modeText.setTextColor(isLow ? RED : modeColor);
        }
        if (infoText != null) setText(infoText, info.toString());
        if (bar != null) {
            bar.setOverrideColor(isLow ? RED : 0);
            bar.setTelemetry(level < 0 ? 0f : level, "");
        }
    }

    private static void setText(TextView t, String v) {
        if (!v.contentEquals(t.getText())) t.setText(v);
    }

    private static int parseInt(String raw) {
        float f = parseFloat(raw);
        return Float.isNaN(f) ? Integer.MIN_VALUE : Math.round(f);
    }

    private static float parseFloat(String raw) {
        if (raw == null) return Float.NaN;
        try {
            return Float.parseFloat(raw.trim());
        } catch (Throwable t) {
            return Float.NaN;
        }
    }

    private static ImageView firstImage(View v) {
        if (v instanceof ImageView) return (ImageView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                ImageView iv = firstImage(g.getChildAt(i));
                if (iv != null) return iv;
            }
        }
        return null;
    }

    private static WidgetSpec findIcon(LayoutNode n) {
        if (n instanceof WidgetSpec) {
            WidgetSpec w = (WidgetSpec) n;
            return "icon".equals(w.kind) ? w : null;
        }
        if (n instanceof PanelSpec) {
            for (LayoutNode c : ((PanelSpec) n).children) {
                WidgetSpec w = findIcon(c);
                if (w != null) return w;
            }
        }
        return null;
    }
}
