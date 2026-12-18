package com.gen5w.launcher.render;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Overlay for home shortcut tiles, same look as the side launcher's shortcut page:
 * theme-accent border + amber LED (with glow) along the bottom when on, dark LED when off.
 * Leveled keys (seat heat / vent) show 3 LED segments, one per level.
 */
final class ShortcutLedDrawable extends Drawable {
    private static final int LED_ON = 0xFFFFA126;
    private static final int LED_OFF = 0xFF2E2419;

    final String key;
    private final boolean leveled;
    private final float radius, borderPx, ledBottom, ledW, ledH, segW, gap, glow;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    private int level = 0;

    /** {@code unit} = 1 reference pixel in screen pixels. */
    ShortcutLedDrawable(String key, float radiusPx, float unit, int borderColor) {
        this.key = key;
        this.leveled = key.startsWith("seat_heat.") || key.startsWith("seat_vent.");
        radius = radiusPx;
        borderPx = Math.max(1f, 2f * unit);
        ledBottom = 24f * unit;
        ledW = 38f * unit;
        ledH = 6f * unit;
        segW = 16f * unit;
        gap = 5f * unit;
        glow = unit;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(borderPx);
        stroke.setColor(borderColor | 0xFF000000);
    }

    /** Raw telemetry value: "1"/"0" for switches, 0..3 for seat levels, "--" when unknown. */
    void setValue(String raw) {
        int next = 0;
        try {
            next = Math.round(Float.parseFloat(raw));
        } catch (Exception ignored) {
        }
        next = Math.max(0, Math.min(3, next));
        if (next != level) {
            level = next;
            invalidateSelf();
        }
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        if (level > 0) {
            float h = borderPx / 2f;
            tmp.set(b.left + h, b.top + h, b.right - h, b.bottom - h);
            canvas.drawRoundRect(tmp, radius, radius, stroke);
        }
        float y = b.bottom - ledBottom - ledH;
        if (leveled) {
            float x0 = b.exactCenterX() - (segW * 3f + gap * 2f) / 2f;
            for (int k = 0; k < 3; k++) {
                drawLed(canvas, x0 + k * (segW + gap), y, segW, level >= k + 1);
            }
        } else {
            drawLed(canvas, b.exactCenterX() - ledW / 2f, y, ledW, level > 0);
        }
    }

    private void drawLed(Canvas canvas, float x, float y, float w, boolean on) {
        if (on) {
            fill.setColor(0x28FF8C14);
            tmp.set(x - 8f * glow, y - 6f * glow, x + w + 8f * glow, y + ledH + 6f * glow);
            canvas.drawRoundRect(tmp, 9f * glow, 9f * glow, fill);
            fill.setColor(0x55FF961E);
            tmp.set(x - 4f * glow, y - 3f * glow, x + w + 4f * glow, y + ledH + 3f * glow);
            canvas.drawRoundRect(tmp, 6f * glow, 6f * glow, fill);
        }
        fill.setColor(on ? LED_ON : LED_OFF);
        tmp.set(x, y, x + w, y + ledH);
        canvas.drawRoundRect(tmp, 3f * glow, 3f * glow, fill);
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter cf) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
