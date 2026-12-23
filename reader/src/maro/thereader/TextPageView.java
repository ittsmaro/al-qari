package maro.thereader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.style.URLSpan;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.PathInterpolator;

/**
 * The page surface for reflowable books. It draws the lines the paginator gave it, turns
 * between pages in whichever direction the reader chose, and follows links written in the
 * book. The text itself never changes here: the session owns the layout.
 */
public class TextPageView extends View {

    public interface Host {
        void onTurn(int dir);
        void onToggleChrome();
        void onLink(String href);
    }

    public static final long TURN_MS = 320L;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final PathInterpolator ease = new PathInterpolator(0.2f, 0f, 0f, 1f);

    private TextSession session;
    private Host host;
    private int index = -1;
    private int outIndex = -1;
    private int paper = Ui.PAPER_LIGHT;
    private float dim = 0f;
    private int swipe = Prefs.SWIPE_HORIZONTAL;
    private boolean rtl = true;
    private int turnMode = Prefs.TURN_SLIDE;

    private boolean turning;
    private long turnStart;
    private int turnDir = 1;
    private final Runnable ticker = new Runnable() {
        public void run() {
            if (!turning) return;
            long t = (System.nanoTime() - turnStart) / 1000000L;
            if (t >= TURN_MS) { turning = false; outIndex = -1; }
            invalidate();
            if (turning) postOnAnimation(this);
        }
    };

    private float downX, downY;
    private long downAt;

    private final GestureDetector gestures;

