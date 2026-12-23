package maro.thereader;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The reading controls, one tap away from the page: paper, type size, margins, light and
 *  the direction the page turns. */
public class ReaderPanel {

    public interface OnChange {
        void onPaper(int mode);
        void onTextSize(float sp);
        void onMargin(int dp);
        void onBrightness(float value);
        void onSwipe(int mode);
        void onDirection(int mode);
    }

    public static View build(final Activity a, final Prefs prefs, final boolean textBook,
                             final boolean rtl, final OnChange cb) {
        LinearLayout box = (LinearLayout) Sheet.frame(a, false);
        box.setPadding(0, Ui.dp(a, 18), 0, Ui.dp(a, 26));

        android.widget.ScrollView sc = new android.widget.ScrollView(a);
        sc.setClipToPadding(false);
        LinearLayout inner = new LinearLayout(a);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setLayoutDirection(Ui.dir());
        inner.setPadding(Ui.dp(a, 20), 0, Ui.dp(a, 20), Ui.dp(a, 20));
        sc.addView(inner, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        box.addView(sc, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        inner.addView(Ui.text(a, L.t("القراءة"), Ui.T3, Ui.ink, Ui.bold()));

        // paper
        inner.addView(section(a, L.t("وضع القراءة")));
        inner.addView(Ui.segmented(a, new String[]{L.t("فاتح"), L.t("سيبيا"), L.t("ليلي")}, prefs.paper,
                new Ui.Pick() {
                    public void onPick(int i) {
                        prefs.paper = i;
                        prefs.save(a);
                        if (cb != null) cb.onPaper(i);
                    }
                }));

        if (textBook) {
            inner.addView(section(a, L.t("حجم الخط")));
            inner.addView(sizeRow(a, prefs, cb));

            inner.addView(section(a, L.t("الهوامش")));
            final TextView mv = Ui.text(a, prefs.margin + L.t(" نقطة"), Ui.T1, Ui.ink2, Ui.medium());
            mv.setTextDirection(View.TEXT_DIRECTION_LTR);
            mv.setPadding(0, 0, 0, Ui.dp(a, 2));
            inner.addView(mv);
            final Scrubber ms = new Scrubber(a);
            ms.setCount(33);
            ms.setPage(Math.max(0, Math.min(32, prefs.margin - 12)), false);
            ms.setOnSeek(new Scrubber.OnSeek() {
                public void onScrubStart() {}
                public void onScrub(int page, boolean committed) {
                    int dp = 12 + Math.max(0, Math.min(32, page));
                    mv.setText(dp + L.t(" نقطة"));
                    prefs.margin = dp;
                    if (committed) {
                        prefs.save(a);
                        if (cb != null) cb.onMargin(dp);
                    }
                }
            });
            inner.addView(ms, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        // brightness
        inner.addView(section(a, L.t("سطوع الشاشة")));
        final TextView bv = Ui.text(a, prefs.brightness <= 0.01f ? L.t("تلقائي")
                : Math.round(prefs.brightness * 100) + L.t("٪"), Ui.T1, Ui.ink2, Ui.medium());
        bv.setTextDirection(View.TEXT_DIRECTION_LTR);
        inner.addView(bv);
        final Scrubber bs = new Scrubber(a);
        bs.setCount(96);
        bs.setPage(prefs.brightness <= 0.01f ? 0
                : Math.round((prefs.brightness - 0.05f) / 0.95f * 95f), false);
        bs.setOnSeek(new Scrubber.OnSeek() {
            public void onScrubStart() {}
            public void onScrub(int page, boolean committed) {
                if (page <= 0) {
                    bv.setText(L.t("تلقائي"));
                    prefs.brightness = 0f;
                    if (committed) {
                        prefs.save(a);
                        if (cb != null) cb.onBrightness(0f);
                    }
                    return;
                }
                float v = 0.05f + (page / 95f) * 0.95f;
                bv.setText(Math.round(v * 100) + L.t("٪"));
                prefs.brightness = v;
                if (committed) {
                    prefs.save(a);
                    if (cb != null) cb.onBrightness(v);
                }
            }
        });
        inner.addView(bs, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        // which way the book runs
        inner.addView(section(a, L.t("اتجاه الكتاب")));
        inner.addView(Ui.segmented(a, new String[]{L.t("عربي (من اليمين)"), L.t("إنجليزي (من الشمال)")},
                rtl ? 0 : 1, new Ui.Pick() {
                    public void onPick(int i) { if (cb != null) cb.onDirection(i + 1); }
                }));

        // swipe
        inner.addView(section(a, L.t("اتجاه السحب")));
        inner.addView(Ui.segmented(a, new String[]{L.t("أفقي"), L.t("رأسي")}, prefs.swipe, new Ui.Pick() {
            public void onPick(int i) {
                prefs.swipe = i;
                prefs.save(a);
                if (cb != null) cb.onSwipe(i);
            }
        }));
        return box;
    }

    private static View section(Activity a, String s) {
        TextView t = Ui.label(a, s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(a, 20);
        t.setLayoutParams(lp);
        return t;
    }

    private static View sizeRow(final Activity a, final Prefs prefs, final OnChange cb) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(Ui.dir());
        row.setGravity(Gravity.CENTER_VERTICAL);

        final TextView value = Ui.text(a, String.valueOf(Math.round(prefs.textSize)), Ui.T2, Ui.ink,
                Ui.semibold());
        value.setGravity(Gravity.CENTER);
        value.setTextDirection(View.TEXT_DIRECTION_LTR);

        TextView minus = step(a, "−");
        TextView plus = step(a, "+");

        row.addView(minus);
        row.addView(value, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(plus);

        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { apply(a, prefs, cb, value, -1f); }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { apply(a, prefs, cb, value, 1f); }
        });
        return row;
    }

    private static void apply(Activity a, Prefs prefs, OnChange cb, TextView value, float delta) {
        float next = Math.max(13f, Math.min(30f, Math.round(prefs.textSize) + delta));
        if (next == prefs.textSize) return;
        prefs.textSize = next;
        prefs.save(a);
        value.setText(String.valueOf(Math.round(next)));
        value.setScaleX(1.18f);
        value.setScaleY(1.18f);
        value.animate().scaleX(1f).scaleY(1f).setDuration(180)
                .setInterpolator(new android.view.animation.OvershootInterpolator(2.4f)).start();
        if (cb != null) cb.onTextSize(next);
    }

    private static TextView step(Activity a, String label) {
        TextView t = Ui.text(a, label, Ui.T3, Ui.primary, Ui.semibold());
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(Ui.dp(a, 56));
        t.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 8));
        t.setBackground(Ui.ripple(Ui.surface3, Ui.dp(a, 14), Ui.withAlpha(Ui.primary, 40),
                Ui.withAlpha(Ui.outline, 200), Math.max(1, Ui.dp(a, 1))));
        return t;
    }
}
