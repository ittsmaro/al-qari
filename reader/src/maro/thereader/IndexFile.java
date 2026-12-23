package maro.thereader;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * One index file per book, produced outside the app.
 *
 *   { "format": "maro-index/1",
 *     "book": { "title": "…", "author": "…", "pages": 400, "sha256": "…", "size": 9012535 },
 *     "entries": [ { "title": "…", "page": 1, "level": 0 }, … ] }
 *
 * page is 1-based in reader counting. level 0..2. Unknown keys are ignored.
 */
public class IndexFile {

    public static final String FORMAT = "maro-index/1";

    public static class Entry {
        public String title = "";
        public int page;
        public int level;
        public final List<Entry> children = new ArrayList<Entry>();
    }

    public String title = "";
    public String author = "";
    public int pages;
    public String sha256 = "";
    public long size;
    public final List<Entry> entries = new ArrayList<Entry>();

    /** Thrown with a sentence the screen can show as it is. */
    public static class Bad extends Exception {
        public Bad(String m) { super(m); }
    }

    public static IndexFile parse(String raw) throws Bad {
        JSONObject root;
        try {
            try (android.util.JsonReader json = new android.util.JsonReader(new java.io.StringReader(raw))) {
                json.skipValue();
                if (json.peek() != android.util.JsonToken.END_DOCUMENT) throw new IllegalArgumentException();
            }
            root = new JSONObject(raw);
        } catch (Throwable t) {
            throw new Bad(L.t("الملف ليس JSON صالحًا."));
        }
        String format = root.optString("format", "");
        if (!FORMAT.equals(format)) {
            throw new Bad(L.t("صيغة الفهرس غير معروفة. المتوقع ") + FORMAT + ".");
        }
        IndexFile f = new IndexFile();
        JSONObject book = root.optJSONObject("book");
        if (book != null) {
            f.title = book.optString("title", "");
            f.author = book.optString("author", "");
            f.pages = book.optInt("pages", 0);
            f.sha256 = book.optString("sha256", "").toLowerCase();
            f.size = book.optLong("size", 0L);
        }
        JSONArray arr = root.optJSONArray("entries");
        if (arr == null) throw new Bad(L.t("لا يوجد في الملف قائمة عناوين (entries)."));
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Entry e = new Entry();
            e.title = o.optString("title", "").trim();
            e.page = o.optInt("page", 0);
            e.level = Math.max(0, Math.min(2, o.optInt("level", 0)));
            if (e.title.length() == 0 || e.page <= 0) continue;
            f.entries.add(e);
        }
        if (f.entries.isEmpty()) throw new Bad(L.t("الفهرس لا يحتوي أي عنوان بصفحة صحيحة."));
        f.build();
        return f;
    }

    private void build() {
        tree.clear();
        List<Entry> stack = new ArrayList<Entry>();
        for (Entry e : entries) {
            while (stack.size() > e.level) stack.remove(stack.size() - 1);
            if (e.level == 0 || stack.isEmpty()) tree.add(e);
            else stack.get(stack.size() - 1).children.add(e);
            if (stack.size() == e.level) stack.add(e);
            else if (e.level < stack.size()) stack.set(e.level, e);
        }
    }

    private final List<Entry> tree = new ArrayList<Entry>();

    public List<Entry> tree() { return tree; }

    /**
     * The key of the entry the reader is inside on this 1-based page: the last entry in
     * document order whose page is at or before it. Keys are the path of indices down the
     * tree ("3", "3.1", "3.1.2") and match the keys the index screen builds its rows with.
     *
     * Null when the page is before the first entry, so the screen can leave everything
     * alone rather than highlight the wrong row.
     */
    public static String keyFor(List<Entry> tree, int page) {
        if (page <= 0) return null;
        String[] best = new String[] { null };
        int[] bestPage = new int[] { 0 };
        walkKeys(tree, "", page, best, bestPage);
        return best[0];
    }

    private static void walkKeys(List<Entry> list, String prefix, int page,
                                 String[] best, int[] bestPage) {
        for (int i = 0; i < list.size(); i++) {
            Entry e = list.get(i);
            String key = prefix.length() == 0 ? String.valueOf(i) : prefix + "." + i;
            if (e.page > 0 && e.page <= page && e.page >= bestPage[0]) {
                bestPage[0] = e.page;
                best[0] = key;
            }
            walkKeys(e.children, key, page, best, bestPage);
        }
    }

    /** The most specific heading at or before this 1-based page, for bookmark labels. */
    public String titleFor(int page) {
        String best = "";
        int bestPage = -1, bestLevel = -1;
        for (Entry e : entries) {
            if (e.page > page) continue;
            if (e.page > bestPage || (e.page == bestPage && e.level > bestLevel)) {
                best = e.title; bestPage = e.page; bestLevel = e.level;
            }
        }
        return best;
    }

    // ---- storage ----

    public static String read(File f) throws Exception {
        InputStream in = new FileInputStream(f);
        ByteArrayOutputStream bo = new ByteArrayOutputStream((int) Math.max(1024, f.length()));
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }

    /** The index attached to this book, or null when it has none yet. */
    public static IndexFile of(Context c, Book b) {
        try {
            File f = Library.get(c).index(b);
            if (!f.exists()) return null;
            return parse(read(f));
        } catch (Throwable t) {
            return null;
        }
    }
}
