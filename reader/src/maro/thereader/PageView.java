package maro.thereader;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.animation.PathInterpolator;

/**
 * The page surface. Draws a downsampled thumbnail first, then sharpens with tiles fetched
 * from the render process, and animates the turn between two pages.
 */
public class PageView extends View {

    public interface Host {
        Bitmap tile(int page, int bucket, int col, int row);
        void needTile(int page, int bucket, int col, int row, int prio);
        Bitmap thumb(int page);
        void needThumb(int page, int prio);
        void onTurn(int dir);
        void onToggleChrome();
        void onZoomChanged(float z);
    }

    public static final int TILE = 512;
    public static final int[] BUCKETS = {100, 150, 200, 300, 400};
    public static final long TURN_MS = 340L;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint edge = new Paint();
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final RectF pageRect = new RectF();
    private final PathInterpolator ease = new PathInterpolator(0.2f, 0f, 0f, 1f);

    private int index = -1;
    private float wpt = 439f, hpt = 644f;

    private int outIndex = -1;
    private float outWpt = 439f, outHpt = 644f;

    private float zoom = 1f, panX = 0f, panY = 0f;
    private float downX, downY;
    private boolean dragging;
    private Host host;
    private GestureDetector gestures;
    private ScaleGestureDetector scaler;
    private float dim = 0f;
    /** Whether the paper on screen is the night surface. Comes from the book's own
     *  setting, not from the app theme, so the page edges match the page. */
    private boolean paperDark;

    private boolean turning;
    private long turnStart;
    private int turnDir = 1;
    private int turnMode = Prefs.TURN_SLIDE;
    /** Which way a swipe has to travel to turn the page: across, or up and down. */
    private int swipe = Prefs.SWIPE_HORIZONTAL;
    /** True for a book that runs right to left, like Arabic. */
    private boolean rtl = true;
    private Runnable ticker;

