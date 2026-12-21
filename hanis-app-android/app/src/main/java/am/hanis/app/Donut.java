package am.hanis.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.List;

/** Кольцо чувств с долей светлых в центре. */
final class Donut extends View {
    private final Item t;
    private final Pal pal;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float k = 1;

    Donut(Context c, Item t, Pal pal, boolean animate) {
        super(c);
        this.t = t;
        this.pal = pal;
        if (animate) {
            k = 0;
            ValueAnimator a = ValueAnimator.ofFloat(0, 1);
            a.setDuration(800);
            a.setInterpolator(new DecelerateInterpolator(1.8f));
            a.addUpdateListener(x -> { k = (float) x.getAnimatedValue(); invalidate(); });
            a.start();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()), sw = s * .125f, r = s / 2 - sw / 2 - 1, x = getWidth() / 2f, y = getHeight() / 2f;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(sw);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setColor(pal.line);
        c.drawCircle(x, y, r, p);
        int all = t.total();
        float a = -90;
        if (all > 0) {
            List<Feel> l = t.ranked();
            if (t.feels[Feel.OTHER.ordinal()] > 0) l.add(Feel.OTHER);
            float gap = l.size() > 1 ? 1.2f : 0;
            for (Feel f : l) {
                float w = 360f * t.feels[f.ordinal()] / all * k;
                p.setColor(f.color);
                c.drawArc(x - r, y - r, x + r, y + r, a + gap / 2, Math.max(.4f, w - gap), false, p);
                a += w;
            }
        }
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(pal.text);
        p.setTypeface(Fonts.w(getContext(), 700));
        p.setTextSize(s * .165f);
        c.drawText(all == 0 ? "0" : Math.round(t.positive() * k) + "%", x, y - s * .005f, p);
        p.setTypeface(Fonts.w(getContext(), 600));
        p.setTextSize(s * .078f);
        c.drawText(all == 0 ? "откликов" : "позитивные", x, y + s * .1f, p);
        c.drawText(all == 0 ? "пока" : "эмоции", x, y + s * .195f, p);
    }
}
