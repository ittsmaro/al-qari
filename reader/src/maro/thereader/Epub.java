package maro.thereader;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.Html;
import android.text.Spannable;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.Base64;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * EPUB 2 and 3: the container, the package document, the spine, the table of contents
 * (nav or ncx) and each XHTML document turned into styled text with its images inline.
 *
 * Everything is read through {@link ZipFile} with a byte cap per entry, so a corrupt or
 * hostile archive fails with a sentence instead of exhausting the device.
 */
public class Epub {

    static final int MAX_ENTRY = 6 * 1024 * 1024;        // one XHTML document or image
    static final int MAX_OPF = 2 * 1024 * 1024;
    static final int MAX_CHAPTERS = 1500;

    // ---------------------------------------------------------------- public

    /** The whole book, ready to lay out. */
    public static TextBook read(Context c, File f, int targetWidth) throws Exception {
        ZipFile zip = null;
        try {
            zip = new ZipFile(f);
            Opf opf = packageOf(zip);
            TextBook b = new TextBook();
            b.title = opf.title;
            b.author = opf.author;
            b.lang = opf.lang;
            b.rtl = direction(opf, null);

            Map<String, Bitmap> images = new HashMap<String, Bitmap>();
            long[] imageBudget = {24L * 1024 * 1024};
            int maxImgH = 1200;
            int n = 0;
            for (String idref : opf.spine) {
                if (n >= MAX_CHAPTERS) break;
                String href = opf.hrefOf(idref);
                if (href == null) continue;
                String media = opf.mediaOf(idref);
                if (media != null && !isHtml(media, href)) continue;
                String path = resolve(opf.base, href);
                byte[] raw = entry(zip, path, MAX_ENTRY);
                if (raw == null) continue;
                String src = Text.decode(raw);
                if (src.trim().length() == 0) continue;
                Map<String, Integer> anchors = new HashMap<String, Integer>();
                CharSequence body = html(c, src, zip, path, targetWidth, maxImgH, images, imageBudget, anchors);
                if (body.length() == 0) continue;
                n += TextBook.addChapter(b, "", path, body, anchors);
            }
            if (b.chapters.isEmpty()) throw new Exception(L.t("لا يحتوي الكتاب على نص يمكن قراءته."));

            // table of contents: EPUB 3 nav first, then the older ncx
            try {
                if (opf.navHref != null) {
                    byte[] raw = entry(zip, resolve(opf.base, opf.navHref), MAX_ENTRY);
                    if (raw != null) nav(Text.decode(raw), opf.base, b);
                }
                if (b.toc.isEmpty() && opf.ncxHref != null) {
                    byte[] raw = entry(zip, resolve(opf.base, opf.ncxHref), MAX_ENTRY);
                    if (raw != null) ncx(Text.decode(raw), opf.base, b);
                }
            } catch (Throwable ignored) {}

            for (TextBook.Toc t : b.toc) {
                TextBook.Chapter ch = b.chapters.get(t.chapter);
                if (ch.name.length() == 0) ch.name = t.title;
            }
            if (opf.coverHref != null) {
                byte[] raw = entry(zip, resolve(opf.base, opf.coverHref), MAX_ENTRY);
                if (raw != null) b.cover = decode(raw, 700, 1100);
            }
            if ((opf.ppd == null || opf.ppd.length() == 0) && opf.lang.trim().length() == 0
                    && !b.chapters.isEmpty()) {
                b.rtl = Text.looksRtl(b.chapters.get(0).text);
            }
            if (b.title.trim().length() == 0 && b.toc.size() > 0) b.title = b.toc.get(0).title;
            if (b.title.trim().length() == 0) b.title = "";
            return b;
        } finally {
            try { if (zip != null) zip.close(); } catch (Throwable ignored) {}
        }
    }

