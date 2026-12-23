package maro.thereader;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** Everything saved, from every book, reachable without opening a book first. */
public class BookmarksActivity extends Activity {

    private Prefs prefs;
    private boolean appliedDark;
    private LinearLayout list;
    private TextView countLabel;
    private boolean quiet;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = Prefs.get(this);
        L.load(this);
        appliedDark = prefs.isDark(this);
        Ui.init(this, appliedDark, prefs.palette);
        setContentView(build());
        Ui.applySystemBars(this);
        fill();
    }

    @Override protected void onResume() {
        super.onResume();
        if (L.en != (prefs.lang == L.EN)) { recreate(); return; }
        if (appliedDark != prefs.isDark(this)) { recreate(); return; }
        fill();
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.surface);
        root.setLayoutDirection(Ui.dir());

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(Ui.dir());
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(16), Ui.dp(6));
        ImageView back = Ui.iconButton(this, R.drawable.ic_back, Ui.ink, 44);
        back.setScaleX(L.en ? 1f : -1f);
        back.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { goBack(); } });
        bar.addView(back);
        TextView h = Ui.text(this, L.t("المحفوظ"), Ui.T4, Ui.ink, Ui.bold());
        h.setPadding(Ui.dp(6), 0, 0, 0);
        bar.addView(h, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        countLabel = Ui.text(this, "", Ui.T1, Ui.ink2, Ui.medium());
        bar.addView(countLabel);
        root.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        ScrollView sc = new ScrollView(this);
        sc.setClipToPadding(false);
        sc.setPadding(Ui.dp(14), Ui.dp(6), Ui.dp(14), Ui.dp(30));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(Ui.dir());
        sc.addView(list);
        root.addView(sc, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private void fill() {
        list.removeAllViews();
        String id = getIntent().getStringExtra("book");
        Book selected = id == null ? null : Library.get(this).byId(id);
        int total = selected == null ? Marks.countAll(this) : Marks.list(this, selected).size();
        countLabel.setText(total == 0 ? "" : total + L.t(" إشارة"));
        if (total == 0) {
            list.addView(emptyState());
            return;
        }
        int n = 0;
        for (Book b : Library.get(this).sorted(Library.SORT_RECENT)) {
            if (selected != null && b != selected) continue;
            List<Marks.Mark> marks = Marks.list(this, b);
            if (marks.isEmpty()) continue;
            list.addView(bookHeader(b, marks.size()), headerParams(n++));
            for (int i = 0; i < marks.size(); i++) {
                list.addView(markCard(b, marks.get(i)), cardParams(n++));
            }
        }
    }

    private LinearLayout.LayoutParams headerParams(int n) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(n == 0 ? 10 : 20);
        lp.bottomMargin = Ui.dp(8);
        return lp;
    }

    private LinearLayout.LayoutParams cardParams(int n) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(9);
        return lp;
    }

    private View bookHeader(Book b, int count) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(Ui.dir());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(2), 0, Ui.dp(2), 0);

        FrameLayout cover = new FrameLayout(this);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap bmp = null;
        try { bmp = BitmapFactory.decodeFile(Library.get(this).cover(b).getAbsolutePath()); } catch (Throwable ignored) {}
        if (bmp != null) {
            img.setImageBitmap(bmp);
            if (appliedDark) img.setColorFilter(new android.graphics.LightingColorFilter(0xFFA6A6A6, 0));
        }
        else img.setBackground(Ui.round(Ui.withAlpha(Ui.accent(b.color), 60), Ui.dp(4), 0, 0));
        cover.addView(img, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        row.addView(cover, new LinearLayout.LayoutParams(Ui.dp(26), Ui.dp(36)));

        TextView t = Ui.text(this, b.title, Ui.T2, Ui.ink, Ui.semibold());
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPaddingRelative(Ui.dp(8), 0, Ui.dp(8), 0);
        row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView c = Ui.text(this, count + L.t(" إشارة"), Ui.T1, Ui.ink2, Ui.medium());
        row.addView(c);
        return row;
    }

    private View markCard(final Book b, final Marks.Mark m) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setLayoutDirection(Ui.dir());
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Ui.dp(14), Ui.dp(13), Ui.dp(10), Ui.dp(13));
        card.setBackground(Ui.ripple(Ui.surface2, Ui.dp(16), Ui.withAlpha(Ui.primary, 26), 0, 0));
        card.setElevation(Ui.dp(1));

        TextView chip = Ui.text(this, String.valueOf(m.page), Ui.T2, Ui.accent(b.color), Ui.semibold());
        chip.setGravity(Gravity.CENTER);
        chip.setTextDirection(View.TEXT_DIRECTION_LTR);
        chip.setBackground(Ui.round(Ui.withAlpha(Ui.accent(b.color), 34), Ui.dp(10), 0, 0));
        chip.setMinWidth(Ui.dp(44));
        chip.setPadding(Ui.dp(8), Ui.dp(7), Ui.dp(8), Ui.dp(7));
        card.addView(chip);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(12), 0, Ui.dp(8), 0);
        TextView title = Ui.text(this, m.title.isEmpty() ? L.t("صفحة ") + m.page : m.title,
                Ui.T2, Ui.ink, Ui.medium());
        title.setMaxLines(2);
        col.addView(title);
        if (!m.note.isEmpty()) {
            TextView note = Ui.text(this, m.note, Ui.T1, Ui.ink2, Ui.regular());
            note.setPadding(0, Ui.dp(4), 0, 0);
            note.setMaxLines(3);
            col.addView(note);
        }
        card.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageView del = Ui.iconButton(this, R.drawable.ic_trash, Ui.ink2, 40);
        del.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Marks.remove(BookmarksActivity.this, b, m.page);
                quiet = true;
                fill();
                quiet = false;
            }
        });
        card.addView(del);

        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { open(b, m.page, v); }
        });

        if (!quiet) Ui.fadeInUp(card, 0, 240);
        return card;
    }

    private View emptyState() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(Ui.dp(30), Ui.dp(90), Ui.dp(30), 0);
        ImageView ic = new ImageView(this);
        ic.setImageResource(R.drawable.ic_bookmark_line);
        ic.setColorFilter(Ui.withAlpha(Ui.ink2, 120));
        box.addView(ic, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40)));
        TextView t = Ui.text(this, L.t("لا إشارات بعد"), Ui.T3, Ui.ink, Ui.semibold());
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(14), 0, 0);
        box.addView(t);
        TextView s = Ui.text(this, L.t("من القارئ، اضغط أيقونة الإشارة أسفل الشاشة لتحفظ صفحتك."),
                Ui.T2, Ui.ink2, Ui.regular());
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, Ui.dp(8), 0, 0);
        box.addView(s);
        return box;
    }

    private void open(Book b, int page, View from) {
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra("book", b.id);
        i.putExtra("page", page - 1);
        if (getIntent().hasExtra("book")) i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (from != null) {
            int[] loc = new int[2];
            from.getLocationInWindow(loc);
            i.putExtra("morph_l", loc[0]);
            i.putExtra("morph_t", loc[1]);
            i.putExtra("morph_r", loc[0] + from.getWidth());
            i.putExtra("morph_b", loc[1] + from.getHeight());
            i.putExtra("morph_title", b.title);
            i.putExtra("morph_page", String.valueOf(page));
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
