package maro.thereader;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The reader. It shows a PDF page by page through the render process, or a reflowable book
 * page by page through the paginator, and gives both the same chrome: the sliding table of
 * contents, search, bookmarks, and the reading controls.
 */
public class MainActivity extends Activity
        implements PageView.Host, RenderClient.Listener, TextSession.Listener, TextPageView.Host {

    private static final String TAG = "WaqfatP1";
    private static final float DEFAULT_W = 439f, DEFAULT_H = 644f;
    private static final int REQ_INDEX = IndexFlow.REQ;

    private Prefs prefs;
    private Book book;
    private boolean textBook;
    private boolean destroyed;
    /** Which way this book runs: true when it opens from the right, as Arabic does. */
    private boolean rtl = true;

    private FrameLayout root;
    private LinearLayout topBar, bottomBar;
    private TextView topTitle, pageLabel, stageLabel, zoomBadge;
    private Scrubber scrubber;
    private ImageView markBtn;
    private Sheet.Handle sheet;

    private int pageCount = 0;
    private int current = -1;
    private int startPage = 0;
    private boolean ready = false;
    private boolean morphOnReady;
    private long tCreate;
    private long firstPageMs = -1;
    private boolean appliedDark;
    private int appliedPaper;
    private int appliedPalette;
    private float appliedSize;
    private int appliedMargin;
    /** The geometry the text was last paginated for. Pagination never follows the view's
     *  measured size: system bars, insets and the chrome come and go, and a reader must not
     *  re-flow because of them. */
    private int pagW, pagH;
    private float pagSize;
    private int pagMargin;
    private boolean textStarted;

    // ---- PDF ----
    private RenderClient client;
    private PageView pageView;
    private int gen = 1;
    private final Map<Integer, float[]> sizes = new HashMap<Integer, float[]>();
    private final Set<Long> inFlight = new HashSet<Long>();

    private static int tileBudget() {
        long heap = Runtime.getRuntime().maxMemory();
        return (int) Math.max(12L * 1024 * 1024, Math.min(32L * 1024 * 1024, heap / 8));
    }

    private static int thumbBudget() {
        long heap = Runtime.getRuntime().maxMemory();
        return (int) Math.max(6L * 1024 * 1024, Math.min(12L * 1024 * 1024, heap / 16));
    }

    private final LruCache<Long, Bitmap> tiles = new LruCache<Long, Bitmap>(tileBudget()) {
        @Override protected int sizeOf(Long k, Bitmap b) { return b.getAllocationByteCount(); }
        @Override protected void entryRemoved(boolean evicted, Long k, Bitmap old, Bitmap now) {
            if (evicted && old != null && !old.isRecycled()) old.recycle();
        }
    };
    private final LruCache<Integer, Bitmap> thumbs = new LruCache<Integer, Bitmap>(thumbBudget()) {
        @Override protected int sizeOf(Integer k, Bitmap b) { return b.getAllocationByteCount(); }
        @Override protected void entryRemoved(boolean evicted, Integer k, Bitmap old, Bitmap now) {
            if (evicted && old != null && !old.isRecycled()) old.recycle();
        }
    };

    // ---- text ----
    private TextSession session;
    private TextPageView textView;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable hideChrome = new Runnable() { public void run() { setChrome(false); } };

    // ---------------------------------------------------------------- lifecycle

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        tCreate = System.nanoTime();
        prefs = Prefs.get(this);
        L.load(this);
        appliedDark = prefs.isDark(this);
        appliedPaper = prefs.paper;
        appliedPalette = prefs.palette;
        appliedSize = prefs.textSize;
        appliedMargin = prefs.margin;
        Ui.init(this, appliedDark, prefs.palette);
        sizes.put(0, new float[]{DEFAULT_W, DEFAULT_H});

        if (prefs.keepOn) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyBrightness();

        book = Library.get(this).byId(getIntent().getStringExtra("book"));
        if (book == null) { finish(); return; }
        textBook = book.text();
        rtl = book.rtl;
        morphOnReady = getIntent().hasExtra("morph_l") && savedInstanceState == null;
        startPage = book.lastPage;
        int want = getIntent().getIntExtra("page", -1);
        if (want >= 0) startPage = want;
        if (savedInstanceState != null) {
            int c = savedInstanceState.getInt("current", -1);
            if (c >= 0) startPage = c;
        }

        setContentView(buildUi());
        getWindow().getDecorView().setBackgroundColor(Ui.surface);
        Ui.applySystemBars(this);
        // the page is drawn edge to edge; the bars sit on top of it instead of moving it
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        applyImmersive(true);

        if (textBook) startText();
        else startPdf();
    }

    @Override protected void onResume() {
        super.onResume();
        if (book == null) return;
        if (L.en != (prefs.lang == L.EN)) { recreate(); return; }
        if (appliedDark != prefs.isDark(this) || appliedPalette != prefs.palette) { recreate(); return; }
        Ui.init(this, appliedDark, prefs.palette);
        applyBrightness();
        if (prefs.keepOn) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (textBook) {
            if (textView != null) {
                textView.setTurnMode(prefs.turn);
                textView.setSwipe(prefs.swipe);
            }
            if (appliedPaper != prefs.paper) { appliedPaper = prefs.paper; applyPaper(prefs.paper); }
            if (textStarted && (appliedSize != prefs.textSize || appliedMargin != prefs.margin)) {
                appliedSize = prefs.textSize;
                appliedMargin = prefs.margin;
                reflowKeepingSpot();
            }
        } else {
            pageView.setTurnMode(prefs.turn);
            pageView.setSwipe(prefs.swipe);
            if (appliedPaper != prefs.paper) { appliedPaper = prefs.paper; applyPaper(prefs.paper); }
        }
        topTitle.setText(book.title);
        applyImmersive(topBar == null || topBar.getAlpha() < 0.5f);
        if (current >= 0) paintMarkState();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("current", current);
    }

    @Override protected void onPause() {
        super.onPause();
        applyImmersive(false);
    }

    @Override protected void onDestroy() {
        destroyed = true;
        applyImmersive(false);
        ui.removeCallbacksAndMessages(null);
        if (client != null) client.disconnect();
        if (session != null) session.close();
        super.onDestroy();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_INDEX || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (book == null) return;
        IndexFlow.accept(this, book, uri, new Runnable() {
            public void run() { Snack.show(root, L.t("أُضيف الفهرس"), null, null); }
        });
    }

    // ---------------------------------------------------------------- opening

    private void startPdf() {
        client = new RenderClient(this, this);
        client.connect();
        openDocument();
    }

    private void openDocument() {
        new Thread(new Runnable() { public void run() {
            android.os.ParcelFileDescriptor fd = null;
            try {
                java.io.File f = Library.get(MainActivity.this).file(book);
                fd = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
            } catch (Throwable t) {
                Log.e(TAG, "book open failed", t);
            }
            final android.os.ParcelFileDescriptor pfd = fd;
            ui.post(new Runnable() { public void run() {
                if (destroyed) { if (pfd != null) try { pfd.close(); } catch (java.io.IOException ignored) {} return; }
                if (pfd == null) { onError(L.t("تعذّر فتح الكتاب")); return; }
                client.setMode(appliedPaper);
                client.setDocument(pfd);
            }});
        }}).start();
    }

    private void startText() {
        session = new TextSession(this, book);
        session.setInk(Ui.paperInk(appliedPaper));
        textView.setSession(session);
        stage(L.t("جارٍ فتح الكتاب…"));
        // the first layout decides how wide a line is, so pagination waits for it
        reflow();
    }

    /** Lays the text out again, but only when the page geometry or the type really changed.
     *  The screen's size is the display's size, so showing or hiding the system bars can
     *  never trigger a re-flow. */
    private void reflow() {
        if (session == null) return;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int m = Ui.dp(this, prefs.margin);
        int inset = Ui.dp(this, 30);           // the bars sit over this strip, never over a line
        int w = Math.max(120, dm.widthPixels - 2 * m);
        int h = Math.max(120, dm.heightPixels - 2 * m - 2 * inset);
        if (textView != null) textView.setVerticalInset(inset);
        boolean first = !textStarted;
        if (!first && w == pagW && h == pagH && prefs.textSize == pagSize && m == pagMargin) return;
        pagW = w;
        pagH = h;
        pagSize = prefs.textSize;
        pagMargin = m;
        if (first) {
            textStarted = true;
            session.geometry(w, h, prefs.textSize, m, prefs.lineSpacing);
            session.start(this);
        } else {
            session.reflow(w, h, prefs.textSize, m, prefs.lineSpacing);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        int p = intent.getIntExtra("page", -1);
        if (p < 0) return;
        startPage = p;
        Rect from = null;
        if (intent.hasExtra("morph_l")) {
            from = new Rect(intent.getIntExtra("morph_l", 0), intent.getIntExtra("morph_t", 0),
                    intent.getIntExtra("morph_r", 0), intent.getIntExtra("morph_b", 0));
        }
        if (ready && pageCount > 0) {
            goTo(p, Math.abs(p - current) == 1);
            if (from != null) playMorph(from, intent.getStringExtra("morph_title"),
                    intent.getStringExtra("morph_page"));
        }
    }

    private void playMorph(final Rect from, final String title, final String printed) {
        final View surface = textBook ? textView : pageView;
        surface.post(new Runnable() { public void run() {
            if (surface == null || surface.getWidth() == 0) return;
            final Rect to = new Rect();
            if (textBook) textView.pageRect().round(to);
            else pageView.pageRect().round(to);
            surface.setAlpha(0f);
            setChrome(false);
            ui.removeCallbacks(hideChrome);
            MorphOverlay.run(MainActivity.this, from, to, title, printed, new Runnable() {
                public void run() {
                    surface.animate().alpha(1f).setDuration(200).setInterpolator(Ui.ease()).start();
                    setChrome(true);
                    ui.removeCallbacks(hideChrome);
                    ui.postDelayed(hideChrome, 2600);
                }
            });
        }});
    }

    // ---------------------------------------------------------------- back

    @Override public void onBackPressed() {
        if (sheet != null && sheet.open()) { sheet.dismiss(); sheet = null; return; }
        if (topBar != null && topBar.getAlpha() > 0.5f) { setChrome(false); return; }
        finish();
    }

    private void applyBrightness() {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = prefs.brightness <= 0.01f
                ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                : Math.max(0.05f, prefs.brightness);
        getWindow().setAttributes(lp);
    }

    // ---------------------------------------------------------------- ui

    private View buildUi() {
        root = new FrameLayout(this);
        root.setLayoutDirection(Ui.dir());
        root.setBackgroundColor(Ui.surface);

        if (textBook) {
            textView = new TextPageView(this);
            textView.setHost(this);
            textView.setPaper(appliedPaper);
            textView.setRtl(rtl);
            textView.setTurnMode(prefs.turn);
            textView.setSwipe(prefs.swipe);
            textView.setDim(0f);
            root.addView(textView, match());
        } else {
            pageView = new PageView(this);
            pageView.setHost(this);
            pageView.setPaperDark(Ui.paperDark(appliedPaper));
            pageView.setRtl(rtl);
            pageView.setTurnMode(prefs.turn);
            pageView.setSwipe(prefs.swipe);
            pageView.setDim(0f);
            root.addView(pageView, match());
        }

        root.addView(buildChrome());

        zoomBadge = Ui.text(this, "", Ui.T1, Ui.surface3, Ui.semibold());
        zoomBadge.setBackground(Ui.round(0xE62A2822, Ui.dp(11), 0, 0));
        zoomBadge.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
        zoomBadge.setAlpha(0f);
        FrameLayout.LayoutParams zlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        zlp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        zlp.topMargin = Ui.dp(96);
        root.addView(zoomBadge, zlp);

        stageLabel = Ui.text(this, "", Ui.T2, Ui.ink2, Ui.medium());
        stageLabel.setAlpha(0f);
        stageLabel.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        slp.gravity = Gravity.CENTER;
        root.addView(stageLabel, slp);
        return root;
    }

    private FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
    }

    private View buildChrome() {
        FrameLayout layer = new FrameLayout(this);
        layer.setLayoutDirection(Ui.dir());

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setLayoutDirection(Ui.dir());
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(12), Ui.dp(8));
        topTitle = Ui.text(this, book == null ? "" : book.title, Ui.T1, Ui.ink2, Ui.medium());
        topTitle.setMaxLines(1);
        topTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(topTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageView idx = Ui.iconButton(this, R.drawable.ic_index, Ui.ink, 44);
        idx.setContentDescription(L.t("الفهرس"));
        idx.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openToc(); }
        });
        ImageView search = Ui.iconButton(this, R.drawable.ic_search, Ui.ink, 44);
        search.setContentDescription(L.t("البحث في الكتاب"));
        search.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSearch(); }
        });
        ImageView set = Ui.iconButton(this, R.drawable.ic_settings, Ui.ink, 44);
        set.setContentDescription(L.t("الإعدادات"));
        set.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
                Ui.pushIn(MainActivity.this);
            }
        });
        top.addView(idx);
        top.addView(search);
        top.addView(set);

        LinearLayout topWrap = new LinearLayout(this);
        topWrap.setOrientation(LinearLayout.VERTICAL);
        topWrap.addView(top, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        topWrap.setBackground(Ui.sheet(Ui.surface2, Ui.dp(18), true));
        topWrap.setElevation(Ui.dp(7));
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.TOP;
        layer.addView(topWrap, tlp);
        topBar = topWrap;

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setLayoutDirection(Ui.dir());
        bottom.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(10));
        bottom.setBackground(Ui.sheet(Ui.surface2, Ui.dp(18), true));
        bottom.setElevation(Ui.dp(7));

        scrubber = new Scrubber(this);
        scrubber.setRtl(rtl);
        scrubber.setOnSeek(new Scrubber.OnSeek() {
            public void onScrubStart() { ui.removeCallbacks(hideChrome); }
            public void onScrub(int page, boolean committed) {
                pageLabel.setText(fmt(page + 1) + " / " + fmt(pageCount));
                if (committed) { goTo(page, false); kickChrome(); }
            }
        });
        bottom.addView(scrubber, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(Ui.dir());
        row.setGravity(Gravity.CENTER_VERTICAL);

        markBtn = Ui.iconButton(this, R.drawable.ic_bookmark_line, Ui.ink2, 44);
        markBtn.setContentDescription(L.t("إشارة"));
        markBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggleMark(); } });
        row.addView(markBtn);

        pageLabel = Ui.text(this, "— / —", Ui.T1, Ui.primary, Ui.semibold());
        pageLabel.setTextDirection(View.TEXT_DIRECTION_LTR);
        pageLabel.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
        row.addView(pageLabel);

        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        ImageView font = Ui.iconButton(this, R.drawable.ic_font, Ui.ink, 44);
        font.setContentDescription(L.t("إعدادات القراءة"));
        font.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openReader(); }
        });
        row.addView(font);

        ImageView prev = Ui.iconButton(this, R.drawable.ic_chevron_right, Ui.ink, 44);
        if (L.en) prev.setScaleX(-1f);
        prev.setContentDescription(L.t("السابق"));
        prev.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { goTo(current - 1, true); } });
        ImageView next = Ui.iconButton(this, R.drawable.ic_chevron_left, Ui.ink, 44);
        if (L.en) next.setScaleX(-1f);
        next.setContentDescription(L.t("التالي"));
        next.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { goTo(current + 1, true); } });
        row.addView(prev);
        row.addView(next);

        bottom.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM;
        layer.addView(bottom, blp);
        bottomBar = bottom;

        final LinearLayout topFinal = topWrap;
        final LinearLayout bottomFinal = bottom;
        layer.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets in) {
                try {
                    topFinal.setPadding(0, in.getSystemWindowInsetTop(), 0, 0);
                    bottomFinal.setPadding(0, 0, 0, in.getSystemWindowInsetBottom());
                } catch (Throwable ignored) {}
                return in;
            }
        });
        return layer;
    }

    // ---------------------------------------------------------------- sheets

    private void openToc() {
        if (sheet != null && sheet.open()) { sheet.dismiss(); sheet = null; return; }
        List<TocPanel.Row> rows = new ArrayList<TocPanel.Row>();
        String emptyTitle = L.t("لا فهرس لهذا الكتاب بعد");
        String emptyBody;
        String action = null;
        Runnable act = null;
        if (textBook) {
            emptyBody = L.t("هذا الملف لا يحمل فهرسًا داخليًا. يمكنك التنقل بالسحب أو بشريط التقدم.");
            if (session != null && session.book != null) {
                for (TextBook.Toc t : session.book.toc) {
                    TocPanel.Row r = new TocPanel.Row();
                    r.title = t.title;
                    // ask the session where the chapter really starts: the number kept on the
                    // entry is only as fresh as the last full pagination
                    int pg = session != null ? session.pageOfChapterIfKnown(t.chapter) : -1;
                    r.pageKnown = pg >= 0;
                    r.page = pg >= 0 ? pg : t.page;
                    r.level = t.level;
                    rows.add(r);
                }
            }
        } else {
            emptyBody = L.t("الفهرس ملف منفصل عن الكتاب. استورد ملف الفهرس الخاص بهذا الكتاب\n")
                    + L.t("وسيُربط به من بصمته، ولن يتأثر الكتاب نفسه.");
            action = L.t("استيراد فهرس");
            act = new Runnable() { public void run() {
                if (sheet != null) sheet.dismiss();
                IndexFlow.pick(MainActivity.this, book);
            }};
            IndexFile f = IndexFile.of(this, book);
            if (f != null) {
                for (IndexFile.Entry e : f.entries) {
                    TocPanel.Row r = new TocPanel.Row();
                    r.title = e.title;
                    r.page = Math.max(0, e.page - 1);
                    r.level = e.level;
                    rows.add(r);
                }
            }
        }
        View panel = TocPanel.build(this, book.title, rows, current, new TocPanel.OnPick() {
            public void onPick(TocPanel.Row row) {
                if (sheet != null) sheet.dismiss();
                sheet = null;
                goTo(row.page, Math.abs(row.page - current) <= 1);
            }
        }, emptyTitle, emptyBody, action, act, rtl);
        sheet = Sheet.side(this, root, panel, rtl);
    }

    private void openSearch() {
        if (sheet != null && sheet.open()) { sheet.dismiss(); sheet = null; return; }
        if (!textBook) {
            Snack.show(root, L.t("البحث داخل كتب PDF غير متاح في هذا الإصدار"), null, null);
            return;
        }
        if (session == null || session.book == null) {
            Snack.show(root, L.t("الكتاب ما زال يُفتح، جرّب بعد لحظة"), null, null);
            return;
        }
        View panel = SearchPanel.build(this, session, new SearchPanel.OnHit() {
            public void onHit(TextSession.Hit hit) {
                if (sheet != null) sheet.dismiss();
                sheet = null;
                int page = session.pageForOffset(hit.chapter, hit.offset);
                goTo(page, Math.abs(page - current) <= 1);
            }
        });
        sheet = Sheet.tall(this, root, panel);
    }

    private void openReader() {
        if (sheet != null && sheet.open()) { sheet.dismiss(); sheet = null; return; }
        View panel = ReaderPanel.build(this, prefs, textBook, rtl, new ReaderPanel.OnChange() {
            public void onPaper(int mode) { applyPaper(mode); }
            public void onTextSize(float sp) { reflowKeepingSpot(); }
            public void onMargin(int dp) { reflowKeepingSpot(); }
            public void onBrightness(float value) { applyBrightness(); }
            public void onSwipe(int mode) { applySwipe(mode); }
            public void onDirection(int mode) { applyDirection(mode); }
        });
        sheet = Sheet.tall(this, root, panel);
    }

    private void applyPaper(int mode) {
        appliedPaper = mode;
        prefs.paper = mode;
        prefs.save(this);
        if (textBook) {
            if (textView != null) textView.setPaper(mode);
            if (session != null) session.setInk(Ui.paperInk(mode));
        } else {
            if (pageView != null) pageView.setPaperDark(Ui.paperDark(mode));
            if (client != null) client.setMode(mode);
            tiles.evictAll();
            thumbs.evictAll();
            inFlight.clear();
            if (pageView != null) pageView.invalidate();
        }
    }

    /** The reader's own choice of direction, kept with the book from now on. */
    private void applyDirection(int mode) {
        book.dirMode = mode;
        book.rtl = mode != 2;
        Library.get(this).save();
        rtl = book.rtl;
        if (textView != null) textView.setRtl(rtl);
        if (pageView != null) pageView.setRtl(rtl);
        if (scrubber != null) scrubber.setRtl(rtl);
    }

    private void applySwipe(int mode) {
        if (textBook) { if (textView != null) textView.setSwipe(mode); }
        else { if (pageView != null) pageView.setSwipe(mode); }
    }

    /** Keeps the reader on the same paragraph when the page geometry changes. */
    private void reflowKeepingSpot() {
        final int chapter = session == null ? 0 : session.chapterOf(current);
        final float frac;
        if (session != null && session.page != null && chapter < session.page.chapterPages.length
                && session.page.chapterPages[chapter] > 1) {
            frac = (current - session.page.chapterFirstPage[chapter])
                    / (float) (session.page.chapterPages[chapter] - 1);
        } else frac = 0f;
        pendingChapter = chapter;
        pendingFrac = frac;
        reflow();
    }

    private int pendingChapter = -1;
    private float pendingFrac = 0f;

    private void stage(String label) {
        if (stageLabel == null) return;
        stageLabel.setText(label == null ? "" : label);
        stageLabel.animate().alpha(label == null || label.length() == 0 ? 0f : 1f).setDuration(180).start();
    }

    // ---------------------------------------------------------------- render callbacks (PDF)

    @Override public void onReady(int count) {
        ready = true;
        pageCount = count;
        scrubber.setCount(count);
        if (book.pages != count) { book.pages = count; Library.get(this).save(); }
        if (startPage >= count) startPage = count - 1;
        if (startPage < 0) startPage = 0;
        client.requestSize(startPage);
        client.requestThumb(gen, startPage, getResources().getDisplayMetrics().widthPixels, 0);
        goTo(startPage, false);
        afterReady();
    }

    @Override public void onError(String msg) {
        Log.e(TAG, "render error " + msg);
        Snack.show(root, msg, null, null);
    }

    @Override public void onSize(int page, float w, float h) {
        if (w <= 0f || h <= 0f) return;
        sizes.put(page, new float[]{w, h});
        if (page == current && pageView != null) {
            if (pageView.busy()) pageView.setSize(w, h);
            else pageView.setPage(current, w, h);
            if (firstPageMs < 0) firstPageMs = ms(tCreate);
        }
    }

    @Override public void onTile(int g, int page, int bucket, int col, int row, Bitmap bmp) {
        if (g != gen) { if (!bmp.isRecycled()) bmp.recycle(); return; }
        inFlight.remove(key(page, bucket, col, row));
        tiles.put(key(page, bucket, col, row), bmp);
        if (pageView != null) pageView.invalidate();
    }

    @Override public void onThumb(int g, int page, Bitmap bmp) {
        if (g != gen && page != current && page != current + 1 && page != current - 1) {
            bmp.recycle();
            return;
        }
        thumbs.put(page, bmp);
        if (pageView != null) pageView.invalidate();
    }

    private void afterReady() {
        setChrome(true);
        ui.removeCallbacks(hideChrome);
        ui.postDelayed(hideChrome, 2600);
        if (morphOnReady) {
            morphOnReady = false;
            Intent i = getIntent();
            Rect from = new Rect(i.getIntExtra("morph_l", 0), i.getIntExtra("morph_t", 0),
                    i.getIntExtra("morph_r", 0), i.getIntExtra("morph_b", 0));
            playMorph(from, i.getStringExtra("morph_title"), i.getStringExtra("morph_page"));
        }
    }

    // ---------------------------------------------------------------- text callbacks

    @Override public void onTextStage(String label) { stage(label); }

    @Override public void onTextReady() {
        if (destroyed) return;
        ready = true;
        if (book.dirMode == 0 && session.book != null && session.book.rtl != rtl) {
            rtl = session.book.rtl;
            book.rtl = rtl;
            Library.get(this).save();
            if (textView != null) textView.setRtl(rtl);
            if (scrubber != null) scrubber.setRtl(rtl);
        }
        pageCount = session.pages();
        scrubber.setCount(Math.max(1, pageCount));
        stage("");
        int target = startPage;
        if (pendingChapter >= 0) {
            int first = session.pageOfChapter(pendingChapter);
            int count = session.page == null ? 0 : session.page.chapterPages[pendingChapter];
            target = first + Math.round(pendingFrac * Math.max(0, count - 1));
            pendingChapter = -1;
        }
        if (target >= pageCount) target = pageCount - 1;
        if (target < 0) target = 0;
        current = -1;
        goTo(target, false);
        afterReady();
    }

    @Override public void onTextError(String message) {
        stage("");
        Log.e(TAG, "text error " + message);
        Snack.show(root, message, L.t("رجوع"), new Runnable() { public void run() { finish(); } }, 40);
    }

    // ---------------------------------------------------------------- PageView.Host / TextPageView.Host

    @Override public Bitmap tile(int page, int bucket, int col, int row) {
        return tiles.get(key(page, bucket, col, row));
    }

    @Override public void needTile(int page, int bucket, int col, int row, int prio) {
        long k = key(page, bucket, col, row);
        if (inFlight.contains(k)) return;
        if (client == null || !client.ready) return;
        inFlight.add(k);
        client.requestTile(gen, page, bucket, col, row,
                getResources().getDisplayMetrics().widthPixels, prio);
    }

    @Override public Bitmap thumb(int page) { return thumbs.get(page); }

    @Override public void needThumb(int page, int prio) {
        if (client == null || !client.ready) return;
        client.requestThumb(gen, page, getResources().getDisplayMetrics().widthPixels, prio);
    }

    @Override public void onTurn(int dir) { goTo(current + dir, true); }

    @Override public void onToggleChrome() { setChrome(topBar.getAlpha() < 0.5f); }

    private final Runnable zoomHide = new Runnable() {
        public void run() { zoomBadge.animate().alpha(0f).setDuration(220).start(); }
    };

    @Override public void onZoomChanged(float z) {
        if (zoomBadge == null) return;
        if (z > 1.05f) {
            zoomBadge.setText("×" + String.format(Locale.US, "%.1f", z));
            zoomBadge.animate().alpha(1f).setDuration(120).start();
            ui.removeCallbacks(zoomHide);
            ui.postDelayed(zoomHide, 1100);
        } else {
            zoomBadge.animate().alpha(0f).setDuration(160).start();
        }
    }

    @Override public void onLink(String href) {
        if (!textBook || session == null || session.book == null) return;
        int from = session.chapterOf(current);
        String fromHref = from >= 0 && from < session.book.chapters.size()
                ? session.book.chapters.get(from).href : "";
        int to = session.book.chapterForHref(fromHref, href);
        if (to >= 0) {
            int page = session.pageOfChapter(to);
            goTo(page, Math.abs(page - current) <= 1);
        } else {
            Snack.show(root, L.t("هذا الرابط خارج الكتاب، ولا يمكن فتحه من هنا"), null, null);
        }
    }

    // ---------------------------------------------------------------- navigation

    private void goTo(int page, boolean animate) {
        if (pageCount <= 0) return;
        page = Math.max(0, Math.min(pageCount - 1, page));
        if (page == current) return;
        int dir = page > current ? 1 : -1;
        current = page;
        if (textBook) {
            if (textView.index() < 0 || !animate) textView.setPage(page);
            else textView.turnTo(page, dir);
            if (textView.getAlpha() < 1f) {
                textView.setAlpha(0f);
                textView.setScaleX(0.985f);
                textView.setScaleY(0.985f);
                textView.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(320)
                        .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)).start();
            }
            if (session != null) {
                int here = session.chapterOf(page);
                session.warm(here);
                if (dir > 0) session.warm(here + 1);
                else if (here > 0) session.warm(here - 1);
            }
        } else {
            gen++;
            client.setActive(gen, page, PageView.bucketFor(1f));
            float[] s = sizeFor(page);
            if (sizes.get(page) == null) client.requestSize(page);
            if (pageView.index() < 0 || !animate) {
                pageView.setPage(page, s[0], s[1]);
                if (pageView.getAlpha() < 1f) {
                    pageView.setAlpha(0f);
                    pageView.setScaleX(0.985f);
                    pageView.setScaleY(0.985f);
                    pageView.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(320)
                            .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)).start();
                }
            } else pageView.turnTo(page, s[0], s[1], dir);
            prefetch(page + 1);
            prefetch(page - 1);
        }
        scrubber.setPage(page, false);
        pageLabel.setText(fmt(page + 1) + " / " + fmt(pageCount));
        if (textBook && session != null && session.book != null) {
            String heading = session.headingForPage(page);
            topTitle.setText(heading != null && heading.length() > 0 ? heading : book.title);
        }
        Library.get(this).note(book, page);
        paintMarkState();
        // the chrome is not a side effect of reading: only a tap brings it back
        if (topBar.getAlpha() > 0.5f) {
            ui.removeCallbacks(hideChrome);
            ui.postDelayed(hideChrome, 2800);
        }
    }

    private void prefetch(int page) {
        if (page < 0 || page >= pageCount || client == null || !client.ready) return;
        if (sizes.get(page) == null) client.requestSize(page);
        if (thumbs.get(page) == null) client.requestThumb(gen, page, getResources().getDisplayMetrics().widthPixels, 2);
        if (page == current + 1) {
            int bucket = PageView.bucketFor(1f);
            int sw = getResources().getDisplayMetrics().widthPixels;
            int cols = (int) Math.ceil(sw / (float) PageView.TILE);
            for (int c = Math.max(0, cols / 2 - 1); c <= cols / 2; c++) {
                for (int r = 1; r <= 2; r++) {
                    long k = key(page, bucket, c, r);
                    if (tiles.get(k) == null && !inFlight.contains(k)) {
                        inFlight.add(k);
                        client.requestTile(gen, page, bucket, c, r, sw, 3);
                    }
                }
            }
        }
    }

    private float[] sizeFor(int page) {
        float[] s = sizes.get(page);
        if (s != null) return s;
        float[] last = null;
        for (float[] v : sizes.values()) last = v;
        return last == null ? new float[]{DEFAULT_W, DEFAULT_H} : last;
    }

    /** Hides the status and navigation bars with the chrome, and brings them back with it. */
    private void applyImmersive(boolean on) {
        try {
            View d = getWindow().getDecorView();
            int base = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (on) {
                d.setSystemUiVisibility(base
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            } else {
                d.setSystemUiVisibility(base);
            }
        } catch (Throwable ignored) {}
    }

    private void setChrome(boolean show) {
        if (topBar == null) return;
        applyImmersive(!show);
        float a = show ? 1f : 0f;
        if (show) { topBar.setVisibility(View.VISIBLE); bottomBar.setVisibility(View.VISIBLE); }
        topBar.animate().alpha(a).translationY(show ? 0f : -Ui.dp(12)).setDuration(show ? 220 : 180)
                .withEndAction(new Runnable() {
                    public void run() {
                        if (topBar.getAlpha() < 0.05f) {
                            topBar.setVisibility(View.INVISIBLE);
                            bottomBar.setVisibility(View.INVISIBLE);
                        }
                    }
                }).start();
        bottomBar.animate().alpha(a).translationY(show ? 0f : Ui.dp(12)).setDuration(show ? 220 : 180).start();
    }

    private void kickChrome() {
        ui.removeCallbacks(hideChrome);
        setChrome(true);
        ui.postDelayed(hideChrome, 2800);
    }

    // ---------------------------------------------------------------- bookmarks

    private void paintMarkState() {
        boolean marked = Marks.find(this, book, current + 1) != null;
        markBtn.setImageResource(marked ? R.drawable.ic_bookmark : R.drawable.ic_bookmark_line);
        markBtn.setColorFilter(marked ? Ui.primary : Ui.ink2);
    }

    private String titleAt(int page) {
        if (textBook) {
            if (session == null) return "";
            String h = session.headingForPage(page - 1);
            if (h != null && h.length() > 0) return h;
            return session.titleForPage(page - 1);
        }
        IndexFile idx = IndexFile.of(this, book);
        return idx == null ? "" : idx.titleFor(page);
    }

    private void toggleMark() {
        if (current < 0) return;
        Marks.Mark m = new Marks.Mark();
        m.page = current + 1;
        m.title = titleAt(m.page);
        boolean added = Marks.toggle(this, book, m);
        paintMarkState();
        markBtn.setScaleX(0.82f);
        markBtn.setScaleY(0.82f);
        markBtn.animate().scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start();
        if (added) {
            Snack.show(root, L.t("إشارة في صفحة ") + fmt(m.page), L.t("ملاحظة"), new Runnable() {
                public void run() { editNote(current + 1); }
            });
        } else {
            Snack.show(root, L.t("حُذفت إشارة صفحة ") + fmt(m.page), null, null);
        }
    }

    private void editNote(final int page) {
        final Marks.Mark existing = Marks.find(this, book, page);
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(Ui.dir());
        box.setPadding(Ui.dp(22), Ui.dp(20), Ui.dp(22), Ui.dp(16));
        box.setBackground(Ui.round(Ui.surface2, Ui.dp(20), 0, 0));

        box.addView(Ui.text(this, L.t("ملاحظة على صفحة ") + fmt(page), Ui.T3, Ui.ink, Ui.semibold()));
        TextView sub = Ui.text(this, titleAt(page), Ui.T1, Ui.ink2, Ui.regular());
        sub.setPadding(0, Ui.dp(6), 0, Ui.dp(12));
        box.addView(sub);

        final EditText in = new EditText(this);
        in.setText(existing != null ? existing.note : "");
        in.setHint(L.t("اكتب ملاحظتك هنا"));
        in.setTypeface(Ui.regular());
        in.setTextSize(Ui.T2);
        in.setTextColor(Ui.ink);
        in.setHintTextColor(Ui.withAlpha(Ui.ink2, 150));
        in.setTextDirection(Ui.textDir());
        in.setGravity(Gravity.TOP | Gravity.END);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setMinLines(3);
        in.setBackground(Ui.round(Ui.surface3, Ui.dp(12), Ui.withAlpha(Ui.outline, 200), Math.max(1, Ui.dp(1))));
        in.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        box.addView(in, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setLayoutDirection(Ui.dir());
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, Ui.dp(16), 0, 0);

        TextView save = Ui.text(this, L.t("حفظ"), Ui.T2, 0xFFF6F2EA, Ui.semibold());
        save.setGravity(Gravity.CENTER);
        save.setPadding(Ui.dp(22), Ui.dp(11), Ui.dp(22), Ui.dp(11));
        save.setBackground(Ui.ripple(Ui.primary, Ui.dp(22), 0x44FFFFFF, 0, 0));
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String note = in.getText().toString().trim();
                Marks.Mark m = new Marks.Mark();
                m.page = page;
                m.title = titleAt(page);
                if (Marks.find(MainActivity.this, book, page) == null) Marks.toggle(MainActivity.this, book, m);
                Marks.note(MainActivity.this, book, page, note);
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                        .hideSoftInputFromWindow(in.getWindowToken(), 0);
                dlg.dismiss();
                Snack.show(root, L.t("حُفظت الملاحظة"), null, null);
            }
        });
        TextView cancel = Ui.text(this, L.t("إلغاء"), Ui.T2, Ui.ink2, Ui.medium());
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(Ui.dp(18), Ui.dp(11), Ui.dp(18), Ui.dp(11));
        cancel.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { dlg.dismiss(); } });
        actions.addView(save);
        View sp = new View(this);
        actions.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        actions.addView(cancel);
        box.addView(actions);

        dlg.setContentView(box);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dlg.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlg.getWindow().setGravity(Gravity.BOTTOM);
            dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dlg.show();
        in.requestFocus();
    }

    // ---------------------------------------------------------------- helpers

    private static long key(int page, int bucket, int col, int row) {
        return ((long) page << 32) | ((long) bucket << 16) | ((long) col << 8) | row;
    }

    private static String fmt(int n) { return String.valueOf(n); }

    private static long ms(long t0) { return (System.nanoTime() - t0) / 1000000L; }
}
