package am.hanis.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.LruCache;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.io.File;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Кадр момента: живая многослойная сцена (демо) или видео с телефона. Один и тот же пульт для обоих. */
final class Media {
    private Media() {}

    interface Play {
        void play();
        void pause();
        boolean playing();
        float progress();
        int seconds();
        void sound(boolean on);
    }

    static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    static final Handler UI = new Handler(Looper.getMainLooper());

    /** live — слои движутся; big — полный размер, иначе половинный. */
    static View of(Context c, Item t, boolean live, boolean big, float radiusDp) {
        View v;
        if (t.scene != null) v = new Scene(c, t.scene, t.dur, live, big);
        else if (big) v = new Clip(c, t.post.dir, t.dur);
        else {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(0xFF20222E);
            File d = t.post.dir;
            POOL.execute(() -> { Bitmap b = Social.thumb(d); if (b != null) UI.post(() -> iv.setImageBitmap(b)); });
            v = iv;
        }
        if (radiusDp > 0) round(v, radiusDp);
        return v;
    }

    static void round(View v, float radiusDp) {
        v.setClipToOutline(true);
        final float r = Ui.dp(v.getContext(), radiusDp);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View w, android.graphics.Outline o) { o.setRoundRect(0, 0, w.getWidth(), w.getHeight(), r); }
        });
    }

    // ---------- сцена ----------
    private static final Map<String, Integer> LAYERS = new HashMap<>();
    /** где по высоте центр, если кадр горизонтальный */
    private static final Map<String, Float> FOCUS = new HashMap<>();
    static {
        String[] n = {"sunset", "mind", "ararat", "sky", "book", "night", "tree", "flowers", "blue", "storm", "love"};
        int[] l = {4, 3, 4, 4, 3, 3, 3, 4, 3, 3, 3};
        float[] f = {.53f, .485f, .50f, .55f, .56f, .62f, .53f, .62f, .47f, .46f, .52f};
        for (int i = 0; i < n.length; i++) { LAYERS.put(n[i], l[i]); FOCUS.put(n[i], f[i]); }
    }

    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(110 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount() / 1024; }
    };

    static Bitmap layer(Context c, String scene, int i, int sample) {
        String k = scene + i + "/" + sample;
        Bitmap b = cache.get(k);
        if (b != null) return b;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        try (InputStream in = c.getAssets().open("scenes/" + scene + "/" + i + ".webp")) {
            b = BitmapFactory.decodeStream(in, null, o);
        } catch (Exception ignored) { }
        if (b != null) cache.put(k, b);
        return b;
    }

    static final class Scene extends View implements Play {
        private final String name;
        private final int sample, n, dur;
        private final boolean live;
        private final Bitmap[] l;
        private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Matrix m = new Matrix();
        private long base = SystemClock.uptimeMillis(), stopped = -1;
        float focus;

        Scene(Context c, String name, int dur, boolean live, boolean big) {
            super(c);
            this.name = name;
            this.live = live;
            this.dur = Math.max(1, dur);
            sample = big ? 1 : 2;
            n = LAYERS.containsKey(name) ? LAYERS.get(name) : 1;
            l = new Bitmap[n];
            focus = FOCUS.containsKey(name) ? FOCUS.get(name) : .5f;
            Context a = c.getApplicationContext();
            POOL.execute(() -> {
                Bitmap[] g = new Bitmap[n];
                for (int i = 0; i < n; i++) g[i] = layer(a, name, i, sample);
                UI.post(() -> { System.arraycopy(g, 0, l, 0, n); setAlpha(.0f); animate().alpha(1).setDuration(160); invalidate(); });
            });
        }

        private long now() { return (stopped >= 0 ? stopped : SystemClock.uptimeMillis()) - base; }

        @Override public void play() { if (stopped >= 0) { base += SystemClock.uptimeMillis() - stopped; stopped = -1; invalidate(); } }
        @Override public void pause() { if (stopped < 0) stopped = SystemClock.uptimeMillis(); }
        @Override public boolean playing() { return stopped < 0; }
        @Override public float progress() { return (now() % (dur * 1000L)) / (dur * 1000f); }
        @Override public int seconds() { return dur; }
        @Override public void sound(boolean on) { }

        @Override
        protected void onDraw(Canvas c) {
            if (l[0] == null) { c.drawColor(0xFF20222E); return; }
            float w = getWidth(), h = getHeight(), t = live ? now() / 1000f : 0;
            // камера плавно ходит в сторону и чуть приближается: ближнее смещается сильнее дальнего
            float cam = (float) Math.sin(t * 2 * Math.PI / 16), dol = (float) (1 - Math.cos(t * 2 * Math.PI / 23)) / 2;
            for (int i = 0; i < n; i++) {
                Bitmap b = l[i];
                if (b == null) continue;
                float near = n == 1 ? 0 : i / (float) (n - 1);
                float s = Math.max(w / b.getWidth(), h / b.getHeight()) * (1.09f + dol * (.012f + .05f * near));
                float bw = b.getWidth() * s, bh = b.getHeight() * s;
                float x = (w - bw) / 2 + cam * w * (.008f + .026f * near);
                float y = h / 2 - bh * (h > w * 1.2f ? .5f : focus);
                y = Math.min(0, Math.max(h - bh, y));
                m.setScale(s, s);
                m.postTranslate(x, y);
                c.drawBitmap(b, m, p);
            }
            if (live && stopped < 0) postInvalidateOnAnimation();
        }
    }

    // ---------- видео с телефона ----------
    static final class Clip extends FrameLayout implements Play, TextureView.SurfaceTextureListener {
        private final File video;
        private final int dur;
        private final TextureView tv;
        private MediaPlayer mp;
        private boolean ready, want, snd;

        Clip(Context c, File dir, int dur) {
            super(c);
            this.dur = Math.max(1, dur);
            setBackgroundColor(Color.BLACK);
            ImageView poster = new ImageView(c);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(poster, new LayoutParams(-1, -1));
            POOL.execute(() -> { Bitmap b = Social.thumb(dir); if (b != null) UI.post(() -> poster.setImageBitmap(b)); });
            video = new File(dir, "video.mp4");
            tv = new TextureView(c);
            tv.setOpaque(false);
            tv.setSurfaceTextureListener(this);
            addView(tv, new LayoutParams(-1, -1, Gravity.CENTER));
        }

        private void fit() {
            if (mp == null || !ready || mp.getVideoWidth() <= 0 || tv.getWidth() <= 0) return;
            float w = tv.getWidth(), h = tv.getHeight(), vw = mp.getVideoWidth(), vh = mp.getVideoHeight(), s = Math.max(w / vw, h / vh);
            Matrix k = new Matrix();
            k.setScale(vw * s / w, vh * s / h, w / 2, h / 2);
            tv.setTransform(k);
        }

        @Override public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
            try {
                mp = new MediaPlayer();
                mp.setDataSource(video.getAbsolutePath());
                mp.setSurface(new Surface(st));
                mp.setLooping(true);
                mp.setOnErrorListener((x, a, b) -> true);
                mp.setOnPreparedListener(x -> { if (mp != x) return; ready = true; fit(); sound(snd); if (want) x.start(); else x.seekTo(1); });
                mp.prepareAsync();
            } catch (Exception e) { mp = null; }
        }
        @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) { fit(); }
        @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
            ready = false;
            if (mp != null) mp.release();
            mp = null;
            return true;
        }
        @Override public void onSurfaceTextureUpdated(SurfaceTexture st) { }

        @Override public void play() { want = true; if (ready) mp.start(); }
        @Override public void pause() { want = false; if (ready && mp.isPlaying()) mp.pause(); }
        @Override public boolean playing() { return want; }
        @Override public float progress() { return ready && mp.getDuration() > 0 ? mp.getCurrentPosition() / (float) mp.getDuration() : 0; }
        @Override public int seconds() { return ready && mp.getDuration() > 0 ? Math.max(1, mp.getDuration() / 1000) : dur; }
        @Override public void sound(boolean on) { snd = on; if (ready) mp.setVolume(on ? 1 : 0, on ? 1 : 0); }
    }
}
