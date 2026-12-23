package maro.thereader;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A small floating message with one action, in the Material 3 snackbar shape. */
public class Snack {

    private static View current;

    public static void show(final ViewGroup root, String text, String action, final Runnable onAction) {
        show(root, text, action, onAction, 132);
    }

    /** {@code bottomDp} keeps the snack clear of whatever the screen has at the bottom. */
    public static void show(final ViewGroup root, String text, String action, final Runnable onAction,
                            int bottomDp) {
        final Context c = root.getContext();
        if (current != null && current.getParent() != null) {
            ((ViewGroup) current.getParent()).removeView(current);
        }
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(c, 18), Ui.dp(c, 13), Ui.dp(c, 18), Ui.dp(c, 13));
        row.setBackground(Ui.round(Ui.dark ? 0xFF2B3129 : 0xFF26231D, Ui.dp(c, 14), 0, 0));
        row.setElevation(Ui.dp(c, 6));

        TextView t = Ui.text(c, text, Ui.T2, Ui.dark ? 0xFFF1EEE6 : 0xFFF6F2EA, Ui.medium());
        row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (action != null) {
            TextView a = Ui.text(c, action, Ui.T2, Ui.dark ? 0xFF9BD3B4 : 0xFFA8D6BE, Ui.semibold());
            a.setPaddingRelative(Ui.dp(c, 16), 0, 0, 0);
            a.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    dismiss();
                    if (onAction != null) onAction.run();
                }
            });
            row.addView(a);
        }

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = Ui.dp(c, bottomDp);
        lp.leftMargin = Ui.dp(c, 18);
        lp.rightMargin = Ui.dp(c, 18);
        root.addView(row, lp);
        current = row;
        row.setTag(Boolean.TRUE);
        row.setTranslationY(Ui.dp(c, 24));
        row.setAlpha(0f);
        row.animate().alpha(1f).translationY(0f).setDuration(220)
                .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)).start();
        final View self = row;
        row.postDelayed(new Runnable() {
            public void run() {
                if (self.getParent() == null) return;
                self.animate().alpha(0f).translationY(Ui.dp(c, 16)).setDuration(200)
                        .withEndAction(new Runnable() {
                            public void run() {
                                if (self.getParent() != null) ((ViewGroup) self.getParent()).removeView(self);
                                if (current == self) current = null;
                            }
                        }).start();
            }
        }, 3200);
    }

    private static void dismiss() {
        if (current == null) return;
        if (current.getParent() != null) ((ViewGroup) current.getParent()).removeView(current);
        current = null;
    }
}
