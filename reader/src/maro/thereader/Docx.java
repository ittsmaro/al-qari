package maro.thereader;

import android.content.Context;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.File;
import java.io.StringReader;
import java.util.Locale;
import java.util.zip.ZipFile;

/**
 * Word documents. A .docx is a zip whose word/document.xml holds the text as paragraphs of
 * runs; this turns that into the same styled text every other reflowable book uses.
 * Images and table layout are not carried over - the words are.
 */
public class Docx {

    static final int MAX_XML = 24 * 1024 * 1024;

    public static TextBook read(Context c, File f, int targetWidth) throws Exception {
        ZipFile zip = null;
        try {
            zip = new ZipFile(f);
            byte[] doc = Epub.entry(zip, "word/document.xml", MAX_XML);
            if (doc == null) throw new Exception(L.t("الملف ليس مستند Word صالحًا."));
            String title = "", author = "", lang = "";
            byte[] core = Epub.entry(zip, "docProps/core.xml", 512 * 1024);
            if (core != null) {
                try {
                    XmlPullParser p = Epub.parser(Text.decode(core));
                    int e = p.getEventType();
                    while (e != XmlPullParser.END_DOCUMENT) {
                        if (e == XmlPullParser.START_TAG) {
                            String n = local(p.getName());
                            if ("title".equals(n) && title.length() == 0) title = textOf(p).trim();
                            else if ("creator".equals(n) && author.length() == 0) author = textOf(p).trim();
                            else if ("language".equals(n) && lang.length() == 0) lang = textOf(p).trim();
                        }
                        e = p.next();
                    }
                } catch (Throwable ignored) {}
            }
            String html = toHtml(Text.decode(doc));
            if (html.trim().length() == 0) throw new Exception(L.t("لا يحتوي المستند على نص يمكن قراءته."));
            CharSequence text = Epub.html(c, html, null, "", targetWidth, 1200);
            TextBook b = new TextBook();
            b.title = title;
            b.author = author;
            b.lang = lang;
            TextBook.addChapter(b, "", "", text);
            if (b.chapters.isEmpty()) throw new Exception(L.t("لا يحتوي المستند على نص يمكن قراءته."));
            b.rtl = lang.length() > 0 ? Text.rtlLang(lang) : Text.looksRtl(b.chapters.get(0).text);
            return b;
        } finally {
            try { if (zip != null) zip.close(); } catch (Throwable ignored) {}
        }
    }

    /** WordprocessingML becomes simple HTML, which the shared converter already understands. */
    static String toHtml(String xml) throws Exception {
        XmlPullParser p = Epub.parser(xml);
        StringBuilder out = new StringBuilder(Math.min(xml.length(), 1 << 20));
        StringBuilder para = new StringBuilder();
        boolean inText = false, inSkip = false, inPara = false;
        int bold = 0, italic = 0;
        String paraStyle = null;
        int e = p.getEventType();
        while (e != XmlPullParser.END_DOCUMENT) {
            if (e == XmlPullParser.START_TAG) {
                String n = local(p.getName());
                if ("p".equals(n)) {
                    para.setLength(0);
                    paraStyle = null;
                    inPara = true;
                } else if ("pstyle".equals(n)) {
                    paraStyle = value(p);
                } else if ("b".equals(n)) {
                    if (on(p)) { bold++; para.append("<b>"); }
                } else if ("i".equals(n)) {
                    if (on(p)) { italic++; para.append("<i>"); }
                } else if ("t".equals(n)) {
                    inText = true;
                } else if ("instrtext".equals(n) || "deltext".equals(n)) {
                    inSkip = true;
                } else if ("br".equals(n) || "cr".equals(n)) {
                    para.append("<br/>");
                } else if ("tab".equals(n)) {
                    para.append(' ');
                }
            } else if (e == XmlPullParser.TEXT) {
                if (inText && !inSkip) para.append(esc(p.getText()));
            } else if (e == XmlPullParser.END_TAG) {
                String n = local(p.getName());
                if ("p".equals(n)) {
                    String tag = headingTag(paraStyle);
                    String body = para.toString().trim();
                    if (body.length() > 0) {
                        out.append('<').append(tag).append('>').append(body)
                                .append("</").append(tag).append('>');
                    }
                    para.setLength(0);
                    inPara = false;
                } else if ("b".equals(n)) {
                    if (bold > 0) { bold--; para.append("</b>"); }
                } else if ("i".equals(n)) {
                    if (italic > 0) { italic--; para.append("</i>"); }
                } else if ("t".equals(n)) {
                    inText = false;
                } else if ("instrtext".equals(n) || "deltext".equals(n)) {
                    inSkip = false;
                }
            }
            e = p.next();
        }
        return out.toString();
    }

    private static String headingTag(String style) {
        if (style == null) return "p";
        String s = style.toLowerCase(Locale.ROOT);
        if (s.equals("title") || s.startsWith("heading1") || s.equals("heading 1")) return "h1";
        if (s.equals("subtitle") || s.startsWith("heading2") || s.equals("heading 2")) return "h2";
        if (s.startsWith("heading")) return "h3";
        return "p";
    }

    private static boolean on(XmlPullParser p) {
        String v = value(p);
        if (v == null) return true;
        return !("0".equals(v) || "false".equalsIgnoreCase(v) || "off".equalsIgnoreCase(v));
    }

    private static String value(XmlPullParser p) {
        try {
            String v = p.getAttributeValue(null, "w:val");
            if (v != null) return v;
            v = p.getAttributeValue(null, "val");
            if (v != null) return v;
            for (int i = 0; i < p.getAttributeCount(); i++) {
                String an = p.getAttributeName(i);
                if (an != null && "val".equals(local(an))) return p.getAttributeValue(i);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static String textOf(XmlPullParser p) {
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

    private static String local(String name) {
        if (name == null) return "";
        int colon = name.indexOf(':');
        return (colon >= 0 ? name.substring(colon + 1) : name).toLowerCase(Locale.ROOT);
    }

    static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') b.append("&amp;");
            else if (c == '<') b.append("&lt;");
            else if (c == '>') b.append("&gt;");
            else if (c == '\n') b.append(' ');
            else b.append(c);
        }
        return b.toString();
    }
}
