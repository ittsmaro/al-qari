package maro.thereader;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

/** Design tokens, typefaces and small widget builders shared by every screen. */
public final class Ui {

    // ---- palettes -------------------------------------------------------------
    //
    // Six quiet sets, each one a full light and a full dark scheme, so the whole app can
    // change its skin without a single screen knowing about colours. Order per set:
    // surface, surface2, surface3, ink, ink2, primary, pcontain, onPcontain, outline.

    public static final int P_SAND = 0, P_SAGE = 1, P_SLATE = 2, P_CLAY = 3, P_VIOLET = 4, P_STONE = 5;

    public static final int[][] PALETTES = {
            // sand: warm paper with a deep green
            {0xFFF4EFE5, 0xFFFBF7F0, 0xFFFFFFFF, 0xFF1E1B16, 0xFF6C655A, 0xFF2F5D4B, 0xFFDCE8DF, 0xFF1B3A2C, 0xFFDCD2C2},
            {0xFF131511, 0xFF1C1F19, 0xFF232720, 0xFFEDE9DF, 0xFFA9A395, 0xFF9BD3B4, 0xFF2A3E33, 0xFFCFE9DA, 0xFF3A3D34},
            // sage: a cooler green on pale linen
            {0xFFF1F3EE, 0xFFF8FAF6, 0xFFFFFFFF, 0xFF1B211C, 0xFF5F6A61, 0xFF3C6B52, 0xFFD9E6DC, 0xFF17362A, 0xFFD4DCD4},
            {0xFF111512, 0xFF1A201B, 0xFF222A23, 0xFFE9EDE7, 0xFFA2ADA5, 0xFF8FCFB0, 0xFF27382D, 0xFFCDE8D8, 0xFF343D35},
            // slate: blue grey, the quietest of them
            {0xFFEEF1F5, 0xFFF7F9FC, 0xFFFFFFFF, 0xFF161B22, 0xFF5B6674, 0xFF2E4A66, 0xFFD9E3EE, 0xFF14304A, 0xFFCCD6E2},
            {0xFF0F1319, 0xFF171C23, 0xFF1F262F, 0xFFE7EBF0, 0xFF9FA9B5, 0xFF8FB6D9, 0xFF26333F, 0xFFCFE2F5, 0xFF303A45},
            // clay: terracotta, warm without shouting
            {0xFFF5EFEA, 0xFFFBF6F1, 0xFFFFFFFF, 0xFF221B17, 0xFF6E6058, 0xFF7A4A3A, 0xFFEADAD1, 0xFF3E231B, 0xFFDED0C6},
            {0xFF15110F, 0xFF1D1815, 0xFF25201C, 0xFFEDE7E1, 0xFFABA098, 0xFFD9A48C, 0xFF3A2A23, 0xFFF2D8CB, 0xFF3C332D},
            // violet: deep plum ink on a cool page
            {0xFFF2EFF6, 0xFFF9F7FC, 0xFFFFFFFF, 0xFF1C1826, 0xFF645D73, 0xFF4A3F6B, 0xFFE1DAEC, 0xFF2B2440, 0xFFD6CFE2},
            {0xFF12101A, 0xFF1A1724, 0xFF221E2D, 0xFFE9E6F0, 0xFFA29BAF, 0xFFB4A6D9, 0xFF2C2740, 0xFFE0D8F5, 0xFF37314A},
            // stone: charcoal and a little brass
            {0xFFF3F1EC, 0xFFFAF8F4, 0xFFFFFFFF, 0xFF1D1B17, 0xFF6A655C, 0xFF4A4238, 0xFFE6E0D4, 0xFF2A2419, 0xFFDAD3C6},
            {0xFF131210, 0xFF1B1917, 0xFF23211D, 0xFFECE8E0, 0xFFA9A296, 0xFFC9B27A, 0xFF332D24, 0xFFF0E4C6, 0xFF3A362E}
    };

