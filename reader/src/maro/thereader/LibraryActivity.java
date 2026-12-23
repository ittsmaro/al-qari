package maro.thereader;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** Home: the shelf of books, what you were reading, and the way into everything else. */
public class LibraryActivity extends Activity {

    private static final int REQ_PDF = 100;

    private Prefs prefs;
    private boolean appliedDark;
    private int appliedPalette;
    private FrameLayout root;
    private LinearLayout content;
    private TextView countLabel;
    private LinearLayout searchWrap;
    private EditText search;
    private boolean searching;
    private boolean exitArmed;
    private int animN;
    private String pendingIndexId;
    private String query = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) pendingIndexId = b.getString("pendingIndexId");
        prefs = Prefs.get(this);
        L.load(this);
        appliedDark = prefs.isDark(this);
        appliedPalette = prefs.palette;
        Ui.init(this, appliedDark, prefs.palette);
        setContentView(build());
        Ui.applySystemBars(this);
        opened(getIntent());
    }

    /** A book opened from a file manager arrives here as a view intent. */
    @Override protected void onNewIntent(Intent it) {
        super.onNewIntent(it);
        setIntent(it);
        opened(it);
    }

    private void opened(Intent it) {
        android.util.Log.i("Qari", "opened: " + (it == null ? "null" : it.getAction() + " " + it.getData()));
        if (it == null || !Intent.ACTION_VIEW.equals(it.getAction())) return;
        final Uri uri = it.getData();
        if (uri == null) return;
        Snack.show(root, L.t("جارٍ استيراد الكتاب…"), null, null, 40);
        Import.book(this, uri, new Import.Done() {
            public void ok(Book b) {
                android.util.Log.i("Qari", "import ok: " + b.title);
                if (!isDestroyed()) {
                    refresh();
                    Snack.show(root, L.t("في المكتبة: ") + b.title, null, null, 40);
                }
            }
            public void fail(String message) {
                android.util.Log.i("Qari", "import failed: " + message);
                if (!isDestroyed()) Snack.show(root, message, null, null, 40);
            }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (L.en != (prefs.lang == L.EN)) { recreate(); return; }
        if (appliedDark != prefs.isDark(this) || appliedPalette != prefs.palette) { recreate(); return; }
        Ui.applySystemBars(this);
        refresh();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("pendingIndexId", pendingIndexId);
    }

    // ------------------------------------------------------------------ ui

    private View build() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.surface);
        root.setLayoutDirection(Ui.dir());

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(Ui.dir());
        root.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        column.addView(header());

        searchWrap = new LinearLayout(this);
        searchWrap.setOrientation(LinearLayout.VERTICAL);
        searchWrap.setLayoutDirection(Ui.dir());
        searchWrap.setPadding(Ui.dp(16), 0, Ui.dp(16), Ui.dp(8));
        searchWrap.setVisibility(View.GONE);
        search = new EditText(this);
        search.setHint(L.t("ابحث بالاسم أو المؤلف"));
        search.setSingleLine(true);
        search.setTypeface(Ui.regular());
        search.setTextSize(Ui.T2);
        search.setTextColor(Ui.ink);
        search.setHintTextColor(Ui.withAlpha(Ui.ink2, 150));
        search.setTextDirection(Ui.textDir());
        search.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        search.setBackground(Ui.round(Ui.surface2, Ui.dp(14), Ui.withAlpha(Ui.outline, 190), Math.max(1, Ui.dp(1))));
        search.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            public void onTextChanged(CharSequence s, int st, int b, int c) {}
            public void afterTextChanged(Editable s) {
                query = s.toString().trim();
                fill();
            }
        });
        searchWrap.addView(search, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        column.addView(searchWrap, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);
        sc.setClipToPadding(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(Ui.dir());
        content.setPadding(Ui.dp(16), Ui.dp(4), Ui.dp(16), Ui.dp(40));
        sc.addView(content, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
        column.addView(sc, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private View header() {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setLayoutDirection(Ui.dir());
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(16), Ui.dp(18), Ui.dp(16), Ui.dp(6));

        TextView title = Ui.text(this, L.t("القارئ"), Ui.T4, Ui.ink, Ui.bold());
        head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageView find = Ui.iconButton(this, R.drawable.ic_search, Ui.ink, 44);
        find.setContentDescription(L.t("ابحث في المكتبة"));
        find.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleSearch(); }
        });
        head.addView(find);

        ImageView marks = Ui.iconButton(this, R.drawable.ic_bookmark_line, Ui.ink, 44);
        marks.setContentDescription(L.t("المحفوظ"));
        marks.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(LibraryActivity.this, BookmarksActivity.class));
                Ui.pushIn(LibraryActivity.this);
            }
        });
        head.addView(marks);

        ImageView sort = Ui.iconButton(this, R.drawable.ic_sort, Ui.ink, 44);
        sort.setContentDescription(L.t("ترتيب المكتبة"));
        sort.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { sortSheet(); }
        });
        head.addView(sort);

        ImageView set = Ui.iconButton(this, R.drawable.ic_settings, Ui.ink, 44);
        set.setContentDescription(L.t("الإعدادات"));
        set.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(LibraryActivity.this, SettingsActivity.class));
                Ui.pushIn(LibraryActivity.this);
            }
        });
        head.addView(set);

        ImageView add = Ui.iconButton(this, R.drawable.ic_add, Ui.primary, 44);
        add.setContentDescription(L.t("أضف كتابًا"));
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickBook(); }
        });
        head.addView(add);
        return head;
    }

    private void toggleSearch() {
        searching = !searching;
        searchWrap.setVisibility(searching ? View.VISIBLE : View.GONE);
        if (searching) {
            search.requestFocus();
            search.postDelayed(new Runnable() {
                public void run() {
                    android.view.inputmethod.InputMethodManager im =
                            (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (im != null) im.showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                }
            }, 120);
        } else {
            search.setText("");
            query = "";
            android.view.inputmethod.InputMethodManager im =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
        }
        fill();
    }

    private void refresh() {
        fill();
    }

    private void fill() {
        content.removeAllViews();
        animN = 0;

        Book recent = Library.get(this).mostRecent();
        if (recent != null && query.length() == 0) {
            content.addView(sectionLabel(L.t("متابعة القراءة")));
            content.addView(continueCard(recent));
        }

        List<Book> books = Library.get(this).search(prefs.sort, query);
        if (books.isEmpty()) {
            content.addView(emptyState());
            return;
        }

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setLayoutDirection(Ui.dir());
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(this, query.length() > 0 ? L.t("نتائج البحث") : L.t("كتبك"), Ui.T3, Ui.ink, Ui.bold());
        titleRow.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        countLabel = Ui.text(this, arabicCount(books.size()), Ui.T1, Ui.ink2, Ui.medium());
        titleRow.addView(countLabel);
        LinearLayout.LayoutParams trp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        trp.topMargin = Ui.dp(17);
        trp.bottomMargin = Ui.dp(10);
        content.addView(titleRow, trp);

        LinearLayout row = null;
        for (int i = 0; i < books.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setLayoutDirection(Ui.dir());
                content.addView(row, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            View card = bookCard(books.get(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.bottomMargin = Ui.dp(14);
            if (i % 2 == 0) lp.leftMargin = Ui.dp(7); else lp.rightMargin = Ui.dp(7);
            row.addView(card, lp);
        }
        if (books.size() % 2 == 1) {
            View filler = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
            lp.leftMargin = Ui.dp(7);
            row.addView(filler, lp);
        }
    }

    private View sectionLabel(String s) {
        TextView t = Ui.text(this, s, Ui.T1, Ui.ink2, Ui.semibold());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(14);
        lp.bottomMargin = Ui.dp(8);
        t.setLayoutParams(lp);
        return t;
    }

    private View continueCard(final Book b) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setLayoutDirection(Ui.dir());
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        card.setBackground(Ui.ripple(Ui.surface2, Ui.dp(18), Ui.withAlpha(Ui.primary, 26), 0, 0));
        card.setElevation(Ui.dp(2));
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openAt(b, b.lastPage, v); }
        });

        FrameLayout coverBox = new FrameLayout(this);
        coverBox.addView(coverView(b, Ui.dp(53), Ui.dp(75)), new FrameLayout.LayoutParams(
                Ui.dp(53), Ui.dp(75), Gravity.CENTER));
        card.addView(coverBox, new LinearLayout.LayoutParams(Ui.dp(53), Ui.dp(75)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(14), 0, Ui.dp(12), 0);
        TextView title = Ui.text(this, b.title, Ui.T3, Ui.ink, Ui.semibold());
        title.setMaxLines(2);
        col.addView(title);
        if (b.author.length() > 0) {
            TextView au = Ui.text(this, b.author, Ui.T1, Ui.ink2, Ui.regular());
            au.setPadding(0, Ui.dp(3), 0, 0);
            col.addView(au);
        }
        TextView page = Ui.text(this, positionLabel(b), Ui.T1, Ui.primary, Ui.semibold());
        page.setPadding(0, Ui.dp(8), 0, Ui.dp(6));
        col.addView(page);
        col.addView(progressBar(b, Ui.dp(3)));
        card.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageView go = new ImageView(this);
        go.setImageResource(R.drawable.ic_chevron_left);
        go.setColorFilter(Ui.ink2);
        if (L.en) go.setScaleX(-1f);
        card.addView(go, new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20)));
        return card;
    }

    private static String positionLabel(Book b) {
        if (b.pages <= 0) return L.t("لم تبدأ القراءة بعد");
        return L.t("صفحة ") + (b.lastPage + 1) + L.t(" من ") + b.pages;
    }

    private View emptyState() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(0, Ui.dp(70), 0, 0);

        boolean noHit = query.length() > 0;
        ImageView ic = new ImageView(this);
        ic.setImageResource(noHit ? R.drawable.ic_search : R.drawable.ic_book_open);
        ic.setColorFilter(noHit ? Ui.withAlpha(Ui.ink2, 120) : Ui.primary);
        ic.setAlpha(noHit ? 1f : 0.9f);
        box.addView(ic, new LinearLayout.LayoutParams(Ui.dp(64), Ui.dp(64)));
        TextView t = Ui.text(this, noHit ? L.t("لا نتائج") : L.t("المكتبة فاضية"), Ui.T3, Ui.ink, Ui.semibold());
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(16), 0, 0);
        box.addView(t);
        TextView s = Ui.text(this, noHit
                        ? L.t("جرّب كلمة أخرى من اسم الكتاب أو المؤلف.")
                        : L.t("أضف كتابك الأول: PDF أو EPUB أو MOBI أو AZW3 أو Word أو FB2 أو نص أو صفحة HTML،\nوسيبقى في التطبيق مع إشاراتك وملاحظاتك."),
                Ui.T2, Ui.ink2, Ui.regular());
        s.setGravity(Gravity.CENTER);
        s.setPadding(0, Ui.dp(8), 0, 0);
        box.addView(s);
        if (!noHit) {
            TextView btn = Ui.text(this, L.t("أضف كتابًا"), Ui.T2, Ui.onPrimary, Ui.semibold());
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(Ui.dp(30), Ui.dp(15), Ui.dp(30), Ui.dp(15));
            btn.setBackground(Ui.ripple(Ui.primary, Ui.dp(26), Ui.withAlpha(Ui.onPrimary, 60), 0, 0));
            btn.setElevation(Ui.dp(2));
            btn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pickBook(); } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(22);
            box.addView(btn, lp);
        }
        return box;
    }

    private View bookCard(final Book b) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(Ui.dir());
        card.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openFrom(b, v); }
        });
        Ui.press(card);

        int cardW = (getResources().getDisplayMetrics().widthPixels - Ui.dp(32 + 14)) / 2;
        int coverH = cardW * 10 / 7;
        FrameLayout coverBox = new FrameLayout(this);
        coverBox.addView(coverView(b, cardW, coverH),
                new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));
        card.addView(coverBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, coverH));

        ImageView more = new ImageView(this);
        more.setImageResource(R.drawable.ic_more);
        more.setColorFilter(Ui.ink);
        more.setElevation(Ui.dp(4));
        more.setBackground(Ui.ripple(Ui.surface2, Ui.dp(16), Ui.withAlpha(Ui.primary, 36), 0, 0));
        more.setContentDescription(L.t("خيارات «") + b.title + "»");
        more.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        more.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { bookSheet(b); }
        });
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(Ui.dp(34), Ui.dp(34));
        mlp.gravity = Gravity.TOP | Gravity.LEFT;
        mlp.topMargin = Ui.dp(4);
        mlp.leftMargin = Ui.dp(4);
        coverBox.addView(more, mlp);

        TextView title = Ui.text(this, b.title, Ui.T2, Ui.ink, Ui.medium());
        title.setLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(8);
        card.addView(title, tlp);

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setLayoutDirection(Ui.dir());
        meta.setGravity(Gravity.CENTER_VERTICAL);
        TextView pct = Ui.text(this, b.pages <= 0 ? "—" : Math.round(b.progress() * 100) + "%",
                Ui.T1, Ui.ink2, Ui.medium());
        pct.setTextDirection(View.TEXT_DIRECTION_LTR);
        meta.addView(pct);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, Ui.dp(3), 1f);
        plp.rightMargin = Ui.dp(8);
        View bar = progressBar(b, Ui.dp(3));
        meta.addView(bar, plp);
        LinearLayout.LayoutParams mlp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mlp2.topMargin = Ui.dp(6);
        card.addView(meta, mlp2);
        Ui.fadeInUp(card, Math.min(animN++, 10) * 26L, 300);
        return card;
    }

    private View progressBar(final Book b, final int h) {
        FrameLayout track = new FrameLayout(this);
        View bg = new View(this);
        bg.setBackground(Ui.round(Ui.withAlpha(Ui.outline, 170), h, 0, 0));
        track.addView(bg, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, h));
        final View fill = new View(this);
        fill.setBackground(Ui.round(Ui.accent(b.color), h, 0, 0));
        final FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(0, h);
        flp.gravity = Gravity.RIGHT;
        track.addView(fill, flp);
        track.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int r, int bt, int ol, int ot, int orb, int ob) {
                int w = Math.round(v.getWidth() * b.progress());
                if (flp.width != w) { flp.width = w; fill.setLayoutParams(flp); }
            }
        });
        return track;
    }

    private View coverView(Book b, int w, int h) {
        FrameLayout box = new FrameLayout(this);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap bmp = null;
        try { bmp = BitmapFactory.decodeFile(Library.get(this).cover(b).getAbsolutePath()); } catch (Throwable ignored) {}
        if (bmp != null) {
            img.setImageBitmap(bmp);
            if (appliedDark) img.setColorFilter(new android.graphics.LightingColorFilter(0xFFA6A6A6, 0));
        }
        else img.setBackground(Ui.round(Ui.withAlpha(Ui.accent(b.color), 60), Ui.dp(6), 0, 0));
        img.setClipToOutline(true);
        img.setOutlineProvider(new android.view.ViewOutlineProvider() {
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(6));
            }
        });
        box.addView(img, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        if (bmp == null) {
            TextView letter = Ui.text(this, b.title.isEmpty() ? L.t("؟") : b.title.substring(0, 1),
                    Ui.T4, Ui.accent(b.color), Ui.bold());
            letter.setGravity(Gravity.CENTER);
            box.addView(letter, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
        }
        View stripe = new View(this);
        stripe.setBackgroundColor(Ui.accent(b.color));
        box.addView(stripe, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(1), Gravity.BOTTOM));
        box.setOutlineProvider(img.getOutlineProvider());
        box.setClipToOutline(true);
        box.setElevation(Ui.dp(3));
        return box;
    }

    // ------------------------------------------------------------------ actions

    private void open(Book b) {
        openAt(b, prefs.autoResume ? b.lastPage : 0, null);
    }

    /** Opens the book, and hands the reader the rectangle it grew out of. */
    private void openFrom(Book b, View from) {
        openAt(b, prefs.autoResume ? b.lastPage : 0, from);
    }

    private void openAt(Book b, int page, View from) {
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra("book", b.id);
        i.putExtra("page", page);
        if (from != null && from.getWidth() > 0) {
            int[] loc = new int[2];
            from.getLocationInWindow(loc);
            i.putExtra("morph_l", loc[0]);
            i.putExtra("morph_t", loc[1]);
            i.putExtra("morph_r", loc[0] + from.getWidth());
            i.putExtra("morph_b", loc[1] + from.getHeight());
            i.putExtra("morph_title", b.title);
            i.putExtra("morph_page", String.valueOf(page + 1));
        }
        startActivity(i);
        Ui.pushIn(this);
    }

    private void pickBook() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/pdf",
                "application/epub+zip",
                "application/octet-stream",
                "text/plain",
                "text/html",
                "application/xhtml+xml",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/x-fictionbook+xml",
                "application/x-mobipocket-ebook",
                "application/vnd.amazon.ebook"});
        try {
            startActivityForResult(i, REQ_PDF);
        } catch (Throwable t) {
            Snack.show(root, L.t("لا يوجد تطبيق لاختيار الملفات"), null, null, 40);
        }
    }

    private void pickIndex(Book b) {
        pendingIndexId = b.id;
        IndexFlow.pick(this, b);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (req == REQ_PDF) {
            Snack.show(root, L.t("جارٍ استيراد الكتاب…"), null, null, 40);
            Import.book(this, uri, new Import.Done() {
                public void ok(Book b) {
                    if (!isDestroyed()) {
                        refresh();
                        Snack.show(root, L.t("في المكتبة: ") + b.title, null, null, 40);
                    }
                }
                public void fail(String message) {
                    if (!isDestroyed()) Snack.show(root, message, null, null, 40);
                }
            });
        } else if (req == IndexFlow.REQ && pendingIndexId != null) {
            final Book book = Library.get(this).byId(pendingIndexId);
            pendingIndexId = null;
            if (book != null) IndexFlow.accept(this, book, uri, new Runnable() {
                public void run() { refresh(); }
            });
        }
    }

    private void bookSheet(final Book b) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(Ui.dir());
        box.setPadding(Ui.dp(20), Ui.dp(16), Ui.dp(20), Ui.dp(18));
        box.setBackground(Ui.round4(Ui.surface2, Ui.dp(22), Ui.dp(22), 0, 0));

        TextView t = Ui.text(this, b.title, Ui.T3, Ui.ink, Ui.bold());
        t.setMaxLines(2);
        box.addView(t);
        String meta = b.pages > 0 ? b.pages + L.t(" صفحة") : L.t("كتاب نصي");
        if (b.author.length() > 0) meta = meta + " · " + b.author;
        TextView sub = Ui.text(this, meta, Ui.T1, Ui.ink2, Ui.regular());
        sub.setPadding(0, Ui.dp(4), 0, Ui.dp(14));
        box.addView(sub);

        box.addView(sheetRow(d, L.t("فتح"), new Runnable() { public void run() { open(b); } }));
        if (!b.text()) {
            box.addView(sheetRow(d, IndexFile.of(this, b) == null ? L.t("استيراد فهرس") : L.t("استبدال الفهرس"),
                    new Runnable() { public void run() { pickIndex(b); } }));
        }
        box.addView(sheetRow(d, L.t("إزالة من المكتبة"), new Runnable() {
            public void run() { confirmRemove(b); }
        }));

        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setGravity(Gravity.BOTTOM);
        }
        d.show();
    }

    private View sheetRow(final Dialog d, String label, final Runnable action) {
        TextView t = Ui.text(this, label, Ui.T2, Ui.ink, Ui.medium());
        t.setPadding(Ui.dp(4), Ui.dp(14), Ui.dp(4), Ui.dp(14));
        t.setBackground(Ui.ripple(0x00000000, Ui.dp(12), Ui.withAlpha(Ui.primary, 30), 0, 0));
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                d.dismiss();
                action.run();
            }
        });
        return t;
    }

    private void confirmRemove(final Book b) {
        message(L.t("إزالة «") + b.title + L.t("»؟"),
                L.t("سيُحذف الكتاب من المكتبة مع فهرسه وعلاماته. لا يمكن التراجع."),
                L.t("أزل الكتاب"), new Runnable() {
                    public void run() {
                        Library.get(LibraryActivity.this).remove(b);
                        refresh();
                        Snack.show(root, L.t("أُزيل «") + b.title + "»", null, null, 40);
                    }
                });
    }

    private void sortSheet() {
        final String[] names = {L.t("الأحدث قراءة"), L.t("الاسم"), L.t("التقدم في القراءة")};
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(Ui.dir());
        box.setPadding(Ui.dp(20), Ui.dp(16), Ui.dp(20), Ui.dp(18));
        box.setBackground(Ui.round4(Ui.surface2, Ui.dp(22), Ui.dp(22), 0, 0));
        TextView t = Ui.text(this, L.t("ترتيب المكتبة"), Ui.T3, Ui.ink, Ui.bold());
        t.setPadding(0, 0, 0, Ui.dp(10));
        box.addView(t);
        for (int i = 0; i < names.length; i++) {
            final int mode = i;
            TextView row = Ui.text(this, names[i], Ui.T2,
                    prefs.sort == i ? Ui.primary : Ui.ink, Ui.medium());
            row.setPadding(Ui.dp(4), Ui.dp(13), Ui.dp(4), Ui.dp(13));
            row.setBackground(Ui.ripple(0x00000000, Ui.dp(12), Ui.withAlpha(Ui.primary, 30), 0, 0));
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    prefs.sort = mode;
                    prefs.save(LibraryActivity.this);
                    d.dismiss();
                    refresh();
                }
            });
            box.addView(row);
        }
        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setGravity(Gravity.BOTTOM);
        }
        d.show();
    }

    /** A short dialog with one sentence and up to two choices. */
    private void message(String title, String body, String action, final Runnable then) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(Ui.dir());
        box.setPadding(Ui.dp(22), Ui.dp(20), Ui.dp(22), Ui.dp(14));
        box.setBackground(Ui.round(Ui.surface2, Ui.dp(20), 0, 0));
        box.addView(Ui.text(this, title, Ui.T3, Ui.ink, Ui.semibold()));
        TextView b = Ui.text(this, body, Ui.T2, Ui.ink2, Ui.regular());
        b.setPadding(0, Ui.dp(8), 0, Ui.dp(16));
        box.addView(b);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setLayoutDirection(Ui.dir());
        actions.setGravity(Gravity.CENTER_VERTICAL);
        TextView cancel = Ui.text(this, L.t("إلغاء"), Ui.T2, Ui.ink2, Ui.medium());
        cancel.setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(16), Ui.dp(10));
        cancel.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { d.dismiss(); } });
        actions.addView(cancel);
        View sp = new View(this);
        actions.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        if (action != null) {
            TextView ok = Ui.text(this, action, Ui.T2, Ui.primary, Ui.semibold());
            ok.setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(16), Ui.dp(10));
            ok.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { d.dismiss(); if (then != null) then.run(); }
            });
            actions.addView(ok);
        }
        box.addView(actions);
        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setGravity(Gravity.CENTER);
        }
        d.show();
    }

    private static String arabicCount(int n) {
        return n == 1 ? L.t("كتاب واحد") : (n == 2 ? L.t("كتابان") : n + L.t(" كتب"));
    }

    @Override public void onBackPressed() {
        if (searching) { toggleSearch(); return; }
        if (exitArmed) { finish(); return; }
        exitArmed = true;
        Snack.show(root, L.t("اضغط رجوع مرة أخرى للخروج"), null, null, 40);
        new android.os.Handler(getMainLooper()).postDelayed(new Runnable() {
            public void run() { exitArmed = false; }
        }, 2200);
    }
}