    /** Just the title, the author, the language and the cover: enough for the library. */
    public static TextBook meta(Context c, File f) throws Exception {
        ZipFile zip = null;
        try {
            zip = new ZipFile(f);
            Opf opf = packageOf(zip);
            TextBook b = new TextBook();
            b.title = opf.title;
            b.author = opf.author;
            b.lang = opf.lang;
            b.rtl = direction(opf, null);
            if (opf.coverHref != null) {
                byte[] raw = entry(zip, resolve(opf.base, opf.coverHref), MAX_ENTRY);
                if (raw != null) b.cover = decode(raw, 700, 1100);
            }
            return b;
        } finally {
            try { if (zip != null) zip.close(); } catch (Throwable ignored) {}
        }
    }

    /** Which way the book runs: what it declares, then its language, then its own text. */
    static boolean direction(Opf opf, CharSequence sample) {
        if (opf.ppd != null && opf.ppd.length() > 0) {
            if ("rtl".equalsIgnoreCase(opf.ppd)) return true;
            if ("ltr".equalsIgnoreCase(opf.ppd)) return false;
        }
        if (opf.lang != null && opf.lang.trim().length() > 0) return Text.rtlLang(opf.lang);
        if (sample != null && sample.length() > 0) return Text.looksRtl(sample);
        return true;
    }

    // ---------------------------------------------------------------- package

    static class Opf {
        String title = "", author = "", lang = "", ppd = "";
        String base = "";
        String ncxHref, navHref, coverHref;
        final List<String> spine = new ArrayList<String>();
        final Map<String, String[]> items = new HashMap<String, String[]>(); // id -> {href, media, props}

        String hrefOf(String idref) {
            String[] it = items.get(idref);
            return it == null ? null : it[0];
        }

        String mediaOf(String idref) {
            String[] it = items.get(idref);
            return it == null ? null : it[1];
        }
    }

