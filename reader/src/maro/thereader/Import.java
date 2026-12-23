package maro.thereader;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/** Bringing a file in: copy it, hash it, learn what it is, and take or draw its cover. */
public class Import {

    public interface Done {
        void ok(Book b);
        void fail(String message);
    }

    private static final long MAX_FILE = 200L * 1024 * 1024;

    private static final java.util.concurrent.ExecutorService IO =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final android.os.Handler UI = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Streams the picked file into private storage, hashing as it copies, then reads it. */
    public static void book(Context context, final Uri uri, final Done done) {
        final Context c = context.getApplicationContext();
        IO.execute(new Runnable() { public void run() {
            final Library lib = Library.get(c);
            File staged = null;
            try {
                final Book b = new Book();
                final String fullName = rawName(c, uri);
                b.title = stripExtension(fullName);
                b.added = System.currentTimeMillis();
                staged = File.createTempFile("incoming-", ".tmp", lib.dir("books"));
                final MessageDigest md = MessageDigest.getInstance("SHA-256");
                long total = 0;
                try (InputStream in = c.getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(staged)) {
                    if (in == null) throw new java.io.IOException();
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        total += n;
                        if (total > MAX_FILE) throw new java.io.IOException("too large");
                        out.write(buf, 0, n);
                        md.update(buf, 0, n);
                    }
                }
                if (total == 0) throw new java.io.IOException("empty");
                StringBuilder sb = new StringBuilder();
                for (byte x : md.digest()) sb.append(String.format(java.util.Locale.ROOT, "%02x", x));
                b.id = sb.toString();
                b.format = detect(staged, extension(fullName));

                Book known = lib.byId(b.id);
                if (known != null) {
                    final File copy = staged;
                    final Book k = known;
                    UI.post(new Runnable() { public void run() { copy.delete(); done.ok(k); }});
                    return;
                }

                if (Book.PDF.equals(b.format)) {
                    final File copy = staged;
                    UI.post(new Runnable() { public void run() {
                        new Probe(c, copy, b, done).start();
                    }});
                    return;
                }

                // a reflowable book: read what it says about itself, then store it
                TextBook meta = null;
                try {
                    if (Book.EPUB.equals(b.format)) meta = Epub.meta(c, staged);
                    else if (Book.HTML.equals(b.format)) {
                        String t = Epub.htmlTitle(new String(readHead(staged, 128 * 1024), "UTF-8"));
                        if (t != null && t.trim().length() > 0) {
                            meta = new TextBook();
                            meta.title = t.trim();
                        }
                    }
                } catch (Throwable t) {
                    final File copy = staged;
                    UI.post(new Runnable() { public void run() {
                        copy.delete();
                        done.fail(L.t("تعذّر قراءة هذا الملف. قد يكون تالفًا أو ليس كتاب EPUB صالحًا."));
                    }});
                    return;
                }
                if (meta != null) {
                    if (meta.title != null && meta.title.trim().length() > 0) b.title = meta.title.trim();
                    if (meta.author != null) b.author = meta.author.trim();
                    if (meta.lang != null) b.lang = meta.lang.trim();
                }
                if (b.title.trim().length() == 0) b.title = L.t("كتاب");

                Bitmap cover = meta == null ? null : meta.cover;
                if (cover == null) cover = Cover.generate(b.title, b.author, 600, 850);
                b.color = accentOf(cover);
                Cover.save(cover, lib.cover(b));
                if (cover != null && !cover.isRecycled()) cover.recycle();

                if (!staged.renameTo(lib.file(b))) {
                    final File copy = staged;
                    UI.post(new Runnable() { public void run() {
                        copy.delete();
                        done.fail(L.t("تعذّر حفظ الكتاب في المكتبة."));
                    }});
                    return;
                }
                lib.add(b);
                UI.post(new Runnable() { public void run() { done.ok(b); }});
            } catch (Throwable e) {
                if (staged != null) staged.delete();
                UI.post(new Runnable() { public void run() { done.fail(L.t("تعذّر نسخ الملف إلى المكتبة.")); }});
            }
        }});
    }

    /** The first bytes of a file, without ever failing on its size. */
    static byte[] readHead(File f, int max) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            byte[] buf = new byte[Math.max(64, max)];
            int n = in.read(buf);
            if (n <= 0) return new byte[0];
            byte[] out = new byte[n];
            System.arraycopy(buf, 0, out, 0, n);
            return out;
        } catch (Throwable t) {
            return new byte[0];
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) {}
        }
    }

    /** What the bytes say the file is, when the name does not say it clearly. */
    static String detect(File f, String ext) {
        if ("epub".equals(ext)) return Book.EPUB;
        if ("txt".equals(ext) || "text".equals(ext) || "md".equals(ext)) return Book.TXT;
        if ("html".equals(ext) || "htm".equals(ext) || "xhtml".equals(ext)) return Book.HTML;
        if ("docx".equals(ext)) return Book.DOCX;
        if ("fb2".equals(ext)) return Book.FB2;
        if ("mobi".equals(ext) || "prc".equals(ext)) return Book.MOBI;
        if ("azw3".equals(ext)) return Book.AZW3;
        if ("azw".equals(ext)) return Book.MOBI;
        if ("pdf".equals(ext)) return Book.PDF;
        byte[] head = new byte[512];
        FileInputStream in = null;
        int n = 0;
        try {
            in = new FileInputStream(f);
            n = in.read(head);
        } catch (Throwable ignored) {
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) {}
        }
        if (n >= 4 && head[0] == '%' && head[1] == 'P' && head[2] == 'D' && head[3] == 'F') return Book.PDF;
        if (n >= 2 && head[0] == 'P' && head[1] == 'K') return Book.EPUB;
        if (n >= 68 && head[60] == 'B' && head[61] == 'O' && head[62] == 'O' && head[63] == 'K'
                && head[64] == 'M' && head[65] == 'O' && head[66] == 'B' && head[67] == 'I') {
            return "azw3".equals(ext) ? Book.AZW3 : Book.MOBI;
        }
        String text = Text.decode(head);
        if (text.indexOf("FictionBook") >= 0) return Book.FB2;
        if (text.indexOf('<') >= 0) return Book.HTML;
        return Book.TXT;
    }

    private static class Probe implements RenderClient.Listener {
        final Context c;
        final File copy;
        final Book book;
        final Done done;
        final RenderClient client;
        boolean settled;
        final Runnable timeout = new Runnable() { public void run() {
            if (book.pages > 0) finish(null);
            else fail(L.t("انتهت مهلة قراءة الملف."));
        }};

        Probe(Context c, File copy, Book b, Done done) {
            this.c = c; this.copy = copy; this.book = b; this.done = done;
            client = new RenderClient(c, this, ProbeService.class);
        }

        void start() {
            try {
                client.setDocument(ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY));
                UI.postDelayed(timeout, 20000);
                client.connect();
            } catch (Exception e) { fail(L.t("تعذّر قراءة الملف.")); }
        }

        public void onReady(int count) {
            if (count <= 0) { fail(L.t("لا يحتوي الملف على صفحات للقراءة.")); return; }
            book.pages = count;
            client.requestThumb(0, 0, 600, 0);
        }
        public void onError(String message) { fail(L.t("تعذّر فتح ملف PDF. قد يكون تالفًا أو محميًا بكلمة مرور.")); }
        public void onSize(int page, float w, float h) {}
        public void onTile(int g, int p, int b, int col, int row, Bitmap bmp) { bmp.recycle(); }
        public void onThumb(int g, int p, Bitmap bmp) { finish(bmp); }

        void close() { settled = true; UI.removeCallbacks(timeout); client.disconnect(); }
        void fail(String message) {
            if (settled) return;
            close(); copy.delete(); done.fail(message);
        }

        void finish(Bitmap bmp) {
            if (settled) { if (bmp != null) bmp.recycle(); return; }
            close();
            Library lib = Library.get(c);
            Book existing = lib.byId(book.id);
            if (existing != null) {
                copy.delete(); if (bmp != null) bmp.recycle(); done.ok(existing); return;
            }
            if (!copy.renameTo(lib.file(book))) {
                copy.delete(); if (bmp != null) bmp.recycle(); done.fail(L.t("تعذّر حفظ الكتاب في المكتبة.")); return;
            }
            if (bmp != null) {
                try (FileOutputStream out = new FileOutputStream(lib.cover(book))) {
                    book.color = accentOf(bmp);
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, out);
                } catch (Exception ignored) {} finally { bmp.recycle(); }
            }
            // Reuse an exact index already in private storage; never scan arbitrary user folders.
            IndexFile f = IndexFile.of(c, book);
            if (f != null && book.id.equals(f.sha256) && lib.file(book).length() == f.size) {
                if (!f.title.isEmpty()) book.title = f.title;
                book.author = f.author;
            }
            lib.add(book);
            done.ok(book);
        }
    }

    /** A colour a cover can lend the app: the average of its coloured, non-paper pixels. */
    public static int accentOf(Bitmap bmp) {
        if (bmp == null) return 0;
        long r = 0, g = 0, bl = 0, n = 0;
        int w = bmp.getWidth(), h = bmp.getHeight();
        int stepX = Math.max(1, w / 60), stepY = Math.max(1, h / 60);
        for (int y = 0; y < h; y += stepY) {
            for (int x = 0; x < w; x += stepX) {
                int p = bmp.getPixel(x, y);
                int rr = Color.red(p), gg = Color.green(p), bb = Color.blue(p);
                int mx = Math.max(rr, Math.max(gg, bb)), mn = Math.min(rr, Math.min(gg, bb));
                if (mx - mn < 24) continue;
                if (mx < 40) continue;
                r += rr; g += gg; bl += bb; n++;
            }
        }
        if (n < 40) return 0;
        return Color.rgb((int) (r / n), (int) (g / n), (int) (bl / n));
    }

    static String rawName(Context c, Uri uri) {
        String name = null;
        try {
            Cursor cur = c.getContentResolver().query(uri, null, null, null, null);
            if (cur != null) {
                int i = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (cur.moveToFirst() && i >= 0) name = cur.getString(i);
                cur.close();
            }
        } catch (Throwable ignored) {}
        if (name == null) name = uri.getLastPathSegment();
        if (name == null) name = L.t("كتاب");
        return name;
    }

    public static String displayName(Context c, Uri uri) {
        return stripExtension(rawName(c, uri));
    }

    static String stripExtension(String name) {
        if (name == null) return L.t("كتاب");
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        String out = name.trim();
        return out.length() == 0 ? L.t("كتاب") : out;
    }

    static String extension(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
    }

    /** A picked index file, read and checked, but not yet written anywhere. */
    public static class Check {
        public IndexFile file;
        public String raw;
        public String error;
        public Book hashMatch;
    }

    public static Check check(Context c, Uri uri) {
        Check out = new Check();
        try {
            InputStream in = c.getContentResolver().openInputStream(uri);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (bo.size() + n > 2 * 1024 * 1024) {
                    in.close();
                    out.error = L.t("ملف الفهرس أكبر من 2 ميغابايت.");
                    return out;
                }
                bo.write(buf, 0, n);
            }
            in.close();
            out.raw = new String(bo.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            out.error = L.t("تعذّر قراءة الملف.");
            return out;
        }
        try {
            out.file = IndexFile.parse(out.raw);
        } catch (IndexFile.Bad bad) {
            out.error = bad.getMessage();
            return out;
        }
        if (out.file.sha256.length() > 0) out.hashMatch = Library.get(c).byHash(out.file.sha256);
        return out;
    }

    /** Stores the file exactly as it arrived, so a later format keeps its extra fields. */
    public static boolean attach(Context c, Book b, Check check) {
        try {
            File dest = Library.get(c).index(b);
            File tmp = File.createTempFile("index-", ".tmp", dest.getParentFile());
            try {
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(check.raw.getBytes("UTF-8"));
                    out.getFD().sync();
                }
                if (!tmp.renameTo(dest)) return false;
            } finally { tmp.delete(); }
            if (check.file.title.length() > 0) b.title = check.file.title;
            if (check.file.author.length() > 0) b.author = check.file.author;
            Library.get(c).save();
            return true;
        } catch (Exception ignored) { return false; }
    }
}
