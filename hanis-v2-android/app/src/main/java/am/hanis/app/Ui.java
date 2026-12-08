package am.hanis.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Единый тёмный стиль: цвета, кнопки, карточки, заголовки. */
final class Ui {
    private Ui() {}

    static final int BG = Color.rgb(13, 16, 19);
    static final int CARD = Color.rgb(22, 27, 32);
    static final int LINE = Color.rgb(37, 45, 53);
    static final int TEXT = Color.rgb(230, 235, 239);
    static final int MUTED = Color.rgb(139, 152, 165);
    static final int OK = Color.rgb(127, 209, 185);
    static final int WARN = Color.rgb(232, 184, 106);
    static final int BAD = Color.rgb(224, 122, 106);

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable round(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (stroke != 0) g.setStroke(dp(c, 1), stroke);
        return g;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static TextView title(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(OK);
        t.setTextSize(26);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.06f);
        return t;
    }

    static TextView text(Context c, String s, int color, float sp) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    /** Крупная кнопка-карточка с заголовком и подписью. */
    static View tile(Context c, String head, String sub, int accent, View.OnClickListener l) {
        LinearLayout box = column(c);
        box.setBackground(round(c, CARD, LINE, 16));
        int p = dp(c, 16);
        box.setPadding(p, p, p, p);
        TextView h = text(c, head, accent, 18);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        box.addView(h);
        TextView s = text(c, sub, MUTED, 13);
        s.setPadding(0, dp(c, 4), 0, 0);
        box.addView(s);
        box.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(c, 6), 0, dp(c, 6));
        box.setLayoutParams(lp);
        return box;
    }

    static Button button(Context c, String s, int fill, int textColor, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(textColor);
        b.setTextSize(15);
        b.setBackground(round(c, fill, 0, 12));
        b.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(l);
        return b;
    }
}