    public static String paletteName(int p) {
        switch (p) {
            case P_SAGE: return L.t("أخضر هادئ");
            case P_SLATE: return L.t("أزرق رمادي");
            case P_CLAY: return L.t("طيني");
            case P_VIOLET: return L.t("بنفسجي");
            case P_STONE: return L.t("حجري");
            default: return L.t("رملي");
        }
    }

    // ---- light ----
    public static final int L_SURFACE   = 0xFFF4EFE5;
    public static final int L_SURFACE2  = 0xFFFBF7F0;
    public static final int L_SURFACE3  = 0xFFFFFFFF;
    public static final int L_INK       = 0xFF1E1B16;
    public static final int L_INK2      = 0xFF6C655A;
    public static final int L_PRIMARY   = 0xFF2F5D4B;
    public static final int L_PCONTAIN  = 0xFFDCE8DF;
    public static final int L_OUTLINE   = 0xFFDCD2C2;
    public static final int L_SHADOW    = 0x1A2A2015;

    // ---- dark ----
    public static final int D_SURFACE   = 0xFF131511;
    public static final int D_SURFACE2  = 0xFF1C1F19;
    public static final int D_SURFACE3  = 0xFF232720;
    public static final int D_INK       = 0xFFEDE9DF;
    public static final int D_INK2      = 0xFFA9A395;
    public static final int D_PRIMARY   = 0xFF9BD3B4;
    public static final int D_PCONTAIN  = 0xFF2A3E33;
    public static final int D_OUTLINE   = 0xFF3A3D34;
    public static final int D_SHADOW    = 0x66000000;

    /** Four type steps. Nothing in the app uses a size that is not one of these
     *  (the index scale preference multiplies them, which is the one exception). */
    public static final float T1 = 12f;   // caption, label, page number
    public static final float T2 = 14f;   // body, list row, button
    public static final float T3 = 17f;   // screen title, cover action
    public static final float T4 = 22f;   // display, the one big word per screen

    public static boolean dark;
    public static int surface, surface2, surface3, ink, ink2, primary, pcontain, onPcontain, outline, shadow,
            onPrimary;

    private static Typeface reg, med, semi, bold;
    private static float density;

    public static int palette = P_SAND;

    public static void init(Context c, boolean isDark) {
        init(c, isDark, palette);
    }

    public static void init(Context c, boolean isDark, int which) {
        dark = isDark;
        palette = Math.max(0, Math.min(PALETTES.length / 2 - 1, which));
        int[] set = PALETTES[palette * 2 + (isDark ? 1 : 0)];
        surface = set[0];
        surface2 = set[1];
        surface3 = set[2];
        ink = set[3];
        ink2 = set[4];
        primary = set[5];
        pcontain = set[6];
        onPcontain = set[7];
        outline = set[8];
        onPrimary = readable(primary);
        shadow = isDark ? D_SHADOW : L_SHADOW;
        density = c.getResources().getDisplayMetrics().density;
        if (reg == null) {
            try {
                reg  = Typeface.createFromAsset(c.getAssets(), "fonts/IBMPlexSansArabic-Regular.ttf");
                med  = Typeface.createFromAsset(c.getAssets(), "fonts/IBMPlexSansArabic-Medium.ttf");
                semi = Typeface.createFromAsset(c.getAssets(), "fonts/IBMPlexSansArabic-SemiBold.ttf");
                bold = Typeface.createFromAsset(c.getAssets(), "fonts/IBMPlexSansArabic-Bold.ttf");
            } catch (Throwable t) {
                reg = Typeface.SANS_SERIF;
                med = Typeface.SANS_SERIF;
                semi = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
                bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
            }
        }
    }

    public static Typeface regular() { return reg == null ? Typeface.SANS_SERIF : reg; }
    public static Typeface medium()  { return med == null ? regular() : med; }
    public static Typeface semibold(){ return semi == null ? regular() : semi; }
    public static Typeface bold()    { return bold == null ? regular() : bold; }

