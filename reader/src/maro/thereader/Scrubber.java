package maro.thereader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** A slim seek bar for a 400-page book: drag to move, lift to land. */
public class Scrubber extends View {

    public interface OnSeek {
        void onScrubStart();
        void onScrub(int page, boolean committed);   // 0-based
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private int count = 400;
    private int page = 0;
    private boolean dragging;
    private float thumbScale = 1f;
    private OnSeek cb;
    private boolean rtl = true;

    public Scrubber(Context c) {
        super(c);
        setWillNotDraw(false);
    }

    public void setOnSeek(OnSeek s) { cb = s; }
    public void setRtl(boolean v) { rtl = v; invalidate(); }
    public void setCount(int n) { count = Math.max(1, n); invalidate(); }

    public void setPage(int p, boolean animate) {
        page = Math.max(0, Math.min(count - 1, p));
        if (animate) {
            animate().scaleX(1f).scaleY(1f).setDuration(160).start();
        }
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        int height = Ui.dp(getContext(), 40);
        setMeasuredDimension(MeasureSpec.getSize(w), height);
    }

    private float pad() { return Ui.dp(getContext(), 10); }

    private float trackY() { return getHeight() / 2f; }
    private float trackH() { return Ui.dp(getContext(), 4); }
    private float usable() { return Math.max(1f, getWidth() - pad() * 2); }

    /** Arabic reading runs right to left, so the fill starts at the right edge; a Latin
     *  book starts at the left one. */
    private float xFor(int p) {
        float f = count <= 1 ? 0f : (float) p / (count - 1);
        return rtl ? getWidth() - pad() - f * usable() : pad() + f * usable();
    }

    private int pageFor(float x) {
        float f = rtl ? (getWidth() - pad() - x) / usable() : (x - pad()) / usable();
        f = Math.max(0f, Math.min(1f, f));
        return Math.round(f * (count - 1));
    }

    @Override protected void onDraw(Canvas c) {
        float cy = trackY(), h = trackH();
        float x = xFor(page);
        paint.setColor(Ui.withAlpha(Ui.ink2, Ui.dark ? 60 : 46));
        r.set(pad(), cy - h / 2, pad() + usable(), cy + h / 2);
        c.drawRoundRect(r, h / 2, h / 2, paint);
        paint.setColor(Ui.primary);
        if (rtl) {
            r.set(Math.min(getWidth() - pad() - h, x), cy - h / 2, getWidth() - pad(), cy + h / 2);
        } else {
            r.set(pad(), cy - h / 2, Math.max(pad() + h, x), cy + h / 2);
        }
        c.drawRoundRect(r, h / 2, h / 2, paint);
        float tr = Ui.dp(getContext(), 7) * thumbScale;
        paint.setColor(Ui.primary);
        c.drawCircle(x, cy, tr, paint);
        paint.setColor(Ui.surface);
        c.drawCircle(x, cy, tr * 0.42f, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                thumbScale = 1.35f;
                getParent().requestDisallowInterceptTouchEvent(true);
                if (cb != null) cb.onScrubStart();
                page = pageFor(e.getX());
                if (cb != null) cb.onScrub(page, false);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return true;
                page = pageFor(e.getX());
                if (cb != null) cb.onScrub(page, false);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return true;
                dragging = false;
                thumbScale = 1f;
                page = pageFor(e.getX());
                if (cb != null) cb.onScrub(page, true);
                invalidate();
                return true;
        }
        return super.onTouchEvent(e);
    }
}
