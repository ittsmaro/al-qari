package maro.thereader;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The reader: cover screen, tiled page surface, chrome, bookmarks, and the last-page record. */
public class MainActivity extends Activity implements PageView.Host, RenderClient.Listener {

    private static final String TAG = "WaqfatP1";
    private static final float DEFAULT_W = 439f, DEFAULT_H = 644f;

    private Prefs prefs;
    private RenderClient client;
    private PageView pageView;
    private FrameLayout root;
    private TextView zoomBadge;
    private LinearLayout topBar, bottomBar;
    private TextView topTitle, pageLabel;
    private Scrubber scrubber;
    private ImageView markBtn;

    private int pageCount = 0;
    private int current = -1;
    private int gen = 1;
    private boolean appliedDark = false;
    /** The book page's own night setting, read from prefs and never from the app theme. */
    private boolean appliedBookDark = false;
    private Book book;
    private boolean ready = false;
    private int startPage = 0;
    private long tCreate;
    private long firstPageMs = -1;
    private boolean destroyed;
    private boolean morphOnReady;

    private final Map<Integer, float[]> sizes = new HashMap<Integer, float[]>();
    private final Set<Long> inFlight = new HashSet<Long>();

    /** Tile budget follows the heap the device actually gave us, capped at 32 MB. */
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

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable hideChrome = new Runnable() { public void run() { setChrome(false); } };

    // ---------------------------------------------------------------- lifecycle

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        tCreate = System.nanoTime();
        prefs = Prefs.get(this);
        appliedDark = prefs.isDark(this);
        appliedBookDark = prefs.bookDark;
        Ui.init(this, appliedDark);
        DisplayMetrics dm = getResources().getDisplayMetrics();
        sizes.put(0, new float[]{DEFAULT_W, DEFAULT_H});

        if (prefs.keepOn) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyBrightness();

        book = Library.get(this).byId(getIntent().getStringExtra("book"));
        if (book == null) { finish(); return; }
        morphOnReady = getIntent().hasExtra("morph_l") && savedInstanceState == null;
        startPage = book.lastPage;
        int want = getIntent().getIntExtra("page", -1);
        if (want >= 0) startPage = want;
        if (savedInstanceState != null) {
            // a mode switch recreates this activity: come back where the reader was
            int c = savedInstanceState.getInt("current", -1);
            if (c >= 0) startPage = c;
        }

        setContentView(buildUi());
        getWindow().getDecorView().setBackgroundColor(Ui.surface);
        Ui.applySystemBars(this);