    public static int dp(Context c, float v) {
        float d = density > 0 ? density : c.getResources().getDisplayMetrics().density;
        return Math.round(v * d);
    }
    public static int dp(float v) { return Math.round(v * (density > 0 ? density : 3f)); }

    /** Which way the app itself runs: the reader's language, not the book's. */
    public static int dir() {
        return L.en ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL;
    }

    public static int textDir() {
        return L.en ? View.TEXT_DIRECTION_LTR : View.TEXT_DIRECTION_RTL;
    }

    public static TextView text(Context c, String s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        t.setTextDirection(textDir());
        return t;
    }

    public static GradientDrawable round(int fill, float radius, int strokeColor, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (strokeDp > 0) g.setStroke(strokeDp, strokeColor);
        return g;
    }

    /** A rectangle with per-corner radii, in dp. Order: top-left, top-right, bottom-right, bottom-left. */
    public static GradientDrawable round4(int fill, float tl, float tr, float br, float bl) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadii(new float[]{tl, tl, tr, tr, br, br, bl, bl});
        return g;
    }

    /** The surface a chrome bar or a sheet sits on: one tonal step above the page, rounded
     *  on the edge that faces the book, with elevation doing the separation. */
    /** Black or white, whichever a person can actually read on this fill. */
    public static int readable(int fill) {
        double l = 0.2126 * ((fill >> 16) & 0xff) + 0.7152 * ((fill >> 8) & 0xff) + 0.0722 * (fill & 0xff);
        return l > 150 ? 0xFF14140F : 0xFFFFFFFF;
    }

    public static GradientDrawable sheet(int fill, float radius, boolean roundTop) {
        return roundTop
                ? round4(fill, radius, radius, 0, 0)
                : round4(fill, 0, 0, radius, radius);
    }

    public static Drawable ripple(int fill, float radius, int rippleColor, int strokeColor, int strokeDp) {
        GradientDrawable content = round(fill, radius, strokeColor, strokeDp);
        RippleDrawable r = new RippleDrawable(ColorStateList.valueOf(rippleColor), content, null);
        r.setPadding(0, 0, 0, 0);
        return r;
    }

    /** Round icon button with a ripple and a comfortable touch target. */
    public static ImageView iconButton(Context c, int res, int tint, float sizeDp) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setColorFilter(tint);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = dp(c, sizeDp * 0.26f);
        v.setPadding(pad, pad, pad, pad);
        v.setBackground(ripple(0x00000000, dp(c, sizeDp), withAlpha(tint, 40), 0, 0));
        return v;
    }

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    public static int mix(int a, int b, float t) {
        int ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a);
        int br = Color.red(b), bg = Color.green(b), bb = Color.blue(b);
        return Color.rgb((int) (ar + (br - ar) * t), (int) (ag + (bg - ag) * t), (int) (ab + (bb - ab) * t));
    }

    /** A book lends one thin accent line and its progress bar; everything else is the theme. */
    public static int accent(int bookColor) {
        if (bookColor == 0) return primary;
        return dark ? mix(bookColor, 0xFFFFFFFF, 0.45f) : mix(bookColor, 0xFF000000, 0.12f);
    }

    public static void fadeInUp(View v, long delay, long dur) {
        v.setAlpha(0f);
        v.setTranslationY(dp(14));
        v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(dur)
                .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)).start();
    }


    // ---- paper: what a book page is drawn on -------------------------------------

    public static final int PAPER_LIGHT = 0, PAPER_SEPIA = 1, PAPER_NIGHT = 2;

    public static int paperColor(int mode) {
        if (mode == PAPER_NIGHT) return 0xFF12140F;
        if (mode == PAPER_SEPIA) return 0xFFF2E7D1;
        return 0xFFFDFBF5;
    }

    public static int paperInk(int mode) {
        if (mode == PAPER_NIGHT) return 0xFFE5E1D7;
        if (mode == PAPER_SEPIA) return 0xFF3B2F1F;
        return 0xFF1F1D18;
    }

    public static int paperInk2(int mode) {
        if (mode == PAPER_NIGHT) return 0xFF9C978B;
        if (mode == PAPER_SEPIA) return 0xFF7A6A52;
        return 0xFF6C655A;
    }

    public static boolean paperDark(int mode) { return mode == PAPER_NIGHT; }

    /** A tint for chrome that sits on the paper: separators and quiet labels. */
    public static int paperHair(int mode) {
        return paperDark(mode) ? 0x22FFFFFF : 0x18000000;
    }


    // ---- small controls shared by the reader's panels -----------------------------

    public interface Pick { void onPick(int index); }

    /** A pill of choices: the selected one sits on the raised surface. */
    public static android.view.View segmented(Context c, String[] labels, int selected, final Pick cb) {
        final android.widget.LinearLayout row = new android.widget.LinearLayout(c);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setLayoutDirection(dir());
        row.setBackground(round(withAlpha(ink2, dark ? 40 : 26), dp(c, 12), 0, 0));
        row.setPadding(dp(c, 3), dp(c, 3), dp(c, 3), dp(c, 3));
        final TextView[] views = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            final TextView t = text(c, labels[i], T2, ink2, semibold());
            t.setGravity(android.view.Gravity.CENTER);
            t.setPadding(0, dp(c, 9), 0, dp(c, 9));
            views[i] = t;
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    for (int k = 0; k < views.length; k++) paintSegment(views[k], k == idx);
                    cb.onPick(idx);
                }
            });
            row.addView(t, new android.widget.LinearLayout.LayoutParams(0,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        for (int i = 0; i < views.length; i++) paintSegment(views[i], i == selected);
        return row;
    }

    private static void paintSegment(TextView t, boolean on) {
        Context c = t.getContext();
        t.setTextColor(on ? primary : ink2);
        t.setBackground(on ? round(surface3, dp(c, 9), 0, 0) : null);
        t.setElevation(on ? dp(c, 1) : 0);
    }

    /** A quiet row label above a group of controls. */
    public static TextView label(Context c, String s) {
        TextView t = text(c, s, T1, ink2, semibold());
        t.setPadding(dp(c, 4), 0, dp(c, 4), dp(c, 8));
        return t;
    }

    // ---- system bars -------------------------------------------------------

    /** The status and navigation bars are part of the app: visible, tinted with the
     *  theme surface, and with icon polarity that matches it. */
    public static void applySystemBars(android.app.Activity a) {
        android.view.Window w = a.getWindow();
        w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        w.setStatusBarColor(surface);
        w.setNavigationBarColor(surface);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            w.setNavigationBarDividerColor(surface);
        }
        int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
        if (!dark) {
            f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (android.os.Build.VERSION.SDK_INT >= 26) f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        w.getDecorView().setSystemUiVisibility(f);
    }

    /** A pushed screen arrives from below and fades in; the screen under it stays put. */
    public static void pushIn(android.app.Activity a) {
        a.overridePendingTransition(R.anim.screen_in, R.anim.screen_stay);
    }

    /** A popped screen fades away and settles down, revealing what was under it. */
    public static void popOut(android.app.Activity a) {
        a.overridePendingTransition(R.anim.screen_stay, R.anim.screen_out);
    }

    /** Press feedback for anything that is not already carrying a ripple. */
    public static void press(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View view, android.view.MotionEvent e) {
                int a = e.getActionMasked();
                if (a == android.view.MotionEvent.ACTION_DOWN) {
                    view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90)
                            .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)).start();
                } else if (a == android.view.MotionEvent.ACTION_UP
                        || a == android.view.MotionEvent.ACTION_CANCEL) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(180)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start();
                }
                return false;
            }
        });
    }

    /** The one easing every screen uses for a surface that moves on its own. */
    public static android.view.animation.Interpolator ease() {
        return new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f);
    }
}
