package maro.thereader;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** The library: which books exist, where they are, and how far each one has been read. */
public class Library {

    public static final int SORT_RECENT = 0, SORT_TITLE = 1, SORT_PROGRESS = 2;

    private static Library inst;
    private final List<Book> books = new ArrayList<Book>();
    private final Context ctx;

    private Library(Context c) {
        ctx = c.getApplicationContext();
        load();
    }

    public static synchronized Library get(Context c) {
        if (inst == null) inst = new Library(c);
        return inst;
    }

    private File file() { return new File(ctx.getFilesDir(), "library.json"); }
    public File dir(String kind) {
        File d = new File(ctx.getFilesDir(), kind);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** The extension the stored file carries, one per format the app can open. */
    public static String ext(String format) {
        if (Book.EPUB.equals(format)) return "epub";
        if (Book.TXT.equals(format)) return "txt";
        if (Book.HTML.equals(format)) return "html";
        if (Book.DOCX.equals(format)) return "docx";
        if (Book.FB2.equals(format)) return "fb2";
        if (Book.MOBI.equals(format)) return "mobi";
        if (Book.AZW3.equals(format)) return "azw3";
        return "pdf";
    }

    /** The book's own file, whatever its format. */
    public File file(Book b) { return new File(dir("books"), b.id + "." + ext(b.format)); }
    public File cover(Book b) { return new File(dir("covers"), b.id + ".jpg"); }
    public File index(Book b) { return new File(dir("indexes"), b.id + ".json"); }
    public File marks(Book b) { return new File(dir("marks"), b.id + ".json"); }

    private void load() {
        books.clear();
        try {
            File f = file();
            if (!f.exists()) return;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            InputStream in = new java.io.FileInputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            JSONArray a = new JSONArray(new String(bo.toByteArray(), "UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                Book b = Book.from(a.getJSONObject(i));
                if (b.id.length() > 0 && file(b).exists()) books.add(b);
            }
        } catch (Throwable ignored) {}
    }

    public void save() {
        try {
            JSONArray a = new JSONArray();
            for (Book b : books) a.put(b.toJson());
            File tmp = new File(ctx.getFilesDir(), "library.json.tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            out.write(a.toString().getBytes("UTF-8"));
            out.close();
            tmp.renameTo(file());
        } catch (Throwable ignored) {}
    }

    public List<Book> all() { return books; }

    public List<Book> sorted(int mode) {
        List<Book> out = new ArrayList<Book>(books);
        if (mode == SORT_TITLE) {
            Collections.sort(out, new Comparator<Book>() {
                public int compare(Book a, Book b) { return a.title.compareTo(b.title); }
            });
        } else if (mode == SORT_PROGRESS) {
            Collections.sort(out, new Comparator<Book>() {
                public int compare(Book a, Book b) { return Float.compare(b.progress(), a.progress()); }
            });
        } else {
            Collections.sort(out, new Comparator<Book>() {
                public int compare(Book a, Book b) { return Long.compare(b.lastAt, a.lastAt); }
            });
        }
        return out;
    }

    /** Books whose title or author contains {@code q}, in the library's current order. */
    public List<Book> search(int mode, String q) {
        List<Book> all = sorted(mode);
        if (q == null) return all;
        String needle = Text.norm(q);
        if (needle.length() == 0) return all;
        List<Book> out = new ArrayList<Book>();
        for (Book b : all) {
            if (Text.norm(b.title).contains(needle) || Text.norm(b.author).contains(needle)) out.add(b);
        }
        return out;
    }

    public Book byId(String id) {
        for (Book b : books) if (b.id.equals(id)) return b;
        return null;
    }

    public Book byHash(String sha) {
        for (Book b : books) if (b.id.equalsIgnoreCase(sha)) return b;
        return null;
    }

    public Book mostRecent() {
        Book best = null;
        for (Book b : books) {
            if (b.lastAt <= 0) continue;
            if (best == null || b.lastAt > best.lastAt) best = b;
        }
        return best;
    }

    public void add(Book b) {
        books.remove(byId(b.id));
        books.add(b);
        save();
    }

    public void note(Book b, int page) {
        b.lastPage = page;
        b.lastAt = System.currentTimeMillis();
        save();
    }

    public void remove(Book b) {
        books.remove(b);
        file(b).delete();
        // older builds stored every book as .pdf; make sure nothing is left behind
        new File(dir("books"), b.id + ".pdf").delete();
        cover(b).delete();
        index(b).delete();
        marks(b).delete();
        save();
    }
}