    public PageView(Context c) {
        super(c);
        edge.setStyle(Paint.Style.FILL);
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { downX = e.getX(); downY = e.getY(); return true; }

            @Override public boolean onSingleTapUp(MotionEvent e) {
                if (zoom > 1.05f) return true;
                if (swipe == Prefs.SWIPE_VERTICAL) {
                    float y = e.getY();
                    if (y < getHeight() * 0.34f) { if (host != null) host.onTurn(1); }
                    else if (y > getHeight() * 0.66f) { if (host != null) host.onTurn(-1); }
                    else if (host != null) host.onToggleChrome();
                    return true;
                }
                float x = e.getX();
                float w = getWidth();
                boolean leftIsNext = rtl;
                if (leftIsNext ? x < w * 0.32f : x > w * 0.68f) { if (host != null) host.onTurn(1); }
                else if (leftIsNext ? x > w * 0.68f : x < w * 0.32f) { if (host != null) host.onTurn(-1); }
                else if (host != null) host.onToggleChrome();
                return true;
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                if (zoom > 1.05f) animateZoom(1f, e.getX(), e.getY());
                else animateZoom(2.5f, e.getX(), e.getY());
                return true;
            }

            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (zoom > 1.05f || a == null || b == null) return false;
                if (swipe == Prefs.SWIPE_VERTICAL) {
                    float dy = b.getY() - a.getY();
                    if (Math.abs(dy) < 60f || Math.abs(vy) < 180f) return false;
                    if (host != null) host.onTurn(dy < 0 ? 1 : -1);
                    return true;
                }
                float dx = b.getX() - a.getX();
                if (Math.abs(dx) < 60f || Math.abs(vx) < 180f) return false;
                boolean forward = rtl ? dx > 0 : dx < 0;
                if (host != null) host.onTurn(forward ? 1 : -1);
                return true;
            }
        });
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector det) {
                zoomTo(zoom * det.getScaleFactor(), det.getFocusX(), det.getFocusY());
                return true;
            }
            @Override public void onScaleEnd(ScaleGestureDetector det) {
                if (zoom < 1.08f) animateZoom(1f, getWidth() / 2f, getHeight() / 2f);
                else if (host != null) host.onZoomChanged(zoom);
            }
        });
    }

    public void setHost(Host h) { host = h; }
    public void setTurnMode(int m) { turnMode = m; }
    public void setSwipe(int s) { swipe = s; }
    public void setRtl(boolean v) { rtl = v; }
    public void setDim(float d) { dim = d; invalidate(); }
    public void setPaperDark(boolean d) { paperDark = d; invalidate(); }
    public int index() { return index; }
    public float zoom() { return zoom; }
    public boolean busy() { return turning; }

    /** A size arrived for the page already on screen. This must never interrupt a turn
     *  that is in flight: the old code called setPage() here, which cleared `turning`
     *  and snapped the page into place mid-animation. */
    public void setSize(float w, float h) {
        if (w <= 0f || h <= 0f) return;
        wpt = w; hpt = h;
        invalidate();
    }

    public void setPage(int idx, float w, float h) {
        index = idx; wpt = w; hpt = h;
        zoom = 1f; panX = 0f; panY = 0f;
        turning = false; outIndex = -1;
        if (host != null) host.onZoomChanged(1f);
        invalidate();
    }

    public void turnTo(int idx, float w, float h, int dir) {
        outIndex = index; outWpt = wpt; outHpt = hpt;
        index = idx; wpt = w; hpt = h;
        zoom = 1f; panX = 0f; panY = 0f;
        if (host != null) host.onZoomChanged(1f);
        if (turnMode == Prefs.TURN_NONE) { outIndex = -1; invalidate(); return; }
        turnDir = dir >= 0 ? 1 : -1;
        turning = true;
        turnStart = System.nanoTime();
        startTicker();
        invalidate();
    }

    private void startTicker() {
        if (ticker == null) {
            ticker = new Runnable() {
                public void run() {
                    if (!turning) return;
                    long t = (System.nanoTime() - turnStart) / 1000000L;
                    if (t >= TURN_MS) { turning = false; outIndex = -1; }
                    invalidate();
                    if (turning) postOnAnimation(this);
                }
            };
        }
        postOnAnimation(ticker);
    }

    // ---- gestures ----

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (turning) return true;
        scaler.onTouchEvent(e);
        if (!scaler.isInProgress()) gestures.onTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE && zoom > 1.05f && e.getPointerCount() == 1) {
            if (!dragging) { dragging = true; downX = e.getX(); downY = e.getY(); }
            else {
                panX += e.getX() - downX;
                panY += e.getY() - downY;
                downX = e.getX(); downY = e.getY();
                clampPan();
                invalidate();
            }
        }
        if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            dragging = false;
        }
        return true;
    }

    private void zoomTo(float z, float fx, float fy) {
        float old = zoom;
        zoom = clamp(z, 1f, 4f);
        if (zoom == old) return;
        float ratio = zoom / old;
        panX = (panX + fx - getWidth() / 2f) * ratio - (fx - getWidth() / 2f);
        panY = (panY + fy - getHeight() / 2f) * ratio - (fy - getHeight() / 2f);
        clampPan();
        if (host != null) host.onZoomChanged(zoom);
        invalidate();
    }

    private void clampPan() {
        float w = getWidth() * zoom;
        float h = w * (hpt / wpt);
        float maxX = Math.max(0f, (w - getWidth()) / 2f);
        float maxY = Math.max(0f, (h - getHeight()) / 2f);
        panX = clamp(panX, -maxX, maxX);
        panY = clamp(panY, -maxY, maxY);
    }

    /** Springy zoom: a small overshoot makes the gesture feel physical. */
    private void animateZoom(final float target, final float fx, final float fy) {
        final float from = zoom;
        if (Math.abs(from - target) < 0.002f) return;
        final float[] x = {0f, 0f};           // displacement from `from`, velocity
        final long[] last = {System.nanoTime()};
        final Runnable[] step = new Runnable[1];
        step[0] = new Runnable() {
            public void run() {
                long now = System.nanoTime();
                float dt = Math.min(0.032f, Math.max(0.001f, (now - last[0]) / 1e9f));
                last[0] = now;
                float acc = -220f * (from + x[0] - target) - 24f * x[1];
                x[1] += acc * dt;
                x[0] += x[1] * dt;
                zoomTo(clamp(from + x[0], 1f, 4f), fx, fy);
                if (Math.abs(from + x[0] - target) < 0.004f && Math.abs(x[1]) < 0.02f) {
                    zoomTo(target, fx, fy);
                    if (host != null) host.onZoomChanged(zoom);
                    return;
                }
                postOnAnimation(this);
            }
        };
        postOnAnimation(step[0]);
    }

    private static float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
    private static int clampI(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }

    // ---- drawing ----

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Ui.surface);
        if (index < 0) return;
        float p = 1f;
        if (turning) {
            long t = (System.nanoTime() - turnStart) / 1000000L;
            p = clamp(t / (float) TURN_MS, 0f, 1f);
            p = ease.getInterpolation(p);
        }
        int W = getWidth();
        if (turning && turnMode == Prefs.TURN_FADE) {
            if (outIndex >= 0) drawPage(c, outIndex, outWpt, outHpt, 0f, 0f, 1f - p);
            drawPage(c, index, wpt, hpt, 0f, 0f, p);
        } else if (turning && outIndex >= 0) {
            float inS = 0.984f + 0.016f * p;      // the arriving page settles into place
            float outS = 1f - 0.055f * p;          // the leaving page recedes
            if (swipe == Prefs.SWIPE_VERTICAL) {
                int H = getHeight();
                float inDy = turnDir * H * (1f - p);
                float outDy = turnDir * -H * p;
                int s1 = c.save();
                c.scale(inS, inS, W / 2f, H / 2f);
                drawPage(c, index, wpt, hpt, 0f, inDy, 1f);
                c.restoreToCount(s1);
                int s2 = c.save();
                c.scale(outS, outS, W / 2f, turnDir > 0 ? H : 0f);
                drawPage(c, outIndex, outWpt, outHpt, 0f, outDy, 1f - 0.12f * p);
                c.restoreToCount(s2);
            } else {
                // the arriving page comes from the side the book reads from
                float s = rtl ? -1f : 1f;
                float inDx = turnDir * s * W * (1f - p);
                float outDx = -turnDir * s * W * p;
                int s1 = c.save();
                c.scale(inS, inS, W / 2f, getHeight() / 2f);
                drawPage(c, index, wpt, hpt, inDx, 0f, 1f);
                c.restoreToCount(s1);
                drawSeam(c, inDx < 0f ? inDx + W : inDx, p, inDx < 0f);
                int s2 = c.save();
                c.scale(outS, outS, inDx > 0f ? 0f : W, getHeight() / 2f);
                drawPage(c, outIndex, outWpt, outHpt, outDx, 0f, 1f - 0.12f * p);
                c.restoreToCount(s2);
            }
        } else {
            drawPage(c, index, wpt, hpt, 0f, 0f, 1f);
        }
    }

    /** The shadow the moving page casts on the one behind it: wider and darker as it lifts. */
    private void drawSeam(Canvas c, float x, float p, boolean shadowToTheRight) {
        float w = Ui.dp(26 + 20 * p);
        float x0 = shadowToTheRight ? x : x - w;
        int a = (int) (0x24 + 0x26 * p) << 24;
        edge.setShader(new LinearGradient(x0, 0, x0 + w, 0,
                shadowToTheRight ? new int[]{a, 0x00000000} : new int[]{0x00000000, a},
                null, Shader.TileMode.CLAMP));
        c.drawRect(x0, 0, x0 + w, getHeight(), edge);
        edge.setShader(null);
    }

    private void drawPage(Canvas c, int idx, float pw, float ph, float dx, float dy, float alpha) {
        if (idx < 0) return;
        float pageW = getWidth() * zoom;
        float pageH = pageW * (ph / pw);
        float ox = (getWidth() - pageW) / 2f + panX + dx;
        float oy = (getHeight() - pageH) / 2f + panY + dy;
        if (zoom > 1.02f && pageH > getHeight()) oy = Math.min(0f, Math.max(getHeight() - pageH, oy));

        int save = alpha < 0.999f ? c.saveLayerAlpha(0, 0, getWidth(), getHeight(), (int) (alpha * 255)) : c.save();

        // paper edge: a hairline plus a soft gradient, so the page sits on the surface
        int hair = paperDark ? 0x33FFFFFF : 0x14000000;
        edge.setShader(null);
        edge.setColor(hair);
        c.drawRect(ox, oy, ox + pageW, oy + 1, edge);
        c.drawRect(ox, oy + pageH - 1, ox + pageW, oy + pageH, edge);
        c.drawRect(ox, oy, ox + 1, oy + pageH, edge);
        c.drawRect(ox + pageW - 1, oy, ox + pageW, oy + pageH, edge);

        Bitmap th = host == null ? null : host.thumb(idx);
        if (th != null) {
            src.set(0, 0, th.getWidth(), th.getHeight());
            dst.set(ox, oy, ox + pageW, oy + pageH);
            paint.setAlpha(255);
            c.drawBitmap(th, src, dst, paint);
        } else {
            // Match the rendered paper while its thumbnail is still loading.
            edge.setColor(paperDark ? 0xFF000000 : 0xFFFFFFFF);
            c.drawRect(ox, oy, ox + pageW, oy + pageH, edge);
            if (host != null) host.needThumb(idx, 0);
        }

        int bucket = bucketFor(zoom);
        float k = zoom * 100f / bucket;
        float tw = TILE * k;
        int cols = (int) Math.ceil((getWidth() * bucket / 100f) / (float) TILE);
        int rows = (int) Math.ceil((getWidth() * bucket / 100f) * (ph / pw) / (float) TILE);
        int c0 = clampI((int) Math.floor((0 - ox) / tw), 0, cols - 1);
        int c1 = clampI((int) Math.floor((getWidth() - ox) / tw), 0, cols - 1);
        int r0 = clampI((int) Math.floor((0 - oy) / tw), 0, rows - 1);
        int r1 = clampI((int) Math.floor((getHeight() - oy) / tw), 0, rows - 1);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        for (int r = r0; r <= r1; r++) {
            for (int col = c0; col <= c1; col++) {
                Bitmap t = host == null ? null : host.tile(idx, bucket, col, r);
                if (t != null) {
                    float tx = ox + col * tw, ty = oy + r * tw;
                    dst.set(tx, ty, tx + t.getWidth() * k, ty + t.getHeight() * k);
                    c.drawBitmap(t, null, dst, paint);
                } else if (host != null) {
                    float tx = ox + col * tw + tw / 2f, ty = oy + r * tw + tw / 2f;
                    float d = Math.abs(tx - cx) + Math.abs(ty - cy);
                    host.needTile(idx, bucket, col, r, d < tw * 2f ? 0 : 1);
                }
            }
        }

        if (dim > 0f) {
            edge.setColor(((int) (dim * 255) << 24));
            c.drawRect(ox, oy, ox + pageW, oy + pageH, edge);
        }
        c.restoreToCount(save);
    }

    public static int bucketFor(float zoom) {
        int need = Math.round(zoom * 100f);
        for (int b : BUCKETS) if (b >= need) return b;
        return BUCKETS[BUCKETS.length - 1];
    }

    /** Where the page sits on screen right now, for the chrome and the seek bar. */
    public RectF pageRect() {
        float pageW = getWidth() * zoom;
        float pageH = pageW * (hpt / wpt);
        float ox = (getWidth() - pageW) / 2f + panX;
        float oy = (getHeight() - pageH) / 2f + panY;
        if (zoom > 1.02f && pageH > getHeight()) oy = Math.min(0f, Math.max(getHeight() - pageH, oy));
        pageRect.set(ox, oy, ox + pageW, oy + pageH);
        return pageRect;
    }
}
