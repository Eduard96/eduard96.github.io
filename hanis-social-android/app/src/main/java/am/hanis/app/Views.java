package am.hanis.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/** Рисованные элементы: кольцо доверия, аватар, знак HANIS, точки, сливающиеся в одну, стрелка команды. */
final class Views {
    private Views() {}

    static int trustColor(int t) {
        return t >= 75 ? Ui.OK : t >= 45 ? Ui.WARN : Ui.BAD;
    }

    static String trustLabel(int t) {
        return t >= 75 ? "Высокое доверие" : t >= 45 ? "Среднее доверие" : "Низкое доверие";
    }

    /** Кольцо с числом доверия. */
    static final class TrustRing extends View {
        private int value;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean small;

        TrustRing(Context c, int value, boolean small) {
            super(c);
            this.value = value;
            this.small = small;
        }

        void set(int v) { value = v; invalidate(); }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), s = Math.min(w, h);
            float sw = s * (small ? 0.12f : 0.085f);
            RectF r = new RectF((w - s) / 2 + sw, (h - s) / 2 + sw, (w + s) / 2 - sw, (h + s) / 2 - sw);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(sw);
            p.setColor(Ui.LINE);
            c.drawArc(r, 0, 360, false, p);
            p.setColor(trustColor(value));
            c.drawArc(r, -90, 360f * value / 100f, false, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.TEXT);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(s * (small ? 0.36f : 0.3f));
            c.drawText(String.valueOf(value), w / 2, h / 2 + p.getTextSize() * 0.35f, p);
        }
    }

    /** Круг с первой буквой имени, цвет из имени. */
    static final class Avatar extends View {
        private final String name;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Avatar(Context c, String name) {
            super(c);
            this.name = name == null || name.isEmpty() ? "?" : name;
        }

        static int color(String n) {
            float[] hsv = {(Math.abs(n.hashCode()) % 360), 0.38f, 0.78f};
            return Color.HSVToColor(hsv);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2;
            p.setColor(color(name));
            c.drawCircle(w / 2, h / 2, r, p);
            p.setColor(Ui.BG);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(r * 1.05f);
            c.drawText(name.substring(0, 1).toUpperCase(), w / 2, h / 2 + r * 0.37f, p);
        }
    }

    /** Знак HANIS: кольцо и точка в центре. */
    static final class Logo extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Logo(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), s = Math.min(w, h);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(s * 0.11f);
            p.setColor(Ui.OK);
            c.drawCircle(w / 2, h / 2, s * 0.38f, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.WARN);
            c.drawCircle(w / 2, h / 2, s * 0.15f, p);
        }
    }

    /** Много разноцветных точек сходятся в одну — «у каждого свой путь, место одно». */
    static final class Dots extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] ang, dist, sz, spd;
        private final int[] col;
        private final long start = SystemClock.uptimeMillis();

        Dots(Context c) {
            super(c);
            int n = 46;
            ang = new float[n]; dist = new float[n]; sz = new float[n]; spd = new float[n]; col = new int[n];
            java.util.Random r = new java.util.Random(7);
            int[] pal = {Ui.OK, Ui.WARN, Ui.BAD, Color.rgb(140, 170, 230), Color.rgb(200, 160, 220), Color.rgb(230, 220, 190)};
            for (int i = 0; i < n; i++) {
                ang[i] = (float) (r.nextFloat() * Math.PI * 2);
                dist[i] = 0.55f + r.nextFloat() * 0.45f;
                sz[i] = 0.012f + r.nextFloat() * 0.018f;
                spd[i] = 0.7f + r.nextFloat() * 0.6f;
                col[i] = pal[r.nextInt(pal.length)];
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), s = Math.min(w, h) / 2;
            float t = ((SystemClock.uptimeMillis() - start) % 6000) / 6000f;
            for (int i = 0; i < ang.length; i++) {
                float k = Math.min(1, t * 1.5f * spd[i]);
                float e = 1 - (1 - k) * (1 - k) * (1 - k);
                float d = dist[i] * (1 - e);
                float a = ang[i] + e * 1.2f;
                float x = w / 2 + (float) Math.cos(a) * d * s, y = h / 2 + (float) Math.sin(a) * d * s;
                p.setColor(col[i]);
                p.setAlpha((int) (255 * (1 - Math.max(0, t - 0.8f) * 5)));
                c.drawCircle(x, y, sz[i] * s * 2 * (1 - e * 0.5f), p);
            }
            float g = Math.max(0, (t - 0.55f) / 0.45f);
            if (g > 0) {
                p.setColor(Ui.WARN);
                p.setAlpha((int) (255 * Math.min(1, g * 2)));
                c.drawCircle(w / 2, h / 2, s * 0.09f * (0.6f + g * 0.4f), p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(s * 0.03f);
                p.setColor(Ui.OK);
                p.setAlpha((int) (255 * Math.min(1, g * 1.5f)));
                c.drawCircle(w / 2, h / 2, s * (0.18f + g * 0.06f), p);
                p.setStyle(Paint.Style.FILL);
            }
            postInvalidateOnAnimation();
        }
    }

    /** Команда во время записи: стрелка, подпись и полоска времени. */
    static final class Challenge extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int dir = -1;          // 0 влево 1 вправо 2 вверх 3 вниз
        float progress;
        String text = "";
        int result = -1;       // показать итог предыдущей команды

        Challenge(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (dir >= 0) {
                float cx = w / 2, cy = h * 0.42f, L = Math.min(w, h) * 0.16f;
                c.save();
                c.rotate(dir == 0 ? 180 : dir == 1 ? 0 : dir == 2 ? -90 : 90, cx, cy);
                float shift = (float) Math.sin(progress * Math.PI * 4) * L * 0.18f;
                Path a = new Path();
                a.moveTo(cx - L + shift, cy - L * 0.18f);
                a.lineTo(cx + L * 0.25f + shift, cy - L * 0.18f);
                a.lineTo(cx + L * 0.25f + shift, cy - L * 0.5f);
                a.lineTo(cx + L + shift, cy);
                a.lineTo(cx + L * 0.25f + shift, cy + L * 0.5f);
                a.lineTo(cx + L * 0.25f + shift, cy + L * 0.18f);
                a.lineTo(cx - L + shift, cy + L * 0.18f);
                a.close();
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.argb(215, 232, 184, 106));
                c.drawPath(a, p);
                c.restore();
                p.setColor(Color.argb(120, 0, 0, 0));
                float bw = w * 0.6f, by = cy + L * 1.35f;
                c.drawRoundRect(new RectF(cx - bw / 2, by, cx + bw / 2, by + 10), 5, 5, p);
                p.setColor(Ui.WARN);
                c.drawRoundRect(new RectF(cx - bw / 2, by, cx - bw / 2 + bw * progress, by + 10), 5, 5, p);
                p.setColor(Color.WHITE);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextSize(Math.min(w, h) * 0.06f);
                p.setShadowLayer(8, 0, 0, Color.BLACK);
                c.drawText(text, cx, by + p.getTextSize() * 1.8f, p);
                p.clearShadowLayer();
            } else if (result >= 0) {
                p.setTextAlign(Paint.Align.CENTER);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                p.setTextSize(Math.min(w, h) * 0.22f);
                p.setColor(result == 2 ? Ui.OK : result == 1 ? Ui.WARN : Ui.BAD);
                p.setShadowLayer(10, 0, 0, Color.BLACK);
                c.drawText(result == 2 ? "✓" : result == 1 ? "◐" : "✗", w / 2, h * 0.46f, p);
                p.clearShadowLayer();
            }
        }
    }
}
