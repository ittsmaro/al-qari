package maro.thereader;

import android.content.Context;
import android.graphics.Bitmap;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * A reflowable book, already turned into styled text: EPUB, TXT or HTML.
 *
 * Chapters are the unit the reader lays out and the table of contents points at. Nothing
 * here touches the screen; the paginator decides how each chapter breaks into pages.
 */
public class TextBook {

    public static final int MAX_TOTAL_CHARS = 12 * 1024 * 1024;

    public static class Chapter {
        public String name = "";
        public String href = "";        // path inside the container ("" for a plain text file)
        public CharSequence text = "";
        /** Where each id inside the chapter landed, so a table of contents can point at the
         *  exact line and not just at the start of the chapter. */
        public final java.util.Map<String, Integer> anchors = new java.util.HashMap<String, Integer>();
    }

    public static class Toc {
        public String title = "";
        public int chapter = 0;
        public int level = 0;
        public int offset = -1;         // character offset inside the chapter, -1 when unknown
        public int page = 0;            // 0-based, filled once the book is laid out
    }

    public String title = "";
    public String author = "";
    public String lang = "";
    public boolean rtl = true;
    public Bitmap cover;                // may be null
    public final List<Chapter> chapters = new ArrayList<Chapter>();
    public final List<Toc> toc = new ArrayList<Toc>();

    /** Where a link written inside {@code from} points, as a chapter index, or -1. */
    public int chapterForHref(String from, String href) {
        if (href == null) return -1;
        String h = href.trim();
        if (h.length() == 0) return -1;
        if (h.startsWith("#")) {
            for (int i = 0; i < chapters.size(); i++) if (chapters.get(i).href.equals(from)) return i;
            return -1;
        }
        int hash = h.indexOf('#');
        if (hash >= 0) h = h.substring(0, hash);
        if (h.length() == 0) return chapterForHref(from, "#");
        String path = Epub.resolve(Epub.dirOf(from), h);
        for (int i = 0; i < chapters.size(); i++) {
            if (chapters.get(i).href.equalsIgnoreCase(path)) return i;
        }
        String file = path.substring(path.lastIndexOf('/') + 1);
        for (int i = 0; i < chapters.size(); i++) {
            String ch = chapters.get(i).href;
            if (ch.substring(ch.lastIndexOf('/') + 1).equalsIgnoreCase(file)) return i;
        }
        return -1;
    }

    /** The chapter a page belongs to, and the heading that introduces it. */
    public String chapterName(int index) {
        if (index < 0 || index >= chapters.size()) return "";
        return chapters.get(index).name;
    }

    public int chars() {
        int n = 0;
        for (Chapter c : chapters) n += c.text.length();
        return n;
    }

    // ---- loading ----

    /**
     * Reads a whole book. Throws with a sentence the reader can show when the file is
     * broken, empty or too large; never returns a half-built book.
     */
    public static TextBook open(Context c, File file, String format, int targetWidth) throws Exception {
        TextBook b;
        if (Book.EPUB.equals(format)) b = Epub.read(c, file, targetWidth);
        else if (Book.DOCX.equals(format)) b = Docx.read(c, file, targetWidth);
        else if (Book.FB2.equals(format)) b = Fb2.read(c, file, targetWidth);
        else if (Book.MOBI.equals(format) || Book.AZW3.equals(format)) b = Mobi.read(c, file, targetWidth);
        else b = plain(c, file, format, targetWidth);
        if (b.chapters.isEmpty()) throw new Exception(L.t("الملف لا يحتوي نصًا يمكن قراءته."));
        int total = 0;
        for (Chapter ch : b.chapters) {
            if (ch.text == null) ch.text = "";
            total += ch.text.length();
            if (total > MAX_TOTAL_CHARS) throw new Exception(L.t("الكتاب أكبر من أن يُفتح على هذا الجهاز."));
        }
        if (total < 8) throw new Exception(L.t("الملف لا يحتوي نصًا يمكن قراءته."));
        if (b.title == null || b.title.trim().length() == 0) b.title = "";
        return b;
    }

