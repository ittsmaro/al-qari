package maro.thereader;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * A surface that comes in over the page: a sheet from the bottom, or a drawer from the
 * right. One scrim, one animation, and a handle the caller keeps to close it.
 */
public class Sheet {

    public static class Handle {
        private final ViewGroup container;
        private final View panel;
        private final View scrim;
        private final boolean side;
        private boolean closing;

        Handle(ViewGroup c, View p, View s, boolean side) {
            container = c;
            panel = p;
            scrim = s;
            this.side = side;
        }

        public boolean open() { return !closing; }

        public void dismiss() {
            if (closing) return;
            closing = true;
            panel.animate().translationX(side ? panel.getWidth() : 0f)
                    .translationY(side ? 0f : panel.getHeight())
                    .setDuration(210).setInterpolator(Ui.ease()).start();
            scrim.animate().alpha(0f).setDuration(190).withEndAction(new Runnable() {
                public void run() {
                    if (container.getParent() instanceof ViewGroup) {
                        ((ViewGroup) container.getParent()).removeView(container);
                    }
                }
            }).start();
        }
    }

    private static Handle show(final Activity a, ViewGroup host, View panel, boolean side, boolean fill,
                               boolean fromRight) {
        FrameLayout container = new FrameLayout(a);
        container.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        View scrim = new View(a);
        scrim.setBackgroundColor(0xA6000000);   // 65% black: the page behind reads as a hint, not as text
        scrim.setAlpha(0f);
        container.addView(scrim, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        int screenH = a.getResources().getDisplayMetrics().heightPixels;
        FrameLayout.LayoutParams lp;
        if (side) {
            lp = new FrameLayout.LayoutParams(Math.min(screenW - Ui.dp(a, 44), Ui.dp(a, 330)),
                    FrameLayout.LayoutParams.MATCH_PARENT);
            lp.gravity = fromRight ? Gravity.RIGHT : Gravity.LEFT;
            panel.setTranslationX(fromRight ? lp.width : -lp.width);
        } else {
            lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                    fill ? Math.round(screenH * 0.86f) : FrameLayout.LayoutParams.WRAP_CONTENT);
            lp.gravity = Gravity.BOTTOM;
        }
        panel.setElevation(Ui.dp(a, 16));
        container.addView(panel, lp);
        host.addView(container, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        scrim.animate().alpha(1f).setDuration(200).start();
        if (side) {
            panel.animate().translationX(0f).setDuration(240).setInterpolator(Ui.ease()).start();
        } else {
            panel.post(new Runnable() {
                public void run() { }
            });
            panel.setTranslationY(Ui.dp(a, 30));
            panel.setAlpha(0f);
            panel.animate().translationY(0f).alpha(1f).setDuration(240)
                    .setInterpolator(Ui.ease()).start();
        }

        final Handle h = new Handle(container, panel, scrim, side);
        scrim.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); }
        });
        return h;
    }

    /** A drawer on the edge the book starts from, full height. */
    public static Handle side(Activity a, ViewGroup host, View panel) {
        return show(a, host, panel, true, true, true);
    }

    public static Handle side(Activity a, ViewGroup host, View panel, boolean fromRight) {
        return show(a, host, panel, true, true, fromRight);
    }

    /** A sheet from the bottom that is as tall as its content. */
    public static Handle bottom(Activity a, ViewGroup host, View panel) {
        return show(a, host, panel, false, false, true);
    }

    /** A sheet from the bottom that fills most of the screen, for lists. */
    public static Handle tall(Activity a, ViewGroup host, View panel) {
        return show(a, host, panel, false, true, true);
    }

    /** The shared look of a panel: surface, rounded on the edge that faces the page. */
    public static View frame(Activity a, boolean side) {
        return frame(a, side, true);
    }

    /** The shared look of a panel, with its rounding on the side that faces the page. */
    public static View frame(Activity a, boolean side, boolean fromRight) {
        android.widget.LinearLayout box = new android.widget.LinearLayout(a);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setLayoutDirection(Ui.dir());
        if (side) {
            box.setBackground(fromRight
                    ? Ui.round4(Ui.surface2, Ui.dp(a, 22), 0, 0, Ui.dp(a, 22))
                    : Ui.round4(Ui.surface2, 0, Ui.dp(a, 22), Ui.dp(a, 22), 0));
        } else {
            box.setBackground(Ui.round4(Ui.surface2, Ui.dp(a, 22), Ui.dp(a, 22), 0, 0));
        }
        return box;
    }
}
