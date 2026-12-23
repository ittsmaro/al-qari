package maro.thereader;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

/**
 * A container transform, without a library: a card starts at the bounds of the tapped
 * index row, carrying that row's title and page number, and morphs into the page
 * rectangle. The reader is started when the card has filled the screen, so the swap
 * happens on a frame that already looks like the destination.
 */
public class MorphOverlay extends View {

    private final Rect start = new Rect();
    private final Rect end = new Rect();
    private final RectF card = new RectF();
    private final String title, page;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private float p;
    private Runnable then;

    private MorphOverlay(Activity a, Rect start, Rect end, String title, String page) {
        super(a);
        this.start.set(start);
        this.end.set(end);
        this.title = title;
        this.page = page;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Math.max(1f, Ui.dp(1f)));
    }

    /** Run the morph from {@code from}'s bounds, then do {@code then} (start the reader). */
    public static void run(final Activity a, final View from, final String title,
                           final String page, final Runnable then) {
        final int[] loc = new int[2];
        from.getLocationInWindow(loc);
        Rect s = new Rect(loc[0], loc[1], loc[0] + from.getWidth(), loc[1] + from.getHeight());
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        run(a, s, new Rect(0, 0, dm.widthPixels, dm.heightPixels), title, page, then);
    }

    /** Run the morph between two explicit rectangles. The end rectangle is the reader's
     *  actual page, not the screen, so the card lands exactly where the page will be. */
    public static void run(final Activity a, final Rect from, final Rect to, final String title,
                           final String page, final Runnable then) {
        final Rect s = new Rect(from);
        final Rect e = new Rect(to);
        final MorphOverlay ov = new MorphOverlay(a, s, e, title, page);
        ov.then = then;
        final ViewGroup root = (ViewGroup) a.getWindow().getDecorView();
        root.addView(ov, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        ValueAnimator v = ValueAnimator.ofFloat(0f, 1f);
        v.setDuration(320);
        v.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        v.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator an) {
                ov.p = (Float) an.getAnimatedValue();
                ov.invalidate();
            }
        });
        v.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator an) {
                if (ov.then != null) ov.then.run();
                root.removeView(ov);
            }
        });
        v.start();
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    @Override protected void onDraw(Canvas c) {
        float t = p;
        card.set(lerp(start.left, end.left, t), lerp(start.top, end.top, t),
                lerp(start.right, end.right, t), lerp(start.bottom, end.bottom, t));
        float radius = Ui.dp(12) * (1f - t);

        // the card's surface travels from the list's row colour to the page's paper
        int from = Ui.dark ? Ui.surface2 : Ui.surface3;
        int to = Ui.dark ? 0xFFD9D6CE : 0xFFFFFFFF;
        fill.setColor(Ui.mix(from, to, Math.min(1f, t * 1.4f)));
        c.drawRoundRect(card, radius, radius, fill);

        // a hairline that fades as the card becomes a page
        line.setColor(Ui.withAlpha(Ui.dark ? 0xFF000000 : 0xFF2A2015, (int) (30 * (1f - t))));
        c.drawRoundRect(card, radius, radius, line);

        // the row's title, moving and growing into the page's top corner
        float size = lerp(Ui.dp(14), Ui.dp(22), t);
        text.setTypeface(Ui.bold());
        text.setTextSize(size);
        text.setTextAlign(Paint.Align.RIGHT);
        text.setColor(Ui.mix(Ui.ink, Ui.dark ? 0xFF20201C : 0xFF1E1B16, t));
        float tx = lerp(start.right - Ui.dp(16), end.right - Ui.dp(30), t);
        float ty = lerp(start.centerY() + size * 0.34f, end.top + Ui.dp(96), t);
        String s = title;
        if (s == null) s = "";
        // keep it on one line while the card is narrow
        float maxW = Math.max(40f, tx - card.left - Ui.dp(16));
        if (text.measureText(s) > maxW) {
            while (s.length() > 1 && text.measureText(s + "…") > maxW) s = s.substring(0, s.length() - 1);
            s = s + "…";
        }
        c.drawText(s, tx, ty, text);

        // the page number rides with it, then fades out
        if (t < 0.75f && page != null) {
            text.setTextAlign(Paint.Align.LEFT);
            text.setColor(Ui.withAlpha(Ui.primary, (int) (255 * (1f - t / 0.75f))));
            text.setTextSize(lerp(Ui.dp(12), Ui.dp(14), t));
            text.setTypeface(Ui.semibold());
            c.drawText(page, lerp(start.left + Ui.dp(20), card.left + Ui.dp(24), t),
                    lerp(start.centerY() + size * 0.34f, card.centerY(), t), text);
        }
    }
}