    /** TXT and a single HTML file: one text, split into chapters only where it gets huge. */
    private static TextBook plain(Context c, File file, String format, int targetWidth) throws Exception {
        long size = file.length();
        if (size <= 0) throw new Exception(L.t("الملف فارغ."));
        if (size > 24L * 1024 * 1024) throw new Exception(L.t("الملف أكبر من 24 ميغابايت."));
        String raw = Text.decode(readAll(file, 24 * 1024 * 1024));
        if (raw == null) raw = "";
        TextBook b = new TextBook();
        b.lang = "";
        if (Book.HTML.equals(format)) {
            CharSequence sp = Epub.html(c, raw, null, "", targetWidth, 2000);
            addChapter(b, "", "", sp);
            b.title = Epub.htmlTitle(raw);
        } else {
            b.chapters.addAll(splitPlain(raw));
            b.title = "";
        }
        b.rtl = Text.looksRtl(b.chapters.get(0).text);
        return b;
    }

    /** The chapter and the offset inside it where an id lives, or null. */
    public int[] anchor(String href, String fragment) {
        if (fragment == null || fragment.length() == 0) return null;
        for (int i = 0; i < chapters.size(); i++) {
            Chapter c = chapters.get(i);
            if (href != null && href.length() > 0 && !c.href.equalsIgnoreCase(href)) continue;
            Integer off = c.anchors.get(fragment);
            if (off != null) return new int[]{i, off.intValue()};
        }
        return null;
    }

    /** Adds a chapter, cutting very long documents into pieces the layout can handle. */
    static int addChapter(TextBook b, String name, String href, CharSequence text) {
        return addChapter(b, name, href, text, null);
    }

    static int addChapter(TextBook b, String name, String href, CharSequence text,
                          java.util.Map<String, Integer> anchors) {
        if (text == null) return 0;
        int added = 0;
        int start = 0;
        int n = text.length();
        while (start < n) {
            int end = Math.min(n, start + MAX_CHAPTER_CHARS);
            if (end < n) {
                int cut = end;
                for (int i = end; i > start + MAX_CHAPTER_CHARS / 2; i--) {
                    char c = text.charAt(i - 1);
                    if (c == '\n') { cut = i; break; }
                }
                end = cut;
            }
            if (end <= start) end = Math.min(n, start + MAX_CHAPTER_CHARS);
            CharSequence part = text.subSequence(start, end);
            if (part.toString().trim().length() > 0) {
                Chapter ch = chapter(added == 0 ? name : "", href, part);
                if (anchors != null) {
                    for (java.util.Map.Entry<String, Integer> e : anchors.entrySet()) {
                        int off = e.getValue() == null ? -1 : e.getValue().intValue();
                        if (off >= start && off < end) ch.anchors.put(e.getKey(), off - start);
                    }
                }
                b.chapters.add(ch);
                added++;
            }
            start = end;
        }
        return added;
    }

    private static final int MAX_CHAPTER_CHARS = 60000;

    private static Chapter chapter(String name, String href, CharSequence text) {
        Chapter ch = new Chapter();
        ch.name = name;
        ch.href = href;
        ch.text = text;
        return ch;
    }

    /** Plain text becomes paragraphs, and very long files become several chapters so the
     *  layout never has to hold one enormous block. */
    static List<Chapter> splitPlain(String raw) {
        List<Chapter> out = new ArrayList<Chapter>();
        String s = raw.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = s.split("\n", -1);
        StringBuilder part = new StringBuilder();
        int n = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            part.append(line);
            if (line.length() == 0) part.append('\n');
            else part.append("\n\n");
            if (part.length() > 30000 && (line.length() == 0 || i == lines.length - 1)) {
                out.add(chapter("", "", clean(part.toString())));
                part.setLength(0);
                n++;
            }
        }
        if (part.length() > 0) out.add(chapter("", "", clean(part.toString())));
        return out;
    }

    /** Collapses runs of blank lines, so a text file does not leave half-empty pages. */
    private static String clean(String s) {
        StringBuilder b = new StringBuilder(s.length());
        int newlines = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\n') {
                newlines++;
                if (newlines <= 2) b.append(ch);
            } else {
                newlines = 0;
                b.append(ch);
            }
        }
        return b.toString().trim();
    }

    static byte[] readAll(File f, int max) throws Exception {
        InputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream((int) Math.min(max, Math.max(1024, f.length())));
            byte[] buf = new byte[16384];
            int n;
            int total = 0;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > max) throw new Exception(L.t("الملف أكبر من الحد المسموح."));
                bo.write(buf, 0, n);
            }
            return bo.toByteArray();
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
    }
}
