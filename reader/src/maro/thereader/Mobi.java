package maro.thereader;

import android.content.Context;

import java.io.File;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * MOBI and AZW3: the Palm database container, the PalmDOC text records, and the few fields
 * of the MOBI header that say how the text is packed and what the book is called.
 *
 * <p>An AZW3 file is really two books in one: an old MOBI copy, then a newer KF8 copy after
 * it. The newer one is read when it can be, and the old one is the fallback.
 */
public class Mobi {

    private static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final int MAX_TEXT = 20 * 1024 * 1024;

    public static TextBook read(Context c, File f, int targetWidth) throws Exception {
        byte[] d = TextBook.readAll(f, MAX_BYTES);
        if (d.length < 240) throw new Exception(L.t("الملف تالف أو غير مدعوم."));
        if (!"BOOK".equals(str(d, 60, 4)) && !"TEXt".equals(str(d, 60, 4)))
            throw new Exception(L.t("هذا ليس ملف MOBI."));
        int n = u16(d, 76);
        if (n < 2 || n > 60000) throw new Exception(L.t("الملف تالف أو غير مدعوم."));
        int[] off = new int[n + 1];
        for (int i = 0; i < n; i++) {
            long v = u32(d, 78 + i * 8);
            if (v <= 0 || v >= d.length) throw new Exception(L.t("الملف تالف أو غير مدعوم."));
            off[i] = (int) v;
        }
        off[n] = d.length;

        String text = null, title = "", author = "";
        Exception first = null;
        int kf8 = kf8Start(d, off);
        if (kf8 > 0) {
            try {
                String[] r = part(d, off, kf8);
                text = r[0]; title = r[1]; author = r[2];
            } catch (Exception e) {
                first = e;
            }
        }
        if (text == null || text.trim().length() == 0) {
            try {
                String[] r = part(d, off, 0);
                text = r[0]; title = r[1]; author = r[2];
            } catch (Exception e) {
                throw first != null ? first : e;
            }
        }
        if (text == null || text.trim().length() == 0)
            throw new Exception(L.t("الملف لا يحتوي نصًا يمكن قراءته."));

        TextBook b = new TextBook();
        b.title = title == null ? "" : title.trim();
        b.author = author == null ? "" : author.trim();
        b.lang = "";

        List<String> parts = split(text);
        for (int i = 0; i < parts.size(); i++) {
            String chunk = tidy(parts.get(i));
            String name = heading(chunk, i + 1, Text.looksRtl(chunk));
            CharSequence sp = tidyLines(Epub.convert(chunk, null));
            if (sp == null || sp.toString().trim().length() == 0) continue;
            int index = b.chapters.size();
            TextBook.addChapter(b, name, "", sp);
            if (name.length() > 0) {
                TextBook.Toc t = new TextBook.Toc();
                t.title = name;
                t.chapter = index;
                t.level = 0;
                b.toc.add(t);
            }
        }
        if (b.chapters.isEmpty()) throw new Exception(L.t("الملف لا يحتوي نصًا يمكن قراءته."));
        b.rtl = Text.looksRtl(b.chapters.get(0).text);
        numberChapters(b);
        return b;
    }

    /** Chapter labels come out of the file in every style there is (Chapter I, CHAPTER 7, 12).
     *  They are numbered again in the order they appear, so one contents list reads the same way
     *  all the way down. Anything that is not a chapter keeps its own name. */
    private static void numberChapters(TextBook b) {
        boolean rtl = b.rtl;
        int n = 0;
        for (TextBook.Toc t : b.toc) {
            if (!isChapter(t.title)) continue;
            n++;
            String name = (rtl ? "الفصل " : "Chapter ") + n;
            t.title = name;
            if (t.chapter >= 0 && t.chapter < b.chapters.size()) b.chapters.get(t.chapter).name = name;
        }
    }

