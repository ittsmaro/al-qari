package maro.thereader;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/** Bringing a file in: copy it, hash it, read its page count, and take its cover. */
public class Import {

    public interface Done {
        void ok(Book b);
        void fail(String message);
    }

    private static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final android.os.Handler UI = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Streams the picked PDF into private storage, hashing as it copies. */
    public static void book(Context context, final Uri uri, final Done done) {
        final Context c = context.getApplicationContext();
        IO.execute(new Runnable() { public void run() {
            final Library lib = Library.get(c);
            File staged = null;
            try {
                final Book b = new Book();
                b.title = displayName(c, uri);
                b.added = System.currentTimeMillis();
                staged = File.createTempFile("incoming-", ".tmp", lib.dir("books"));
                final MessageDigest md = MessageDigest.getInstance("SHA-256");
                try (InputStream in = c.getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(staged)) {
                    if (in == null) throw new java.io.IOException();
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) != -1) { out.write(buf, 0, n); md.update(buf, 0, n); }
                }
                StringBuilder sb = new StringBuilder();
                for (byte x : md.digest()) sb.append(String.format(java.util.Locale.ROOT, "%02x", x));
                b.id = sb.toString();
                final File copy = staged;
                UI.post(new Runnable() { public void run() {
                    Book known = lib.byId(b.id);
                    if (known != null) { copy.delete(); done.ok(known); return; }
                    new Probe(c, copy, b, done).start();
                }});
            } catch (Exception e) {
                if (staged != null) staged.delete();
                UI.post(new Runnable() { public void run() { done.fail("تعذّر نسخ الملف إلى المكتبة."); }});
            }
        }});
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
            else fail("انتهت مهلة قراءة الملف.");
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
            } catch (Exception e) { fail("تعذّر قراءة الملف."); }
        }

        public void onReady(int count) {
            if (count <= 0) { fail("لا يحتوي الملف على صفحات للقراءة."); return; }
            book.pages = count;
            client.requestThumb(0, 0, 600, 0);
        }
        public void onError(String message) { fail("تعذّر فتح ملف PDF. قد يكون تالفًا أو محميًا بكلمة مرور."); }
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
            if (!copy.renameTo(lib.pdf(book))) {
                copy.delete(); if (bmp != null) bmp.recycle(); done.fail("تعذّر حفظ الكتاب في المكتبة."); return;
            }
            if (bmp != null) {
                try (FileOutputStream out = new FileOutputStream(lib.cover(book))) {
                    book.color = accentOf(bmp);
                    bmp.compress(Bitmap.CompressFormat.JPEG, 88, out);
                } catch (Exception ignored) {} finally { bmp.recycle(); }
            }
            // Reuse an exact index already in private storage; never scan arbitrary user folders.
            IndexFile f = IndexFile.of(c, book);
            if (f != null && book.id.equals(f.sha256) && lib.pdf(book).length() == f.size) {
                if (!f.title.isEmpty()) book.title = f.title;
                book.author = f.author;
            }
            lib.add(book);
            done.ok(book);
        }
    }

    /** A colour a cover can lend the app: the average of its coloured, non-paper pixels. */
    public static int accentOf(Bitmap bmp) {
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

    public static String displayName(Context c, Uri uri) {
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
        if (name == null) name = "كتاب";
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        return name.trim();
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
                    out.error = "ملف الفهرس أكبر من 2 ميغابايت.";
                    return out;
                }
                bo.write(buf, 0, n);
            }
            in.close();
            out.raw = new String(bo.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            out.error = "تعذّر قراءة الملف.";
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
