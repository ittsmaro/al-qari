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
    public static int surface, surface2, surface3, ink, ink2, primary, pcontain, onPcontain, outline, shadow;

    private static Typeface reg, med, semi, bold;
    private static float density;

    public static void init(Context c, boolean isDark) {
        dark = isDark;
        if (isDark) {
            surface = D_SURFACE; surface2 = D_SURFACE2; surface3 = D_SURFACE3;
            ink = D_INK; ink2 = D_INK2; primary = D_PRIMARY; pcontain = D_PCONTAIN;
            onPcontain = 0xFFCFE9DA; outline = D_OUTLINE; shadow = D_SHADOW;
        } else {
            surface = L_SURFACE; surface2 = L_SURFACE2; surface3 = L_SURFACE3;
            ink = L_INK; ink2 = L_INK2; primary = L_PRIMARY; pcontain = L_PCONTAIN;
            onPcontain = 0xFF1B3A2C; outline = L_OUTLINE; shadow = L_SHADOW;
        }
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

    public static TextView text(Context c, String s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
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
