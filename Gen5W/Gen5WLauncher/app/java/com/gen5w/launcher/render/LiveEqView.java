package com.gen5w.launcher.render;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import com.gen5w.launcher.ipc.LiveAudioAnalyzer;

/**
 * Bars that follow the real audio spectrum (LiveAudioAnalyzer). When the music stops the
 * bars sink to the floor and stay there, dimmed. Only for sources it cannot capture (radio)
 * or when capture is unavailable does it hide and show the theme's frame animation.
 */
public final class LiveEqView extends View implements LiveAudioAnalyzer.Listener {
    private final int lowColor;
    private final int highColor;
    private final View fallback;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF glowRect = new RectF();
    private final float[] levels = new float[LiveAudioAnalyzer.BANDS];
    private int state = -1;
    private static final float FLOOR = 0.06f;

    public LiveEqView(Context context, int lowColor, int highColor, View fallback) {
        super(context);
        this.lowColor = lowColor;
        this.highColor = highColor;
        this.fallback = fallback;
        setVisibility(INVISIBLE);
        java.util.Arrays.fill(levels, FLOOR);
    }

    @Override
    public void onLevels(float[] src, boolean nowLive) {
        if (state != LiveAudioAnalyzer.STATE_LIVE) return;
        System.arraycopy(src, 0, levels, 0, Math.min(src.length, levels.length));
        invalidate();
    }

    @Override
    public void onState(int next) {
        if (next == state) return;
        state = next;
        boolean own = next != LiveAudioAnalyzer.STATE_FALLBACK;
        setVisibility(own ? VISIBLE : INVISIBLE);
        if (fallback != null) fallback.setVisibility(own ? INVISIBLE : VISIBLE);
        invalidate(); // IDLE: onDraw lets the bars sink
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        LiveAudioAnalyzer.addListener(this);
        onState(LiveAudioAnalyzer.state());
    }

    @Override
    protected void onDetachedFromWindow() {
        LiveAudioAnalyzer.removeListener(this);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int n = levels.length;
        float w = getWidth() - getPaddingLeft() - getPaddingRight();
        float h = getHeight() - getPaddingTop() - getPaddingBottom();
        if (w <= 0 || h <= 0) return;
        float gap = w * 7f / 512f;
        float bw = (w - gap * (n - 1)) / n;
        float r = bw / 3f;
        float left = getPaddingLeft();
        float bottom = getPaddingTop() + h;
        boolean idle = state == LiveAudioAnalyzer.STATE_IDLE;
        boolean sinking = false;
        if (idle) { // stopped: fall to the floor, then stay still
            for (int i = 0; i < n; i++) {
                if (levels[i] > FLOOR) {
                    levels[i] = Math.max(FLOOR, levels[i] * 0.86f - 0.004f);
                    sinking = true;
                }
            }
        }
        for (int i = 0; i < n; i++) {
            float lvl = Math.max(FLOOR, Math.min(1f, levels[i]));
            float t = Math.max(0f, Math.min(1f, (lvl - 0.55f) / 0.45f));
            int c = mix(lowColor, highColor, t);
            float x0 = left + i * (bw + gap);
            rect.set(x0, bottom - lvl * h, x0 + bw, bottom);
            glow.setColor((c & 0x00FFFFFF) | (idle ? 0x14000000 : 0x46000000));
            glowRect.set(rect.left - 2, rect.top - 2, rect.right + 2, rect.bottom); // RectF overload: API 19
            canvas.drawRoundRect(glowRect, r + 2, r + 2, glow);
            paint.setColor((c & 0x00FFFFFF) | (idle ? 0x73000000 : 0xEB000000));
            canvas.drawRoundRect(rect, r, r, paint);
        }
        if (sinking) postInvalidateOnAnimation();
    }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }
}