    private static final java.util.regex.Pattern CHAPTER_LABEL = java.util.regex.Pattern.compile(
            "(?i)^\\s*(chapter|chap\\.?|book|part|فصل|الفصل|باب|الباب)(?=\\s|\\d|[.:،-]|$)");

    private static boolean isChapter(String s) {
        return s != null && CHAPTER_LABEL.matcher(s).find();
    }

    /** Where the newer KF8 copy starts, or -1 when this is a plain MOBI. */
    private static int kf8Start(byte[] d, int[] off) {
        try {
            int r = off[0];
            if (!"MOBI".equals(str(d, r + 16, 4))) return -1;
            long hlen = u32(d, r + 16 + 4);
            int ex = (int) (r + 16 + hlen);
            if (ex + 12 > d.length || !"EXTH".equals(str(d, ex, 4))) return -1;
            long count = u32(d, ex + 8);
            int p = ex + 12;
            for (int i = 0; i < count && p + 8 <= d.length; i++) {
                long type = u32(d, p), len = u32(d, p + 4);
                if (len < 8 || p + len > d.length) break;
                if (type == 121) {
                    int at = (int) u32(d, p + 8);
                    if (at > 0 && at < off.length - 2) return at;
                    return -1;
                }
                p += (int) len;
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    /** One book inside the file, starting at a record that holds its PalmDOC header. */
    private static String[] part(byte[] d, int[] off, int start) throws Exception {
        int r = off[start];
        if (r + 16 > d.length) throw new Exception(L.t("الملف تالف أو غير مدعوم."));
        int compression = u16(d, r);
        long textLen = u32(d, r + 4);
        int recCount = u16(d, r + 8);
        int encryption = u16(d, r + 12);
        if (encryption != 0)
            throw new Exception(L.t("هذا الكتاب محمي بحقوق رقمية، ولا يمكن فتحه هنا."));
        if (compression == 17480)
            throw new Exception(L.t("هذا الملف مضغوط بطريقة لا يدعمها التطبيق."));
        if (compression != 1 && compression != 2)
            throw new Exception(L.t("طريقة ضغط هذا الملف غير معروفة."));
        if (recCount <= 0 || start + recCount >= off.length)
            throw new Exception(L.t("الملف تالف أو غير مدعوم."));

        int encoding = 1252;
        String title = "", author = "";
        if ("MOBI".equals(str(d, r + 16, 4))) {
            int mh = r + 16;
            long hlen = u32(d, mh + 4);
            long cp = u32(d, mh + 12);
            if (cp > 0) encoding = (int) cp;
            long no = u32(d, mh + 68), nl = u32(d, mh + 72);
            if (nl > 0 && nl < 1024 && no > 0 && r + no + nl <= d.length)
                title = decode(d, (int) (r + no), (int) nl, encoding).trim();
            int ex = (int) (mh + hlen);
            if (ex > 0 && ex + 12 <= d.length && "EXTH".equals(str(d, ex, 4))) {
                long count = u32(d, ex + 8);
                int p = ex + 12;
                for (int i = 0; i < count && p + 8 <= d.length; i++) {
                    long type = u32(d, p), len = u32(d, p + 4);
                    if (len < 8 || p + len > d.length) break;
                    int vs = p + 8, vl = (int) len - 8;
                    if (type == 503 && vl > 0 && vl < 1024) title = decode(d, vs, vl, encoding).trim();
                    else if (type == 100 && vl > 0 && vl < 1024) author = decode(d, vs, vl, encoding).trim();
                    p += (int) len;
                }
            }
        }

        Buf out = new Buf();
        for (int i = start + 1; i <= start + recCount && i < off.length - 1; i++) {
            int a = off[i], z = off[i + 1];
            if (a >= z || z > d.length) continue;
            if (compression == 1) out.add(d, a, z - a);
            else palmdoc(d, a, z, out);
            if (out.n > MAX_TEXT) break;
        }
        byte[] raw = out.bytes();
        int len = raw.length;
        if (textLen > 0 && textLen < len) len = (int) textLen;
        return new String[]{decode(raw, 0, len, encoding), title, author};
    }

    /** PalmDOC LZ77: literal runs, single bytes, a space before a capital, and back-references. */
    private static void palmdoc(byte[] d, int from, int to, Buf out) {
        int p = from;
        while (p < to) {
            int c = d[p++] & 0xff;
            if (c >= 1 && c <= 8) {
                int k = Math.min(c, to - p);
                out.add(d, p, k);
                p += k;
            } else if (c < 0x80) {
                out.add(c);
            } else if (c >= 0xc0) {
                out.add(' ');
                out.add(c ^ 0x80);
            } else {
                if (p >= to) break;
                int c2 = ((c << 8) | (d[p++] & 0xff)) & 0x3fff;
                out.copy(c2 >> 3, (c2 & 7) + 3);
            }
        }
    }

    /** A byte array that grows, so back-references can reach what was just written. */
    private static final class Buf {
        byte[] a = new byte[1 << 16];
        int n = 0;

        void ensure(int extra) {
            if (n + extra <= a.length) return;
            int cap = a.length;
            while (cap < n + extra) cap <<= 1;
            a = java.util.Arrays.copyOf(a, cap);
        }

        void add(int b) { ensure(1); a[n++] = (byte) b; }

        void add(byte[] s, int off, int len) {
            ensure(len);
            System.arraycopy(s, off, a, n, len);
            n += len;
        }

        void copy(int dist, int len) {
            if (dist <= 0 || dist > n) return;
            ensure(len);
            for (int i = 0; i < len; i++) { a[n] = a[n - dist]; n++; }
        }

        byte[] bytes() { return java.util.Arrays.copyOf(a, n); }
    }

    // ---- text ----

    /** Drops the pieces that would otherwise print as text. */
    private static String tidy(String s) {
        String out = Epub.stripHead(s);
        out = out.replaceAll("(?s)<\\?.*?\\?>", " ");
        out = out.replaceAll("(?i)<mbp:[^>]*>", " ");
        out = out.replaceAll("(?i)<img[^>]*>", " ");
        out = out.replaceAll("(?i)<(/?)(body|html)[^>]*>", " ");
        return out;
    }

    /** Chapters, cut where the book itself breaks the page or starts a heading. */
    private static List<String> split(String body) {
        String low = body.toLowerCase(Locale.ROOT);
        List<Integer> cuts = new ArrayList<Integer>();
        cuts(low, "<mbp:pagebreak", cuts);
        if (cuts.size() < 2) { cuts.clear(); cuts(low, "<h2", cuts); }
        if (cuts.size() < 2) { cuts.clear(); cuts(low, "<h1", cuts); }
        if (cuts.size() < 2) { cuts.clear(); cuts(low, "<h3", cuts); }

        List<String> out = new ArrayList<String>();
        if (cuts.isEmpty()) {
            out.add(body);
            return out;
        }
        int first = cuts.get(0);
        if (first > 400) out.add(body.substring(0, first));
        for (int i = 0; i < cuts.size(); i++) {
            int a = cuts.get(i);
            int z = i + 1 < cuts.size() ? cuts.get(i + 1) : body.length();
            if (z - a > 0) out.add(body.substring(a, z));
        }
        return out;
    }

    private static void cuts(String low, String mark, List<Integer> out) {
        int i = 0;
        while (true) {
            int at = low.indexOf(mark, i);
            if (at < 0) return;
            out.add(at);
            i = at + mark.length();
            if (out.size() > 1200) return;
        }
    }

    /** The first heading in a chapter, as plain text. */
    private static String heading(String chunk, int ordinal, boolean rtl) {
        String low = chunk.toLowerCase(Locale.ROOT);
        for (String tag : new String[]{"h1", "h2", "h3", "h4"}) {
            int at = low.indexOf("<" + tag);
            if (at < 0) continue;
            int gt = chunk.indexOf('>', at);
            if (gt < 0) continue;
            int end = low.indexOf("</" + tag, gt);
            if (end < 0 || end - gt > 600) continue;
            String inner = chunk.substring(gt + 1, end).replaceAll("<[^>]*>", " ");
            inner = unescape(inner).replaceAll("\\s+", " ").trim();
            inner = cleanLabel(inner);
            if (isLabel(inner)) return inner;
        }
        // A MOBI often opens a chapter with a short bold line instead of a heading tag.
        int p = low.indexOf("<p");
        if (p >= 0 && p < 400) {
            int gt = chunk.indexOf('>', p);
            int end = gt < 0 ? -1 : low.indexOf("</p>", gt);
            if (gt > 0 && end > gt && end - gt < 400) {
                String inner = unescape(chunk.substring(gt + 1, end).replaceAll("<[^>]*>", " "))
                        .replaceAll("\\s+", " ").trim();
                inner = inner.replaceAll("^[\\p{Punct}\\s،؛؟…«»]+", "");
                // a heading is a label, not a sentence from the text
                if (isLabel(inner)) return inner;
            }
        }
        return (rtl ? "الفصل " : "Chapter ") + ordinal;
    }

    /** Drops the paragraphs that hold nothing but a full stop left behind by a removed link. */
    private static CharSequence tidyLines(CharSequence in) {
        if (in == null) return "";
        String all = in.toString();
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(in);
        int i = 0;
        while (i < b.length()) {
            int nl = all.indexOf('\n', i);
            int end = nl < 0 ? all.length() : nl;
            String line = all.substring(i, end).trim();
            boolean empty = line.length() == 0;
            boolean stray = !empty && line.length() <= 3 && line.replaceAll("[\\p{Punct}\\s،؛؟…«»\"']", "").length() == 0;
            if ((empty || stray) && nl >= 0) {
                b.delete(i, Math.min(b.length(), nl + 1));
                all = all.substring(0, i) + all.substring(Math.min(all.length(), nl + 1));
            } else {
                i = end + 1;
            }
        }
        return b;
    }

    /** A heading is a short label: no sentence, no punctuation at either end. */
    private static boolean isLabel(String s) {
        return s.length() > 0 && s.length() <= 45 && s.indexOf(". ") < 0 && !s.endsWith(".");
    }

    private static String cleanLabel(String s) {
        String t = s.replaceAll("^[\\p{Punct}\\s،؛؟…«»]+", "").replaceAll("[\\p{Punct}\\s،؛؟…«»]+$", "");
        return t.replaceAll("\\s+", " ").trim();
    }

    private static String unescape(String s) {
        return s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&apos;", "'").replace("&mdash;", "—").replace("&ndash;", "–");
    }

    // ---- bytes ----

    private static String decode(byte[] d, int off, int len, int enc) {
        if (off < 0) off = 0;
        if (len < 0 || off + len > d.length) len = Math.max(0, d.length - off);
        String cs = enc == 1252 ? "windows-1252" : (enc == 65002 ? "UTF-16BE" : "UTF-8");
        try {
            return new String(d, off, len, Charset.forName(cs));
        } catch (Throwable t) {
            return new String(d, off, len, Charset.forName("UTF-8"));
        }
    }

    private static String str(byte[] d, int off, int len) {
        if (off < 0 || off + len > d.length) return "";
        try { return new String(d, off, len, "ISO-8859-1"); } catch (Throwable t) { return ""; }
    }

    private static int u16(byte[] d, int off) {
        if (off < 0 || off + 2 > d.length) return 0;
        return ((d[off] & 0xff) << 8) | (d[off + 1] & 0xff);
    }

    private static long u32(byte[] d, int off) {
        if (off < 0 || off + 4 > d.length) return 0;
        return ((long) (d[off] & 0xff) << 24) | ((d[off + 1] & 0xff) << 16)
                | ((d[off + 2] & 0xff) << 8) | (d[off + 3] & 0xff);
    }
}
