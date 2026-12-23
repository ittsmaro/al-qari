package maro.thereader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** A Material 3 style switch: a pill track and a travelling thumb. */
public class Toggle extends View {

    public interface OnChange { void onChanged(boolean on); }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean on;
    private float t;              // 0..1 animated position
    private OnChange cb;

    public Toggle(Context c) {
        super(c);
        setClickable(true);
        setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                set(!on, true);
                if (cb != null) cb.onChanged(on);
            }
        });
    }

    public void setOnChange(OnChange c) { cb = c; }

    public void set(boolean value, boolean animate) {
        on = value;
        if (animate) {
            animate().cancel();
            post(new Runnable() { public void run() {
                android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(t, on ? 1f : 0f);
                a.setDuration(220);
                a.setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f));
                a.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                    public void onAnimationUpdate(android.animation.ValueAnimator an) {
                        t = (Float) an.getAnimatedValue();
                        invalidate();
                    }
                });
                a.start();
            }});
        } else {
            t = on ? 1f : 0f;
            invalidate();
        }
    }

    public boolean isOn() { return on; }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(Ui.dp(getContext(), 52), Ui.dp(getContext(), 32));
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float r = h / 2f;
        int off = Ui.dark ? 0xFF3A3D34 : 0xFFDCD2C2;
        int track = Ui.mix(off, Ui.primary, t);
        p.setColor(track);
        c.drawRoundRect(0, 0, w, h, r, r, p);
        float thumbR = r - Ui.dp(getContext(), 3.5f);
        float cx = r + (w - 2 * r) * t;
        p.setColor(Ui.dark ? Ui.mix(0xFF8A867C, 0xFFF2F5F0, t) : Ui.mix(0xFFF7F3EA, 0xFFFFFFFF, t));
        c.drawCircle(cx, r, thumbR, p);
    }
}
