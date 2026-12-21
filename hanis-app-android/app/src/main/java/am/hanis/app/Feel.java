package am.hanis.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Чувства HANIS: имя, цвет, знак (к светлому или к тяжёлому) и своё нарисованное лицо. */
enum Feel {
    JOY("Радость", "радость", "#FFCB3D", 1),
    CALM("Спокойствие", "спокойствие", "#93D39A", 1),
    INSPIRE("Вдохновение", "вдохновение", "#E58BF2", 1),
    SAD("Грусть", "грусть", "#6FA8F7", -1),
    ANX("Тревога", "тревогу", "#8F7BEA", -1),
    LOVE("Любовь", "любовь", "#FF7FA9", 1),
    WOW("Удивление", "удивление", "#FFA25C", 0),
    INTEREST("Интерес", "интерес", "#56C8CF", 1),
    OTHER("Другое", "своё чувство", "#C9CCE4", 0);

    final String name, acc;
    final int color, sign;

    Feel(String name, String acc, String color, int sign) {
        this.name = name;
        this.acc = acc;
        this.color = Color.parseColor(color);
        this.sign = sign;
    }

    static Feel at(int i) { return i < 0 || i >= values().length ? null : values()[i]; }

    /** Лицо чувства. */
    static final class Face extends View {
        private final Feel f;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        boolean ring;

