package am.eduard.polka;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

final class Ui {
    static final int BAR = 0xFF14304A, GO = 0xFFFFC53D, DARK = 0xFF14263A;
    final Activity a;
    final int bg, card, ink, mut, line;

    Ui(Activity a) {
        this.a = a;
        boolean n = (a.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        bg = n ? 0xFF0D1822 : 0xFFEEF4F6;
        card = n ? 0xFF152532 : 0xFFFFFFFF;
        ink = n ? 0xFFE8F0F4 : DARK;
        mut = n ? 0xFFA3B6C4 : 0xFF4D6173;
        line = n ? 0xFF2A3F50 : 0xFFCDDAE1;
    }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    int dp(float v) { return dp(a, v); }

    GradientDrawable box(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(r));
        return g;
    }

    RippleDrawable press(int color, float r) {
        return new RippleDrawable(ColorStateList.valueOf(0x33808080), box(color, r), box(Color.WHITE, r));
    }

    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return t;
    }

    TextView button(String s, int back, int fore, View.OnClickListener l) {
        TextView t = text(s, 15, fore, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        t.setPadding(dp(16), 0, dp(16), 0);
        t.setBackground(press(back, 12));
        t.setOnClickListener(l);
        t.setFocusable(true);
        return t;
    }

    /** Small symbol button for the dark bar, with a spoken label. */
    TextView icon(String s, String label, View.OnClickListener l) {
        TextView t = text(s, 19, Color.WHITE, false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(press(Color.TRANSPARENT, 24));
        t.setContentDescription(label);
        t.setOnClickListener(l);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(52)));
        return t;
    }

    EditText field(String hint) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(16);
        e.setTextColor(DARK);
        e.setHintTextColor(0xFF5B6D7C);
        e.setBackground(box(Color.WHITE, 12));
        e.setPadding(dp(14), 0, dp(14), 0);
        return e;
    }

    LinearLayout row() {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    LinearLayout column() {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.VERTICAL);
        return r;
    }

    LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }
}
