package maro.thereader;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.LruCache;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One open reflowable book: parses it, lays it out, and keeps the chapter layouts the
 * screen is using. Parsing and pagination happen on their own thread; the screen only ever
 * sees a finished result, or a sentence explaining why there is none.
 */
public class TextSession {

    public interface Listener {
        void onTextStage(String label);
        void onTextReady();
        void onTextError(String message);
    }

    public static class Hit {
        public int chapter;
        public int offset;
        public String snippet = "";
    }

    public TextBook book;
    public Paginator page;
    public boolean loading = true;

    private final Context ctx;
    private final Book meta;
    private final File file;
    private Listener listener;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final LruCache<Integer, StaticLayout> layouts = new LruCache<Integer, StaticLayout>(4);

    /** Pagination and drawing never share a paint: a re-layout runs on the worker while
     *  the screen keeps drawing the previous one, and a paint is not thread safe. */
    private TextPaint drawPaint, pagePaint;
    /** A layout copies the paint it was built with, colour included, so the ink has to be
     *  set before a chapter is laid out - and the cache dropped when the paper changes. */
    private int inkColor = Ui.paperInk(Ui.PAPER_LIGHT);
    private int width, height;
    private float sizeSp;
    private int marginPx;
    private float spacing;
    private volatile int gen;
    private volatile boolean closed;

    public TextSession(Context c, Book b) {
        ctx = c.getApplicationContext();
        meta = b;
        file = Library.get(ctx).file(b);
    }

    // ---------------------------------------------------------------- lifecycle

    /** The geometry the pages are laid out for. Called before the first start, so the book
     *  is paginated once, at the size it will actually be drawn at. */
    public void geometry(int width, int height, float sizeSp, int marginPx, float spacing) {
        this.width = width;
        this.height = height;
        this.sizeSp = sizeSp;
        this.marginPx = marginPx;
        this.spacing = spacing;
    }

    public void start(Listener l) {
        listener = l;
        final int g = ++gen;
        io.execute(new Runnable() {
            public void run() {
                try {
                    post(g, L.t("جارٍ فتح الكتاب…"));
                    TextBook b = TextBook.open(ctx, file, meta.format, Math.max(240, width > 0 ? width : 720));
                    if (closed || g != gen) return;
                    book = b;
                    post(g, L.t("جارٍ ترتيب الصفحات…"));
                    Paginator p = Paginator.run(book, pagePaint(), width > 0 ? width : 720,
                            height > 0 ? height : 1200, spacing(), sizeSp(), margin());
                    if (closed || g != gen) return;
                    page = p;
                    applyToc();
                    loading = false;
                    ready(g);
                } catch (final Throwable t) {
                    if (closed || g != gen) return;
                    loading = false;
                    final String msg = messageFor(t);
                    ui.post(new Runnable() {
                        public void run() {
                            if (!closed && listener != null) listener.onTextError(msg);
                        }
                    });
                }
            }
        });
    }

    /** Re-lays out at a new geometry, or at a new type size or margin. */
    public void reflow(int width, int height, float sizeSp, int marginPx, float spacing) {
        this.width = width;
        this.height = height;
        this.sizeSp = sizeSp;
        this.marginPx = marginPx;
        this.spacing = spacing;
        layouts.evictAll();
        if (book == null) return;
        final int g = ++gen;
        final TextBook b = book;
        io.execute(new Runnable() {
            public void run() {
                try {
                    Paginator p = Paginator.run(b, pagePaint(), width, height, spacing(), sizeSp(), margin());
                    if (closed || g != gen) return;
                    page = p;
                    applyToc();
                    loading = false;
                    ready(g);
                } catch (final Throwable t) {
                    if (closed || g != gen) return;
                    loading = false;
                    final String msg = messageFor(t);
                    ui.post(new Runnable() {
                        public void run() {
                            if (!closed && listener != null) listener.onTextError(msg);
                        }
                    });
                }
            }
        });
    }

    public void close() {
        closed = true;
        gen++;
        try { io.shutdownNow(); } catch (Throwable ignored) {}
    }

    private void ready(final int g) {
        ui.post(new Runnable() {
            public void run() {
                if (closed || g != gen) return;
                if (meta.pages != pages()) {
                    meta.pages = pages();
                    Library.get(ctx).save();
                }
                if (listener != null) listener.onTextReady();
            }
        });
    }

    private void post(final int g, final String stage) {
        ui.post(new Runnable() {
            public void run() {
                if (!closed && g == gen && listener != null) listener.onTextStage(stage);
            }
        });
    }

