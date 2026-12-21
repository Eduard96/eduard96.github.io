package am.hanis.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

/** Момент: видео, доверие и из чего оно сложено, публикация, ♥, комментарии, свидетели, отправка. */
public class PostActivity extends Activity {
    private File dir;
    private Social.Post post;
    private LinearLayout root;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Ui.BG);
        dir = new File(getIntent().getStringExtra("dir"));
        boolean ready = new File(dir, "post.json").exists();
        if (ready && Social.load(this, dir).published) build();
        else if (getIntent().getBooleanExtra("fresh", false) || ready) compose();
        else waiting();
    }

    // ---------- сразу после съёмки: сначала чувство ----------
    private Feel picked;
    private String word = "";
    private boolean wantPublish;
    private TextView pill, publish, near;
    private Media.Clip clip;

    private int dp(float v) { return Ui.dp(this, v); }

    private void compose() {
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(0xFF14151F);
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(Color.BLACK);
        clip = new Media.Clip(this, dir, 1);
        clip.play();
        f.addView(clip, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), dp(10), dp(14), 0);
        Ico x = new Ico(this, Ico.CLOSE, Color.WHITE).shade();
        x.setPadding(dp(9), dp(9), dp(9), dp(9));
        x.setOnClickListener(v -> finish());
        top.addView(x, new LinearLayout.LayoutParams(dp(42), dp(42)));
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        pill = Ui.text(this, "Проверяю и подписываю…", Color.WHITE, 12.5f);
        pill.setTypeface(Fonts.w(this, 600));
        pill.setBackground(Ui.round(this, 0xB314151F, 0, 16));
        pill.setPadding(dp(13), dp(7), dp(13), dp(7));
        top.addView(pill);
        f.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout box = Ui.column(this);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xF514151F);
        float r = dp(24);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(g);
        box.setClickable(true);
        box.setPadding(dp(14), dp(18), dp(14), dp(16));
        TextView q = Ui.text(this, "Что вы сейчас чувствуете?", Ui.TEXT, 20);
        q.setTypeface(Fonts.w(this, 700));
        q.setPadding(dp(4), 0, 0, dp(4));
        box.addView(q);
        final Feel[] fs = {Feel.JOY, Feel.CALM, Feel.INSPIRE, Feel.LOVE, Feel.SAD, Feel.ANX, Feel.WOW, Feel.INTEREST};
        final ArrayList<View> cells = new ArrayList<>();
        final MainActivity.OwnBox[] own = new MainActivity.OwnBox[1];
        Runnable paint = () -> {
            for (int i = 0; i < cells.size(); i++) {
                Feel.Face face = (Feel.Face) ((LinearLayout) cells.get(i)).getChildAt(0);
                face.ring = picked == fs[i];
                face.invalidate();
                cells.get(i).animate().alpha(picked == null || picked == fs[i] ? 1 : .4f).setDuration(140);
            }
            button();
        };
        LinearLayout row = null;
        for (int i = 0; i < fs.length; i++) {
            if (i % 4 == 0) { row = new LinearLayout(this); box.addView(row); }
            final Feel k = fs[i];
            LinearLayout c = Ui.column(this);
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            c.setPadding(0, dp(10), 0, dp(4));
            c.addView(new Feel.Face(this, k), new LinearLayout.LayoutParams(dp(48), dp(48)));
            TextView n = Ui.text(this, k.name, Ui.TEXT, 11.5f);
            n.setTypeface(Fonts.w(this, 500));
            n.setSingleLine(true);
            n.setPadding(0, dp(5), 0, 0);
            c.addView(n);
            c.setOnClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                picked = picked == k ? null : k;
                word = "";
                paint.run();
            });
            cells.add(c);
            row.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        }
        own[0] = new MainActivity.OwnBox(this, Pal.DARK, "", w -> {
            own[0].e.setText(w);
            own[0].e.clearFocus();
            hideKeys(own[0]);
            picked = Feel.OTHER;
            word = w;
            paint.run();
        });
        own[0].e.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                String w = MainActivity.OwnBox.clean(e.toString());
                if (w.isEmpty()) { if (picked == Feel.OTHER) { picked = null; word = ""; paint.run(); } }
                else { picked = Feel.OTHER; word = w; paint.run(); }
            }
        });
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-1, -2);
        ol.setMargins(0, dp(10), 0, 0);
        box.addView(own[0], ol);

        EditText cap = new EditText(this);
        cap.setHint("пара слов о моменте, если хочется");
        cap.setTypeface(Fonts.w(this, 400));
        cap.setTextSize(14.5f);
        cap.setHintTextColor(Ui.MUTED);
        cap.setTextColor(Ui.TEXT);
        cap.setMaxLines(2);
        cap.setBackground(Ui.round(this, 0xFF22232F, 0, 16));
        cap.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
        cl.setMargins(0, dp(9), 0, 0);
        box.addView(cap, cl);

        near = Ui.text(this, "", Color.WHITE, 13.5f);
        near.setTypeface(Fonts.w(this, 600));
        near.setBackground(Ui.round(this, 0xFF2A2750, 0, 16));
        near.setPadding(dp(16), dp(12), dp(16), dp(12));
        near.setVisibility(View.GONE);
        box.addView(near, new LinearLayout.LayoutParams(cl));

        publish = Ui.text(this, "", Color.WHITE, 15.5f);
        publish.setTypeface(Fonts.w(this, 600));
        publish.setGravity(Gravity.CENTER);
        publish.setPadding(0, dp(14), 0, dp(14));
        publish.setOnClickListener(v -> {
            if (picked == null) return;
            wantPublish = true;
            post0 = cap.getText().toString().trim();
            button();
            tryPublish();
        });
        box.addView(publish, new LinearLayout.LayoutParams(cl));
        TextView again = Ui.text(this, "Переснять", Ui.MUTED, 13.5f);
        again.setGravity(Gravity.CENTER);
        again.setPadding(0, dp(12), 0, 0);
        again.setOnClickListener(v -> {
            if (post == null) return;
            deleteAll(dir);
            startActivity(new Intent(this, CaptureActivity.class));
            finish();
        });
        box.addView(again);
        f.addView(box, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(f);
        paint.run();
        check();
    }

    private String post0 = "";

    private void hideKeys(View v) {
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    private void button() {
        boolean on = picked != null;
        publish.setText(wantPublish ? "Публикую, как только подпишу…" : on ? "Опубликовать" : "Выберите чувство");
        publish.setTextColor(on ? Color.WHITE : Ui.MUTED);
        publish.setBackground(Ui.round(this, on ? 0xFF5B48F5 : 0xFF22232F, 0, 16));
    }

    /** Ждёт, пока фон закончит проверки, подпись и C2PA. */
    private void check() {
        if (isFinishing() || isDestroyed()) return;
        if (!new File(dir, "post.json").exists()) { pill.postDelayed(this::check, 500); return; }
        for (Social.Post p : Social.all(this)) if (p.dir.equals(dir)) post = p;
        if (post == null) post = Social.load(this, dir);
        pill.setText("Доверие " + post.trust + (c2pa() ? "  ·  C2PA ✓" : "") + "  ›");
        pill.setOnClickListener(v -> { if (clip != null) clip.pause(); build(); });
        if (!post.witnesses.isEmpty()) {
            StringBuilder who = new StringBuilder();
            for (Social.Post w : post.witnesses) if (who.indexOf(w.author) < 0) who.append(who.length() > 0 ? ", " : "").append(w.author);
            near.setText("Рядом снимали: " + who + "\nНажмите, чтобы отметиться свидетелем");
            near.setVisibility(View.VISIBLE);
            near.setOnClickListener(v -> {
                for (Social.Post w : post.witnesses) if (!w.marked.contains(Social.me(this))) Social.witness(this, w, "своя съёмка рядом");
                near.setText("✓ Вы свидетель: " + who);
                near.setOnClickListener(null);
            });
        }
        tryPublish();
    }

    private boolean c2pa() { return new File(dir, "video.c2pa.mp4").exists(); }

    private void tryPublish() {
        if (!wantPublish || post == null) return;
        Item it = Store.real(this, post);
        if (picked == Feel.OTHER) Store.own(this, it, word);
        else if (it.mine != picked) Store.feel(this, it, picked);
        post.caption = post0;
        post.published = true;
        Social.save(post);
        MainActivity.fresh = true;
        Toast.makeText(this, post.hasLoc ? "Опубликовано. Чувство уже на карте" : "Опубликовано", Toast.LENGTH_SHORT).show();
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }

    @Override protected void onPause() { super.onPause(); if (clip != null) clip.pause(); }
    @Override protected void onResume() { super.onResume(); if (clip != null && post == null) clip.play(); }

    /** Пока в фоне идут проверки и подпись: видео уже играет. */
    private void waiting() {
        FrameLayout f = new FrameLayout(this);
        f.setBackgroundColor(Color.BLACK);
        VideoView vv = new VideoView(this);
        f.addView(vv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        File video = new File(dir, "video.mp4");
        if (video.exists()) {
            vv.setVideoPath(video.getAbsolutePath());
            vv.setOnPreparedListener(mp -> { mp.setLooping(true); vv.start(); });
        }
        LinearLayout pill = new LinearLayout(this);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(Ui.round(this, Color.argb(170, 10, 11, 18), 0, 22));
        pill.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        android.widget.ProgressBar pb = new android.widget.ProgressBar(this);
        pill.addView(pb, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        TextView t = Ui.text(this, "  Проверяю в фоне: параллакс, датчики, подпись…", Ui.TEXT, 13);
        pill.addView(t);
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        pl.bottomMargin = Ui.dp(this, 40);
        f.addView(pill, pl);
        setContentView(f);
        poll(vv);
    }

    private void poll(VideoView vv) {
        vv.postDelayed(() -> {
            if (isFinishing()) return;
            if (new File(dir, "post.json").exists()) { vv.stopPlayback(); build(); }
            else poll(vv);
        }, 600);
    }

    private void build() {
        Social.Post found = null;
        for (Social.Post p : Social.all(this)) if (p.dir.equals(dir)) found = p;
        post = found != null ? found : Social.load(this, dir);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        root = Ui.column(this);
        int p = Ui.dp(this, 16);
        root.setPadding(p, Ui.dp(this, 14), p, Ui.dp(this, 40));

        // верх: назад + автор
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(this, "‹", Ui.TEXT, 30);
        back.setPadding(0, 0, Ui.dp(this, 12), 0);
        back.setOnClickListener(v -> finish());
        top.addView(back);
        top.addView(new Views.Avatar(this, post.author), new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));
        LinearLayout who = Ui.column(this);
        who.setPadding(Ui.dp(this, 10), 0, 0, 0);
        TextView n = Ui.text(this, post.author, Ui.TEXT, 16);
        n.setTypeface(Fonts.b());
        who.addView(n);
        String where = post.hasLoc ? String.format(Locale.US, " · %.4f, %.4f", post.lat, post.lon) : " · без места";
        who.addView(Ui.text(this, Social.ago(post.created) + where, Ui.MUTED, 12));
        top.addView(who, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(top);

        // видео
        FrameLayout media = new FrameLayout(this);
        media.setBackground(Ui.round(this, Color.BLACK, 0, 22));
        media.setClipToOutline(true);
        media.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        VideoView vv = new VideoView(this);
        media.addView(vv, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        File video = new File(dir, "video.mp4");
        if (video.exists()) {
            vv.setVideoPath(video.getAbsolutePath());
            vv.setOnPreparedListener(mp -> { mp.setLooping(true); mp.setVolume(0.6f, 0.6f); vv.start(); });
            vv.setOnClickListener(v -> { if (vv.isPlaying()) vv.pause(); else vv.start(); });
        }
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, Math.round(getResources().getDisplayMetrics().heightPixels * 0.58f));
        ml.setMargins(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        root.addView(media, ml);

        // публикация или подпись
        if (!post.published) publishBox();
        else if (!post.caption.isEmpty()) {
            TextView cap = Ui.text(this, post.caption, Ui.TEXT, 17);
            cap.setPadding(0, 0, 0, Ui.dp(this, 10));
            root.addView(cap);
        }

        // действия
        if (post.published) {
            LinearLayout acts = new LinearLayout(this);
            acts.setGravity(Gravity.CENTER_VERTICAL);
            TextView like = Ui.button(this, (post.liked ? "♥  Чувствую " : "♡  Чувствую ") + post.likes, Ui.CARD, post.liked ? Ui.BAD : Ui.TEXT, null);
            like.setOnClickListener(v -> {
                post.liked = !post.liked;
                post.likes = Math.max(0, post.likes + (post.liked ? 1 : -1));
                Social.save(post);
                like.setText((post.liked ? "♥  Чувствую " : "♡  Чувствую ") + post.likes);
                like.setTextColor(post.liked ? Ui.BAD : Ui.TEXT);
            });
            acts.addView(like, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(0, -2, 1);
            gl.setMargins(Ui.dp(this, 8), 0, 0, 0);
            acts.addView(Ui.button(this, "↗  Поделиться", Ui.OK, Color.WHITE, v -> share()), gl);
            root.addView(acts);
        }

        trustCard();
        witnesses();
        if (post.published) comments();

        // низ
        TextView h = section("Для сервера");
        root.addView(h);
        root.addView(Ui.tile(this, "Подробные проверки и подпись", "Все проверки по пунктам, карта глубины по фокусу, проверка подписи чипа.", Ui.OK, v -> {
            Intent it = new Intent(this, ViewerActivity.class);
            it.putExtra("dir", dir.getAbsolutePath());
            startActivity(it);
        }));
        root.addView(Ui.tile(this, "Отправить пакет (zip)", "Видео, датчики, кадры, движение, манифест, подпись — всё для серверной проверки.", Ui.MUTED, v -> sendZip()));
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-1, -2);
        dl.setMargins(0, Ui.dp(this, 10), 0, 0);
        root.addView(Ui.button(this, "Удалить момент", Ui.CARD, Ui.BAD, v -> confirmDelete()), dl);

        sv.addView(root);
        setContentView(sv);
    }

    private TextView section(String s) {
        TextView t = Ui.text(this, s, Ui.TEXT, 17);
        t.setTypeface(Fonts.b());
        t.setPadding(0, Ui.dp(this, 20), 0, Ui.dp(this, 8));
        return t;
    }

    private void publishBox() {
        LinearLayout box = Ui.column(this);
        box.setBackground(Ui.round(this, Ui.CARD, Ui.LINE, 18));
        int p = Ui.dp(this, 14);
        box.setPadding(p, p, p, p);
        TextView t = Ui.text(this, getIntent().getBooleanExtra("fresh", false) ? "Снято. Что ты сейчас чувствуешь?" : "Не опубликовано", Ui.TEXT, 16);
        t.setTypeface(Fonts.b());
        box.addView(t);
        Item it = Store.real(this, post);
        LinearLayout faces = Ui.column(this);
        LinearLayout fr = null;
        final ArrayList<View> cells = new ArrayList<>();
        final Feel[] fs = {Feel.JOY, Feel.CALM, Feel.INSPIRE, Feel.LOVE, Feel.SAD, Feel.ANX, Feel.WOW, Feel.INTEREST};
        Runnable paint = () -> { for (int i = 0; i < cells.size(); i++) cells.get(i).setAlpha(it.mine == null || it.mine == fs[i] ? 1 : .38f); };
        for (int i = 0; i < fs.length; i++) {
            if (i % 4 == 0) { fr = new LinearLayout(this); faces.addView(fr); }
            final Feel f = fs[i];
            LinearLayout cell = Ui.column(this);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, Ui.dp(this, 10), 0, 0);
            cell.addView(new Feel.Face(this, f), new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
            TextView fn = Ui.text(this, f.name, Ui.MUTED, 11);
            fn.setSingleLine(true);
            fn.setPadding(0, Ui.dp(this, 4), 0, 0);
            cell.addView(fn);
            cell.setOnClickListener(v -> { Store.feel(this, it, f); paint.run(); });
            cells.add(cell);
            fr.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
        }
        paint.run();
        box.addView(faces);
        EditText e = new EditText(this);
        e.setTypeface(Fonts.w(this, 400));
        e.setHint("пара слов о моменте");
        e.setHintTextColor(Ui.MUTED);
        e.setTextColor(Ui.TEXT);
        e.setText(post.caption);
        e.setBackground(Ui.round(this, Ui.BG, Ui.LINE, 12));
        e.setPadding(p, Ui.dp(this, 10), p, Ui.dp(this, 10));
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(-1, -2);
        el.setMargins(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        box.addView(e, el);
        LinearLayout row = new LinearLayout(this);
        row.addView(Ui.button(this, "Опубликовать", Ui.OK, Color.WHITE, v -> {
            post.caption = e.getText().toString().trim();
            post.published = true;
            Social.save(post);
            Toast.makeText(this, "Опубликовано", Toast.LENGTH_SHORT).show();
            build();
        }), new LinearLayout.LayoutParams(0, -2, 2));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(0, -2, 1);
        gl.setMargins(Ui.dp(this, 8), 0, 0, 0);
        row.addView(Ui.button(this, "Переснять", Ui.BG, Ui.TEXT, v -> {
            deleteAll(dir);
            startActivity(new Intent(this, CaptureActivity.class));
            finish();
        }), gl);
        box.addView(row);
        root.addView(box);
    }

    /** Кольцо доверия и из чего оно сложено. */
    private void trustCard() {
        root.addView(section("Доверие"));
        LinearLayout card = Ui.column(this);
        card.setBackground(Ui.round(this, Ui.CARD, Ui.LINE, 18));
        int p = Ui.dp(this, 14);
        card.setPadding(p, p, p, p);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new Views.TrustRing(this, post.trust, false), new LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 84)));
        LinearLayout col = Ui.column(this);
        col.setPadding(Ui.dp(this, 14), 0, 0, 0);
        TextView l = Ui.text(this, Views.trustLabel(post.trust), Views.trustColor(post.trust), 18);
        l.setTypeface(Fonts.b());
        col.addView(l);
        String note = post.planar ? "Сцена повела себя как плоскость — похоже на экран или фото."
                : post.nWit() == 0 ? "Код проверки " + post.code + ". Свидетели рядом поднимут доверие."
                : "Код проверки " + post.code + ". Свидетелей: " + post.nWit() + ".";
        col.addView(Ui.text(this, note, Ui.MUTED, 13));
        TextView cp = Ui.text(this, c2pa() ? "C2PA встроен в видео ✓" : "C2PA в этом видео отсутствует", c2pa() ? 0xFF43D09A : Ui.WARN, 13);
        cp.setTypeface(Fonts.w(this, 600));
        cp.setPadding(0, Ui.dp(this, 4), 0, 0);
        col.addView(cp);
        head.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(head);

        for (String line : post.why.split("\n")) {
            String[] f = line.split("\\|");
            if (f.length < 3) continue;
            int got = Integer.parseInt(f[1]), max = Integer.parseInt(f[2]);
            card.addView(bar(f[0], got, max));
        }
        int bonus = post.trust - post.base;
        if (bonus > 0) card.addView(bar("Свидетели рядом", bonus, 25));

        String par = Util.readText(new File(dir, "checks/parallax_lines.txt"));
        if (!par.isEmpty()) {
            TextView d = Ui.text(this, "", Ui.MUTED, 12);
            StringBuilder sb = new StringBuilder();
            for (String ln : par.split("\n")) {
                String[] f = ln.split("\\|", 3);
                if (f.length == 3) sb.append(f[1]).append(": ").append(f[2]).append("\n\n");
            }
            d.setText(sb.toString().trim());
            d.setPadding(0, Ui.dp(this, 10), 0, 0);
            d.setVisibility(View.GONE);
            TextView more = Ui.text(this, "Как считалось ›", Ui.OK, 13);
            more.setPadding(0, Ui.dp(this, 10), 0, 0);
            more.setOnClickListener(v -> { boolean on = d.getVisibility() == View.VISIBLE; d.setVisibility(on ? View.GONE : View.VISIBLE); more.setText(on ? "Как считалось ›" : "Свернуть ‹"); });
            card.addView(more);
            card.addView(d);
        }
        root.addView(card);
    }

    private View bar(String name, int got, int max) {
        LinearLayout r = Ui.column(this);
        r.setPadding(0, Ui.dp(this, 10), 0, 0);
        LinearLayout t = new LinearLayout(this);
        t.addView(Ui.text(this, name, Ui.TEXT, 13), new LinearLayout.LayoutParams(0, -2, 1));
        t.addView(Ui.text(this, got + " / " + max, Ui.MUTED, 13));
        r.addView(t);
        FrameLayout track = new FrameLayout(this);
        track.setBackground(Ui.round(this, Ui.LINE, 0, 3));
        View fill = new View(this);
        float k = max <= 0 ? 0 : Math.max(0, Math.min(1, got / (float) max));
        fill.setBackground(Ui.round(this, k >= 0.75f ? Ui.OK : k >= 0.4f ? Ui.WARN : Ui.BAD, 0, 3));
        track.addView(fill, new FrameLayout.LayoutParams(-1, -1));
        track.post(() -> { fill.getLayoutParams().width = Math.round(track.getWidth() * k); fill.requestLayout(); });
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 6));
        tl.setMargins(0, Ui.dp(this, 5), 0, 0);
        r.addView(track, tl);
        return r;
    }

    private void witnesses() {
        String me = Social.me(this), basis = Social.basis(this, post);
        boolean on = post.marked.contains(me);
        if (post.nWit() == 0 && basis == null) return;
        root.addView(section("Свидетели · " + post.nWit()));
        if (basis != null || on) {
            TextView b = Ui.text(this, on ? "✓ Вы свидетель этого момента" : "Я свидетель\n" + basis, Color.WHITE, 14.5f);
            b.setTypeface(Fonts.w(this, 600));
            b.setGravity(Gravity.CENTER);
            b.setBackground(Ui.round(this, on ? 0xFF2A2750 : 0xFF5B48F5, 0, 16));
            b.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            b.setOnClickListener(v -> { Social.witness(this, post, basis == null ? "" : basis); build(); });
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
            bl.bottomMargin = Ui.dp(this, 12);
            root.addView(b, bl);
        }
        if (!post.marked.isEmpty()) {
            TextView w0 = Ui.text(this, "Отметились: " + String.join(", ", post.marked), Ui.TEXT, 14);
            w0.setPadding(0, 0, 0, Ui.dp(this, 10));
            root.addView(w0);
        }
        if (post.witnesses.isEmpty()) return;
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        for (Social.Post w : post.witnesses) {
            LinearLayout c = Ui.column(this);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(Ui.round(this, Ui.CARD, 0, 14));
            iv.setClipToOutline(true);
            iv.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            c.addView(iv, new LinearLayout.LayoutParams(Ui.dp(this, 110), Ui.dp(this, 150)));
            int m = (int) Math.round(Social.meters(post.lat, post.lon, w.lat, w.lon));
            c.addView(Ui.text(this, w.author + " · " + m + " м", Ui.MUTED, 12));
            c.setOnClickListener(v -> {
                Intent it = new Intent(this, PostActivity.class);
                it.putExtra("dir", w.dir.getAbsolutePath());
                startActivity(it);
            });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
            cl.setMargins(0, 0, Ui.dp(this, 10), 0);
            row.addView(c, cl);
            new Thread(() -> {
                Bitmap b = Social.thumb(w.dir);
                if (b != null) runOnUiThread(() -> iv.setImageBitmap(b));
            }).start();
        }
        hs.addView(row);
        root.addView(hs);
    }

    private void comments() {
        JSONArray a = Social.comments(post);
        root.addView(section("Комментарии · " + a.length()));
        LinearLayout list = Ui.column(this);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) list.addView(comment(o.optString("a"), o.optString("t"), o.optLong("ts")));
        }
        root.addView(list);
        LinearLayout in = new LinearLayout(this);
        in.setGravity(Gravity.CENTER_VERTICAL);
        EditText e = new EditText(this);
        e.setHint("написать…");
        e.setHintTextColor(Ui.MUTED);
        e.setTextColor(Ui.TEXT);
        e.setBackground(Ui.round(this, Ui.CARD, Ui.LINE, 20));
        e.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        in.addView(e, new LinearLayout.LayoutParams(0, -2, 1));
        TextView send = Ui.text(this, "➤", Ui.OK, 24);
        send.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 4), 0);
        send.setOnClickListener(v -> {
            String t = e.getText().toString().trim();
            if (t.isEmpty()) return;
            Social.addComment(this, post, t);
            list.addView(comment(Social.me(this), t, System.currentTimeMillis()));
            e.setText("");
        });
        in.addView(send);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(-1, -2);
        il.setMargins(0, Ui.dp(this, 6), 0, 0);
        root.addView(in, il);
    }

    private View comment(String author, String text, long ts) {
        LinearLayout r = new LinearLayout(this);
        r.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        r.addView(new Views.Avatar(this, author), new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)));
        LinearLayout c = Ui.column(this);
        c.setPadding(Ui.dp(this, 10), 0, 0, 0);
        c.addView(Ui.text(this, author + " · " + Social.ago(ts), Ui.MUTED, 12));
        c.addView(Ui.text(this, text, Ui.TEXT, 14));
        r.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        return r;
    }

    // ---------- отправка ----------
    private Uri uri(File f) { return uri(this, f); }

    private static Uri uri(Activity a, File f) { return FileProvider.getUriForFile(a, a.getPackageName() + ".files", f); }

    private void share() { share(this, post); }

    /** Видео вместе с карточкой доверия. */
    static void share(Activity a, Social.Post post) {
        Toast.makeText(a, "Готовлю карточку…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            File card = Social.card(post);
            File c2 = new File(post.dir, "video.c2pa.mp4");
            File v = c2.exists() ? c2 : new File(post.dir, "video.mp4");
            a.runOnUiThread(() -> {
                ArrayList<Uri> list = new ArrayList<>();
                list.add(uri(a, v));
                if (card.exists()) list.add(uri(a, card));
                Intent s = new Intent(Intent.ACTION_SEND_MULTIPLE);
                s.setType("*/*");
                s.putParcelableArrayListExtra(Intent.EXTRA_STREAM, list);
                s.putExtra(Intent.EXTRA_TEXT, "Снято в HANIS здесь и сейчас. " + Views.trustLabel(post.trust) + " (" + post.trust + "). Код проверки: " + post.code);
                s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                a.startActivity(Intent.createChooser(s, "Поделиться моментом"));
            });
        }).start();
    }

    private void sendZip() {
        Toast.makeText(this, "Собираю пакет…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            File zip = Util.zipDir(dir);
            runOnUiThread(() -> {
                Intent s = new Intent(Intent.ACTION_SEND);
                s.setType("application/zip");
                s.putExtra(Intent.EXTRA_STREAM, uri(zip));
                s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(s, "Отправить пакет"));
            });
        }).start();
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setTitle("Удалить момент?")
                .setMessage("Видео, проверки, подпись, ♥ и комментарии удалятся с телефона.")
                .setPositiveButton("Удалить", (d, w) -> { deleteAll(dir); finish(); })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private static void deleteAll(File f) {
        File[] l = f.listFiles();
        if (l != null) for (File c : l) deleteAll(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
