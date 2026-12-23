package maro.thereader;

import org.json.JSONObject;

/** One book in the library: its file, its identity, and where the reader left it. */
public class Book {

    public static final String PDF = "pdf", EPUB = "epub", TXT = "txt", HTML = "html",
            DOCX = "docx", FB2 = "fb2", MOBI = "mobi", AZW3 = "azw3";

    public String id = "";          // sha256 of the file, also the file name
    public String title = "";
    public String author = "";
    public String format = PDF;     // pdf, epub, txt, html
    public String lang = "";        // language code as the file declares it, "" when unknown
    /** Which way the book runs: true when it opens from the right, as Arabic does. */
    public boolean rtl = true;
    /** 0 when that was read from the book, 1 and 2 when the reader set it by hand. */
    public int dirMode = 0;
    public int pages = 0;
    public int color = 0;           // accent taken from the cover, 0 when none could be found
    public long added = 0L;
    public int lastPage = 0;        // 0-based
    public long lastAt = 0L;

    public boolean text() {
        return EPUB.equals(format) || TXT.equals(format) || HTML.equals(format)
                || DOCX.equals(format) || FB2.equals(format)
                || MOBI.equals(format) || AZW3.equals(format);
    }

    public float progress() {
        if (pages <= 0 || lastAt <= 0) return 0f;
        return Math.max(0f, Math.min(1f, (lastPage + 1) / (float) pages));
    }

    public boolean started() { return lastPage > 0; }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("title", title);
            o.put("author", author);
            o.put("format", format);
            o.put("lang", lang);
            o.put("rtl", rtl);
            o.put("dirMode", dirMode);
            o.put("pages", pages);
            o.put("color", color);
            o.put("added", added);
            o.put("last", lastPage);
            o.put("lastAt", lastAt);
        } catch (Throwable ignored) {}
        return o;
    }

    public static Book from(JSONObject o) {
        Book b = new Book();
        b.id = o.optString("id", "");
        b.title = o.optString("title", "");
        b.author = o.optString("author", "");
        b.format = o.optString("format", PDF);
        if (b.format.length() == 0) b.format = PDF;
        b.lang = o.optString("lang", "");
        b.rtl = o.optBoolean("rtl", true);
        b.dirMode = o.optInt("dirMode", 0);
        b.pages = o.optInt("pages", 0);
        b.color = o.optInt("color", 0);
        b.added = o.optLong("added", 0L);
        b.lastPage = o.optInt("last", 0);
        b.lastAt = o.optLong("lastAt", 0L);
        return b;
    }
}