    public TextPageView(Context c) {
        super(c);
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }

            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || b == null) return false;
                if (swipe == Prefs.SWIPE_VERTICAL) {
                    float dy = b.getY() - a.getY();
                    if (Math.abs(dy) < 60f || Math.abs(vy) < 180f) return false;
                    if (host != null) host.onTurn(dy < 0 ? 1 : -1);
                } else {
                    float dx = b.getX() - a.getX();
                    if (Math.abs(dx) < 60f || Math.abs(vx) < 180f) return false;
                    boolean forward = rtl ? dx > 0 : dx < 0;
                    if (host != null) host.onTurn(forward ? 1 : -1);
                }
                return true;
            }
        });
    }

    public void setHost(Host h) { host = h; }
    public void setSession(TextSession s) { session = s; }
    public void setPaper(int p) { paper = p; invalidate(); }
    public void setDim(float d) { dim = d; invalidate(); }
    public void setSwipe(int s) { swipe = s; }
    public void setRtl(boolean v) { rtl = v; }
    public void setTurnMode(int m) { turnMode = m; }
    public int index() { return index; }
    public boolean busy() { return turning; }

    public void setPage(int idx) {
        index = idx;
        turning = false;
        outIndex = -1;
        invalidate();
    }

    public void turnTo(int idx, int dir) {
        outIndex = index;
        index = idx;
        if (turnMode == Prefs.TURN_NONE) { outIndex = -1; invalidate(); return; }
        turnDir = dir >= 0 ? 1 : -1;
        turning = true;
        turnStart = System.nanoTime();
        postOnAnimation(ticker);
        invalidate();
    }

    // ---------------------------------------------------------------- touch

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (turning) return true;
        gestures.onTouchEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                downAt = System.nanoTime();
                return true;
            case MotionEvent.ACTION_UP:
                float dx = e.getX() - downX, dy = e.getY() - downY;
                long ms = (System.nanoTime() - downAt) / 1000000L;
                if (Math.abs(dx) < Ui.dp(getContext(), 10) && Math.abs(dy) < Ui.dp(getContext(), 10) && ms < 400) {
                    tap(e.getX(), e.getY());
                }
                return true;
        }
        return true;
    }

    private void tap(float x, float y) {
        String href = linkAt(x, y);
        if (href != null) {
            if (host != null) host.onLink(href);
            return;
        }
        int w = getWidth(), h = getHeight();
        if (swipe == Prefs.SWIPE_VERTICAL) {
            if (y < h * 0.34f) { if (host != null) host.onTurn(1); }
            else if (y > h * 0.66f) { if (host != null) host.onTurn(-1); }
            else if (host != null) host.onToggleChrome();
        } else {
            boolean leftIsNext = rtl;
            if (leftIsNext ? x < w * 0.32f : x > w * 0.68f) { if (host != null) host.onTurn(1); }
            else if (leftIsNext ? x > w * 0.68f : x < w * 0.32f) { if (host != null) host.onTurn(-1); }
            else if (host != null) host.onToggleChrome();
        }
    }

    /** Room kept free at the top and the bottom for the chrome bars, so no line hides behind them. */
    private int insetV = 0;

    public void setVerticalInset(int px) {
        if (insetV == px) return;
        insetV = px;
        invalidate();
    }

    /** The link under a touch, or null. Checked before the tap zones, so a link inside the
     *  text is always reachable. */
    private String linkAt(float x, float y) {
        try {
            if (session == null || index < 0) return null;
            int chapter = session.chapterOf(index);
            StaticLayout sl = session.layout(chapter);
            if (sl == null) return null;
            int m = session.margin();
            float yy = y - m - insetV + sl.getLineTop(session.firstLine(index));
            if (yy < 0) return null;
            int line = sl.getLineForVertical((int) yy);
            float xx = x - m;
            if (xx < sl.getLineLeft(line) - Ui.dp(getContext(), 6)
                    || xx > sl.getLineRight(line) + Ui.dp(getContext(), 6)) return null;
            int off = sl.getOffsetForHorizontal(line, xx);
            CharSequence text = sl.getText();
            if (off < 0 || off >= text.length()) return null;
            if (text instanceof Spanned) {
                URLSpan[] spans = ((Spanned) text).getSpans(off, off + 1, URLSpan.class);
                if (spans != null && spans.length > 0) return spans[0].getURL();
            }
        } catch (Throwable ignored) {}
        return null;
    }

    // ---------------------------------------------------------------- drawing

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Ui.paperColor(paper));
        if (session == null || index < 0) return;
        float p = 1f;
        if (turning) {
            long t = (System.nanoTime() - turnStart) / 1000000L;
            p = ease.getInterpolation(Math.max(0f, Math.min(1f, t / (float) TURN_MS)));
        }
        int w = getWidth(), h = getHeight();
        if (turning && outIndex >= 0 && turnMode == Prefs.TURN_FADE) {
            drawPage(c, outIndex, 0f, 0f, 1f - p);
            drawPage(c, index, 0f, 0f, p);
        } else if (turning && outIndex >= 0) {
            if (swipe == Prefs.SWIPE_VERTICAL) {
                drawPage(c, index, 0f, turnDir * h * (1f - p), 1f);
                drawPage(c, outIndex, 0f, turnDir * -h * p, 1f);
            } else {
                float s = rtl ? -1f : 1f;
                drawPage(c, index, turnDir * s * w * (1f - p), 0f, 1f);
                drawPage(c, outIndex, -turnDir * s * w * p, 0f, 1f);
            }
        } else {
            drawPage(c, index, 0f, 0f, 1f);
        }
    }

    private void drawPage(Canvas c, int pageIdx, float dx, float dy, float alpha) {
        if (session == null || pageIdx < 0) return;
        int chapter = session.chapterOf(pageIdx);
        StaticLayout sl = session.layout(chapter);
        if (sl == null) return;
        int m = session.margin();
        int lines = sl.getLineCount();
        int first = Math.min(session.firstLine(pageIdx), Math.max(0, lines - 1));
        int end = Math.min(lines, Math.max(first + 1, session.endLine(pageIdx, lines)));
        if (end <= first) return;
        session.textPaint().setColor(Ui.paperInk(paper));

        int save = alpha < 0.999f
                ? c.saveLayerAlpha(0, 0, getWidth(), getHeight(), (int) (Math.max(0f, Math.min(1f, alpha)) * 255))
                : c.save();
        c.clipRect(m + dx, m + insetV + dy, getWidth() - m + dx, getHeight() - m - insetV + dy);
        c.translate(m + dx, m + insetV + dy - sl.getLineTop(first));
        sl.draw(c);
        c.restoreToCount(save);

        if (dim > 0f) {
            fill.setColor(((int) (dim * 255) << 24));
            c.drawRect(0, 0, getWidth(), getHeight(), fill);
        }
    }

    /** Where the text block sits, for the container transform. */
    public RectF pageRect() {
        int m = session == null ? 0 : session.margin();
        rect.set(m, m + insetV, getWidth() - m, getHeight() - m - insetV);
        return rect;
    }
}