    private static Opf packageOf(ZipFile zip) throws Exception {
        byte[] cont = entry(zip, "META-INF/container.xml", 256 * 1024);
        String opfPath = null;
        if (cont != null) {
            try {
                XmlPullParser p = parser(Text.decode(cont));
                int e = p.getEventType();
                while (e != XmlPullParser.END_DOCUMENT) {
                    if (e == XmlPullParser.START_TAG && "rootfile".equals(local(p.getName()))) {
                        String full = attr(p, "full-path");
                        if (full != null && full.length() > 0) { opfPath = full; break; }
                    }
                    e = p.next();
                }
            } catch (Throwable ignored) {}
        }
        if (opfPath == null) {
            // a few files ship without a container; take the first package document found
            java.util.Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                String name = en.nextElement().getName();
                if (name.toLowerCase(Locale.ROOT).endsWith(".opf")) { opfPath = name; break; }
            }
        }
        if (opfPath == null) throw new Exception(L.t("الملف ليس كتاب EPUB صالحًا."));
        byte[] raw = entry(zip, opfPath, MAX_OPF);
        if (raw == null) throw new Exception(L.t("الملف ليس كتاب EPUB صالحًا."));
        Opf o = new Opf();
        o.base = dirOf(opfPath);
        parseOpf(Text.decode(raw), o);
        if (o.spine.isEmpty()) throw new Exception(L.t("الكتاب لا يحتوي صفحات نصية."));
        return o;
    }

    private static void parseOpf(String xml, Opf o) throws Exception {
        XmlPullParser p = parser(xml);
        String coverId = null;
        String navId = null;
        String tocId = null;
        int e = p.getEventType();
        boolean inMeta = false;
        while (e != XmlPullParser.END_DOCUMENT) {
            if (e == XmlPullParser.START_TAG) {
                String name = local(p.getName());
                if ("metadata".equals(name)) inMeta = true;
                else if ("title".equals(name) && o.title.length() == 0) o.title = readText(p).trim();
                else if ("creator".equals(name) && o.author.length() == 0) o.author = readText(p).trim();
                else if ("language".equals(name) && o.lang.length() == 0) o.lang = readText(p).trim();
                else if ("meta".equals(name)) {
                    String n = attr(p, "name"), v = attr(p, "content");
                    String prop = attr(p, "property");
                    if (n != null && v != null) {
                        if ("cover".equalsIgnoreCase(n)) coverId = v;
                    }
                    if (prop != null && v != null
                            && prop.toLowerCase(Locale.ROOT).contains("page-progression-direction")) {
                        o.ppd = v.trim();
                    }
                } else if ("item".equals(name)) {
                    String id = attr(p, "id");
                    String href = attr(p, "href");
                    String media = attr(p, "media-type");
                    String props = attr(p, "properties");
                    if (id != null && href != null) {
                        o.items.put(id, new String[]{href, media == null ? "" : media, props == null ? "" : props});
                        if (props != null) {
                            String pl = props.toLowerCase(Locale.ROOT);
                            if (pl.contains("nav")) navId = id;
                            if (pl.contains("cover-image") && coverId == null) coverId = id;
                        }
                    }
                } else if ("spine".equals(name)) {
                    tocId = attr(p, "toc");
                    String dir = attr(p, "page-progression-direction");
                    if (dir != null && dir.trim().length() > 0) o.ppd = dir.trim();
                } else if ("itemref".equals(name)) {
                    String idref = attr(p, "idref");
                    String linear = attr(p, "linear");
                    if (idref != null && (linear == null || !"no".equalsIgnoreCase(linear))) o.spine.add(idref);
                }
            } else if (e == XmlPullParser.END_TAG) {
                if ("metadata".equals(local(p.getName()))) inMeta = false;
            }
            e = p.next();
        }
        if (navId != null) o.navHref = o.hrefOf(navId);
        if (tocId != null) o.ncxHref = o.hrefOf(tocId);
        if (o.ncxHref == null) {
            for (Map.Entry<String, String[]> en : o.items.entrySet()) {
                String media = en.getValue()[1];
                String href = en.getValue()[0];
                if ((media != null && media.contains("dtbncx")) || href.toLowerCase(Locale.ROOT).endsWith(".ncx")) {
                    o.ncxHref = href;
                    break;
                }
            }
        }
        if (coverId != null) o.coverHref = o.hrefOf(coverId);
    }

    // ---------------------------------------------------------------- toc

    private static void nav(String xhtml, String base, TextBook book) throws Exception {
        XmlPullParser p = parser(xhtml);
        boolean inToc = false;
        int ol = 0;
        int e = p.getEventType();
        while (e != XmlPullParser.END_DOCUMENT) {
            if (e == XmlPullParser.START_TAG) {
                String name = local(p.getName());
                if ("nav".equals(name)) {
                    String type = attr(p, "type");
                    inToc = type != null && type.toLowerCase(Locale.ROOT).contains("toc");
                } else if (inToc && "ol".equals(name)) {
                    ol++;
                } else if (inToc && ("a".equals(name) || "span".equals(name))) {
                    String href = attr(p, "href");
                    String text = readText(p).trim();
                    if (href != null && text.length() > 0) addToc(book, base, href, text, Math.max(0, ol - 1));
                }
            } else if (e == XmlPullParser.END_TAG) {
                String name = local(p.getName());
                if ("ol".equals(name) && inToc) ol = Math.max(0, ol - 1);
                else if ("nav".equals(name)) inToc = false;
            }
            e = p.next();
        }
    }

    private static void ncx(String xml, String base, TextBook book) throws Exception {
        XmlPullParser p = parser(xml);
        java.util.ArrayList<String[]> stack = new java.util.ArrayList<String[]>(); // {title, src}
        boolean inLabel = false;
        int e = p.getEventType();
        while (e != XmlPullParser.END_DOCUMENT) {
            if (e == XmlPullParser.START_TAG) {
                String name = local(p.getName());
                if ("navpoint".equals(name)) {
                    stack.add(new String[2]);
                } else if ("navlabel".equals(name)) inLabel = true;
                else if ("text".equals(name) && inLabel) {
                    String t = readText(p).trim();
                    if (!stack.isEmpty() && stack.get(stack.size() - 1)[0] == null) {
                        stack.get(stack.size() - 1)[0] = t;
                    }
                } else if ("content".equals(name)) {
                    String src = attr(p, "src");
                    if (src != null && !stack.isEmpty() && stack.get(stack.size() - 1)[1] == null) {
                        stack.get(stack.size() - 1)[1] = src;
                    }
                }
            } else if (e == XmlPullParser.END_TAG) {
                String name = local(p.getName());
                if ("navlabel".equals(name)) inLabel = false;
                else if ("navpoint".equals(name) && !stack.isEmpty()) {
                    String[] node = stack.remove(stack.size() - 1);
                    if (node[0] != null && node[1] != null) {
                        addToc(book, base, node[1], node[0], Math.min(2, stack.size()));
                    }
                }
            }
            e = p.next();
        }
    }

    private static void addToc(TextBook book, String base, String href, String title, int level) {
        String fragment = null;
        int hash = href == null ? -1 : href.indexOf('#');
        if (hash >= 0) {
            fragment = urlDecode(href.substring(hash + 1)).trim();
            href = href.substring(0, hash);
        }
        String path = resolve(base, href);
        int chapter = -1;
        for (int i = 0; i < book.chapters.size(); i++) {
            if (book.chapters.get(i).href.equalsIgnoreCase(path)) { chapter = i; break; }
        }
        if (chapter < 0) return;
        int offset = -1;
        if (fragment != null && fragment.length() > 0) {
            int[] at = book.anchor(path, fragment);
            if (at != null) {
                chapter = at[0];
                offset = at[1];
            }
        }
        // without a fragment, one entry per chapter: they would all open the same page
        if (offset < 0) {
            for (TextBook.Toc t : book.toc) if (t.chapter == chapter && t.offset < 0) return;
        }
        TextBook.Toc t = new TextBook.Toc();
        t.title = title;
        t.chapter = chapter;
        t.offset = offset;
        t.level = Math.min(2, level);
        book.toc.add(t);
    }

    // ---------------------------------------------------------------- html

    /** A single XHTML document as styled text, images included. */
    static CharSequence html(Context c, String src, ZipFile zip, String path, int targetWidth, int maxImgH) {
        return html(c, src, zip, path, targetWidth, maxImgH, null);
    }

    static CharSequence html(Context c, String src, ZipFile zip, String path, int targetWidth, int maxImgH,
                        Map<String, Bitmap> cache) {
        return html(c, src, zip, path, targetWidth, maxImgH, cache, null);
    }

    static CharSequence html(Context c, String src, ZipFile zip, String path, int targetWidth, int maxImgH,
                        Map<String, Bitmap> cache, long[] imageBudget) {
        return html(c, src, zip, path, targetWidth, maxImgH, cache, imageBudget, null);
    }

    /** A character no book contains, put in front of every id so its position can be found
     *  again in the converted text. It draws as nothing. */
    private static final char MARK = '\uFEFF';

    static CharSequence html(Context c, String src, ZipFile zip, String path, int targetWidth, int maxImgH,
                        Map<String, Bitmap> cache, long[] imageBudget, Map<String, Integer> anchors) {
        if (src == null) return "";
        String body = stripHead(src);
        java.util.List<String> ids = null;
        if (anchors != null) {
            ids = new java.util.ArrayList<String>();
            body = markAnchors(body, ids);
        }
        try {
            Html.ImageGetter getter = new ZipImages(c, zip, path, targetWidth, maxImgH, cache, imageBudget);
            return collect(convert(body, getter), ids, anchors);
        } catch (Throwable t) {
            return collect(convert(body, null), ids, anchors);
        }
    }

    /** The one conversion every format shares: HTML in, styled text out. */
    static CharSequence convert(String body, Html.ImageGetter getter) {
        try {
            CharSequence out = Html.fromHtml(body, Html.FROM_HTML_MODE_LEGACY, getter, new Headings());
            return out == null ? "" : out;
        } catch (Throwable t) {
            try {
                CharSequence out = Html.fromHtml(body, Html.FROM_HTML_MODE_LEGACY, null, null);
                return out == null ? "" : out;
            } catch (Throwable t2) {
                return body;
            }
        }
    }

    /** Reads back the marks, in document order, and records where each id landed. */
    private static CharSequence collect(CharSequence out, java.util.List<String> ids,
                                        Map<String, Integer> anchors) {
        if (out == null) return "";
        if (ids == null || ids.isEmpty()) return out;
        int k = 0;
        for (int i = 0; i < out.length() && k < ids.size(); i++) {
            if (out.charAt(i) == MARK) {
                if (anchors != null) anchors.put(ids.get(k), i);
                k++;
            }
        }
        return out;
    }

    private static final java.util.regex.Pattern ID_ATTR = java.util.regex.Pattern
            .compile("(?i)\\bid\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");

    /** Puts a mark in front of every tag that carries an id, remembering the id's order. */
    static String markAnchors(String html, java.util.List<String> ids) {
        StringBuilder out = new StringBuilder(html.length() + 32);
        int i = 0;
        int n = html.length();
        while (i < n) {
            int lt = html.indexOf('<', i);
            if (lt < 0) { out.append(html, i, n); break; }
            out.append(html, i, lt);
            int gt = html.indexOf('>', lt);
            if (gt < 0 || gt - lt > 3000) { out.append(html, lt, n); break; }
            String tag = html.substring(lt, gt + 1);
            String id = idOf(tag);
            if (id != null && id.length() > 0 && id.length() < 200) {
                out.append(MARK);
                ids.add(id);
            }
            out.append(tag);
            i = gt + 1;
        }
        return out.toString();
    }

    private static String idOf(String tag) {
        try {
            java.util.regex.Matcher m = ID_ATTR.matcher(tag);
            if (!m.find()) return null;
            String v = m.group(1) != null ? m.group(1) : m.group(2);
            return v == null ? null : v.trim();
        } catch (Throwable t) {
            return null;
        }
    }

    /** Removes everything that would otherwise print as text: the head, styles, scripts. */
    static String stripHead(String s) {
        String out = s;
        try {
            out = out.replaceAll("(?is)<\\?xml[^>]*>", " ");
            out = out.replaceAll("(?is)<!DOCTYPE[^>]*>", " ");
            out = out.replaceAll("(?is)<!--.*?-->", " ");
            out = out.replaceAll("(?is)<head\\b.*?</head>", " ");
            out = out.replaceAll("(?is)<style\\b.*?</style>", " ");
            out = out.replaceAll("(?is)<script\\b.*?</script>", " ");
            out = out.replaceAll("(?is)<title\\b.*?</title>", " ");
        } catch (Throwable ignored) {}
        return out;
    }

    /** The document's own <title>, used when a single HTML file is imported. */
    static String htmlTitle(String raw) {
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("(?is)<title[^>]*>(.*?)</title>").matcher(raw);
            if (m.find()) return android.text.Html.fromHtml(m.group(1)).toString().trim();
        } catch (Throwable ignored) {}
        return "";
    }

    /** h1..h3 get bigger and bolder than the body text around them. */
    private static class Headings implements Html.TagHandler {
        static class Mark {
            float scale;
            Mark(float s) { scale = s; }
        }

        public void handleTag(boolean opening, String tag, Editable out, org.xml.sax.XMLReader xml) {
            float scale = 0f;
            String t = tag == null ? "" : tag.toLowerCase(Locale.ROOT);
            if ("h1".equals(t)) scale = 1.55f;
            else if ("h2".equals(t)) scale = 1.32f;
            else if ("h3".equals(t)) scale = 1.16f;
            else if ("h4".equals(t)) scale = 1.08f;
            if (scale == 0f) return;
            if (opening) {
                out.setSpan(new Mark(scale), out.length(), out.length(), Spanned.SPAN_MARK_MARK);
                return;
            }
            Object[] marks = out.getSpans(out.length(), out.length(), Mark.class);
            if (marks == null || marks.length == 0) return;
            Mark mark = (Mark) marks[marks.length - 1];
            int start = out.getSpanStart(mark);
            out.removeSpan(mark);
            if (start < 0 || start >= out.length()) return;
            out.setSpan(new RelativeSizeSpan(mark.scale), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    /** Images come out of the archive (or out of a data: URI) and are scaled to the page. */
    private static class ZipImages implements Html.ImageGetter {
        private final Context c;
        private final ZipFile zip;
        private final String path;
        private final int width;
        private final int maxH;
        private final Map<String, Bitmap> cache;
        private final long[] budget;

        ZipImages(Context c, ZipFile zip, String path, int width, int maxH, Map<String, Bitmap> cache,
                  long[] budget) {
            this.c = c;
            this.zip = zip;
            this.path = path == null ? "" : path;
            this.width = Math.max(120, width);
            this.maxH = Math.max(240, maxH);
            this.cache = cache;
            this.budget = budget;
        }

        public Drawable getDrawable(String source) {
            try {
                if (source == null || source.length() == 0) return null;
                String key = path + "|" + source;
                Bitmap bmp;
                if (cache != null && cache.containsKey(key)) bmp = cache.get(key);
                else {
                    if (budget != null && budget[0] <= 0) return null;
                    bmp = load(source);
                    if (bmp != null && budget != null) budget[0] -= bmp.getAllocationByteCount();
                    if (cache != null && bmp != null && cache.size() < 8) cache.put(key, bmp);
                }
                if (bmp == null) return null;
                BitmapDrawable d = new BitmapDrawable(c.getResources(), bmp);
                d.setBounds(0, 0, bmp.getWidth(), bmp.getHeight());
                return d;
            } catch (Throwable t) {
                return null;
            }
        }

        private Bitmap load(String source) {
            byte[] raw;
            try {
                if (source.startsWith("data:")) {
                    int comma = source.indexOf(',');
                    if (comma < 0) return null;
                    raw = Base64.decode(source.substring(comma + 1), Base64.DEFAULT);
                } else if (zip == null) {
                    return null;
                } else {
                    String p = resolve(dirOf(path), source);
                    raw = entry(zip, p, MAX_ENTRY);
                }
            } catch (Throwable t) {
                return null;
            }
            return decode(raw, width, maxH);
        }
    }

    /** Decodes an image, subsampled so it never costs more than the page needs. */
    static Bitmap decode(byte[] raw, int targetW, int maxH) {
        if (raw == null || raw.length == 0) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
            int w = o.outWidth, h = o.outHeight;
            if (w <= 0 || h <= 0) return null;
            int sample = 1;
            while (w / (sample * 2) >= targetW && sample < 16) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
            if (bmp == null) return null;
            float scale = Math.min(1f, Math.min(targetW / (float) bmp.getWidth(), maxH / (float) bmp.getHeight()));
            if (scale < 0.999f) {
                Bitmap scaled = Bitmap.createScaledBitmap(bmp,
                        Math.max(1, Math.round(bmp.getWidth() * scale)),
                        Math.max(1, Math.round(bmp.getHeight() * scale)), true);
                if (scaled != bmp) bmp.recycle();
                bmp = scaled;
            }
            return bmp;
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------------------------------------------------------- plumbing

    static boolean isHtml(String media, String href) {
        String m = media == null ? "" : media.toLowerCase(Locale.ROOT);
        if (m.contains("xhtml") || m.contains("html") || m.contains("xml")) {
            return !m.contains("ncx") && !m.contains("opf") && !m.contains("svg");
        }
        String h = href == null ? "" : href.toLowerCase(Locale.ROOT);
        return h.endsWith(".xhtml") || h.endsWith(".html") || h.endsWith(".htm");
    }

    static XmlPullParser parser(String s) throws Exception {
        XmlPullParser p = Xml.newPullParser();
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        p.setInput(new StringReader(s));
        return p;
    }

    private static String local(String name) {
        if (name == null) return "";
        int colon = name.indexOf(':');
        return (colon >= 0 ? name.substring(colon + 1) : name).toLowerCase(Locale.ROOT);
    }

    private static String attr(XmlPullParser p, String name) {
        try {
            String v = p.getAttributeValue(null, name);
            if (v != null) return v;
            for (int i = 0; i < p.getAttributeCount(); i++) {
                String an = p.getAttributeName(i);
                if (an != null && local(an).equals(name)) return p.getAttributeValue(i);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** Reads the text content of the element the parser is standing on, leaving it on the
     *  matching end tag. */
    private static String readText(XmlPullParser p) {
        StringBuilder b = new StringBuilder();
        int depth = 1;
        try {
            while (depth > 0) {
                int e = p.next();
                if (e == XmlPullParser.START_TAG) depth++;
                else if (e == XmlPullParser.END_TAG) depth--;
                else if (e == XmlPullParser.TEXT) b.append(p.getText());
                else if (e == XmlPullParser.END_DOCUMENT) break;
            }
        } catch (Throwable ignored) {}
        return b.toString();
    }

    static byte[] entry(ZipFile zip, String name, int max) {
        if (zip == null || name == null) return null;
        InputStream in = null;
        try {
            ZipEntry e = zip.getEntry(name);
            if (e == null) e = zip.getEntry(name.replace("%20", " "));
            if (e == null) return null;
            if (e.isDirectory()) return null;
            long size = e.getSize();
            if (size > max) return null;
            in = zip.getInputStream(e);
            ByteArrayOutputStream bo = new ByteArrayOutputStream(size > 0 ? (int) Math.min(size, 1 << 20) : 8192);
            byte[] buf = new byte[16384];
            int n, total = 0;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > max) return null;
                bo.write(buf, 0, n);
            }
            return bo.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) {}
        }
    }

    static String dirOf(String path) {
        if (path == null) return "";
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash + 1);
    }

    /** Resolves an href written inside an EPUB against the folder that holds it. */
    static String resolve(String base, String href) {
        if (href == null) return "";
        String h = href.trim();
        if (h.length() == 0) return base;
        int q = h.indexOf('?');
        if (q >= 0) h = h.substring(0, q);
        int hash = h.indexOf('#');
        if (hash >= 0) h = h.substring(0, hash);
        if (h.contains("://")) return h;
        h = urlDecode(h);
        if (h.startsWith("/")) h = h.substring(1);
        String path = (h.length() > 0 && base.length() > 0 && !h.startsWith(base)) ? base + h : h;
        return normalize(path);
    }

    private static String normalize(String path) {
        String[] parts = path.split("/");
        List<String> out = new ArrayList<String>();
        for (String s : parts) {
            if (s.length() == 0 || ".".equals(s)) continue;
            if ("..".equals(s)) {
                if (out.size() > 0) out.remove(out.size() - 1);
            } else out.add(s);
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < out.size(); i++) {
            if (i > 0) b.append('/');
            b.append(out.get(i));
        }
        return b.toString();
    }

    private static String urlDecode(String s) {
        if (s.indexOf('%') < 0) return s;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream(s.length());
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch == '%' && i + 2 < s.length()) {
                    try {
                        bo.write(Integer.parseInt(s.substring(i + 1, i + 3), 16));
                        i += 2;
                        continue;
                    } catch (Throwable ignored) {}
                }
                byte[] b = String.valueOf(ch).getBytes("UTF-8");
                bo.write(b, 0, b.length);
            }
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            return s;
        }
    }
}
