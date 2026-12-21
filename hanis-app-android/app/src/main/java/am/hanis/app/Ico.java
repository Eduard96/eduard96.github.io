package am.hanis.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import androidx.core.graphics.PathParser;

import java.util.HashMap;
import java.util.Map;

/** Линейные иконки на сетке 24×24. */
final class Ico extends View {
    static final String HOME = "M3 11.2 12 3.6 21 11.2 M5.2 9.6 V20 H9.8 V14.4 H14.2 V20 H18.8 V9.6",
            SEARCH = "M10.8 3.8 a7 7 0 1 0 0 14 a7 7 0 1 0 0 -14 M16 16 L20.6 20.6",
            PLUS = "M12 5 V19 M5 12 H19",
            BELL = "M6 16.5 V10.5 a6 6 0 0 1 12 0 V16.5 L19.8 18.4 H4.2 Z M9.8 21 H14.2",
            USER = "M12 3.6 a4.2 4.2 0 1 0 0 8.4 a4.2 4.2 0 1 0 0 -8.4 M4.4 20.6 a7.6 6 0 0 1 15.2 0 Z",
            HEART = "M12 20.4 C5 15.4 2.8 12 2.8 8.7 A4.9 4.9 0 0 1 12 6.4 A4.9 4.9 0 0 1 21.2 8.7 C21.2 12 19 15.4 12 20.4 Z",
            CHAT = "M5.6 4 H18.4 A2.4 2.4 0 0 1 20.8 6.4 V14.6 A2.4 2.4 0 0 1 18.4 17 H11 L6.6 20.8 V17 H5.6 A2.4 2.4 0 0 1 3.2 14.6 V6.4 A2.4 2.4 0 0 1 5.6 4 Z",
            CHATDOTS = "M12 3.4 C17.4 3.4 21.4 6.8 21.4 11.2 C21.4 15.6 17.4 19 12 19 C10.8 19 9.6 18.8 8.6 18.5 L4.2 20.6 L5.2 16.6 C3.5 15.2 2.6 13.3 2.6 11.2 C2.6 6.8 6.6 3.4 12 3.4 Z",
            SHARE = "M13.6 4.6 L21 11 L13.6 17.4 V13.4 C8.6 13.4 5.4 14.8 3 18.8 C3.6 12.8 7 9 13.6 8.6 Z",
            MARK = "M6 3.6 H18 V20.6 L12 16.2 L6 20.6 Z",
            BACK = "M20.4 12 H4 M11 5 L4 12 L11 19",
            UP = "M12 15 V3.4 M7.6 7.4 L12 3 L16.4 7.4 M7.4 10.4 H4.4 V20.6 H19.6 V10.4 H16.6",
            SLIDERS = "M3 7 H9 M14 7 H21 M3 12 H5 M10 12 H21 M3 17 H13 M18 17 H21 M11.5 4.8 a2.2 2.2 0 1 0 0 4.4 a2.2 2.2 0 1 0 0 -4.4 M7.5 9.8 a2.2 2.2 0 1 0 0 4.4 a2.2 2.2 0 1 0 0 -4.4 M15.5 14.8 a2.2 2.2 0 1 0 0 4.4 a2.2 2.2 0 1 0 0 -4.4",
            DOWN = "M6 9 L12 15 L18 9",
            RIGHT = "M9 5.6 L15.4 12 L9 18.4",
            BULB = "M9 17.4 V15.4 A6.4 6.4 0 1 1 15 15.4 V17.4 Z M9.6 20.6 H14.4",
            EXPAND = "M8.6 3.8 H3.8 V8.6 M15.4 3.8 H20.2 V8.6 M8.6 20.2 H3.8 V15.4 M15.4 20.2 H20.2 V15.4",
            PLAY = "M7 4.4 L19.6 12 L7 19.6 Z",
            PAUSE = "M7 5 H10 V19 H7 Z M14 5 H17 V19 H14 Z",
            PEOPLE = "M8.6 4.4 a3.5 3.5 0 1 0 0 7 a3.5 3.5 0 1 0 0 -7 M1.8 19.4 a6.8 5.8 0 0 1 13.6 0 Z M16.6 6 a2.8 2.8 0 1 0 .01 0 M17.4 19.4 H22.4 a5.6 5 0 0 0 -6.2 -5",
            PIN = "M12 2.6 A7.4 7.4 0 0 1 19.4 10 C19.4 15 12 21.6 12 21.6 C12 21.6 4.6 15 4.6 10 A7.4 7.4 0 0 1 12 2.6 Z",
            DOTS = "", CLOSE = "M5.5 5.5 L18.5 18.5 M18.5 5.5 L5.5 18.5",
            CHECK = "M4.6 12.6 L10 18 L19.6 7",
            EYE = "M2.4 12 C5 7.4 8.2 5.4 12 5.4 C15.8 5.4 19 7.4 21.6 12 C19 16.6 15.8 18.6 12 18.6 C8.2 18.6 5 16.6 2.4 12 Z M12 9 a3 3 0 1 0 .01 0",
            SHIELD = "M12 2.8 L20 5.8 V11.4 C20 16.2 16.6 19.6 12 21.4 C7.4 19.6 4 16.2 4 11.4 V5.8 Z M8.4 12 L11 14.6 L15.8 9.4",
            HASH = "M9 4 L7 20 M17 4 L15 20 M4 9 H20.6 M3.4 15 H20",
            SEND = "M3.4 11.4 L20.6 3.4 L15 20.6 L11.4 13 Z M11.4 13 L20.6 3.4",
            GRID = "M4 4 H10 V10 H4 Z M14 4 H20 V10 H14 Z M4 14 H10 V20 H4 Z M14 14 H20 V20 H14 Z";

    private static final Map<String, Path> cache = new HashMap<>();
    private String d;
    private int color;
    private boolean fill, shadow;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    Ico(Context c, String d, int color) {
        super(c);
        this.d = d;
        this.color = color;
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    Ico filled(boolean f) { fill = f; invalidate(); return this; }

    Ico shade() { shadow = true; return this; }

    void set(String nd, int c, boolean f) { d = nd; color = c; fill = f; invalidate(); }

    private static Path path(String d) {
        Path x = cache.get(d);
        if (x == null) { x = PathParser.createPathFromPathData(d); cache.put(d, x); }
        return x;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth() - getPaddingLeft() - getPaddingRight(), h = getHeight() - getPaddingTop() - getPaddingBottom(), s = Math.min(w, h);
        c.save();
        c.translate(getPaddingLeft() + (w - s) / 2, getPaddingTop() + (h - s) / 2);
        c.scale(s / 24, s / 24);
        p.setColor(color);
        if (shadow) p.setShadowLayer(2.2f, 0, .6f, 0x80000000);
        if (d.isEmpty()) {
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 3; i++) c.drawCircle(5 + i * 7, 12, 1.75f, p);
        } else {
            p.setStrokeWidth(1.7f);
            p.setStyle(fill ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
            if (fill && d.equals(HOME)) { c.drawPath(path("M3.4 11.4 12 4 20.6 11.4 H18.8 V20 H14.2 V14.6 H9.8 V20 H5.2 V11.4 Z"), p); }
            else c.drawPath(path(d), p);
            if (fill && d.equals(CHATDOTS)) {
                p.clearShadowLayer();
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF2A2B38);
                for (int i = 0; i < 3; i++) c.drawCircle(8 + i * 4, 11.2f, 1.15f, p);
            }
        }
        c.restore();
    }
}
