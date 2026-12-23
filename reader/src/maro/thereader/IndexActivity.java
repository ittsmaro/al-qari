package maro.thereader;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The index of one book, as it was written in that book's index file.
 * Never touches PdfRenderer: it opens no document, so it appears instantly.
 */
public class IndexActivity extends Activity {

    private Prefs prefs;
    private boolean appliedDark;
    private float scale = 1f;
    private Book book;
    private IndexFile index;
    private LinearLayout list;
    private ScrollView scroll;
    private final Set<String> expanded = new HashSet<String>();
    private boolean first = true;
    /** The reader's page, 1-based, handed over by the reader when it opens the index. */
    private int atPage;
    /** Key of the entry that covers {@link #atPage}; null when he is before the first one. */
    private String atKey;
    private View atRow;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = Prefs.get(this);
        L.load(this);
        appliedDark = prefs.isDark(this);
        Ui.init(this, appliedDark, prefs.palette);
        scale = prefs.indexScale;
        book = Library.get(this).byId(getIntent().getStringExtra("book"));
        if (book == null) { finish(); return; }
        atPage = getIntent().getIntExtra("page", 0);
        setContentView(buildUi());
        Ui.applySystemBars(this);
        load();
    }

    @Override protected void onResume() {
        super.onResume();
        if (L.en != (prefs.lang == L.EN)) { recreate(); return; }
        if (appliedDark != prefs.isDark(this)) { recreate(); return; }
        if (prefs.indexScale != scale) {
            scale = prefs.indexScale;
            load();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != IndexFlow.REQ || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        IndexFlow.accept(this, book, uri, new Runnable() {
            public void run() {
                load();

            }
        });
    }

    private void load() {
        index = IndexFile.of(this, book);
        render();
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.surface);
        root.setLayoutDirection(Ui.dir());

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setBackgroundColor(Ui.surface);
        head.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(10), 0);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(Ui.dir());
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = Ui.iconButton(this, R.drawable.ic_back, Ui.ink, 44);
        back.setScaleX(L.en ? 1f : -1f);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { goBack(); } });
        bar.addView(back);
        TextView h = Ui.text(this, L.t("الفهرس"), Ui.T4, Ui.ink, Ui.bold());
        h.setPadding(Ui.dp(6), 0, 0, 0);
        bar.addView(h, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView sub = Ui.text(this, book.title, Ui.T1, Ui.ink2, Ui.medium());
        sub.setMaxLines(1);
        bar.addView(sub);
        head.addView(bar);

        root.addView(head, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, Ui.dp(6), 0, Ui.dp(28));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(Ui.dir());
        scroll.addView(list, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private void render() {
        list.removeAllViews();
        atRow = null;
        if (index == null) {
            list.addView(emptyState());
            return;
        }
        List<IndexFile.Entry> tree = index.tree();
        atKey = IndexFile.keyFor(tree, atPage);
        if (atKey != null) expandTo(atKey);
        int n = 0;
        for (int i = 0; i < tree.size(); i++) {
            n = addTree(tree.get(i), 0, "" + i, list, n);
        }
        if (atKey != null || first) {
            first = false;
            scroll.post(new Runnable() { public void run() {
                if (atRow != null) scroll.scrollTo(0, Math.max(0, topInList(atRow) - Ui.dp(8)));
                else scroll.scrollTo(0, 0);
            }});
        }
    }

    private View emptyState() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.dp(30), Ui.dp(80), Ui.dp(30), 0);
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_index);
        ic.setColorFilter(Ui.withAlpha(Ui.ink2, 110));
        box.addView(ic, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
        TextView t = Ui.text(this, L.t("لا فهرس لهذا الكتاب بعد"), Ui.T3, Ui.ink, Ui.semibold());
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(14), 0, 0);
        box.addView(t);
        TextView s = Ui.text(this,
                L.t("الفهرس ملف منفصل عن الكتاب. استورد ملف الفهرس الخاص بهذا الكتاب\n")
                        + L.t("وسيُربط به من بصمته، ولن يتأثر الكتاب نفسه."),
                Ui.T2, Ui.ink2, Ui.regular());
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, Ui.dp(8), 0, 0);
        box.addView(s);
        TextView btn = Ui.text(this, L.t("استيراد فهرس"), Ui.T2, Ui.onPcontain, Ui.semibold());
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(Ui.dp(24), Ui.dp(13), Ui.dp(24), Ui.dp(13));
        btn.setBackground(Ui.ripple(Ui.pcontain, Ui.dp(24), Ui.withAlpha(Ui.onPcontain, 40), 0, 0));
        btn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { IndexFlow.pick(IndexActivity.this, book); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(20);
        box.addView(btn, lp);
        return box;
    }

    private int addTree(IndexFile.Entry e, int level, String key, LinearLayout parent, int n) {
        LinearLayout kids = null;
        if (!e.children.isEmpty()) {
            kids = new LinearLayout(this);
            kids.setOrientation(LinearLayout.VERTICAL);
            kids.setLayoutDirection(Ui.dir());
            kids.setVisibility(expanded.contains(key) ? View.VISIBLE : View.GONE);
        }
        n = addRow(e, level, key, parent, kids, n);
        if (kids == null) return n;
        parent.addView(kids, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < e.children.size(); i++) {
            n = addTree(e.children.get(i), level + 1, key + "." + i, kids, n);
        }
        return n;
    }

    private int addRow(final IndexFile.Entry e, final int level, final String key,
                       LinearLayout parent, final LinearLayout kids, int n) {
        final boolean hasKids = kids != null;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(Ui.dir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(18 + Math.min(level, 2) * 16), Ui.dp(level == 0 ? 13 : 9),
                Ui.dp(16), Ui.dp(level == 0 ? 13 : 9));
        final boolean here = key.equals(atKey);
        row.setBackground(Ui.ripple(here ? Ui.withAlpha(Ui.primary, Ui.dark ? 46 : 30) : 0x00000000,
                0, Ui.withAlpha(Ui.primary, 26), 0, 0));
        if (here) atRow = row;

        float size = (level == 0 ? Ui.T3 : Ui.T2) * scale;
        int color = level == 0 ? Ui.ink : Ui.ink2;
        android.graphics.Typeface tf = level == 0 ? Ui.bold() : Ui.medium();
        TextView t = Ui.text(this, e.title, size, color, tf);
        t.setLineSpacing(Ui.dp(2f), 1f);
        row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView pg = Ui.text(this, String.valueOf(e.page), Ui.T1 * scale,
                level == 0 ? Ui.primary : Ui.ink2, level == 0 ? Ui.semibold() : Ui.regular());
        pg.setTextDirection(View.TEXT_DIRECTION_LTR);
        LinearLayout numBox = new LinearLayout(this);
        numBox.setGravity(Gravity.CENTER);
        numBox.addView(pg);
        row.addView(numBox, new LinearLayout.LayoutParams(Ui.dp(44), LinearLayout.LayoutParams.WRAP_CONTENT));

        final ImageView chev = new ImageView(this);
        chev.setImageResource(R.drawable.ic_chevron_left);
        chev.setColorFilter(Ui.withAlpha(Ui.primary, 190));
        chev.setRotation(expanded.contains(key) ? -90f : 0f);
        chev.setVisibility(hasKids ? View.VISIBLE : View.INVISIBLE);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(18), Ui.dp(18));
        clp.leftMargin = Ui.dp(2);
        row.addView(chev, clp);

        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (hasKids) {
                    if (expanded.contains(key)) {
                        expanded.remove(key);
                        collapse(kids, chev);
                    } else {
                        expanded.add(key);
                        expand(kids, chev, row);
                    }
                } else {
                    openPage(e.page, v, e.title);
                }
            }
        });
        parent.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        View hair = new View(this);
        hair.setBackgroundColor(Ui.withAlpha(Ui.outline, level == 0 ? 190 : 90));
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setPadding(Ui.dp(level == 0 ? 0 : 18 + Math.min(level, 2) * 16), 0, 0, 0);
        holder.addView(hair, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, Ui.dp(level == 0 ? 0.8f : 0.5f))));
        parent.addView(holder, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        row.setAlpha(0f);
        row.setTranslationY(Ui.dp(14));
        row.animate().alpha(1f).translationY(0f)
                .setStartDelay(Math.min(n, 14) * 22L)
                .setDuration(300)
                .setInterpolator(Ui.ease())
                .start();
        return n + 1;
    }

    /** Opens every parent of this key so its row is actually on screen. */
    private void expandTo(String key) {
        String[] parts = key.split("\\.");
        String acc = "";
        for (int i = 0; i < parts.length - 1; i++) {
            acc = acc.length() == 0 ? parts[i] : acc + "." + parts[i];
            expanded.add(acc);
        }
    }

    /** Distance from the top of the list content, through however many nested groups. */
    private int topInList(View v) {
        int y = 0;
        View c = v;
        while (c != null && c != list) {
            y += c.getTop();
            android.view.ViewParent p = c.getParent();
            c = p instanceof View ? (View) p : null;
        }
        return y;
    }

    private void expand(final LinearLayout kids, final ImageView chev, final View row) {
        kids.setVisibility(View.VISIBLE);
        chev.animate().rotation(-90f).setDuration(240).setInterpolator(Ui.ease()).start();
        int width = list.getWidth() > 0 ? list.getWidth() : getResources().getDisplayMetrics().widthPixels;
        kids.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        final int target = kids.getMeasuredHeight();
        final ViewGroup.LayoutParams lp = kids.getLayoutParams();
        lp.height = 0;
        kids.requestLayout();
        for (int i = 0; i < kids.getChildCount(); i++) {
            View ch = kids.getChildAt(i);
            ch.setAlpha(0f);
            ch.setTranslationY(Ui.dp(10));
            ch.animate().alpha(1f).translationY(0f).setStartDelay(60 + Math.min(i, 8) * 26L)
                    .setDuration(260).setInterpolator(Ui.ease()).start();
        }
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofInt(0, target);
        a.setDuration(280);
        a.setInterpolator(Ui.ease());
        a.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(android.animation.ValueAnimator an) {
                lp.height = (Integer) an.getAnimatedValue();
                kids.requestLayout();
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) {
                lp.height = LinearLayout.LayoutParams.WRAP_CONTENT;
                kids.requestLayout();
                scroll.post(new Runnable() { public void run() {
                    int[] r = new int[2], s = new int[2];
                    row.getLocationInWindow(r);
                    scroll.getLocationInWindow(s);
                    int bottom = r[1] + row.getHeight() + target;
                    int fold = s[1] + scroll.getHeight();
                    if (bottom > fold) scroll.smoothScrollBy(0, Math.min(bottom - fold + Ui.dp(18), target));
                }});
            }
        });
        a.start();
    }

    private void collapse(final LinearLayout kids, final ImageView chev) {
        chev.animate().rotation(0f).setDuration(240).setInterpolator(Ui.ease()).start();
        final ViewGroup.LayoutParams lp = kids.getLayoutParams();
        final int from = kids.getHeight();
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofInt(from, 0);
        a.setDuration(220);
        a.setInterpolator(Ui.ease());
        a.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(android.animation.ValueAnimator an) {
                lp.height = (Integer) an.getAnimatedValue();
                kids.requestLayout();
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) {
                kids.setVisibility(View.GONE);
                lp.height = LinearLayout.LayoutParams.WRAP_CONTENT;
                kids.requestLayout();
            }
        });
        a.start();
    }

    /** Open the reader at this page. The reader plays the container transform itself. */
    private void openPage(int printedPage, View from, String title) {
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra("book", book.id);
        i.putExtra("page", printedPage - 1);
        i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (from != null) {
            int[] loc = new int[2];
            from.getLocationInWindow(loc);
            i.putExtra("morph_l", loc[0]);
            i.putExtra("morph_t", loc[1]);
            i.putExtra("morph_r", loc[0] + from.getWidth());
            i.putExtra("morph_b", loc[1] + from.getHeight());
            i.putExtra("morph_title", title);
            i.putExtra("morph_page", String.valueOf(printedPage));
        }
        startActivity(i);
        overridePendingTransition(0, 0);
        finish();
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
