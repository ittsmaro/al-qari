package maro.thereader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * A soft drop shadow for the book cover. The platform's elevation shadow has no spread
 * control before API 31, so this draws concentric rounded rects with a falloff instead:
 * wide and faint at the outside, tight and darker at the contact edge.
 */
public class SoftShadow extends View {

    private static final int LAYERS = 14;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float w, h, radius;

    public SoftShadow(Context c) {
        super(c);
        setWillNotDraw(false);
    }

    public void setShape(float w, float h, float radius) {
        this.w = w;
        this.h = h;
        this.radius = radius;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (w <= 0 || h <= 0) return;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float maxGrow = Math.max(0f, (Math.min(getWidth(), getHeight()) - Math.min(w, h)) / 2f);
        int base = Ui.dark ? 150 : 26;
        for (int i = LAYERS; i >= 1; i--) {
            float t = i / (float) LAYERS;                       // 1 = outermost
            float grow = maxGrow * t;
            int a = (int) (base * Math.pow(1f - t, 2.6f));
            if (a <= 0) continue;
            paint.setColor(Ui.withAlpha(Ui.dark ? 0xFF000000 : 0xFF201A12, a));
            float dy = Ui.dp(0.9f) * LAYERS * (1f - t);
            // the shadow falls below the book, not evenly around it
            r.set(cx - w / 2f - grow * 0.85f, cy - h / 2f - grow * 0.5f + dy,
                    cx + w / 2f + grow * 0.85f, cy + h / 2f + grow * 1.1f + dy);
            c.drawRoundRect(r, radius + grow * 0.6f, radius + grow * 0.6f, paint);
        }
    }
}
