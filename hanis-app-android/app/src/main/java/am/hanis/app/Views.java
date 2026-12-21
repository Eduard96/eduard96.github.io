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
        return t >= 75 ? 0xFF43D09A : t >= 45 ? Ui.WARN : Ui.BAD;
    }

    static String trustLabel(int t) {
        return t >= 75 ? "Высокое доверие" : t >= 45 ? "Среднее доверие" : "Низкое доверие";
    }

    /** Кольцо с числом доверия. */
    static final class TrustRing extends View {
        private int value;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean small;
        int ink = Ui.TEXT;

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
            p.setColor(ink);
            p.setTypeface(Fonts.b());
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
            float[] hsv = {(Math.abs(n.hashCode()) % 360), 0.42f, 0.86f};
            return Color.HSVToColor(hsv);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2;
            p.setColor(color(name));
            c.drawCircle(w / 2, h / 2, r, p);
            p.setColor(Ui.BG);
            p.setTypeface(Fonts.b());
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(r * 1.05f);
            c.drawText(name.substring(0, 1).toUpperCase(), w / 2, h / 2 + r * 0.37f, p);
        }
    }

    /** Знак HANIS: два поля восприятия сходятся, рядом живая точка. */
    static final class Logo extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Logo(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas c) {
            float h = getHeight(), r = h * .40f, y = h * .56f, x = r + 1;
            p.setColor(0xFF4A35E8);
            c.drawCircle(x, y, r, p);
            p.setColor(0xD98E7BFF);
            c.drawCircle(x + r * 1.05f, y, r, p);
            p.setColor(0xFF5DB4FF);
            c.drawCircle(x + r * 2.25f, y - r * .75f, r * .44f, p);
        }
    }

    static final int LOGO_HEART = 0, LOGO_PEOPLE = 1;

    /** Знаки разделов: сердце настроений и люди сообщества. */
    static final class Mark extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int kind;

        Mark(Context c, int kind) { super(c); this.kind = kind; }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight());
            c.save();
            c.translate((getWidth() - s) / 2, (getHeight() - s) / 2);
            c.scale(s / 24, s / 24);
            if (kind == LOGO_HEART) {
                p.setShader(new android.graphics.LinearGradient(2, 4, 22, 20, new int[]{0xFF6A58FF, 0xFFE86FB8, 0xFFFFB04D}, null, android.graphics.Shader.TileMode.CLAMP));
                c.drawPath(androidx.core.graphics.PathParser.createPathFromPathData("M12 21.4 C4.6 16 1.4 12.4 1.4 8.3 A5.7 5.7 0 0 1 12 5.4 A5.7 5.7 0 0 1 22.6 8.3 C22.6 12.4 19.4 16 12 21.4 Z"), p);
            } else {
                p.setColor(0xFFB3A6FF);
                c.drawCircle(16.6f, 7.4f, 3.5f, p);
                c.drawRoundRect(10.5f, 12.6f, 23, 20.6f, 5, 5, p);
                p.setColor(0xFF6E5BFF);
                c.drawCircle(8.2f, 7, 4.2f, p);
                c.drawRoundRect(.8f, 12.8f, 15.6f, 21.4f, 6, 6, p);
            }
            c.restore();
        }
    }

    /** Метка места. */
    static final class Pin extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Pin(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            float s = Math.min(getWidth() / 18f, getHeight() / 22f);
            c.save();
            c.scale(s, s);
            p.setColor(0xFF5A46F5);
            c.drawPath(androidx.core.graphics.PathParser.createPathFromPathData("M9 .8 A8 8 0 0 1 17 8.8 C17 14 9 21.4 9 21.4 C9 21.4 1 14 1 8.8 A8 8 0 0 1 9 .8 Z"), p);
            p.setColor(0xFFCFC8FF);
            c.drawCircle(9, 8.8f, 3.3f, p);
            c.restore();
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

    /** Мягкая подсказка во время записи: небольшая плашка со стрелкой; запись не останавливает. */
    static final class Challenge extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int dir = -1;          // 0 влево 1 вправо 2 вверх 3 вниз
        float progress;
        String text = "";
        int result = -1;       // итог предыдущей подсказки

        Challenge(Context c) { super(c); }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
            float cy = h * 0.2f;
            p.setTypeface(Fonts.b());
            p.setTextSize(14 * d);
            if (dir >= 0) {
                String arrow = Parallax.DIR_ARROWS[dir];
                float tw = p.measureText(text) + 52 * d, ph = 40 * d;
                RectF r = new RectF(w / 2 - tw / 2, cy - ph / 2, w / 2 + tw / 2, cy + ph / 2);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.argb(150, 0, 0, 0));
                c.drawRoundRect(r, ph / 2, ph / 2, p);
                p.setColor(Ui.WARN);
                c.drawRoundRect(new RectF(r.left + ph / 2, r.bottom - 3 * d, r.left + ph / 2 + (r.width() - ph) * progress, r.bottom - 1 * d), d, d, p);
                float sh = (float) Math.sin(progress * Math.PI * 6) * 3 * d;
                float ax = r.left + 22 * d + (dir == 0 ? -sh : dir == 1 ? sh : 0), ay = cy + 6 * d + (dir == 2 ? -sh : dir == 3 ? sh : 0);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(20 * d);
                c.drawText(arrow, ax, ay + 1 * d, p);
                p.setTextSize(14 * d);
                p.setColor(Color.WHITE);
                p.setTextAlign(Paint.Align.LEFT);
                c.drawText(text, r.left + 40 * d, cy + 5 * d, p);
            } else if (result >= 0) {
                String t = result == 2 ? "✓ сцена живая" : result == 1 ? "◐ почти" : "· продолжайте снимать";
                float tw = p.measureText(t) + 32 * d, ph = 36 * d;
                RectF r = new RectF(w / 2 - tw / 2, cy - ph / 2, w / 2 + tw / 2, cy + ph / 2);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Color.argb(150, 0, 0, 0));
                c.drawRoundRect(r, ph / 2, ph / 2, p);
                p.setColor(result == 2 ? Ui.OK : result == 1 ? Ui.WARN : Color.WHITE);
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText(t, w / 2, cy + 5 * d, p);
            }
        }
    }
}
