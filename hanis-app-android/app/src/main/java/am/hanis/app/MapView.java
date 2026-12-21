package am.hanis.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.LruCache;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.OverScroller;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Карта чувств: подложка OpenStreetMap, поверх неё цветные поля чувств по местам. */
final class MapView extends View {
    /** Точка карты: момент или «чувствую здесь». */
    static final class Pt { double lat, lon; int[] f = new int[Feel.values().length]; Item item; Store.Sense sense; double wx, wy; }

    static final class Group {
        final List<Pt> pts = new ArrayList<>();
        final int[] f = new int[Feel.values().length];
        float x, y;

        List<Feel> top() {
            List<Feel> l = new ArrayList<>();
            for (Feel q : Feel.values()) if (f[q.ordinal()] > 0) l.add(q);
            Collections.sort(l, (a, b) -> f[b.ordinal()] - f[a.ordinal()]);
            return l;
        }
        int sum() { int s = 0; for (int v : f) s += v; return s; }
    }

    interface Tap { void on(Group g); }

    private static final ExecutorService NET = Executors.newFixedThreadPool(2);
    private static final LruCache<String, Bitmap> tiles = new LruCache<String, Bitmap>(40 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount() / 1024; }
    };
    private static final Set<String> asked = Collections.synchronizedSet(new HashSet<>());
    private static final int T = 256;

    private final float d;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final Pal pal;
    private final Tap tap;
    private final OverScroller fling;
    private final GestureDetector gd;
    private final ScaleGestureDetector sd;
    private List<Pt> pts = new ArrayList<>();
    private List<Group> groups = new ArrayList<>();
    private double cx, cy, z;                      // центр в долях мира 0..1, масштаб
    double[] me;                                   // широта, долгота
    private long born = android.os.SystemClock.uptimeMillis();

    MapView(Context c, Pal pal, Tap tap) {
        super(c);
        this.pal = pal;
        this.tap = tap;
        d = getResources().getDisplayMetrics().density;
        look(40.35, 44.55, 7.6);
        ColorMatrix m = new ColorMatrix(pal.dark
                ? new float[]{-.24f, -.40f, -.08f, 0, 200, -.24f, -.40f, -.08f, 0, 203, -.22f, -.38f, -.10f, 0, 224, 0, 0, 0, 1, 0}
                : new float[]{.62f, .28f, .06f, 0, 10, .18f, .72f, .06f, 0, 9, .18f, .28f, .50f, 0, 16, 0, 0, 0, 1, 0});
        tp.setColorFilter(new ColorMatrixColorFilter(m));
        fling = new OverScroller(c);
        gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { fling.forceFinished(true); return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) { move(dx, dy); return true; }
            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                fx = fy = 0;
                fling.fling(0, 0, (int) -vx, (int) -vy, -40000, 40000, -40000, 40000);
                postInvalidateOnAnimation();
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) { zoom(e.getX(), e.getY(), 1); return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                Group best = null;
                float bd = 44 * d;
                for (Group g : groups) { float q = (float) Math.hypot(g.x - e.getX(), g.y - e.getY()); if (q < bd) { bd = q; best = g; } }
                if (best != null) MapView.this.tap.on(best);
                return true;
            }
        });
        sd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector s) { zoom(s.getFocusX(), s.getFocusY(), Math.log(s.getScaleFactor()) / Math.log(2)); return true; }
        });
    }

    private int fx, fy;

    static double wx(double lon) { return (lon + 180) / 360; }
    static double wy(double lat) { double s = Math.sin(Math.toRadians(lat)); return .5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI); }

    void look(double lat, double lon, double zoom) { cx = wx(lon); cy = wy(lat); z = zoom; invalidate(); }
    double lat() { return Math.toDegrees(2 * Math.atan(Math.exp((.5 - cy) * 2 * Math.PI)) - Math.PI / 2); }
    double lon() { return cx * 360 - 180; }
    double level() { return z; }

    /** Показать все точки сразу. */
    void fit() {
        if (pts.isEmpty()) return;
        double a = 1, b = 0, c = 1, e = 0;
        for (Pt q : pts) { a = Math.min(a, q.wx); b = Math.max(b, q.wx); c = Math.min(c, q.wy); e = Math.max(e, q.wy); }
        cx = (a + b) / 2;
        cy = (c + e) / 2;
        double w = Math.max(b - a, 1e-6), h = Math.max(e - c, 1e-6), px = T * d * .75;
        z = Math.max(5, Math.min(14.5, Math.log(Math.min((getWidth() - 110 * d) / (w * px), (getHeight() - 280 * d) / (h * px))) / Math.log(2)));
        invalidate();
    }

    void set(List<Pt> l) {
        for (Pt q : l) { q.wx = wx(q.lon); q.wy = wy(q.lat); }
        pts = l;
        born = android.os.SystemClock.uptimeMillis();
        invalidate();
    }

    private double world() { return T * d * .75 * Math.pow(2, z); }

    private void move(float dx, float dy) {
        double w = world();
        cx = Math.max(0, Math.min(1, cx + dx / w));
        cy = Math.max(.02, Math.min(.98, cy + dy / w));
        invalidate();
    }

    private void zoom(float x, float y, double dz) {
        double w0 = world(), ax = cx + (x - getWidth() / 2f) / w0, ay = cy + (y - getHeight() / 2f) / w0;
        z = Math.max(4, Math.min(18, z + dz));
        double w = world();
        cx = ax - (x - getWidth() / 2f) / w;
        cy = ay - (y - getHeight() / 2f) / w;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        sd.onTouchEvent(e);
        if (!sd.isInProgress()) gd.onTouchEvent(e);
        return true;
    }

    @Override
    public void computeScroll() {
        if (fling.computeScrollOffset()) {
            move(fling.getCurrX() - fx, fling.getCurrY() - fy);
            fx = fling.getCurrX();
            fy = fling.getCurrY();
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(pal.dark ? 0xFF11131F : 0xFFEDEDF3);
        float w = getWidth(), h = getHeight();
        double W = world(), x0 = cx * W - w / 2, y0 = cy * W - h / 2;
        int iz = Math.max(0, Math.min(18, (int) Math.round(z)));
        double n = Math.pow(2, iz), ts = W / n;
        int ax = (int) Math.floor(x0 / ts), bx = (int) Math.floor((x0 + w) / ts), ay = (int) Math.floor(y0 / ts), by = (int) Math.floor((y0 + h) / ts);
        RectF r = new RectF();
        for (int ty = Math.max(0, ay); ty <= Math.min(n - 1, by); ty++)
            for (int tx = Math.max(0, ax); tx <= Math.min(n - 1, bx); tx++) {
                r.set((float) (tx * ts - x0), (float) (ty * ts - y0), (float) ((tx + 1) * ts - x0) + .6f, (float) ((ty + 1) * ts - y0) + .6f);
                Bitmap b = tiles.get(iz + "/" + tx + "/" + ty);
                if (b != null) { c.drawBitmap(b, null, r, tp); continue; }
                ask(iz, tx, ty);
                for (int up = 1; up <= 4 && iz - up >= 0; up++) {      // пока грузится — крупная родительская плитка
                    Bitmap q = tiles.get((iz - up) + "/" + (tx >> up) + "/" + (ty >> up));
                    if (q == null) continue;
                    int k = 1 << up, s = T / k, sx = (tx % k) * s, sy = (ty % k) * s;
                    c.drawBitmap(q, new android.graphics.Rect(sx, sy, sx + s, sy + s), r, tp);
                    break;
                }
            }

        // соседние точки складываются в одно поле
        float join = 46 * d;
        List<Group> gs = new ArrayList<>();
        for (Pt q : pts) {
            float x = (float) (q.wx * W - x0), y = (float) (q.wy * W - y0);
            if (x < -120 * d || y < -120 * d || x > w + 120 * d || y > h + 120 * d) continue;
            Group g = null;
            for (Group o : gs) if (Math.hypot(o.x - x, o.y - y) < join) { g = o; break; }
            if (g == null) { g = new Group(); g.x = x; g.y = y; gs.add(g); }
            else { int k = g.pts.size(); g.x = (g.x * k + x) / (k + 1); g.y = (g.y * k + y) / (k + 1); }
            g.pts.add(q);
            for (int i = 0; i < g.f.length; i++) g.f[i] += q.f[i];
        }
        groups = gs;
        long now = android.os.SystemClock.uptimeMillis();
        float in = Math.min(1, (now - born) / 600f), t = now / 1000f;
        p.setStyle(Paint.Style.FILL);
        for (Group g : gs) {
            List<Feel> l = g.top();
            int sum = Math.max(1, g.sum());
            float R = (float) (52 + 9 * Math.log10(1 + sum) + 7 * Math.min(4, g.pts.size() - 1)) * d * (.7f + .3f * in);
            for (int i = Math.min(4, l.size()) - 1; i >= 0; i--) {
                Feel f = l.get(i);
                float sh = g.f[f.ordinal()] / (float) sum, a = i * 2.2f + g.pts.get(0).f[0] % 6 + t * .12f;
                float ox = i == 0 ? 0 : (float) Math.cos(a) * R * .42f, oy = i == 0 ? 0 : (float) Math.sin(a) * R * .42f;
                float rr = R * (.55f + .6f * (float) Math.sqrt(sh)) * (1 + .025f * (float) Math.sin(t * 1.3f + i));
                int col = f.color & 0xFFFFFF, al = Math.round((150 + 90 * sh) * in);
                p.setShader(new RadialGradient(g.x + ox, g.y + oy, rr, new int[]{al << 24 | col, (al * 6 / 10) << 24 | col, col}, new float[]{0, .45f, 1}, Shader.TileMode.CLAMP));
                c.drawCircle(g.x + ox, g.y + oy, rr, p);
            }
            p.setShader(null);
        }
        if (me != null) {
            float x = (float) (wx(me[1]) * W - x0), y = (float) (wy(me[0]) * W - y0), k = (t % 2) / 2;
            p.setColor(((int) (90 * (1 - k)) << 24) | 0x5DB4FF);
            c.drawCircle(x, y, (8 + 20 * k) * d, p);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(x, y, 8 * d, p);
            p.setColor(0xFF3D8BFF);
            c.drawCircle(x, y, 5.6f * d, p);
        }
        for (Group g : gs) {
            List<Feel> l = g.top();
            Feel f = l.isEmpty() ? Feel.OTHER : l.get(0);
            float s = (g.pts.size() > 1 ? 40 : 34) * d;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x59000000);
            c.drawCircle(g.x, g.y + 1.5f * d, s * .5f, p);
            c.save();
            c.translate(g.x - s / 2, g.y - s / 2);
            c.scale(s / 100, s / 100);
            Feel.Face.draw(c, f, p, path);
            c.restore();
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            if (g.pts.size() > 1) {
                p.setColor(0xFF5B48F5);
                c.drawCircle(g.x + s * .42f, g.y - s * .40f, 9.5f * d, p);
                p.setColor(0xFFFFFFFF);
                p.setTypeface(Fonts.w(getContext(), 700));
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(11 * d);
                c.drawText(String.valueOf(g.pts.size()), g.x + s * .42f, g.y - s * .40f + 4 * d, p);
            }
        }
        p.setTypeface(Fonts.w(getContext(), 500));
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(10 * d);
        p.setColor(pal.dark ? 0xB3C9CCE4 : 0xB3303348);
        c.drawText("© OpenStreetMap", 12 * d, h - 10 * d, p);
        if (!gs.isEmpty() || me != null) postInvalidateDelayed(in < 1 ? 16 : 50);
    }

    /** Плитка: память, диск (30 дней), сеть. */
    private void ask(int iz, int x, int y) {
        final String k = iz + "/" + x + "/" + y;
        if (!asked.add(k)) return;
        final File f = new File(getContext().getCacheDir(), "tiles/" + iz + "_" + x + "_" + y + ".png");
        NET.execute(() -> {
            Bitmap b = null;
            boolean fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < 30L * 86400_000;
            if (f.exists() && fresh) b = BitmapFactory.decodeFile(f.getPath());
            if (b == null) try {
                HttpURLConnection u = (HttpURLConnection) new URL("https://tile.openstreetmap.org/" + k + ".png").openConnection();
                u.setRequestProperty("User-Agent", "HANIS/4.0 (Android; am.hanis.feel; +https://eduard96.github.io)");
                u.setConnectTimeout(8000);
                u.setReadTimeout(8000);
                try (InputStream in = u.getInputStream()) {
                    ByteArrayOutputStream o = new ByteArrayOutputStream();
                    byte[] q = new byte[8192];
                    int n;
                    while ((n = in.read(q)) > 0) o.write(q, 0, n);
                    b = BitmapFactory.decodeByteArray(o.toByteArray(), 0, o.size());
                    if (b != null) Util.writeBytes(f, o.toByteArray());
                } finally { u.disconnect(); }
            } catch (Exception ignored) { }
            if (b == null && f.exists()) b = BitmapFactory.decodeFile(f.getPath());
            if (b != null) { tiles.put(k, b); asked.remove(k); }
            else Media.UI.postDelayed(() -> asked.remove(k), 15000);
            postInvalidate();
        });
    }
}
