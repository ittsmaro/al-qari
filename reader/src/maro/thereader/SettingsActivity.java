package maro.thereader;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Appearance, page turn, brightness, index type size and the About card. */
public class SettingsActivity extends Activity {

    private Prefs prefs;
    private LinearLayout root;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = Prefs.get(this);
        Ui.init(this, prefs.isDark(this), prefs.palette);
        setContentView(build());
        getWindow().getDecorView().setBackgroundColor(Ui.surface);
        Ui.applySystemBars(this);
    }

    private View build() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.surface);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(10), Ui.dp(16), Ui.dp(16), Ui.dp(8));
        ImageView back = Ui.iconButton(this, R.drawable.ic_back, Ui.ink, 44);
        back.setScaleX(-1f);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { goBack(); } });
        bar.addView(back);
        TextView h = Ui.text(this, "الإعدادات", Ui.T4, Ui.ink, Ui.bold());
        h.setPadding(Ui.dp(6), 0, 0, 0);
        bar.addView(h, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        ScrollView sc = new ScrollView(this);
        sc.setClipToPadding(false);
        sc.setPadding(Ui.dp(16), Ui.dp(6), Ui.dp(16), Ui.dp(36));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sc.addView(col);
        root.addView(sc, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- appearance ----
        section(col, "المظهر");
        int themeSel = prefs.theme == Prefs.THEME_LIGHT ? 0
                : (prefs.theme == Prefs.THEME_DARK ? 1 : 2);
        card(col, segmented(new String[]{"فاتح", "غامق", "حسب النظام"},
                themeSel, new Pick() {
                    public void onPick(int i) {
                        prefs.theme = i == 0 ? Prefs.THEME_LIGHT
                                : (i == 1 ? Prefs.THEME_DARK : Prefs.THEME_SYSTEM);
                        prefs.save(SettingsActivity.this);
                        recreate();
                    }
                }));

        // ---- the colour set the whole app wears ----
        section(col, "ألوان التطبيق");
        card(col, paletteRow());

        // ---- book surface: the page has its own paper, chosen here and kept here ----
        section(col, "ورق الكتاب");
        card(col, segmented(new String[]{"فاتح", "سيبيا", "ليلي"},
                prefs.paper, new Pick() {
                    public void onPick(int i) {
                        prefs.paper = i;
                        prefs.save(SettingsActivity.this);
                    }
                }));

        // ---- which way a swipe turns the page ----
        section(col, "اتجاه السحب");
        card(col, segmented(new String[]{"أفقي", "رأسي"}, prefs.swipe, new Pick() {
            public void onPick(int i) {
                prefs.swipe = i;
                prefs.save(SettingsActivity.this);
            }
        }));

        // ---- the reflowable books' own type ----
        section(col, "النصوص");
        LinearLayout textCard = card(col, null);
        TextView textHead = Ui.text(this, "حجم الخط", Ui.T2, Ui.ink, Ui.medium());
        textCard.addView(textHead);
        int sizeSel = 1;
        if (prefs.textSize <= 16.5f) sizeSel = 0;
        else if (prefs.textSize >= 25.5f) sizeSel = 3;
        else if (prefs.textSize >= 20.5f) sizeSel = 2;
        textCard.addView(segmented(new String[]{"صغير", "عادي", "كبير", "أكبر"}, sizeSel, new Pick() {
            public void onPick(int i) {
                float[] v = {15f, 18f, 21f, 26f};
                prefs.textSize = v[i];
                prefs.save(SettingsActivity.this);
            }
        }));
        TextView marginHead = Ui.text(this, "الهوامش", Ui.T2, Ui.ink, Ui.medium());
        marginHead.setPadding(0, Ui.dp(14), 0, 0);
        textCard.addView(marginHead);
        int marginSel = 1;
        if (prefs.margin <= 16) marginSel = 0;
        else if (prefs.margin >= 32) marginSel = 2;
        textCard.addView(segmented(new String[]{"ضيقة", "عادية", "واسعة"}, marginSel, new Pick() {
            public void onPick(int i) {
                int[] v = {14, 20, 32};
                prefs.margin = v[i];
                prefs.save(SettingsActivity.this);
            }
        }));

        // ---- brightness ----
        section(col, "سطوع الشاشة");
        LinearLayout bcard = card(col, null);
        final TextView val = Ui.text(this, prefs.brightness <= 0.01f ? "تلقائي"
                : Math.round(prefs.brightness * 100) + "٪", Ui.T2, Ui.ink2, Ui.semibold());
        bcard.addView(val);
        final Scrubber br = new Scrubber(this);
        br.setCount(96);
        br.setPage(prefs.brightness <= 0.01f ? 0 : Math.round((prefs.brightness - 0.05f) / 0.95f * 95f), false);
        br.setOnSeek(new Scrubber.OnSeek() {
            public void onScrubStart() {}
            public void onScrub(int page, boolean committed) {
                float v = 0.05f + (page / 95f) * 0.95f;
                val.setText(Math.round(v * 100) + "٪");
                prefs.brightness = v;
                if (committed) {
                    prefs.save(SettingsActivity.this);
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    lp.screenBrightness = v;
                    getWindow().setAttributes(lp);
                }
            }
        });
        bcard.addView(br, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView auto = Ui.text(this, "استخدام سطوع النظام", Ui.T1, Ui.primary, Ui.semibold());
        auto.setPadding(0, Ui.dp(6), 0, Ui.dp(4));
        auto.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                prefs.brightness = 0f;
                prefs.save(SettingsActivity.this);
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
                getWindow().setAttributes(lp);
                val.setText("تلقائي");
                br.setPage(0, false);
            }
        });
        bcard.addView(auto);

        // ---- keep screen on ----
        section(col, "أثناء القراءة");
        LinearLayout krow = card(col, null);
        krow.setOrientation(LinearLayout.HORIZONTAL);
        krow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout kcol = new LinearLayout(this);
        kcol.setOrientation(LinearLayout.VERTICAL);
        kcol.addView(Ui.text(this, "إبقاء الشاشة مضاءة", Ui.T2, Ui.ink, Ui.medium()));
        TextView ksub = Ui.text(this, "لا تنطفئ الشاشة وأنت تقرأ", Ui.T1, Ui.ink2, Ui.regular());
        ksub.setPadding(0, Ui.dp(3), 0, 0);
        kcol.addView(ksub);
        krow.addView(kcol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Toggle kt = new Toggle(this);
        kt.set(prefs.keepOn, false);
        kt.setOnChange(new Toggle.OnChange() {
            public void onChanged(boolean on) { prefs.keepOn = on; prefs.save(SettingsActivity.this); }
        });
        krow.addView(kt);

        LinearLayout rrow = card(col, null);
        rrow.setOrientation(LinearLayout.HORIZONTAL);
        rrow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout rcol = new LinearLayout(this);
        rcol.setOrientation(LinearLayout.VERTICAL);
        rcol.addView(Ui.text(this, "متابعة من آخر صفحة", Ui.T2, Ui.ink, Ui.medium()));
        TextView rsub = Ui.text(this, "افتح كل كتاب من الصفحة التي وقفت عندها", Ui.T1, Ui.ink2, Ui.regular());
        rsub.setPadding(0, Ui.dp(3), 0, 0);
        rcol.addView(rsub);
        rrow.addView(rcol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Toggle rt = new Toggle(this);
        rt.set(prefs.autoResume, false);
        rt.setOnChange(new Toggle.OnChange() {
            public void onChanged(boolean on) { prefs.autoResume = on; prefs.save(SettingsActivity.this); }
        });
        rrow.addView(rt);

        // ---- page turn ----
        section(col, "حركة التقليب");
        card(col, segmented(new String[]{"انزلاق", "تلاشي", "بدون"},
                prefs.turn, new Pick() {
                    public void onPick(int i) { prefs.turn = i; prefs.save(SettingsActivity.this); }
                }));

        // ---- index type size ----
        section(col, "حجم خط الفهرس");
        int sel = 1;
        if (prefs.indexScale <= 0.95f) sel = 0;
        else if (prefs.indexScale >= 1.22f) sel = 3;
        else if (prefs.indexScale >= 1.07f) sel = 2;
        card(col, segmented(new String[]{"صغير", "عادي", "كبير", "أكبر"}, sel, new Pick() {
            public void onPick(int i) {
                float[] v = {0.9f, 1f, 1.13f, 1.28f};
                prefs.indexScale = v[i];
                prefs.save(SettingsActivity.this);
            }
        }));

        // ---- about ----
        section(col, "عن التطبيق");
        LinearLayout about = card(col, null);
        about.setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(18), Ui.dp(18));
        TextView name = Ui.text(this, "القارئ", Ui.T3, Ui.ink, Ui.bold());
        about.addView(name);
        TextView meta = Ui.text(this, "قارئ كتب: PDF وEPUB والنصوص وصفحات HTML. مكتبتك الخاصة،\n"
                + "وفهرس وإشارات وملاحظات لكل كتاب. كل شيء في الجهاز، بلا صلاحيات ولا اتصال.",
                Ui.T2, Ui.ink2, Ui.regular());
        meta.setLineSpacing(Ui.dp(3f), 1f);
        meta.setPadding(0, Ui.dp(8), 0, 0);
        about.addView(meta);
        String ver = "1.1";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Throwable ignored) {}
        TextView v = Ui.text(this, "الإصدار " + ver + " · بلا أي صلاحيات · يعمل دون إنترنت",
                11.5f, Ui.ink2, Ui.medium());
        v.setPadding(0, Ui.dp(14), 0, 0);
        about.addView(v);
        return root;
    }

    /** Six swatches: the page of each set with its accent in the middle. */
    private View paletteRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int sets = Ui.PALETTES.length / 2;
        for (int i = 0; i < sets; i++) {
            final int which = i;
            final int[] set = Ui.PALETTES[i * 2 + (Ui.dark ? 1 : 0)];
            boolean on = prefs.palette == i;

            FrameLayout swatch = new FrameLayout(this);
            View page = new View(this);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            g.setColor(set[0]);
            g.setStroke(Math.max(1, Ui.dp(on ? 2.5f : 1f)), on ? set[5] : Ui.withAlpha(Ui.outline, 220));
            page.setBackground(g);
            swatch.addView(page, new FrameLayout.LayoutParams(Ui.dp(44), Ui.dp(44), Gravity.CENTER));

            View dot = new View(this);
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            d.setColor(set[5]);
            dot.setBackground(d);
            swatch.addView(dot, new FrameLayout.LayoutParams(Ui.dp(16), Ui.dp(16), Gravity.CENTER));

            swatch.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    prefs.palette = which;
                    prefs.save(SettingsActivity.this);
                    recreate();
                }
            });
            Ui.press(swatch);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(52), 1f);
            row.addView(swatch, lp);
        }
        return row;
    }

    private interface Pick { void onPick(int i); }

    private int animN = 0;

    private void section(LinearLayout parent, String title) {
        TextView t = Ui.text(this, title, Ui.T1, Ui.ink2, Ui.semibold());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(18);
        lp.bottomMargin = Ui.dp(8);
        lp.leftMargin = Ui.dp(4);
        parent.addView(t, lp);
        Ui.fadeInUp(t, Math.min(animN++, 9) * 30L, 320);
    }

    private LinearLayout card(LinearLayout parent, View child) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        c.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(14), Ui.dp(12));
        c.setBackground(Ui.round(Ui.surface2, Ui.dp(16), 0, 0));
        c.setElevation(Ui.dp(1));
        if (child != null) c.addView(child, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(9);
        parent.addView(c, lp);
        Ui.fadeInUp(c, Math.min(animN++, 9) * 30L, 340);
        return c;
    }

    private View segmented(String[] labels, int selected, final Pick cb) {
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setBackground(Ui.round(Ui.withAlpha(Ui.ink2, Ui.dark ? 40 : 26), Ui.dp(12), 0, 0));
        row.setPadding(Ui.dp(3), Ui.dp(3), Ui.dp(3), Ui.dp(3));
        final TextView[] views = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            final TextView t = Ui.text(this, labels[i], Ui.T2, Ui.ink2, Ui.semibold());
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Ui.dp(9), 0, Ui.dp(9));
            views[i] = t;
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    paint(views, idx, true);
                    cb.onPick(idx);
                }
            });
            row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        paint(views, selected);
        return row;
    }

    private void paint(TextView[] views, int sel, boolean animate) {
        for (int i = 0; i < views.length; i++) {
            boolean on = i == sel;
            views[i].setTextColor(on ? Ui.primary : Ui.ink2);
            views[i].setBackground(on ? Ui.round(Ui.surface3, Ui.dp(9), 0, 0) : null);
            views[i].setElevation(on ? Ui.dp(1) : 0);
        }
        if (animate) {
            final View v = views[sel];
            v.setScaleX(0.94f);
            v.setScaleY(0.94f);
            v.animate().scaleX(1f).scaleY(1f).setDuration(200)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start();
        }
    }

    private void paint(TextView[] views, int sel) {
        for (int i = 0; i < views.length; i++) {
            boolean on = i == sel;
            views[i].setTextColor(on ? Ui.primary : Ui.ink2);
            views[i].setBackground(on ? Ui.round(Ui.surface3, Ui.dp(9), 0, 0) : null);
            views[i].setElevation(on ? Ui.dp(1) : 0);
        }
    }

    private void goBack() {
        super.finish();
        Ui.popOut(this);
    }

    @Override public void onBackPressed() { goBack(); }

    @Override public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }
}
