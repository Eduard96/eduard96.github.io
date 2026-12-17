package am.hanis.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.core.content.FileProvider;

import java.io.File;

/** Просмотр съёмки: плеер, подпись, итоги проверок, отправка, открыть в галерее телефона, удалить. */
public class ViewerActivity extends Activity {
    private File dir;
    private TextView proof;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        dir = new File(getIntent().getStringExtra("dir"));
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.column(this);
        int p = Ui.dp(this, 14);
        root.setPadding(p, Ui.dp(this, 30), p, p);

        File video = new File(dir, "video.mp4");
        VideoView vv = new VideoView(this);
        root.addView(vv, new LinearLayout.LayoutParams(-1, Ui.dp(this, 420)));
        if (video.exists()) {
            vv.setVideoPath(video.getAbsolutePath());
            MediaController mc = new MediaController(this);
            mc.setAnchorView(vv);
            vv.setMediaController(mc);
            vv.setOnPreparedListener(mp -> { mp.setLooping(true); vv.start(); });
        }

        proof = Ui.text(this, "Проверяю подпись…", Ui.MUTED, 14);
        proof.setPadding(0, p, 0, Ui.dp(this, 4));
        root.addView(proof);
        String how = Util.readText(new File(dir, "proof.txt"));
        if (!how.isEmpty()) root.addView(Ui.text(this, how, Ui.MUTED, 12));

        LinearLayout row1 = new LinearLayout(this);
        row1.setPadding(0, p, 0, 0);
        row1.addView(Ui.button(this, "Отправить пакет", Ui.OK, Color.rgb(6, 33, 26), v -> share()), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(0, -2, 1);
        gap.setMargins(Ui.dp(this, 8), 0, 0, 0);
        row1.addView(Ui.button(this, "В галерее телефона", Ui.CARD, Ui.TEXT, v -> openInGallery()), gap);
        root.addView(row1);

        TextView h = Ui.text(this, "Проверки", Ui.OK, 18);
        h.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 6));
        root.addView(h);
        String sum = Util.readText(new File(dir, "checks/summary.txt"));
        if (sum.trim().isEmpty()) root.addView(Ui.text(this, "Проверки перед записью не запускались.", Ui.MUTED, 14));
        else for (String line : sum.split("\n")) {
            String[] f = line.split("\\|", 3);
            if (f.length < 3) continue;
            String icon;
            int col;
            switch (f[0]) {
                case "ok": icon = "✓"; col = Ui.OK; break;
                case "bad": icon = "✗"; col = Ui.BAD; break;
                case "warn": icon = "◐"; col = Ui.WARN; break;
                case "info": icon = "ℹ"; col = Ui.MUTED; break;
                default: icon = "—"; col = Ui.MUTED;
            }
            LinearLayout card = Ui.column(this);
            card.setBackground(Ui.round(this, Ui.CARD, Ui.LINE, 12));
            int cp = Ui.dp(this, 12);
            card.setPadding(cp, cp, cp, cp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            card.setLayoutParams(lp);
            card.addView(Ui.text(this, icon + "  " + f[1], col, 15));
            TextView d = Ui.text(this, f[2], Ui.MUTED, 13);
            d.setPadding(0, Ui.dp(this, 3), 0, 0);
            card.addView(d);
            root.addView(card);
        }
        String map = Util.readText(new File(dir, "checks/focus_map_cm.txt"));
        if (!map.isEmpty()) {
            TextView m = Ui.text(this, "Карта глубины по фокусу, см:\n" + map, Ui.MUTED, 12);
            m.setTypeface(android.graphics.Typeface.MONOSPACE);
            m.setPadding(0, Ui.dp(this, 8), 0, 0);
            root.addView(m);
        }
        root.addView(Ui.text(this, "\nНа сервере (следующий этап): «изображённая глубина против измеренной», размеры предметов, решётка пикселей по полному кадру и RAW, сверка радиосреды и солнца, несколько свидетелей.", Ui.MUTED, 12));

        LinearLayout row2 = new LinearLayout(this);
        row2.setPadding(0, Ui.dp(this, 16), 0, 0);
        row2.addView(Ui.button(this, "Удалить съёмку", Ui.CARD, Ui.BAD, v -> confirmDelete()), new LinearLayout.LayoutParams(-1, -2));
        root.addView(row2);
        sv.addView(root);
        setContentView(sv);

        new Thread(() -> {
            String r = Prover.verify(dir);
            runOnUiThread(() -> {
                proof.setText(r);
                proof.setTextColor(r.startsWith("✓") ? Ui.OK : Ui.BAD);
            });
        }).start();
    }

    private void share() {
        Toast.makeText(this, "Собираю пакет…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            File zip = Util.zipDir(dir);
            runOnUiThread(() -> {
                Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".files", zip);
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("application/zip");
                send.putExtra(Intent.EXTRA_STREAM, uri);
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(send, "Отправить подписанную съёмку"));
            });
        }).start();
    }

    private void openInGallery() {
        String u = Util.readText(new File(dir, "gallery_uri.txt")).trim();
        if (u.isEmpty()) {
            Uri g = Util.saveToGallery(this, new File(dir, "video.mp4"), "HANIS_" + dir.getName() + ".mp4");
            if (g == null) { Toast.makeText(this, "Не удалось сохранить в галерею", Toast.LENGTH_SHORT).show(); return; }
            u = g.toString();
            Util.writeText(new File(dir, "gallery_uri.txt"), u);
        }
        Intent it = new Intent(Intent.ACTION_VIEW);
        it.setDataAndType(Uri.parse(u), "video/mp4");
        it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(it); } catch (Exception e) { Toast.makeText(this, "Нет приложения для просмотра видео", Toast.LENGTH_SHORT).show(); }
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setTitle("Удалить съёмку?")
                .setMessage("Видео, данные проверок и подпись будут удалены из приложения. Копия в галерее телефона останется.")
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
