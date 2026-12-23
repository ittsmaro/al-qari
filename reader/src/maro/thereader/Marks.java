package maro.thereader;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Bookmarks, kept per book: page, the heading above it, and a note. */
public class Marks {

    public static class Mark {
        public int page;          // 1-based
        public String title = "";
        public String note = "";
        public long at;
    }

    private static List<Mark> read(File f) {
        List<Mark> out = new ArrayList<Mark>();
        if (!f.exists()) return out;
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            InputStream in = new FileInputStream(f);
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            JSONArray a = new JSONArray(new String(bo.toByteArray(), "UTF-8"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Mark m = new Mark();
                m.page = o.optInt("page", 0);
                m.title = o.optString("title", "");
                m.note = o.optString("note", "");
                m.at = o.optLong("at", 0L);
                if (m.page > 0) out.add(m);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static void write(File f, List<Mark> list) {
        try {
            JSONArray a = new JSONArray();
            for (Mark m : list) {
                JSONObject o = new JSONObject();
                o.put("page", m.page);
                o.put("title", m.title);
                o.put("note", m.note);
                o.put("at", m.at);
                a.put(o);
            }
            File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
            FileOutputStream out = new FileOutputStream(tmp);
            out.write(a.toString().getBytes("UTF-8"));
            out.close();
            tmp.renameTo(f);
        } catch (Throwable ignored) {}
    }

    public static List<Mark> list(Context c, Book b) {
        List<Mark> l = read(Library.get(c).marks(b));
        Collections.sort(l, new Comparator<Mark>() {
            public int compare(Mark x, Mark y) { return x.page - y.page; }
        });
        return l;
    }

    public static Mark find(Context c, Book b, int page) {
        for (Mark m : list(c, b)) if (m.page == page) return m;
        return null;
    }

    /** Adds or removes the mark on this page; returns true when it was added. */
    public static boolean toggle(Context c, Book b, Mark m) {
        List<Mark> l = list(c, b);
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).page == m.page) {
                l.remove(i);
                write(Library.get(c).marks(b), l);
                return false;
            }
        }
        m.at = System.currentTimeMillis();
        l.add(m);
        write(Library.get(c).marks(b), l);
        return true;
    }

    public static void remove(Context c, Book b, int page) {
        List<Mark> l = list(c, b);
        for (int i = 0; i < l.size(); i++) if (l.get(i).page == page) { l.remove(i); break; }
        write(Library.get(c).marks(b), l);
    }

    public static void note(Context c, Book b, int page, String text) {
        List<Mark> l = list(c, b);
        for (Mark m : l) if (m.page == page) m.note = text;
        write(Library.get(c).marks(b), l);
    }

    public static int countAll(Context c) {
        int n = 0;
        for (Book b : Library.get(c).all()) n += list(c, b).size();
        return n;
    }
}
