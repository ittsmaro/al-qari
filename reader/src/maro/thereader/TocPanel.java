package maro.thereader;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** The table of contents, sliding in over the page. Used by PDF books (their index file)
 *  and by reflowable books (their own nav or ncx) alike. */
public class TocPanel {

    public static class Row {
        public String title = "";
        public int page = 0;      // 0-based
        public boolean pageKnown = true;
        public int level = 0;
    }

    public interface OnPick {
        void onPick(Row row);
    }

    public static View build(final Activity a, String bookTitle, List<Row> rows,
                             int currentPage, final OnPick pick,
                             String emptyTitle, String emptyBody,
                             String actionLabel, final Runnable action) {
        return build(a, bookTitle, rows, currentPage, pick, emptyTitle, emptyBody, actionLabel, action, true);
    }

    public static View build(final Activity a, String bookTitle, List<Row> rows,
                             int currentPage, final OnPick pick,
                             String emptyTitle, String emptyBody,
                             String actionLabel, final Runnable action, boolean rtl) {
        LinearLayout box = (LinearLayout) Sheet.frame(a, true, rtl);

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setLayoutDirection(Ui.dir());
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(a, 20), Ui.dp(a, 18), Ui.dp(a, 12), Ui.dp(a, 10));

        LinearLayout titles = new LinearLayout(a);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setLayoutDirection(Ui.dir());
        TextView t = Ui.text(a, L.t("الفهرس"), Ui.T3, Ui.ink, Ui.bold());
        titles.addView(t);
        TextView sub = Ui.text(a, bookTitle, Ui.T1, Ui.ink2, Ui.regular());
        sub.setMaxLines(1);
        sub.setPadding(0, Ui.dp(3), 0, 0);
        titles.addView(sub);
        head.addView(titles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(head);

        View hair = new View(a);
        hair.setBackgroundColor(Ui.withAlpha(Ui.outline, 170));
        box.addView(hair, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                Math.max(1, Ui.dp(a, 0.8f))));

        if (rows == null || rows.isEmpty()) {
            box.addView(empty(a, emptyTitle, emptyBody, actionLabel, action),
                    new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            return box;
        }

        ScrollView sc = new ScrollView(a);
        sc.setClipToPadding(false);
        sc.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 24) + navInset(a));
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        sc.addView(list, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        box.addView(sc, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        final ScrollView scroll = sc;
        final View[] here = new View[1];
        int n = 0;
        for (final Row r : rows) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int indent = 16 + Math.min(2, r.level) * 14;
            row.setPaddingRelative(Ui.dp(a, indent), Ui.dp(a, r.level == 0 ? 12 : 9),
                    Ui.dp(a, 16), Ui.dp(a, r.level == 0 ? 12 : 9));
            boolean current = r.page <= currentPage && (n + 1 >= rows.size() || rows.get(n + 1).page > currentPage);
            if (current) here[0] = row;
            row.setBackground(Ui.ripple(current ? Ui.withAlpha(Ui.primary, Ui.dark ? 44 : 26) : 0x00000000,
                    Ui.dp(a, 10), Ui.withAlpha(Ui.primary, 26), 0, 0));

            TextView title = Ui.text(a, r.title, (r.level == 0 ? Ui.T2 : Ui.T1) + (r.level == 0 ? 0.5f : 0f),
                    r.level == 0 ? Ui.ink : Ui.ink2, r.level == 0 ? Ui.medium() : Ui.regular());
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setPadding(0, 0, Ui.dp(a, 16), 0);
            row.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView pg = Ui.text(a, r.pageKnown ? String.valueOf(r.page + 1) : "", Ui.T1,
                    current ? Ui.primary : Ui.ink2, current ? Ui.semibold() : Ui.regular());
            pg.setTextDirection(View.TEXT_DIRECTION_LTR);
            pg.setGravity(Gravity.CENTER);
            pg.setMinWidth(Ui.dp(a, 30));
            pg.setPadding(Ui.dp(a, 8), 0, 0, 0);
            pg.setAlpha(current ? 1f : 0.62f);
            row.addView(pg);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { if (pick != null) pick.onPick(r); }
            });
            list.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            View line = new View(a);
            line.setBackgroundColor(Ui.withAlpha(Ui.outline, 90));
            LinearLayout holder = new LinearLayout(a);
            holder.setPadding(Ui.dp(a, indent), 0, Ui.dp(a, 12), 0);
            holder.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    Math.max(1, Ui.dp(a, 0.5f))));
            list.addView(holder, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            n++;
        }
        scroll.post(new Runnable() {
            public void run() {
                if (here[0] == null) return;
                int y = 0;
                View v = here[0];
                while (v != null && v != scroll) {
                    y += v.getTop();
                    ViewGroup parent = v.getParent() instanceof ViewGroup ? (ViewGroup) v.getParent() : null;
                    v = parent;
                }
                scroll.scrollTo(0, Math.max(0, y - Ui.dp(a, 10)));
            }
        });
        return box;
    }

    /** How much of the screen the navigation bar keeps for itself. */
    private static int navInset(Activity a) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                android.view.WindowInsets in = a.getWindow().getDecorView().getRootWindowInsets();
                if (in != null) {
                    if (android.os.Build.VERSION.SDK_INT >= 30)
                        return in.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom;
                    return in.getSystemWindowInsetBottom();
                }
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    private static View empty(Activity a, String title, String body, String action, final Runnable run) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.dp(a, 26), Ui.dp(a, 50), Ui.dp(a, 26), Ui.dp(a, 30));
        ImageView ic = new ImageView(a);
        ic.setImageResource(R.drawable.ic_index);
        ic.setColorFilter(Ui.withAlpha(Ui.ink2, 110));
        box.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 42), Ui.dp(a, 42)));
        TextView t = Ui.text(a, title, Ui.T3, Ui.ink, Ui.semibold());
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(a, 14), 0, 0);
        box.addView(t);
        TextView s = Ui.text(a, body, Ui.T2, Ui.ink2, Ui.regular());
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, Ui.dp(a, 8), 0, 0);
        box.addView(s);
        if (action != null) {
            TextView btn = Ui.text(a, action, Ui.T2, Ui.onPcontain, Ui.semibold());
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(Ui.dp(a, 24), Ui.dp(a, 12), Ui.dp(a, 24), Ui.dp(a, 12));
            btn.setBackground(Ui.ripple(Ui.pcontain, Ui.dp(a, 22), Ui.withAlpha(Ui.onPcontain, 40), 0, 0));
            btn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { if (run != null) run.run(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(a, 20);
            box.addView(btn, lp);
        }
        return box;
    }
}
