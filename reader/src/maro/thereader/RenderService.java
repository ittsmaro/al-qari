package maro.thereader;

import android.app.Service;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import android.util.Log;

import java.util.PriorityQueue;

/**
 * Owns the only PdfRenderer in the app. Lives in its own process, so opening the document,
 * decoding a page and drawing tiles never touch the reader's UI thread. Tiles come back as
 * bitmaps over Binder.
 *
 * The platform allows one open page per renderer and render() cannot be cancelled, so all
 * work runs on one thread through a priority queue; small tiles are what make a scroll cheap.
 */
public class RenderService extends Service {

    static final String TAG = "WaqfatRender";

    static final int C_OPEN = 1, C_SIZE = 2, C_TILE = 3, C_THUMB = 4, C_ACTIVE = 5, C_STOP = 6, C_DARK = 7;
    static final int S_READY = 11, S_ERROR = 12, S_TILE = 13, S_THUMB = 14, S_SIZE = 15;

    static final int TILE = 512;

    private volatile Messenger owner;
    private Messenger client;
    private volatile boolean stopped;
    private final Messenger self = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message msg) {
            try { handle(msg); } catch (Throwable t) { Log.e(TAG, "handler " + msg.what, t); }
        }
    });

    private PdfRenderer renderer;
    private PdfRenderer.Page openPage;
    private int openIdx = -1;
    private ParcelFileDescriptor pfd;
    private int pageCount;
    private float openWpt = 439f, openHpt = 644f;

    private int mode = 0;
    private volatile int gen = 0;
    private int seq = 0;
    private long lastTouch = System.currentTimeMillis();

    private static class Job {
        Messenger reply;
        ParcelFileDescriptor fd;
        int mode;
        int type, gen, page, bucket, col, row, prio, seq, screenW;
        float wpt, hpt;
    }

    private final PriorityQueue<Job> queue = new PriorityQueue<Job>(64, new java.util.Comparator<Job>() {
        public int compare(Job a, Job b) {
            if (a.prio != b.prio) return a.prio < b.prio ? -1 : 1;
            return a.seq < b.seq ? -1 : 1;
        }
    });
    private final Object lock = new Object();
    private Thread worker;

    @Override public void onCreate() {
        super.onCreate();
        Log.i(TAG, "service created pid=" + android.os.Process.myPid());
    }

    @Override public IBinder onBind(Intent i) {
        lastTouch = System.currentTimeMillis();
        Log.i(TAG, "onBind");
        return self.getBinder();
    }

    @Override public int onStartCommand(Intent i, int flags, int startId) { return START_NOT_STICKY; }

    @Override public void onDestroy() {
        synchronized (lock) { stopped = true; clearQueue(); lock.notifyAll(); }
        super.onDestroy();
    }

    private void clearQueue() {
        for (Job j : queue) if (j.fd != null) try { j.fd.close(); } catch (java.io.IOException ignored) {}
        queue.clear();
    }

    private void closeBook() {
        try { if (openPage != null) openPage.close(); } catch (Exception ignored) {}
        openPage = null;
        openIdx = -1;
        try { if (renderer != null) renderer.close(); } catch (Exception ignored) {}
        renderer = null;
        try { if (pfd != null) pfd.close(); } catch (Exception ignored) {}
        pfd = null;
    }

    // ---- messages ----

    private void handle(Message msg) {
        lastTouch = System.currentTimeMillis();
        Bundle b = msg.getData();
        if (stopped || msg.replyTo == null) return;
        if (msg.what != C_OPEN && msg.what != C_DARK && !msg.replyTo.equals(owner)) return;
        switch (msg.what) {
            case C_OPEN:
                owner = msg.replyTo;
                gen = 0;
                ParcelFileDescriptor fd = b.getParcelable("fd");
                startWorker();
                enqueueOpen(fd, msg.replyTo);
                break;
            case C_ACTIVE:
                gen = b.getInt("gen", gen);
                purgeStale();
                break;
            case C_SIZE:
                post(JobType.SIZE, b, 0);
                break;
            case C_TILE:
                post(JobType.TILE, b, b.getInt("prio", 1));
                break;
            case C_THUMB:
                post(JobType.THUMB, b, b.getInt("prio", 0));
                break;
            case C_STOP:
                stopSelf();
                break;
            case C_DARK:
                mode = b.getInt("mode", 0);
                break;
        }
    }

    private static class JobType { static final int OPEN = 0, SIZE = 1, TILE = 2, THUMB = 3; }

    private void post(int type, Bundle b, int prio) {
        Job j = new Job();
        j.reply = owner;
        j.mode = b.getInt("mode", mode);
        j.type = type;
        j.gen = b.getInt("gen", 0);
        j.page = b.getInt("page", 0);
        j.bucket = b.getInt("bucket", 100);
        j.col = b.getInt("col", 0);
        j.row = b.getInt("row", 0);
        j.screenW = b.getInt("screenW", 1080);
        j.prio = prio;
        synchronized (lock) {
            j.seq = seq++;
            queue.add(j);
            lock.notifyAll();
        }
    }

    private void enqueueOpen(ParcelFileDescriptor fd, Messenger reply) {
        Job j = new Job();
        j.reply = reply;
        j.fd = fd;
        j.type = JobType.OPEN;
        j.prio = -100;
        synchronized (lock) {
            clearQueue();
            j.seq = seq++;
            queue.add(j);
            lock.notifyAll();
        }
    }

    private void purgeStale() {
        synchronized (lock) {
            java.util.Iterator<Job> it = queue.iterator();
            while (it.hasNext()) {
                Job j = it.next();
                if (j.type != JobType.OPEN && j.gen < gen) it.remove();
            }
        }
    }

    // ---- worker ----

    private void startWorker() {
        if (worker != null) return;
        worker = new Thread(new Runnable() {
            public void run() {
                while (true) {
                    Job j;
                    synchronized (lock) {
                        while (queue.isEmpty() && !stopped) {
                            try { lock.wait(); } catch (InterruptedException ignored) {}
                        }
                        if (stopped) { closeBook(); return; }
                        j = queue.poll();
                    }
                    if (j == null) continue;
                    if (!j.reply.equals(owner)) {
                        if (j.fd != null) try { j.fd.close(); } catch (java.io.IOException ignored) {}
                        continue;
                    }
                    client = j.reply;
                    try {
                        runJob(j);
                    } catch (Throwable t) {
                        Log.e(TAG, "job " + j.type + " page " + j.page, t);
                        if (j.type == JobType.OPEN) sendError(L.t("تعذّر فتح الكتاب: ") + t.getClass().getSimpleName());
                    }
                }
            }
        }, "waqfat-render");
        worker.setPriority(Thread.NORM_PRIORITY - 1);
        worker.start();
    }

    private void runJob(Job j) {
        switch (j.type) {
            case JobType.OPEN: doOpen(j.fd); break;
            case JobType.SIZE: doSize(j); break;
            case JobType.TILE:
                if (j.gen < gen) return;
                doTile(j);
                break;
            case JobType.THUMB:
                if (j.gen < gen) return;
                doThumb(j);
                break;
        }
    }

    private void doOpen(ParcelFileDescriptor fd) {
        closeBook();
        docW = 438f; docH = 643f;
        long t0 = System.nanoTime();
        try {
            if (fd == null) { sendError(L.t("لم يصل ملف الكتاب")); return; }
            pfd = fd;
            renderer = new PdfRenderer(pfd);
            pageCount = renderer.getPageCount();
        } catch (Throwable t) {
            Log.e(TAG, "open failed", t);
            sendError(L.t("تعذّر فتح الكتاب: ") + t.getClass().getSimpleName());
            return;
        }
        Log.i(TAG, "OPEN pageCount=" + pageCount + " ms=" + ms(t0) + " pid=" + android.os.Process.myPid());
        sendReady();
    }

    private float docW = 438f, docH = 643f;

    private float wOf(PdfRenderer.Page p) {
        float w = p.getWidth();
        if (w > 0) { docW = w; return w; }
        return docW;
    }

    private float hOf(PdfRenderer.Page p) {
        float h = p.getHeight();
        if (h > 0) { docH = h; return h; }
        return docH;
    }

    private void doSize(Job j) {
        if (renderer == null) return;
        try {
            PdfRenderer.Page p = page(j.page);
            Bundle b = new Bundle();
            b.putInt("page", j.page);
            b.putFloat("w", wOf(p));
            b.putFloat("h", hOf(p));
            send(S_SIZE, b);
            Log.i(TAG, "SIZE p" + j.page + " " + wOf(p) + "x" + hOf(p));
        } catch (Throwable t) { Log.w(TAG, "size " + j.page, t); }
    }

    /** Night is an inversion of the rendered pixels, not a tint over them: the scan is
     *  1-bit, so inverting keeps every stroke and flips paper and ink. Sepia warms the
     *  paper without touching the contrast of the text. */
    private static final Paint INVERT = new Paint();
    private static final Paint SEPIA = new Paint();
    static {
        INVERT.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                -1, 0, 0, 0, 255,
                 0, -1, 0, 0, 255,
                 0, 0, -1, 0, 255,
                 0, 0, 0, 1, 0})));
        SEPIA.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                1f, 0, 0, 0, 0,
                0, 0.968f, 0, 0, 5,
                0, 0, 0.862f, 0, 13,
                0, 0, 0, 1, 0})));
    }

    private Bitmap finish(Bitmap bmp, int mode) {
        if (mode == 0) return bmp;
        Bitmap out = Bitmap.createBitmap(bmp.getWidth(), bmp.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawBitmap(bmp, 0, 0, mode == 2 ? INVERT : SEPIA);
        bmp.recycle();
        return out;
    }

    private void doTile(Job j) {
        if (renderer == null) return;
        long t0 = System.nanoTime();
        PdfRenderer.Page p = page(j.page);
        float wpt = wOf(p), hpt = hOf(p);
        float scale = (j.screenW * (j.bucket / 100f)) / wpt;
        int fullW = Math.round(wpt * scale);
        int fullH = Math.round(hpt * scale);
        int x0 = j.col * TILE, y0 = j.row * TILE;
        int w = Math.min(TILE, fullW - x0);
        int h = Math.min(TILE, fullH - y0);
        if (w <= 0 || h <= 0) return;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(0xFFFFFFFF);
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate(-x0, -y0);
        p.render(bmp, new Rect(0, 0, w, h), m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        bmp = finish(bmp, j.mode);
        Bundle b = new Bundle();
        b.putInt("gen", j.gen);
        b.putInt("page", j.page);
        b.putInt("bucket", j.bucket);
        b.putInt("col", j.col);
        b.putInt("row", j.row);
        b.putParcelable("bmp", bmp);
        send(S_TILE, b);
        Log.i(TAG, "TILE p" + j.page + " b" + j.bucket + " " + j.col + "," + j.row + " " + w + "x" + h
                + " ms=" + ms(t0));
    }

    private void doThumb(Job j) {
        if (renderer == null) return;
        long t0 = System.nanoTime();
        PdfRenderer.Page p = page(j.page);
        int target = Math.max(240, j.screenW / 2);
        float scale = Math.min(target / wOf(p), 1600f / hOf(p));
        int w = Math.max(1, Math.round(wOf(p) * scale));
        int h = Math.max(1, Math.round(hOf(p) * scale));
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(0xFFFFFFFF);
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        p.render(bmp, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        bmp = finish(bmp, j.mode);
        Bundle b = new Bundle();
        b.putInt("gen", j.gen);
        b.putInt("page", j.page);
        b.putParcelable("bmp", bmp);
        send(S_THUMB, b);
        Log.i(TAG, "THUMB p" + j.page + " " + w + "x" + h + " pt=" + p.getWidth() + "x" + p.getHeight()
                + " target=" + target + " ms=" + ms(t0));
    }

    /** One page open at a time, kept open across tiles of the same page. */
    private PdfRenderer.Page page(int idx) {
        if (openPage != null && openIdx == idx) return openPage;
        if (openPage != null) { openPage.close(); openPage = null; openIdx = -1; }
        openPage = renderer.openPage(idx);
        openIdx = idx;
        openWpt = openPage.getWidth();
        openHpt = openPage.getHeight();
        Log.i(TAG, "PAGEOPEN " + idx + " " + openWpt + "x" + openHpt);
        return openPage;
    }

    private void sendReady() {
        Bundle b = new Bundle();
        b.putInt("count", pageCount);
        send(S_READY, b);
    }

    private void sendError(String s) {
        Bundle b = new Bundle();
        b.putString("msg", s);
        send(S_ERROR, b);
    }

    private void send(int what, Bundle b) {
        if (stopped || client == null || !client.equals(owner)) { Log.w(TAG, "no client for " + what); return; }
        try {
            Message m = Message.obtain(null, what);
            m.setData(b);
            client.send(m);
        } catch (RemoteException e) {
            Log.w(TAG, "client gone");
            client = null;
        } catch (Throwable t) {
            Log.w(TAG, "send failed", t);
        }
    }

    private static long ms(long t0) { return (System.nanoTime() - t0) / 1000000L; }
}