        Face(Context c, Feel f) { super(c); this.f = f; }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight());
            c.save();
            c.translate((getWidth() - s) / 2, (getHeight() - s) / 2);
            c.scale(s / 100, s / 100);
            draw(c, f, p, path);
            if (ring) {
                p.setShader(null);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(4);
                p.setColor(0xFF7060FF);
                c.drawCircle(50, 50, 47.5f, p);
            }
            c.restore();
        }

        static void draw(Canvas c, Feel f, Paint p, Path path) {
            final int ink = 0xFF3B2A3E;
            int base = f == INSPIRE ? 0xFFFFCB3D : f == ANX ? 0xFFFFD062 : f.color;
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.WHITE);
            p.setShader(new RadialGradient(38, 28, 74, new int[]{mix(base, Color.WHITE, .42f), base, mix(base, 0xFFB05A20, f == SAD || f == ANX || f == OTHER || f == CALM ? .10f : .22f)}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
            if (f == LOVE) {
                path.reset();
                path.moveTo(50, 92);
                path.cubicTo(16, 68, 6, 50, 6, 34);
                path.cubicTo(6, 8, 38, 2, 50, 24);
                path.cubicTo(62, 2, 94, 8, 94, 34);
                path.cubicTo(94, 50, 84, 68, 50, 92);
                c.drawPath(path, p);
            } else c.drawCircle(50, 50, 43, p);
            p.setShader(null);
            if (f == ANX) {   // холод снизу лица
                p.setShader(new android.graphics.LinearGradient(0, 44, 0, 94, 0x008F7BEA, 0xFF8F7BEA, Shader.TileMode.CLAMP));
                c.drawCircle(50, 50, 43, p);
                p.setShader(null);
            }
            if (f == JOY || f == LOVE || f == CALM || f == INSPIRE) {
                p.setColor(f == CALM ? 0x40FFFFFF : 0x55FF6A5C);
                c.drawOval(new RectF(13, 52, 29, 63), p);
                c.drawOval(new RectF(71, 52, 87, 63), p);
            }
            p.setColor(ink);
            switch (f) {
                case JOY:
                    c.drawOval(new RectF(29, 31, 40, 48), p);
                    c.drawOval(new RectF(60, 31, 71, 48), p);
                    p.setColor(Color.WHITE);
                    c.drawCircle(33.5f, 36, 2.6f, p);
                    c.drawCircle(64.5f, 36, 2.6f, p);
                    p.setColor(ink);
                    smile(c, p, path, 27, 57, 73, 26, true);
                    break;
                case LOVE:
                    arc(c, p, 26, 32, 42, 46, 200, 140);
                    arc(c, p, 58, 32, 74, 46, 200, 140);
                    smile(c, p, path, 35, 53, 65, 18, true);
                    break;
                case CALM:
                    arc(c, p, 24, 34, 42, 48, 20, 140);
                    arc(c, p, 58, 34, 76, 48, 20, 140);
                    arc(c, p, 34, 48, 66, 70, 25, 130);
                    break;
                case INSPIRE:
                    heart(c, p, path, 32, 40, 13.5f);
                    heart(c, p, path, 68, 40, 13.5f);
                    p.setColor(ink);
                    smile(c, p, path, 31, 60, 69, 22, true);
                    break;
                case SAD:
                    c.drawOval(new RectF(29, 41, 39, 55), p);
                    c.drawOval(new RectF(61, 41, 71, 55), p);
                    line(c, p, 23, 35, 37, 30);
                    line(c, p, 77, 35, 63, 30);
                    arc(c, p, 35, 64, 65, 86, 210, 120);
                    drop(c, p, path, 72, 68, 8, 0xFFD6ECFF);
                    break;
                case ANX:
                    p.setColor(Color.WHITE);
                    c.drawCircle(34, 44, 9.5f, p);
                    c.drawCircle(66, 44, 9.5f, p);
                    p.setColor(ink);
                    c.drawCircle(35, 45, 4.2f, p);
                    c.drawCircle(65, 45, 4.2f, p);
                    line(c, p, 22, 31, 38, 26);
                    line(c, p, 78, 31, 62, 26);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(5);
                    path.reset();
                    path.moveTo(32, 70);
                    path.quadTo(38, 62, 44, 69);
                    path.quadTo(50, 76, 56, 69);
                    path.quadTo(62, 62, 68, 70);
                    c.drawPath(path, p);
                    p.setStyle(Paint.Style.FILL);
                    drop(c, p, path, 84, 32, 9, 0xFF9CD0FF);
                    break;
                case WOW:
                    c.drawOval(new RectF(27, 32, 40, 50), p);
                    c.drawOval(new RectF(60, 32, 73, 50), p);
                    p.setColor(Color.WHITE);
                    c.drawCircle(32, 38, 3, p);
                    c.drawCircle(65, 38, 3, p);
                    p.setColor(ink);
                    c.drawOval(new RectF(40, 58, 60, 82), p);
                    arc(c, p, 24, 18, 42, 32, 210, 110);
                    arc(c, p, 58, 18, 76, 32, 220, 110);
                    break;
                case INTEREST:
                    c.drawOval(new RectF(33, 36, 43, 51), p);
                    c.drawOval(new RectF(65, 36, 75, 51), p);
                    p.setColor(Color.WHITE);
                    c.drawCircle(40, 40, 2.6f, p);
                    c.drawCircle(72, 40, 2.6f, p);
                    p.setColor(ink);
                    line(c, p, 28, 29, 43, 30);
                    arc(c, p, 60, 17, 80, 34, 205, 120);
                    arc(c, p, 36, 50, 68, 72, 20, 110);
                    break;
                default:
                    p.setColor(0xFF6A5CF0);
                    for (int i = 0; i < 3; i++) c.drawCircle(31 + i * 19, 50, 5.4f, p);
            }
        }

        private static void arc(Canvas c, Paint p, float l, float t, float r, float b, float a, float sw) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5);
            c.drawArc(l, t, r, b, a, sw, false, p);
            p.setStyle(Paint.Style.FILL);
        }

        private static void line(Canvas c, Paint p, float a, float b, float x, float y) {
            p.setStrokeWidth(4.4f);
            c.drawLine(a, b, x, y, p);
        }

        private static void smile(Canvas c, Paint p, Path q, float l, float y, float r, float d, boolean tongue) {
            q.reset();
            q.moveTo(l, y);
            q.quadTo((l + r) / 2, y + 5, r, y);
            q.cubicTo(r - 3, y + d * 1.2f, l + 3, y + d * 1.2f, l, y);
            q.close();
            c.drawPath(q, p);
            if (!tongue) return;
            c.save();
            c.clipPath(q);
            p.setColor(0xFFFF7C86);
            c.drawOval(new RectF((l + r) / 2 - 11, y + d * .52f, (l + r) / 2 + 11, y + d * 1.5f), p);
            c.restore();
        }

        private static void heart(Canvas c, Paint p, Path q, float x, float y, float s) {
            q.reset();
            q.moveTo(x, y + s);
            q.cubicTo(x - s * 1.7f, y - s * .1f, x - s * .8f, y - s * 1.3f, x, y - s * .35f);
            q.cubicTo(x + s * .8f, y - s * 1.3f, x + s * 1.7f, y - s * .1f, x, y + s);
            p.setColor(0xFFF0415F);
            c.drawPath(q, p);
        }

        private static void drop(Canvas c, Paint p, Path q, float x, float y, float s, int col) {
            q.reset();
            q.moveTo(x, y - s * 1.3f);
            q.cubicTo(x + s * 1.2f, y + s * .3f, x + s * .7f, y + s, x, y + s);
            q.cubicTo(x - s * .7f, y + s, x - s * 1.2f, y + s * .3f, x, y - s * 1.3f);
            p.setColor(col);
            c.drawPath(q, p);
        }

        static int mix(int a, int b, float k) {
            return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * k), Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * k), Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k));
        }
    }
}
