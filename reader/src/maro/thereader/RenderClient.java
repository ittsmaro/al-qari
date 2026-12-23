package maro.thereader;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.util.Log;

/** Talks to the render process. Requests are fire-and-forget; results arrive on the main thread. */
public class RenderClient {

    private static final String TAG = "WaqfatClient";

    public interface Listener {
        void onReady(int pageCount);
        void onError(String msg);
        void onTile(int gen, int page, int bucket, int col, int row, Bitmap bmp);
        void onThumb(int gen, int page, Bitmap bmp);
        void onSize(int page, float w, float h);
    }

    private final Context ctx;
    private final Listener listener;
    private final Class<? extends RenderService> service;
    private int activeGen;
    private Messenger remote;
    private boolean binding;
    private boolean closed;
    private android.os.ParcelFileDescriptor doc;
    public boolean ready;

    private final Messenger local = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message msg) {
            if (closed) return;
            Bundle b = msg.getData();
            switch (msg.what) {
                case RenderService.S_READY:
                    ready = true;
                    listener.onReady(b.getInt("count", 0));
                    break;
                case RenderService.S_ERROR:
                    listener.onError(b.getString("msg", ""));
                    break;
                case RenderService.S_TILE: {
                    Bitmap bmp = b.getParcelable("bmp");
                    if (bmp != null) listener.onTile(b.getInt("gen"), b.getInt("page"), b.getInt("bucket"),
                            b.getInt("col"), b.getInt("row"), bmp);
                    break;
                }
                case RenderService.S_THUMB: {
                    Bitmap bmp = b.getParcelable("bmp");
                    if (bmp != null) listener.onThumb(b.getInt("gen"), b.getInt("page"), bmp);
                    break;
                }
                case RenderService.S_SIZE:
                    listener.onSize(b.getInt("page"), b.getFloat("w", 439f), b.getFloat("h", 644f));
                    break;
            }
        }
    });

    private final ServiceConnection conn = new ServiceConnection() {
        public void onServiceConnected(ComponentName n, IBinder binder) {
            remote = new Messenger(binder);
            binding = false;
            Log.i(TAG, "connected");
            sendMode();
            if (doc != null) sendOpen();
        }
        public void onServiceDisconnected(ComponentName n) {
            remote = null;
            ready = false;
            Log.w(TAG, "disconnected");
        }
    };

    public RenderClient(Context c, Listener l) { this(c, l, RenderService.class); }

    public RenderClient(Context c, Listener l, Class<? extends RenderService> type) {
        service = type;
        ctx = c.getApplicationContext();
        listener = l;
    }

    public void connect() {
        if (remote != null || binding) return;
        binding = true;
        Intent i = new Intent(ctx, service);
        try {
            if (!ctx.bindService(i, conn, Context.BIND_AUTO_CREATE)) throw new IllegalStateException("service unavailable");
        } catch (Throwable t) {
            binding = false;
            Log.e(TAG, "bind failed", t);
            listener.onError("bind: " + t.getMessage());
        }
    }

    /** Hands the already-open book to the render process. */
    public void setDocument(android.os.ParcelFileDescriptor fd) {
        doc = fd;
        if (remote != null) sendOpen();
    }

    private void sendOpen() {
        Bundle b = new Bundle();
        b.putParcelable("fd", doc);
        send(RenderService.C_OPEN, b);
    }

    public void disconnect() {
        closed = true;
        if (doc != null) { try { doc.close(); } catch (java.io.IOException ignored) {} doc = null; }
        try { ctx.unbindService(conn); } catch (Throwable ignored) {}
        remote = null;
        ready = false;
        binding = false;
    }

    private int mode = 0;

    /** 0 light, 1 sepia, 2 night: how the page itself is drawn. */
    public void setMode(int m) {
        mode = m;
        sendMode();
    }

    private void sendMode() {
        if (remote == null) return;
        Bundle b = new Bundle();
        b.putInt("mode", mode);
        send(RenderService.C_DARK, b);
    }

    public void requestSize(int page) {
        Bundle b = new Bundle();
        b.putInt("page", page);
        b.putInt("gen", activeGen);
        send(RenderService.C_SIZE, b);
    }

    public void setActive(int gen, int page, int bucket) {
        activeGen = gen;
        Bundle b = new Bundle();
        b.putInt("gen", gen);
        b.putInt("page", page);
        b.putInt("bucket", bucket);
        send(RenderService.C_ACTIVE, b);
    }

    public void requestTile(int gen, int page, int bucket, int col, int row, int screenW, int prio) {
        Bundle b = new Bundle();
        b.putInt("gen", gen);
        b.putInt("page", page);
        b.putInt("bucket", bucket);
        b.putInt("col", col);
        b.putInt("row", row);
        b.putInt("screenW", screenW);
        b.putInt("prio", prio);
        b.putInt("mode", mode);
        send(RenderService.C_TILE, b);
    }

    public void requestThumb(int gen, int page, int screenW, int prio) {
        Bundle b = new Bundle();
        b.putInt("gen", gen);
        b.putInt("page", page);
        b.putInt("screenW", screenW);
        b.putInt("prio", prio);
        b.putInt("mode", mode);
        send(RenderService.C_THUMB, b);
    }

    private void send(int what, Bundle b) {
        if (remote == null) { Log.w(TAG, "send " + what + " with no remote"); return; }
        try {
            Message m = Message.obtain(null, what);
            m.setData(b);
            m.replyTo = local;
            remote.send(m);
            if (what == RenderService.C_OPEN) Log.i(TAG, "sent OPEN");
        } catch (RemoteException e) {
            remote = null;
            ready = false;
        }
    }
}
