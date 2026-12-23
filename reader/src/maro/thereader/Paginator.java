package maro.thereader;

import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/**
 * How a reflowable book breaks into pages at one size: which chapter each page belongs to
 * and which line of that chapter it starts at. It is rebuilt whenever the page width, the
 * type size or the margins change, and it never keeps the layouts themselves.
 */
public class Paginator {

    public int pages;
    public int[] pageChapter = new int[0];
    public int[] pageLine = new int[0];
    public int[] chapterFirstPage = new int[0];
    public int[] chapterPages = new int[0];
    public int[] chapterLines = new int[0];

    public int width, height;
    public float sizeSp;
    public int marginPx;

    public static StaticLayout build(CharSequence text, TextPaint paint, int width, float spacing) {
        StaticLayout.Builder b = StaticLayout.Builder
                .obtain(text, 0, text.length(), paint, Math.max(40, width))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, spacing)
                .setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR);
        return b.build();
    }

    /** Lays out every chapter at this geometry and records where the pages fall. */
    public static Paginator run(TextBook book, TextPaint paint, int width, int height,
                                float spacing, float sizeSp, int marginPx) {
        Paginator p = new Paginator();
        p.width = width;
        p.height = height;
        p.sizeSp = sizeSp;
        p.marginPx = marginPx;
        int chapters = book.chapters.size();
        p.chapterFirstPage = new int[chapters];
        p.chapterPages = new int[chapters];
        p.chapterLines = new int[chapters];
        List<int[]> pages = new ArrayList<int[]>(1024);
        int pageH = Math.max(80, height);
        for (int c = 0; c < chapters; c++) {
            TextBook.Chapter ch = book.chapters.get(c);
            StaticLayout sl;
            try {
                sl = build(ch.text == null ? "" : ch.text, paint, width, spacing);
            } catch (Throwable t) {
                p.chapterFirstPage[c] = pages.size();
                p.chapterPages[c] = 0;
                p.chapterLines[c] = 0;
                continue;
            }
            int lines = Math.max(1, sl.getLineCount());
            p.chapterFirstPage[c] = pages.size();
            p.chapterLines[c] = lines;
            int line = 0;
            int guard = 0;
            while (line < lines && guard++ < 200000) {
                float top = sl.getLineTop(line);
                int end = line;
                while (end + 1 < lines && sl.getLineBottom(end + 1) - top <= pageH) end++;
                pages.add(new int[]{c, line});
                line = end + 1;
            }
            p.chapterPages[c] = pages.size() - p.chapterFirstPage[c];
        }
        p.pages = Math.max(1, pages.size());
        p.pageChapter = new int[pages.size()];
        p.pageLine = new int[pages.size()];
        for (int i = 0; i < pages.size(); i++) {
            p.pageChapter[i] = pages.get(i)[0];
            p.pageLine[i] = pages.get(i)[1];
        }
        return p;
    }

    public int chapterOf(int page) {
        if (pages <= 0) return 0;
        int i = Math.max(0, Math.min(pages - 1, page));
        if (pageChapter.length == 0) return 0;
        return pageChapter[i];
    }

    public int firstLine(int page) {
        if (pageChapter.length == 0) return 0;
        return pageLine[Math.max(0, Math.min(pageChapter.length - 1, page))];
    }

    /** Where the page ends: the next page's first line, or the chapter's last line. */
    public int endLine(int page, int lineCount) {
        int i = Math.max(0, Math.min(pageChapter.length - 1, page));
        int chapter = pageChapter[i];
        int next = i + 1;
        if (next < pageChapter.length && pageChapter[next] == chapter) return pageLine[next];
        return lineCount;
    }

    public int firstPageOf(int chapter) {
        if (chapter < 0 || chapter >= chapterFirstPage.length) return 0;
        return chapterFirstPage[chapter];
    }
}
