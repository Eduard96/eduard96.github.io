package am.eduard.vozduh;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.ar.core.ArCoreApk;
import com.google.ar.core.CameraConfig;
import com.google.ar.core.Config;
import com.google.ar.core.Session;

public class MainActivity extends Activity implements World.Listener {
    static final int[] COLORS = {0xFF6BE3C1, 0xFFFF8A5C, 0xFFFFD23F, 0xFF6FA8FF, 0xFFFF6FA5, 0xFFFFFFFF};
    private static final int PANEL = 0xE610131C, ON = 0xFF6BE3C1, DARK = 0xFF10131C, OFF = 0xFF2A3044;
    private GLSurfaceView surface;
    private World world;
    private Session session;
    private boolean installAsked, running;
    private TextView hint, bDraw, bTouch, bKeep, bWidth, bBack;
    private LinearLayout colors, search, drawRow, touchRow, panel;
    private FrameLayout frameBox;
    private ImageView thumb;
    private Vibrator vibrator;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        vibrator = getSystemService(Vibrator.class);
        world = new World(this, this);
        world.demo = b == null && getIntent().getBooleanExtra("demo", false) && (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        if (world.demo) world.checkPhoto();
        FrameLayout root = new FrameLayout(this);
        surface = new GLSurfaceView(this);
        surface.setPreserveEGLContextOnPause(true);
        surface.setEGLContextClientVersion(2);
        surface.setEGLConfigChooser(8, 8, 8, 8, 16, 0);
        surface.setRenderer(world);
        surface.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            float x = e.getX(), y = e.getY();
            if (a <= 3) surface.queueEvent(() -> world.screen(a, x, y));
            return true;
        });
        root.addView(surface);
        ui(root);
        setContentView(root);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            ((FrameLayout.LayoutParams) hint.getLayoutParams()).topMargin = i.getSystemWindowInsetTop() + dp(12);
            ((FrameLayout.LayoutParams) search.getLayoutParams()).topMargin = i.getSystemWindowInsetTop() + dp(84);
            panel.setPadding(dp(12), dp(12), dp(12), dp(12) + i.getSystemWindowInsetBottom());
            hint.requestLayout();
            return i;
        });
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable box(int c, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c);
        g.setCornerRadius(dp(r));
        return g;
    }

    private TextView label(String s, float size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private TextView button(String s, View.OnClickListener l) {
        TextView t = label(s, 15, Color.WHITE);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48));
        t.setPadding(dp(10), 0, dp(10), 0);
        t.setBackground(box(OFF, 14));
        t.setOnClickListener(l);
        return t;
    }

    private LinearLayout.LayoutParams part() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1);
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        return p;
    }

    private void ui(FrameLayout root) {
        hint = label("Запускаю камеру…", 16, Color.WHITE);
        hint.setBackground(box(PANEL, 16));
        hint.setPadding(dp(16), dp(12), dp(16), dp(12));
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        hp.setMargins(dp(12), dp(40), dp(12), 0);
        root.addView(hint, hp);

        search = new LinearLayout(this);
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setBackground(box(PANEL, 16));
        search.setPadding(dp(10), dp(10), dp(14), dp(10));
        thumb = new ImageView(this);
        search.addView(thumb, new LinearLayout.LayoutParams(dp(84), dp(84)));
        TextView st = label("Посмотри камерой на это место, и рисунки вернутся", 15, Color.WHITE);
        st.setPadding(dp(12), 0, 0, 0);
        search.addView(st, new LinearLayout.LayoutParams(0, -2, 1));
        search.setVisibility(View.GONE);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        sp.setMargins(dp(12), dp(110), dp(12), 0);
        root.addView(search, sp);

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(PANEL);
        LinearLayout modes = new LinearLayout(this);
        bDraw = button("Рисовать", v -> mode(true));
        bTouch = button("Трогать", v -> mode(false));
        bKeep = button("Запомнить", v -> keep());
        modes.addView(bDraw, part());
        modes.addView(bTouch, part());
        modes.addView(bKeep, part());
        panel.addView(modes);

        drawRow = new LinearLayout(this);
        drawRow.setOrientation(LinearLayout.VERTICAL);
        colors = new LinearLayout(this);
        for (int i = 0; i < COLORS.length; i++) {
            final int k = i;
            Dot d = new Dot(this, COLORS[i]);
            d.setContentDescription("Цвет " + (i + 1));
            d.setOnClickListener(v -> pick(k));
            colors.addView(d, new LinearLayout.LayoutParams(0, dp(52), 1));
        }
        drawRow.addView(colors);
        LinearLayout tools = new LinearLayout(this);
        bWidth = button("Линия: средняя", v -> { world.widthStep = (world.widthStep + 1) % 3; bWidth.setText("Линия: " + new String[]{"тонкая", "средняя", "толстая"}[world.widthStep]); });
        tools.addView(bWidth, part());
        tools.addView(button("Отменить", v -> surface.queueEvent(world::undo)), part());
        drawRow.addView(tools);
        panel.addView(drawRow);

        touchRow = new LinearLayout(this);
        bBack = button("После толчка: возвращается", v -> { world.returns = !world.returns; bBack.setText(world.returns ? "После толчка: возвращается" : "После толчка: остаётся"); });
        LinearLayout.LayoutParams wide = part();
        wide.weight = 2;
        touchRow.addView(bBack, wide);
        touchRow.addView(button("Стереть всё", v -> new AlertDialog.Builder(this).setTitle("Стереть все рисунки?")
            .setPositiveButton("Стереть", (d, w) -> surface.queueEvent(world::clear)).setNegativeButton("Оставить", null).show()), part());
        panel.addView(touchRow);
        root.addView(panel, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        frameBox = new FrameLayout(this);
        frameBox.addView(new Aim(this));
        LinearLayout fb = new LinearLayout(this);
        fb.setBackgroundColor(PANEL);
        fb.setPadding(dp(12), dp(16), dp(12), dp(44));
        fb.addView(button("Отмена", v -> aim(false)), part());
        TextView shot = button("Снять метку", v -> { aim(false); surface.queueEvent(world::captureMarker); });
        shot.setBackground(box(ON, 14));
        shot.setTextColor(DARK);
        fb.addView(shot, part());
        frameBox.addView(fb, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        frameBox.setVisibility(View.GONE);
        frameBox.setClickable(true);
        root.addView(frameBox);
        pick(0);
        mode(true);
        hint.bringToFront();
    }

    private void pick(int k) {
        world.color = COLORS[k];
        for (int i = 0; i < colors.getChildCount(); i++) colors.getChildAt(i).setSelected(i == k);
    }

    private void mode(boolean draw) {
        world.drawing = draw;
        for (TextView t : new TextView[]{bDraw, bTouch}) {
            boolean on = (t == bDraw) == draw;
            t.setBackground(box(on ? ON : OFF, 14));
            t.setTextColor(on ? DARK : Color.WHITE);
            t.setSelected(on);
        }
        drawRow.setVisibility(draw ? View.VISIBLE : View.GONE);
        touchRow.setVisibility(draw ? View.GONE : View.VISIBLE);
        world.refreshHint();
    }

    private void aim(boolean on) {
        frameBox.setVisibility(on ? View.VISIBLE : View.GONE);
        panel.setVisibility(on ? View.GONE : View.VISIBLE);
        if (on) hint.setText("Метка: наведи рамку прямо на картину, постер, обложку или другой плоский рисунок, который всегда на месте");
        world.aiming = on;
        if (!on) world.refreshHint();
    }

    private void keep() {
        if (world.room.state == Room.State.READY) { surface.queueEvent(() -> world.save(true)); return; }
        if (world.room.state == Room.State.SEARCH) {
            new AlertDialog.Builder(this).setTitle("Уже есть сохранённые рисунки").setMessage("Посмотри на прежнюю метку, и они вернутся. Или начни заново: тогда прежние рисунки заменятся.")
                .setPositiveButton("Начать заново", (d, w) -> aim(true)).setNegativeButton("Поищу метку", null).show();
            return;
        }
        aim(true);
    }

    @Override public void hint(String s) { runOnUiThread(() -> { if (!world.aiming) hint.setText(s); }); }

    @Override public void searching(Bitmap b) {
        runOnUiThread(() -> { search.setVisibility(b == null ? View.GONE : View.VISIBLE); if (b != null) thumb.setImageBitmap(b); });
    }

    @Override public void tick(boolean strong) {
        try { vibrator.vibrate(VibrationEffect.createOneShot(strong ? 24 : 12, strong ? 160 : 90)); } catch (Exception ignored) { }
    }

    @Override protected void onResume() {
        super.onResume();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            if (!getPreferences(MODE_PRIVATE).getBoolean("asked", false) || shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                if (!asking) { asking = true; getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply(); requestPermissions(new String[]{Manifest.permission.CAMERA}, 1); }
            } else needCamera();
            return;
        }
        if (session == null) {
            try {
                if (ArCoreApk.getInstance().requestInstall(this, !installAsked) == ArCoreApk.InstallStatus.INSTALL_REQUESTED) { installAsked = true; return; }
                Session s = new Session(this);
                Config c = new Config(s);
                if (s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) { c.setDepthMode(Config.DepthMode.AUTOMATIC); world.hasDepth = true; }
                c.setFocusMode(Config.FocusMode.AUTO);
                c.setPlaneFindingMode(Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL);
                c.setLightEstimationMode(Config.LightEstimationMode.AMBIENT_INTENSITY);
                c.setUpdateMode(Config.UpdateMode.LATEST_CAMERA_IMAGE);
                try { c.setAugmentedImageDatabase(world.room.database(s)); } catch (Exception e) { android.util.Log.w("Vozduh", "marker", e); }
                s.configure(c);
                CameraConfig cc = s.getCameraConfig();
                Integer rot = getSystemService(android.hardware.camera2.CameraManager.class).getCameraCharacteristics(cc.getCameraId()).get(android.hardware.camera2.CameraCharacteristics.SENSOR_ORIENTATION);
                world.rotation = rot == null ? 90 : rot;
                session = s;
                world.session = s;
                if (world.room.state == Room.State.SEARCH) searching(world.room.marker);
            } catch (Throwable e) {
                android.util.Log.e("Vozduh", "session", e);
                hint.setText("Google AR на телефоне пока недоступен. Установи или обнови «Сервисы Google Play для AR» и открой приложение снова. (" + e.getClass().getSimpleName() + ")");
                return;
            }
        }
        try {
            session.resume();
            running = true;
            surface.onResume();
            world.refreshHint();
        } catch (Exception e) { hint.setText("Камера занята другим приложением. Закрой его и вернись сюда."); }
    }

    private boolean asking;

    private void needCamera() {
        new AlertDialog.Builder(this).setTitle("Нужна камера").setMessage("Через камеру видны комната, рисунки и твоя рука. Картинка остаётся на телефоне. Включи доступ в настройках приложения.")
            .setPositiveButton("Открыть настройки", (d, w) -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))))
            .setNegativeButton("Позже", null).show();
    }

    @Override public void onRequestPermissionsResult(int q, String[] p, int[] r) {
        super.onRequestPermissionsResult(q, p, r);
        asking = false;
    }

    @Override protected void onPause() {
        super.onPause();
        if (running) {
            surface.queueEvent(() -> world.save(false));
            surface.onPause();
            session.pause();
            running = false;
        }
    }

    @Override protected void onDestroy() {
        world.close();
        if (session != null) session.close();
        super.onDestroy();
    }

    /** Colour dot with a ring when chosen. */
    static final class Dot extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int c;
        Dot(Context x, int c) { super(x); this.c = c; setClickable(true); }
        @Override public void setSelected(boolean s) { super.setSelected(s); invalidate(); }
        @Override protected void onDraw(Canvas g) {
            float d = getResources().getDisplayMetrics().density, x = getWidth() / 2f, y = getHeight() / 2f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(c);
            g.drawCircle(x, y, (isSelected() ? 12 : 14) * d, p);
            if (isSelected()) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d); p.setColor(Color.WHITE); g.drawCircle(x, y, 18 * d, p); }
        }
    }

    /** Square viewfinder for the room marker. */
    static final class Aim extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Aim(Context c) { super(c); }
        @Override protected void onDraw(Canvas g) {
            float w = getWidth() * World.AIM_VIEW, x = (getWidth() - w) / 2, y = (getHeight() - w) / 2;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x88000000);
            g.drawRect(0, 0, getWidth(), y, p);
            g.drawRect(0, y + w, getWidth(), getHeight(), p);
            g.drawRect(0, y, x, y + w, p);
            g.drawRect(x + w, y, getWidth(), y + w, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 * getResources().getDisplayMetrics().density);
            p.setColor(ON);
            g.drawRect(x, y, x + w, y + w, p);
        }
    }
}
