package com.gen5w.launcher.render;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Palette change as a "transform": a spark sweeps from the centre to both sides, the cards
 * split into plates that flip over (new colours on the back) and click back into place.
 * The old screen is captured before the activity restarts ({@link #capture}); the new one
 * after its first layout ({@link #playIfPending}). While moving only a short fade is used.
 */
public final class TransformTransition {
    private static Bitmap pendingOld;
    private static String pendingLabel;
    private static int pendingColor;
    private static boolean pendingFull;

    private TransformTransition() {
    }

    /** Snapshot of the screen that is about to be replaced. */
    public static void capture(View content, String label, int color, boolean full) {
        release();
        Bitmap b = snapshot(content);
        if (b == null) return;
        pendingOld = b;
        pendingLabel = label;
        pendingColor = color;
        pendingFull = full;
    }

    public static boolean hasPending() {
        return pendingOld != null;
    }

    /** Call once the new layout is in place; adds a temporary overlay on top of {@code host}. */
    public static void playIfPending(ViewGroup host, View content) {
        if (pendingOld == null) return;
        Bitmap neu = snapshot(content);
        if (neu == null) {
            release();
            return;
        }
        List<Rect> pieces = new ArrayList<Rect>();
        collectPieces(content, pieces);
        Overlay ov = new Overlay(host.getContext(), pendingOld, neu, pieces, pendingLabel, pendingColor, pendingFull);
        pendingOld = null;
        host.addView(ov, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private static void release() {
        if (pendingOld != null) pendingOld.recycle();
        pendingOld = null;
    }

    private static Bitmap snapshot(View v) {
        int w = v.getWidth(), h = v.getHeight();
        if (w <= 0 || h <= 0) return null;
        try {
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565); // 2.7 MB at 1920x720
            Canvas c = new Canvas(b);
            c.drawColor(Color.rgb(4, 6, 10));
            v.draw(c);
            return b;
        } catch (Throwable t) {
            return null; // out of memory: just switch without the effect
        }
    }

    /** Top-level cards; groups of 2..8 sizeable children (tile grid, dock) split into them. */
    private static void collectPieces(View content, List<Rect> out) {
        View root = content;
        while (root instanceof ViewGroup && ((ViewGroup) root).getChildCount() == 1) {
            root = ((ViewGroup) root).getChildAt(0);
        }
        if (!(root instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) root;
        int[] base = new int[2];
        content.getLocationInWindow(base);
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE || c.getWidth() < 8 || c.getHeight() < 8) continue;
            if (c instanceof ViewGroup && splitByChildren((ViewGroup) c, base, out)) continue;
            Rect r = rectOf(c, base);
            int cols = r.width() > r.height() * 1.5f ? 2 : 1;
            int rows = r.height() > r.width() * 0.6f ? 3 : 1;
            for (int y = 0; y < rows; y++) {
                for (int x = 0; x < cols; x++) {
                    out.add(new Rect(r.left + r.width() * x / cols, r.top + r.height() * y / rows,
                            r.left + r.width() * (x + 1) / cols, r.top + r.height() * (y + 1) / rows));
                }
            }
        }
    }

    private static boolean splitByChildren(ViewGroup g, int[] base, List<Rect> out) {
        int n = g.getChildCount();
        if (n < 2 || n > 8) return false;
        long area = (long) g.getWidth() * g.getHeight();
        List<Rect> tmp = new ArrayList<Rect>();
        for (int i = 0; i < n; i++) {
            View c = g.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE) continue;
            if ((long) c.getWidth() * c.getHeight() * 25 < area) return false; // rows of text: not tiles
            tmp.add(rectOf(c, base));
        }
        if (tmp.size() < 2) return false;
        out.addAll(tmp);
        return true;
    }

    private static Rect rectOf(View v, int[] base) {
        int[] p = new int[2];
        v.getLocationInWindow(p);
        int x = p[0] - base[0], y = p[1] - base[1];
        return new Rect(x, y, x + v.getWidth(), y + v.getHeight());
    }

    static final class Overlay extends View {
        private static final long FULL_MS = 1200L;
        private static final long FADE_MS = 300L;
        private static final float SWEEP = 0.32f;
        private final Bitmap oldB, newB;
        private final List<Rect> pieces;
        private final String label;
        private final int color, hot;
        private final boolean full;
        private final long start = SystemClock.uptimeMillis();
        private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix m = new Matrix();
        private final RectF rf = new RectF();
        private final Path path = new Path();
        private final Rect src = new Rect();
        private final Random rnd = new Random();

        Overlay(Context ctx, Bitmap oldB, Bitmap newB, List<Rect> pieces, String label, int color, boolean full) {
            super(ctx);
            this.oldB = oldB;
            this.newB = newB;
            this.pieces = pieces;
            this.label = label;
            this.color = color | 0xFF000000;
            this.hot = mix(this.color, Color.WHITE, 0.55f);
            this.full = full && !pieces.isEmpty();
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            text.setTypeface(Typeface.DEFAULT_BOLD);
            text.setTextAlign(Paint.Align.CENTER);
            setClickable(true); // swallow taps for the second it runs
        }

        @Override
        protected void onDraw(Canvas c) {
            long el = SystemClock.uptimeMillis() - start;
            long dur = full ? FULL_MS : FADE_MS;
            float t = Math.min(1f, el / (float) dur);
            if (full) drawTransform(c, t); else drawFade(c, t);
            if (t >= 1f) {
                post(new Runnable() {
                    @Override
                    public void run() {
                        ViewGroup p = (ViewGroup) getParent();
                        if (p != null) p.removeView(Overlay.this);
                        oldB.recycle();
                        newB.recycle();
                    }
                });
            } else {
                postInvalidateOnAnimation();
            }
        }

        private void drawFade(Canvas c, float t) {
            c.drawBitmap(newB, 0, 0, null);
            bmp.setAlpha((int) (255 * (1 - t)));
            c.drawBitmap(oldB, 0, 0, bmp);
            bmp.setAlpha(255);
        }

        private void drawTransform(Canvas c, float t) {
            int W = getWidth(), H = getHeight();
            float cx = W / 2f, cy = H / 2f;
            c.drawColor(Color.rgb(4, 6, 10));
            // faint blueprint grid while the plates are away
            float g = (float) Math.sin(Math.PI * clamp((t - 0.15f) / 0.7f));
            if (g > 0.02f) {
                line.setStrokeWidth(1f);
                line.setColor(withAlpha(color, (int) (70 * g)));
                for (int x = 0; x < W; x += 48) c.drawLine(x, 0, x, H, line);
                for (int y = 0; y < H; y += 48) c.drawLine(0, y, W, y, line);
            }
            for (Rect r : pieces) {
                float pcx = r.exactCenterX(), pcy = r.exactCenterY();
                float startT = SWEEP * Math.abs(pcx - cx) / cx + 0.02f;
                float u = clamp((t - startT) / 0.55f);
                if (u <= 0f) {
                    c.drawBitmap(oldB, r, r, bmp);
                    float s = clamp((t - (startT - 0.12f)) / 0.12f);
                    if (s > 0f) {
                        line.setStrokeWidth(4f);
                        line.setColor(withAlpha(color, (int) (255 * s)));
                        c.drawRect(r.left + 2, r.top + 2, r.right - 2, r.bottom - 2, line);
                    }
                    continue;
                }
                Bitmap from = u < 0.5f ? oldB : newB;
                float flip = Math.max(0.04f, Math.abs((float) Math.cos(Math.PI * u)));
                float lift = (float) Math.sin(Math.PI * u);
                float dirx = pcx > cx ? 1f : -1f, diry = pcy > cy ? 1f : -1f;
                float dx = dirx * 38f * lift, dy = diry * 22f * lift;
                if (u > 0.85f) {
                    float k = back((u - 0.85f) / 0.15f);
                    dx *= (1 - k) * 0.6f;
                    dy *= (1 - k) * 0.6f;
                }
                m.reset();
                m.postTranslate(-pcx, -pcy);
                m.postScale(flip, 1f - 0.12f * lift);
                m.postRotate(dirx * diry * 7f * lift);
                m.postTranslate(pcx + dx, pcy + dy);
                c.save();
                c.concat(m);
                c.drawBitmap(from, r, r, bmp);
                if (lift > 0.05f) { // tint toward the new colour, darker when edge-on
                    fill.setColor(withAlpha(color, (int) (64 * lift)));
                    c.drawRect(r, fill);
                    fill.setColor(withAlpha(Color.BLACK, (int) (90 * lift)));
                    c.drawRect(r, fill);
                }
                if (u > 0.3f && u < 0.7f) {
                    float e = 1f - Math.abs(u - 0.5f) / 0.2f;
                    line.setStrokeWidth(6f / Math.max(0.2f, flip));
                    line.setColor(withAlpha(color, (int) (255 * e)));
                    c.drawLine(pcx, r.top, pcx, r.bottom, line);
                }
                c.restore();
                if (u > 0.9f) {
                    line.setStrokeWidth(3f);
                    line.setColor(withAlpha(hot, (int) (255 * (1f - u) / 0.1f)));
                    c.drawRect(r, line);
                }
            }
            drawSparks(c, t, W, H, cx, cy);
            if (label != null && t > 0.72f) {
                float e = (float) Math.sin(Math.PI * (t - 0.72f) / 0.28f);
                text.setTextSize(H / 6f);
                text.setColor(withAlpha(color, (int) (110 * e)));
                text.setFakeBoldText(true);
                c.drawText(label, cx + 3, cy + H / 18f + 3, text);
                text.setColor(withAlpha(color, (int) (230 * e)));
                c.drawText(label, cx, cy + H / 18f, text);
            }
        }

        private void drawSparks(Canvas c, float t, int W, int H, float cx, float cy) {
            float u = t / SWEEP;
            if (u < -0.05f || u > 1.25f) return;
            float fade = u <= 1f ? 1f : Math.max(0f, 1f - (u - 1f) / 0.25f);
            float pos = (float) Math.pow(clamp(u), 0.85);
            rnd.setSeed((long) (t * 1000));
            for (int side = -1; side <= 1; side += 2) {
                float x = cx + side * pos * (cx + 40f);
                for (int k = 0; k < 6; k++) { // light band trailing the front
                    float a = fade * (1f - k / 6f) * (1f - k / 6f) * 0.35f;
                    line.setStrokeWidth(9f);
                    line.setColor(withAlpha(color, (int) (255 * a)));
                    float bx = x - side * k * 9f;
                    c.drawLine(bx, 0, bx, H, line);
                }
                bolt(c, x, H, 14f, 7f, withAlpha(color, (int) (220 * fade)));
                bolt(c, x, H, 9f, 3f, withAlpha(hot, (int) (255 * fade)));
                line.setStrokeWidth(2f);
                for (int i = 0; i < 22; i++) { // sparks thrown back off the front
                    float sy = rnd.nextFloat() * H, sx = x - side * rnd.nextFloat() * 120f;
                    float ln = 6f + rnd.nextFloat() * 16f, ang = (rnd.nextFloat() - 0.5f) * 1.2f;
                    line.setColor(withAlpha(hot, (int) (255 * fade * (0.5f + rnd.nextFloat() * 0.5f))));
                    c.drawLine(sx, sy, sx - side * ln * (float) Math.cos(ang), sy + ln * (float) Math.sin(ang), line);
                }
            }
            if (u < 0.15f) { // ignition flash in the centre
                float e = 1f - u / 0.15f;
                fill.setColor(withAlpha(hot, (int) (255 * e)));
                rf.set(cx - 60f * e - 10f, cy - 220f, cx + 60f * e + 10f, cy + 220f);
                c.drawOval(rf, fill);
            }
        }

        private void bolt(Canvas c, float x, int H, float amp, float width, int col) {
            path.reset();
            float y = -10f;
            path.moveTo(x + (rnd.nextFloat() * 2 - 1) * amp, y);
            List<float[]> pts = new ArrayList<float[]>();
            while (y < H + 10) {
                y += 14 + rnd.nextInt(17);
                float px = x + (rnd.nextFloat() * 2 - 1) * amp;
                path.lineTo(px, y);
                pts.add(new float[]{px, y});
            }
            line.setStrokeWidth(width);
            line.setColor(col);
            c.drawPath(path, line);
            line.setStrokeWidth(Math.max(1f, width - 2f));
            for (int f = 0; f < 3 && pts.size() > 2; f++) { // short forks
                float[] p = pts.get(1 + rnd.nextInt(pts.size() - 2));
                float bx = p[0], by = p[1];
                for (int s = 0; s < 2 + rnd.nextInt(3); s++) {
                    float nx = bx + (rnd.nextFloat() * 2 - 1) * 26f, ny = by + 8f + rnd.nextFloat() * 16f;
                    c.drawLine(bx, by, nx, ny, line);
                    bx = nx;
                    by = ny;
                }
            }
        }

        private static float clamp(float v) {
            return v < 0f ? 0f : (v > 1f ? 1f : v);
        }

        private static float back(float t) {
            float s = 1.6f;
            t -= 1f;
            return t * t * ((s + 1f) * t + s) + 1f;
        }

        private static int withAlpha(int c, int a) {
            return (Math.max(0, Math.min(255, a)) << 24) | (c & 0x00FFFFFF);
        }

        private static int mix(int a, int b, float t) {
            int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t);
            int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t);
            int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
            return Color.rgb(r, g, bl);
        }
    }
}