        client = new RenderClient(this, this);
        client.connect();
        openDocument();
        Log.i(TAG, "CACHE tile_budget_mb=" + (tileBudget() / 1048576)
                + " thumb_budget_mb=" + (thumbBudget() / 1048576)
                + " heap_max_mb=" + (Runtime.getRuntime().maxMemory() / 1048576));
        logMemory("baseline", null);
    }

    @Override protected void onResume() {
        super.onResume();
        if (book == null) return;
        if (appliedDark != prefs.isDark(this)) { recreate(); return; }
        if (appliedBookDark != prefs.bookDark) { recreate(); return; }
        Ui.init(this, appliedDark);
        Ui.applySystemBars(this);
        applyBrightness();
        if (prefs.keepOn) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        pageView.setTurnMode(prefs.turn);
        topTitle.setText(book.title);
        if (current >= 0) paintMarkState();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("current", current);
    }

    @Override protected void onDestroy() {
        destroyed = true;
        ui.removeCallbacksAndMessages(null);
        if (client != null) client.disconnect();
        super.onDestroy();
    }

    /** The book lives in app storage as the file the library imported. */
    private void openDocument() {
        new Thread(new Runnable() { public void run() {
            long t0 = System.nanoTime();
            android.os.ParcelFileDescriptor fd = null;
            try {
                java.io.File f = Library.get(MainActivity.this).pdf(book);
                fd = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
            } catch (Throwable t) {
                Log.e(TAG, "book open failed", t);
            }
            final android.os.ParcelFileDescriptor pfd = fd;
            ui.post(new Runnable() { public void run() {
                if (destroyed) { if (pfd != null) try { pfd.close(); } catch (java.io.IOException ignored) {} return; }
                if (pfd == null) { onError("تعذّر فتح الكتاب"); return; }
                client.setDark(appliedBookDark);
                client.setDocument(pfd);
            }});
        }}).start();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        int p = intent.getIntExtra("page", -1);
        if (p < 0) return;
        startPage = p;
        android.graphics.Rect from = null;
        if (intent.hasExtra("morph_l")) {
            from = new android.graphics.Rect(intent.getIntExtra("morph_l", 0),
                    intent.getIntExtra("morph_t", 0),
                    intent.getIntExtra("morph_r", 0),
                    intent.getIntExtra("morph_b", 0));
        }
        if (ready && pageCount > 0) {
            goTo(p, Math.abs(p - current) == 1);
            if (from != null) playMorph(from, intent.getStringExtra("morph_title"),
                    intent.getStringExtra("morph_page"));
        }
    }

    /** The container transform, played by the reader itself. The index hands over the
     *  tapped row's bounds and leaves; the card grows from exactly where the row was to
     *  exactly where the page will be, so nothing jumps when the windows swap. */
    private void playMorph(final android.graphics.Rect from, final String title, final String printed) {
        pageView.post(new Runnable() { public void run() {
            if (pageView == null || pageView.getWidth() == 0) return;
            final android.graphics.Rect to = new android.graphics.Rect();
            pageView.pageRect().round(to);
            pageView.setAlpha(0f);
            setChrome(false);
            ui.removeCallbacks(hideChrome);
            MorphOverlay.run(MainActivity.this, from, to, title, printed, new Runnable() {
                public void run() {
                    pageView.animate().alpha(1f).setDuration(200).setInterpolator(Ui.ease()).start();
                    setChrome(true);
                    ui.removeCallbacks(hideChrome);
                    ui.postDelayed(hideChrome, 2600);
                }
            });
        }});
    }

    // ---------------------------------------------------------------- back

    /** Back closes the chrome first, then pops this screen. The library stays underneath. */
    @Override public void onBackPressed() {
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
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(Ui.surface);

        pageView = new PageView(this);
        pageView.setHost(this);
        pageView.setPaperDark(appliedBookDark);
        pageView.setTurnMode(prefs.turn);
        pageView.setDim(0f);
        root.addView(pageView, match());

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

        return root;
    }

    private FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
    }

    private View buildChrome() {
        FrameLayout layer = new FrameLayout(this);
        layer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(12), Ui.dp(8));
        topTitle = Ui.text(this, book == null ? "" : book.title, Ui.T1, Ui.ink2, Ui.medium());
        top.addView(topTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageView idx = Ui.iconButton(this, R.drawable.ic_index, Ui.ink, 44);
        idx.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, IndexActivity.class).putExtra("book", book.id);
                // where the reader actually is, 1-based like the index's own page numbers,
                // so the index can open on the heading that covers this page
                i.putExtra("page", current >= 0 ? current + 1 : 0);
                startActivity(i);
                Ui.pushIn(MainActivity.this);
            }
        });
        ImageView marks = Ui.iconButton(this, R.drawable.ic_bookmark_line, Ui.ink, 44);
        marks.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, BookmarksActivity.class).putExtra("book", book.id);
                startActivity(i);
                Ui.pushIn(MainActivity.this);
            }
        });
        ImageView set = Ui.iconButton(this, R.drawable.ic_settings, Ui.ink, 44);
        set.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            Ui.pushIn(MainActivity.this); }
        });
        top.addView(idx);
        top.addView(marks);
        top.addView(set);

        // the bar is a surface: one tonal step above the page, rounded where it meets it,
        // and lifted by elevation instead of separated by a hairline
        LinearLayout topWrap = new LinearLayout(this);
        topWrap.setOrientation(LinearLayout.VERTICAL);
        topWrap.addView(top, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        topWrap.setBackground(Ui.sheet(Ui.withAlpha(Ui.surface2, 250), Ui.dp(18), false));
        topWrap.setElevation(Ui.dp(7));
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.TOP;
        layer.addView(topWrap, tlp);
        topBar = topWrap;

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bottom.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(10));
        bottom.setBackground(Ui.sheet(Ui.withAlpha(Ui.surface2, 250), Ui.dp(18), true));
        bottom.setElevation(Ui.dp(7));

        scrubber = new Scrubber(this);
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
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        markBtn = Ui.iconButton(this, R.drawable.ic_bookmark_line, Ui.ink2, 44);
        markBtn.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { toggleMark(); } });
        row.addView(markBtn);

        pageLabel = Ui.text(this, "— / —", Ui.T1, Ui.primary, Ui.semibold());
        // "4 / 400" in an RTL paragraph reorders to "400 / 4": pin the label to LTR
        pageLabel.setTextDirection(View.TEXT_DIRECTION_LTR);
        pageLabel.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
        row.addView(pageLabel);

        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        ImageView prev = Ui.iconButton(this, R.drawable.ic_chevron_right, Ui.ink, 44);
        prev.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { goTo(current - 1, true); } });
        ImageView next = Ui.iconButton(this, R.drawable.ic_chevron_left, Ui.ink, 44);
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
        return layer;
    }

    private void restyle() {
        if (topBar == null) return;
        topBar.setBackground(Ui.sheet(Ui.withAlpha(Ui.surface2, 250), Ui.dp(18), false));
        bottomBar.setBackground(Ui.sheet(Ui.withAlpha(Ui.surface2, 250), Ui.dp(18), true));
        topTitle.setTextColor(Ui.ink2);
        pageLabel.setTextColor(Ui.primary);
        if (zoomBadge != null) zoomBadge.setTextColor(Ui.surface3);
    }

    // ---------------------------------------------------------------- render callbacks

    @Override public void onReady(int count) {
        ready = true;
        pageCount = count;
        scrubber.setCount(count);
        if (book.pages != count) { book.pages = count; Library.get(this).save(); }
        if (startPage >= count) startPage = count - 1;
        if (startPage < 0) startPage = 0;
        Log.i(TAG, "READY pages=" + count + " ms_since_create=" + ms(tCreate));
        client.requestSize(startPage);
        client.requestThumb(gen, startPage, getResources().getDisplayMetrics().widthPixels, 0);
        goTo(startPage, false);
        setChrome(true);
        ui.removeCallbacks(hideChrome);
        ui.postDelayed(hideChrome, 2600);
        if (morphOnReady) {
            morphOnReady = false;
            Intent i = getIntent();
            android.graphics.Rect from = new android.graphics.Rect(i.getIntExtra("morph_l", 0),
                    i.getIntExtra("morph_t", 0), i.getIntExtra("morph_r", 0), i.getIntExtra("morph_b", 0));
            playMorph(from, i.getStringExtra("morph_title"), i.getStringExtra("morph_page"));
        }
    }

    @Override public void onError(String msg) {
        Log.e(TAG, "render error " + msg);
        Snack.show(root, msg, null, null);
    }

    @Override public void onSize(int page, float w, float h) {
        if (w <= 0f || h <= 0f) return;
        sizes.put(page, new float[]{w, h});
        if (page == current && pageView != null) {
            // a size that arrives while the turn is playing only updates the geometry:
            // calling setPage() here cancelled the animation and snapped the page in
            if (pageView.busy()) pageView.setSize(w, h);
            else pageView.setPage(current, w, h);
            if (firstPageMs < 0) firstPageMs = ms(tCreate);
        }
    }

    @Override public void onTile(int g, int page, int bucket, int col, int row, Bitmap bmp) {
        if (g != gen) { if (!bmp.isRecycled()) bmp.recycle(); return; }
        inFlight.remove(key(page, bucket, col, row));
        tiles.put(key(page, bucket, col, row), bmp);
        pageView.invalidate();
    }

    @Override public void onThumb(int g, int page, Bitmap bmp) {
        if (g != gen && page != current && page != current + 1 && page != current - 1) {
            bmp.recycle();
            return;
        }
        thumbs.put(page, bmp);
        if (pageView != null) pageView.invalidate();
    }

    // ---------------------------------------------------------------- PageView.Host

    @Override public Bitmap tile(int page, int bucket, int col, int row) {
        return tiles.get(key(page, bucket, col, row));
    }

    @Override public void needTile(int page, int bucket, int col, int row, int prio) {
        long k = key(page, bucket, col, row);
        if (inFlight.contains(k)) return;
        if (!client.ready) return;
        inFlight.add(k);
        client.requestTile(gen, page, bucket, col, row,
                getResources().getDisplayMetrics().widthPixels, prio);
    }

    @Override public Bitmap thumb(int page) {
        return thumbs.get(page);
    }

    @Override public void needThumb(int page, int prio) {
        if (!client.ready) return;
        client.requestThumb(gen, page, getResources().getDisplayMetrics().widthPixels, prio);
    }

    @Override public void onTurn(int dir) { goTo(current + dir, true); }

    @Override public void onToggleChrome() { setChrome(topBar.getAlpha() < 0.5f); }

    @Override public void onZoomChanged(float z) {
        if (z > 1.05f) {
            zoomBadge.setText("×" + String.format(Locale.US, "%.1f", z));
            zoomBadge.animate().alpha(1f).setDuration(120).start();
            ui.removeCallbacks(zoomHide);
            ui.postDelayed(zoomHide, 1100);
        } else {
            zoomBadge.animate().alpha(0f).setDuration(160).start();
        }
    }

    private final Runnable zoomHide = new Runnable() { public void run() {
        zoomBadge.animate().alpha(0f).setDuration(220).start();
    }};

    // ---------------------------------------------------------------- navigation

    private void goTo(int page, boolean animate) {
        if (pageCount <= 0) return;
        page = Math.max(0, Math.min(pageCount - 1, page));
        if (page == current) return;
        int dir = page > current ? 1 : -1;
        current = page;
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
        }
        else pageView.turnTo(page, s[0], s[1], dir);
        if (pageCount > 0) {
            scrubber.setPage(page, false);
            pageLabel.setText(fmt(page + 1) + " / " + fmt(pageCount));
        }
        Library.get(this).note(book, page);
        paintMarkState();
        prefetch(page + 1);
        prefetch(page - 1);
        kickChrome();
    }

    private void prefetch(int page) {
        if (page < 0 || page >= pageCount || !client.ready) return;
        if (sizes.get(page) == null) client.requestSize(page);
        if (thumbs.get(page) == null) client.requestThumb(gen, page, getResources().getDisplayMetrics().widthPixels, 2);
        if (page == current + 1) {
            // the next page's centre tiles, so the turn lands on something sharp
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

    private void setChrome(boolean show) {
        if (topBar == null) return;
        float a = show ? 1f : 0f;
        if (show) { topBar.setVisibility(View.VISIBLE); bottomBar.setVisibility(View.VISIBLE); }
        topBar.animate().alpha(a).translationY(show ? 0f : -Ui.dp(12)).setDuration(show ? 220 : 180)
                .withEndAction(new Runnable() { public void run() {
                    if (topBar.getAlpha() < 0.05f) { topBar.setVisibility(View.INVISIBLE); bottomBar.setVisibility(View.INVISIBLE); }
                }}).start();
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
        markBtn.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
    }

    private void toggleMark() {
        if (current < 0) return;
        Log.i(TAG, "MARK toggle page=" + (current + 1));
        Marks.Mark m = new Marks.Mark();
        m.page = current + 1;
        IndexFile idx = IndexFile.of(this, book);
        m.title = idx == null ? "" : idx.titleFor(m.page);
        boolean added = Marks.toggle(this, book, m);
        paintMarkState();
        markBtn.setScaleX(0.82f);
        markBtn.setScaleY(0.82f);
        markBtn.animate().scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start();
        if (added) {
            Snack.show(root, "إشارة في صفحة " + fmt(m.page), "ملاحظة", new Runnable() {
                public void run() { editNote(current + 1); }
            });
        } else {
            Snack.show(root, "حُذفت إشارة صفحة " + fmt(m.page), null, null);
        }
    }

    private void editNote(final int page) {
        final Marks.Mark existing = Marks.find(this, book, page);
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(Ui.dp(22), Ui.dp(20), Ui.dp(22), Ui.dp(16));
        box.setBackground(Ui.round(Ui.surface2, Ui.dp(20), 0, 0));

        TextView t = Ui.text(this, "ملاحظة على صفحة " + fmt(page), Ui.T3, Ui.ink, Ui.semibold());
        box.addView(t);
        IndexFile idx2 = IndexFile.of(this, book);
        TextView sub = Ui.text(this, idx2 == null ? "" : idx2.titleFor(page), Ui.T1, Ui.ink2, Ui.regular());
        sub.setPadding(0, Ui.dp(6), 0, Ui.dp(12));
        box.addView(sub);

        final EditText in = new EditText(this);
        in.setText(existing != null ? existing.note : "");
        in.setHint("اكتب ملاحظتك هنا");
        in.setTypeface(Ui.regular());
        in.setTextSize(Ui.T2);
        in.setTextColor(Ui.ink);
        in.setHintTextColor(Ui.withAlpha(Ui.ink2, 150));
        in.setTextDirection(View.TEXT_DIRECTION_RTL);
        in.setGravity(Gravity.TOP | Gravity.END);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setMinLines(3);
        in.setBackground(Ui.round(Ui.surface3, Ui.dp(12), Ui.withAlpha(Ui.outline, 200), Math.max(1, Ui.dp(1))));
        in.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        box.addView(in, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, Ui.dp(16), 0, 0);

        TextView save = Ui.text(this, "حفظ", Ui.T2, 0xFFF6F2EA, Ui.semibold());
        save.setGravity(Gravity.CENTER);
        save.setPadding(Ui.dp(22), Ui.dp(11), Ui.dp(22), Ui.dp(11));
        save.setBackground(Ui.ripple(Ui.primary, Ui.dp(22), 0x44FFFFFF, 0, 0));
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String note = in.getText().toString().trim();
                Marks.Mark m = new Marks.Mark();
                m.page = page;
                IndexFile ix = IndexFile.of(MainActivity.this, book);
                m.title = ix == null ? "" : ix.titleFor(page);
                if (Marks.find(MainActivity.this, book, page) == null) Marks.toggle(MainActivity.this, book, m);
                Marks.note(MainActivity.this, book, page, note);
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                        .hideSoftInputFromWindow(in.getWindowToken(), 0);
                dlg.dismiss();
                Snack.show(root, "حُفظت الملاحظة", null, null);
            }
        });
        TextView cancel = Ui.text(this, "إلغاء", Ui.T2, Ui.ink2, Ui.medium());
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

    private static String ago(long t) {
        if (t <= 0) return "غير معروف";
        long d = System.currentTimeMillis() - t;
        long h = d / 3600000L;
        if (h < 1) return "قبل قليل";
        if (h < 24) return "قبل " + h + " ساعة";
        long days = h / 24;
        if (days == 1) return "أمس";
        if (days < 30) return "قبل " + days + " يومًا";
        return "قبل " + (days / 30) + " شهر";
    }

    private static long ms(long t0) { return (System.nanoTime() - t0) / 1000000L; }

    private void logMemory(String tag, Bitmap bmp) {
        Runtime rt = Runtime.getRuntime();
        long javaUsed = rt.totalMemory() - rt.freeMemory();
        Debug.MemoryInfo mi = new Debug.MemoryInfo();
        Debug.getMemoryInfo(mi);
        Log.i(TAG, "MEM " + tag
                + " bitmap_bytes=" + (bmp == null ? 0 : bmp.getAllocationByteCount())
                + " java_used_mb=" + String.format(Locale.US, "%.1f", javaUsed / 1048576.0)
                + " java_max_mb=" + (rt.maxMemory() / 1048576L)
                + " native_alloc_mb=" + String.format(Locale.US, "%.1f", Debug.getNativeHeapAllocatedSize() / 1048576.0)
                + " pss_mb=" + String.format(Locale.US, "%.1f", mi.getTotalPss() / 1024.0));
    }
}
