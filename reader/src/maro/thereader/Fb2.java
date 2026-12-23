package maro.thereader;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.Html;
import android.util.Base64;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.File;
import java.io.StringReader;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * FictionBook (.fb2): an XML book with sections, titles, paragraphs and images carried as
 * base64 inside the file itself. It becomes the same styled text the other formats use.
 */
public class Fb2 {

    static final int MAX_FILE = 24 * 1024 * 1024;
    static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;

    public static TextBook read(Context c, File f, int targetWidth) throws Exception {
        long size = f.length();
        if (size <= 0) throw new Exception(L.t("الملف فارغ."));
        if (size > MAX_FILE) throw new Exception(L.t("الملف أكبر من 24 ميغابايت."));
        String xml = Text.decode(TextBook.readAll(f, MAX_FILE));
        if (xml.indexOf("FictionBook") < 0) throw new Exception(L.t("الملف ليس كتاب FB2 صالحًا."));

        Map<String, String> binaries = new HashMap<String, String>();
        Map<String, String> types = new HashMap<String, String>();
        String title = "", author = "", lang = "";
        StringBuilder html = new StringBuilder(Math.min(xml.length(), 1 << 20));

        XmlPullParser p = Epub.parser(xml);
        int depthSection = 0;
        boolean inTitle = false, inText = false;
        boolean inBookTitle = false, inAuthor = false, inLang = false;
        StringBuilder inline = new StringBuilder();
        String pendingBinaryId = null;
        StringBuilder binary = new StringBuilder();

        int e = p.getEventType();
        while (e != XmlPullParser.END_DOCUMENT) {
            if (e == XmlPullParser.START_TAG) {
                String n = local(p.getName());
                if ("binary".equals(n)) {
                    pendingBinaryId = attr(p, "id");
                    String type = attr(p, "content-type");
                    if (pendingBinaryId != null) types.put(pendingBinaryId, type == null ? "image/jpeg" : type);
                    binary.setLength(0);
                } else if ("section".equals(n)) {
                    depthSection++;
                } else if ("title".equals(n)) {
                    inTitle = true;
                } else if ("book-title".equals(n)) {
                    inBookTitle = true;
                } else if ("author".equals(n) && depthSection == 0) {
                    inAuthor = true;
                } else if ("lang".equals(n)) {
                    inLang = true;
                } else if ("p".equals(n) || "v".equals(n)) {
                    inline.setLength(0);
                    inText = true;
                } else if ("subtitle".equals(n)) {
                    inline.setLength(0);
                    inText = true;
                } else if ("emphasis".equals(n)) {
                    inline.append("<i>");
                } else if ("strong".equals(n)) {
                    inline.append("<b>");
                } else if ("strikethrough".equals(n)) {
                    inline.append("<s>");
                } else if ("empty-line".equals(n)) {
                    html.append("<p>&nbsp;</p>");
                } else if ("image".equals(n)) {
                    String href = attr(p, "href");
                    if (href != null && href.startsWith("#")) {
                        html.append("<img src=\"").append(href).append("\"/>");
                    }
                }
            } else if (e == XmlPullParser.TEXT) {
                String t = p.getText();
                if (pendingBinaryId != null) {
                    binary.append(t);
                } else if (inText) {
                    inline.append(Docx.esc(t));
                } else if (inBookTitle) {
                    title = title + t;
                } else if (inAuthor) {
                    author = author.length() == 0 ? t : author + " " + t;
                } else if (inLang) {
                    lang = lang + t;
                }
            } else if (e == XmlPullParser.END_TAG) {
                String n = local(p.getName());
                if ("binary".equals(n)) {
                    if (pendingBinaryId != null) binaries.put(pendingBinaryId, binary.toString());
                    pendingBinaryId = null;
                } else if ("section".equals(n)) {
                    depthSection = Math.max(0, depthSection - 1);
                } else if ("title".equals(n)) {
                    inTitle = false;
                } else if ("book-title".equals(n)) {
                    inBookTitle = false;
                } else if ("author".equals(n)) {
                    inAuthor = false;
                } else if ("lang".equals(n)) {
                    inLang = false;
                } else if ("emphasis".equals(n)) {
                    inline.append("</i>");
                } else if ("strong".equals(n)) {
                    inline.append("</b>");
                } else if ("strikethrough".equals(n)) {
                    inline.append("</s>");
                } else if ("p".equals(n) || "v".equals(n) || "subtitle".equals(n)) {
                    String tag = "subtitle".equals(n) ? "h3"
                            : (inTitle ? (depthSection <= 1 ? "h2" : "h3") : "p");
                    String body = inline.toString().trim();
                    if (body.length() > 0) {
                        html.append('<').append(tag).append('>').append(body)
                                .append("</").append(tag).append('>');
                    }
                    inline.setLength(0);
                    inText = false;
                }
            }
            e = p.next();
        }
        if (html.length() == 0) throw new Exception(L.t("لا يحتوي الكتاب على نص يمكن قراءته."));

        Fb2Images getter = new Fb2Images(c, binaries, types, targetWidth, 1200);
        CharSequence text = Epub.convert(html.toString(), getter);
        TextBook b = new TextBook();
        b.title = title.trim();
        b.author = author.trim().replaceAll("\\s+", " ");
        b.lang = lang.trim();
        TextBook.addChapter(b, "", "", text);
        if (b.chapters.isEmpty()) throw new Exception(L.t("لا يحتوي الكتاب على نص يمكن قراءته."));
        b.rtl = b.lang.length() > 0 ? Text.rtlLang(b.lang) : Text.looksRtl(b.chapters.get(0).text);
        return b;
    }

    /** Images live inside the file as base64 under an id the text points at. */
    private static class Fb2Images implements Html.ImageGetter {
        private final Context c;
        private final Map<String, String> binaries;
        private final Map<String, String> types;
        private final Map<String, Bitmap> cache = new HashMap<String, Bitmap>();
        private final int width, maxH;
        private long budget = MAX_IMAGE_BYTES;

        Fb2Images(Context c, Map<String, String> binaries, Map<String, String> types, int width, int maxH) {
            this.c = c;
            this.binaries = binaries;
            this.types = types;
            this.width = Math.max(120, width);
            this.maxH = Math.max(240, maxH);
        }

        public Drawable getDrawable(String source) {
            try {
                if (source == null) return null;
                String id = source.startsWith("#") ? source.substring(1) : source;
                Bitmap bmp = cache.get(id);
                if (bmp == null) {
                    if (budget <= 0) return null;
                    String b64 = binaries.get(id);
                    if (b64 == null) return null;
                    byte[] raw = Base64.decode(b64.replaceAll("\\s", ""), Base64.DEFAULT);
                    bmp = Epub.decode(raw, width, maxH);
                    if (bmp == null) return null;
                    budget -= bmp.getAllocationByteCount();
                    if (cache.size() < 8) cache.put(id, bmp);
                }
                BitmapDrawable d = new BitmapDrawable(c.getResources(), bmp);
                d.setBounds(0, 0, bmp.getWidth(), bmp.getHeight());
                return d;
            } catch (Throwable t) {
                return null;
            }
        }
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
}