    private String messageFor(Throwable t) {
        String m = t == null ? "" : t.getMessage();
        if (m != null && m.startsWith(L.t("ال")) ) return m;
        if (m != null && m.length() > 0 && m.length() < 120 && !m.contains("Exception")
                && !m.contains("java.") && !m.contains(":")) return m;
        return L.t("تعذّر فتح الكتاب. قد يكون الملف تالفًا أو غير مدعوم.");
    }

    /** Fills each table-of-contents entry with the page it opens on. Runs on the worker, so
     *  it builds its own layout and never touches the screen's cache. */
    private void applyToc() {
        if (book == null || page == null) return;
        StaticLayout last = null;
        int lastChapter = -1;
        for (TextBook.Toc t : book.toc) {
            if (t.chapter < 0 || t.chapter >= page.chapterFirstPage.length) continue;
            t.page = page.chapterFirstPage[t.chapter];
            if (t.offset <= 0) continue;
            try {
                if (last == null || lastChapter != t.chapter) {
                    CharSequence text = book.chapters.get(t.chapter).text;
                    last = Paginator.build(text, pagePaint(), width > 0 ? width : 720, spacing());
                    lastChapter = t.chapter;
                }
                int line = last.getLineForOffset(Math.min(t.offset, Math.max(0, last.getText().length())));
                int at = pageForLine(t.chapter, line);
                if (at >= 0) t.page = at;
            } catch (Throwable ignored) {}
        }
    }

    /** The page that holds a line of a chapter, from the paginator's own numbers. */
    private int pageForLine(int chapter, int line) {
        if (page == null || chapter < 0 || chapter >= page.chapterPages.length) return -1;
        int first = page.chapterFirstPage[chapter];
        int count = page.chapterPages[chapter];
        for (int i = 0; i < count; i++) {
            int at = first + i;
            int start = page.pageLine[at];
            int next = (i + 1 < count) ? page.pageLine[at + 1] : Integer.MAX_VALUE;
            if (line >= start && line < next) return at;
        }
        return Math.min(page.pages - 1, first + Math.max(0, count - 1));
    }

    // ---------------------------------------------------------------- geometry

