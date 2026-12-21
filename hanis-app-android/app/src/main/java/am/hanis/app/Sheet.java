package am.hanis.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Нижняя шторка. */
final class Sheet extends FrameLayout {
    final LinearLayout body;
    final Pal pal;
    private final LinearLayout box;
    private final View dim;
    private Runnable closed;
    private boolean closing;

    Sheet(Context c, Pal pal, String title) {
        super(c);
        this.pal = pal;
        dim = new View(c);
        dim.setBackgroundColor(0x99000000);
        dim.setOnClickListener(v -> close());
        addView(dim, new LayoutParams(-1, -1));
        box = Ui.column(c);
        GradientDrawable g = new GradientDrawable();
        g.setColor(pal.dark ? pal.card : pal.bg);
        float r = Ui.dp(c, 24);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(g);
        box.setClickable(true);
        int p = Ui.dp(c, 18);
        box.setPadding(p, Ui.dp(c, 10), p, Ui.dp(c, 18));
        View grip = new View(c);
        grip.setBackground(Ui.round(c, pal.line, 0, 3));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Ui.dp(c, 40), Ui.dp(c, 5));
        gl.gravity = Gravity.CENTER_HORIZONTAL;
        gl.bottomMargin = Ui.dp(c, 14);
        box.addView(grip, gl);
        if (title != null) {
            TextView t = Ui.text(c, title, pal.text, 18);
            t.setTypeface(Fonts.w(c, 700));
            t.setPadding(0, 0, 0, Ui.dp(c, 12));
            box.addView(t);
        }
        body = Ui.column(c);
        ScrollView sv = new ScrollView(c) {
            @Override protected void onMeasure(int w, int h) {
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(Math.round(getResources().getDisplayMetrics().heightPixels * .6f), MeasureSpec.AT_MOST));
            }
        };
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(body);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        addView(box, new LayoutParams(-1, -2, Gravity.BOTTOM));
    }

    /** Элемент под прокруткой, всегда на виду. */
    void foot(View v) { box.addView(v, new LinearLayout.LayoutParams(-1, -2)); }

    Sheet onClosed(Runnable r) { closed = r; return this; }

    void open(FrameLayout root) {
        root.addView(this, new LayoutParams(-1, -1));
        dim.setAlpha(0);
        dim.animate().alpha(1).setDuration(200);
        box.setTranslationY(getResources().getDisplayMetrics().heightPixels * .5f);
        box.animate().translationY(0).setDuration(280).setInterpolator(new DecelerateInterpolator(2f));
    }

    void close() {
        if (closing) return;
        closing = true;
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        im.hideSoftInputFromWindow(getWindowToken(), 0);
        dim.animate().alpha(0).setDuration(180);
        box.animate().translationY(box.getHeight()).setDuration(200).withEndAction(() -> {
            if (getParent() != null) ((FrameLayout) getParent()).removeView(this);
        });
        if (closed != null) closed.run();
    }
}
