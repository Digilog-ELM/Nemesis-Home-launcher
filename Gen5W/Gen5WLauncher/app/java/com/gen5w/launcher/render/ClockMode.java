package com.gen5w.launcher.render;

import android.content.Context;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Tapping the home clock switches between 12-hour ("h:mm a") and 24-hour ("HH:mm").
 * The choice is kept in SharedPreferences home_ui / clock24.
 * The date ("12월 12일(토)") sits right of the time on the same line, at half the time's text size.
 */
public final class ClockMode {
    static final String PREFS = "home_ui";
    private static final Map<View, Boolean> HOOKED = new WeakHashMap<View, Boolean>();
    private static final SimpleDateFormat H24 = new SimpleDateFormat("HH:mm", Locale.US);
    private static final SimpleDateFormat KDATE = new SimpleDateFormat("M월 d일(E)", Locale.KOREAN);
    private static final SimpleDateFormat EDATE = new SimpleDateFormat("EEE, MMM d", Locale.US);

    /** Replaces clockDateFormat.format(date).toUpperCase() in LayoutEngine$Bindings.updateClock. */
    public static String date(Date date) {
        return AppLang.isKorean() ? KDATE.format(date) : EDATE.format(date);
    }

    /** Time and date in one row: [time][date], baselines aligned, date at half size. Re-applied on every tick. */
    private static void oneLine(TextView time) {
        ViewParent p = time.getParent();
        if (!(p instanceof LinearLayout)) return;
        LinearLayout row = (LinearLayout) p;
        if (row.getOrientation() != LinearLayout.HORIZONTAL) row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(true);
        float half = time.getTextSize() / 2f;
        for (int i = 0; i < row.getChildCount(); i++) {
            View ch = row.getChildAt(i);
            ViewGroup.LayoutParams lp0 = ch.getLayoutParams();
            LinearLayout.LayoutParams lp = lp0 instanceof LinearLayout.LayoutParams
                    ? (LinearLayout.LayoutParams) lp0
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            // LinearLayout aligns baselines only for TOP/BOTTOM gravity children (not center_vertical):
            // BOTTOM puts the date on the time's baseline, at the bottom of the row
            boolean changed = lp.width != ViewGroup.LayoutParams.WRAP_CONTENT || lp.weight != 0f || lp.gravity != Gravity.BOTTOM;
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
            lp.weight = 0f;
            lp.gravity = Gravity.BOTTOM;
            if (ch != time && ch instanceof TextView) {
                TextView d = (TextView) ch;
                int left = Math.round(half * 0.5f);
                if (lp.leftMargin != left || lp.topMargin != 0) { lp.leftMargin = left; lp.topMargin = 0; changed = true; }
                if (Math.abs(d.getTextSize() - half) > 0.5f) d.setTextSize(TypedValue.COMPLEX_UNIT_PX, half);
            }
            if (changed || lp != lp0) ch.setLayoutParams(lp);
        }
    }
    private static volatile boolean h24;
    private static boolean loaded;
    private static SimpleDateFormat last12;
    private static List lastViews;

    private ClockMode() {}

    /** Replaces clockTimeFormat.format(date) in LayoutEngine$Bindings.updateClock. */
    public static String time(SimpleDateFormat fmt12, Date date, List views) {
        last12 = fmt12;
        lastViews = views;
        if (views != null) {
            for (Object o : views) {
                if (o instanceof TextView) {
                    hook((TextView) o);
                    try { oneLine((TextView) o); } catch (Throwable ignored) {}
                }
            }
        }
        return format(date);
    }

    private static String format(Date date) {
        if (h24) return H24.format(date);
        return last12 != null ? last12.format(date) : new SimpleDateFormat("h:mm a", Locale.US).format(date);
    }

    private static void hook(TextView t) {
        if (!loaded) {
            loaded = true;
            h24 = t.getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("clock24", false);
        }
        // the clock is a time line and a date line in one LinearLayout: make the whole block the touch target
        View target = t;
        ViewParent p = t.getParent();
        if (p instanceof View) target = (View) p;
        if (HOOKED.containsKey(target)) return;
        HOOKED.put(target, Boolean.TRUE);
        target.setClickable(true);
        target.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                h24 = !h24;
                try {
                    v.getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                            .edit().putBoolean("clock24", h24).apply();
                } catch (Throwable ignored) {}
                String now = format(new Date());
                List views = lastViews;
                if (views == null) return;
                for (Object o : views) {
                    if (o instanceof TextView) ((TextView) o).setText(now);
                }
            }
        });
    }
}