    private TextPaint paint() {
        if (drawPaint == null) {
            drawPaint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG | TextPaint.SUBPIXEL_TEXT_FLAG);
            drawPaint.setTypeface(Ui.regular());
        }
        drawPaint.setTextSize(px(sizeSp()));
        drawPaint.setColor(inkColor);
        return drawPaint;
    }

    /** The ink of the paper the reader chose. Layouts already built are thrown away so the
     *  next one carries the new colour. */
    public void setInk(int color) {
        if (inkColor == color) return;
        inkColor = color;
        if (drawPaint != null) drawPaint.setColor(color);
        layouts.evictAll();
    }

    private TextPaint pagePaint() {
        if (pagePaint == null) {
            pagePaint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG | TextPaint.SUBPIXEL_TEXT_FLAG);
            pagePaint.setTypeface(Ui.regular());
            pagePaint.setColor(Ui.paperInk(Ui.PAPER_LIGHT));
        }
        pagePaint.setTextSize(px(sizeSp()));
        return pagePaint;
    }

    public TextPaint textPaint() { return paint(); }

    private float sizeSp() { return sizeSp <= 0 ? 18f : sizeSp; }
    private float spacing() { return spacing <= 0 ? 1.55f : spacing; }
    private float px(float sp) {
        return sp * ctx.getResources().getDisplayMetrics().scaledDensity;
    }

    public int pages() { return page == null ? 0 : page.pages; }
    public int margin() { return marginPx; }

    public int chapterOf(int pageIdx) { return page == null ? 0 : page.chapterOf(pageIdx); }

    public int pageOfChapter(int chapter) { return page == null ? 0 : page.firstPageOf(chapter); }

    /** The page a chapter starts on, or -1 while that part of the book has not been laid out. */
    public int pageOfChapterIfKnown(int chapter) {
        if (page == null || chapter < 0 || chapter >= page.chapterFirstPage.length) return -1;
        if (chapter > 0 && page.chapterFirstPage[chapter] <= 0) return -1;
        return page.firstPageOf(chapter);
    }

    public int firstLine(int pageIdx) { return page == null ? 0 : page.firstLine(pageIdx); }

    public int endLine(int pageIdx, int lineCount) {
        return page == null ? lineCount : page.endLine(pageIdx, lineCount);
    }

    /** The layout of one chapter, kept only while the screen is near it. */
    public StaticLayout layout(int chapter) {
        if (book == null || chapter < 0 || chapter >= book.chapters.size()) return null;
        StaticLayout cached = layouts.get(chapter);
        if (cached != null) return cached;
        try {
            StaticLayout sl = Paginator.build(book.chapters.get(chapter).text,
                    paint(), width > 0 ? width : 720, spacing());
            layouts.put(chapter, sl);
            return sl;
        } catch (Throwable t) {
            return null;
        }
    }

    public void warm(int chapter) {
        layout(chapter);
    }

    /** The page that holds a character offset inside a chapter. Screen thread only. */
    public int pageForOffset(int chapter, int offset) {
        if (page == null) return 0;
        StaticLayout sl = layout(chapter);
        if (sl == null) return pageOfChapter(chapter);
        int line;
        try {
            line = sl.getLineForOffset(Math.max(0, Math.min(sl.getText().length(), offset)));
        } catch (Throwable t) {
            line = 0;
        }
        int at = pageForLine(chapter, line);
        return at < 0 ? pageOfChapter(chapter) : at;
    }

    public String titleForPage(int pageIdx) {
        if (book == null) return "";
        int chapter = chapterOf(pageIdx);
        if (chapter < 0 || chapter >= book.chapters.size()) return "";
        String name = book.chapters.get(chapter).name;
        return name == null ? "" : name;
    }

    /** The heading that covers a page: the last table-of-contents entry at or before it. */
    public String headingForPage(int pageIdx) {
        if (book == null) return "";
        String best = "";
        for (TextBook.Toc t : book.toc) {
            if (t.page <= pageIdx) best = t.title;
            else break;
        }
        return best;
    }

    // ---------------------------------------------------------------- search

    public List<Hit> search(String query) {
        List<Hit> out = new ArrayList<Hit>();
        if (book == null || query == null) return out;
        String needle = fold(query);
        if (needle.length() == 0) return out;
        long deadline = System.currentTimeMillis() + 4000L;
        for (int c = 0; c < book.chapters.size() && out.size() < 200; c++) {
            if (System.currentTimeMillis() > deadline) break;
            CharSequence text = book.chapters.get(c).text;
            if (text == null || text.length() == 0) continue;
            int[] folded = foldChars(text);
            int from = 0;
            while (from < folded.length && out.size() < 200) {
                int at = indexOf(folded, needle, from);
                if (at < 0) break;
                Hit h = new Hit();
                h.chapter = c;
                h.offset = at;
                h.snippet = Text.snippet(text, at, needle.length());
                out.add(h);
                from = at + Math.max(1, needle.length());
            }
        }
        return out;
    }

    private static int indexOf(int[] hay, String needle, int from) {
        int m = needle.length();
        for (int i = from; i < hay.length; i++) {
            if (hay[i] < 0) continue;
            if (hay[i] != needle.charAt(0)) continue;
            int j = 1, k = i + 1;
            while (j < m && k < hay.length) {
                int c = hay[k];
                if (c < 0) { k++; continue; }
                if (c != needle.charAt(j)) break;
                j++;
                k++;
            }
            if (j == m) return i;
        }
        return -1;
    }

    private static String fold(String s) {
        String n = Text.norm(s);
        return n;
    }

    /** One entry per character of the text: its folded value, or -1 for a diacritic that
     *  the search should look through without matching. */
    private static int[] foldChars(CharSequence s) {
        int[] out = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            char f = foldChar(c);
            out[i] = f == 0 ? -1 : f;
        }
        return out;
    }

    private static char foldChar(char c) {
        if (c == 0x064B || c == 0x064C || c == 0x064D || c == 0x064E || c == 0x064F
                || c == 0x0650 || c == 0x0651 || c == 0x0652 || c == 0x0653 || c == 0x0654
                || c == 0x0655 || c == 0x0656 || c == 0x0670 || c == 0x0640
                || c == 0x0610 || c == 0x0611 || c == 0x0612 || c == 0x0613 || c == 0x0614
                || c == 0x0615 || c == 0x0616 || c == 0x0617 || c == 0x0618 || c == 0x0619
                || c == 0x061A || c == 0x06D6 || c == 0x06D7 || c == 0x06D8 || c == 0x06D9
                || c == 0x06DA || c == 0x06DB || c == 0x06DC || c == 0x06DF || c == 0x06E0
                || c == 0x06E1 || c == 0x06E2 || c == 0x06E3 || c == 0x06E4 || c == 0x06E7
                || c == 0x06E8 || c == 0x06EA || c == 0x06EB || c == 0x06EC || c == 0x06ED) {
            return 0;
        }
        if (c == 0x0623 || c == 0x0625 || c == 0x0622 || c == 0x0671) return 0x0627;
        if (c == 0x0649) return 0x064A;
        if (c == 0x0629) return 0x0647;
        if (Character.isWhitespace(c)) return ' ';
        return Character.toLowerCase(c);
    }
}
