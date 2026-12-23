package maro.thereader;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** A cover for a book that does not carry one: a quiet card in the book's own colour,
 *  carrying its title and author. The colour is derived from the title, so the same book
 *  always looks the same in the shelf. */
public class Cover {

    private static final int[] PALETTE = {
            0xFF2F5D4B, 0xFF3D5566, 0xFF5E4A3C, 0xFF474056,
            0xFF55603F, 0xFF6A4B4F, 0xFF3F5B5B, 0xFF5A5340
    };

    public static int accentFor(String title) {
        int h = title == null ? 0 : title.hashCode();
        return PALETTE[Math.abs(h) % PALETTE.length];
    }

    public static Bitmap generate(String title, String author, int w, int h) {
        Bitmap bmp = Bitmap.createBitmap(Math.max(60, w), Math.max(80, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        String name = title == null ? "" : title.trim();
        String by = author == null ? "" : author.trim();
        int base = accentFor(name);

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w * 0.35f, h,
                Ui.mix(base, 0xFFFFFFFF, 0.10f), Ui.mix(base, 0xFF000000, 0.30f), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, w * 0.005f));
        p.setColor(0x2EFFFFFF);
        c.drawRect(w * 0.075f, h * 0.055f, w * 0.925f, h * 0.945f, p);
        p.setStyle(Paint.Style.FILL);

        // the title, wrapped and centred
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Ui.bold());
        tp.setColor(0xFFF8F5EE);
        float size = w * 0.115f;
        float maxW = w * 0.78f;
        List<String> lines = new ArrayList<String>();
        for (int attempt = 0; attempt < 6; attempt++) {
            tp.setTextSize(size);
            lines = wrap(tp, name, maxW, 7);
            if (lines.size() <= 5 || size < w * 0.06f) break;
            size *= 0.88f;
        }
        float lineH = size * 1.35f;
        float total = lines.size() * lineH;
        float y = Math.max(h * 0.30f, (h - total) / 2f + size);
        for (String line : lines) {
            float x = w / 2f - tp.measureText(line) / 2f;
            c.drawText(line, x, y, tp);
            y += lineH;
        }

        if (by.length() > 0) {
            Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG);
            ap.setTypeface(Ui.regular());
            ap.setColor(0xCCF2EEE4);
            ap.setTextSize(Math.max(9f, w * 0.055f));
            String cut = by;
            while (cut.length() > 3 && ap.measureText(cut) > w * 0.72f) cut = cut.substring(0, cut.length() - 1);
            c.drawText(cut, w / 2f - ap.measureText(cut) / 2f, h * 0.90f, ap);
        }
        return bmp;
    }

    private static List<String> wrap(Paint paint, String text, float maxW, int maxLines) {
        List<String> out = new ArrayList<String>();
        if (text == null || text.length() == 0) {
            out.add("");
            return out;
        }
        String[] words = text.split("\\s+");
        StringBuilder line = new StringBuilder();
        for (String word : words) {
            String test = line.length() == 0 ? word : line + " " + word;
            if (paint.measureText(test) <= maxW) {
                line.setLength(0);
                line.append(test);
            } else {
                if (line.length() > 0) out.add(line.toString());
                line.setLength(0);
                line.append(word);
                if (out.size() == maxLines - 1) break;
            }
        }
        if (line.length() > 0) out.add(line.toString());
        if (out.size() > maxLines) out = new ArrayList<String>(out.subList(0, maxLines));
        return out;
    }

    /** Writes the cover to the library, shrinking it to what a shelf card needs. */
    public static boolean save(Bitmap bmp, File dest) {
        if (bmp == null) return false;
        FileOutputStream out = null;
        try {
            Bitmap small = bmp;
            if (bmp.getWidth() > 700) {
                float s = 700f / bmp.getWidth();
                small = Bitmap.createScaledBitmap(bmp, 700, Math.max(1, Math.round(bmp.getHeight() * s)), true);
            }
            out = new FileOutputStream(dest);
            boolean ok = small.compress(Bitmap.CompressFormat.JPEG, 88, out);
            if (small != bmp) small.recycle();
            return ok;
        } catch (Throwable t) {
            return false;
        } finally {
            try { if (out != null) out.close(); } catch (Throwable ignored) {}
        }
    }

    static Typeface boldFace() { return Ui.bold(); }
}
