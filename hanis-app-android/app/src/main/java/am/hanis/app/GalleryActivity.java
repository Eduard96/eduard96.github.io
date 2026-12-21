package am.hanis.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Галерея HANIS: только съёмки этого приложения, новые сверху. */
public class GalleryActivity extends Activity {
    private LinearLayout list;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        list = Ui.column(this);
        int p = Ui.dp(this, 16);
        list.setPadding(p, Ui.dp(this, 36), p, p);
        sv.addView(list);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        list.removeAllViews();
        list.addView(Ui.title(this, "Галерея HANIS"));
        TextView hint = Ui.text(this, "Здесь только съёмки, сделанные в приложении. Отправлять можно только их — вместе с подписью.", Ui.MUTED, 13);
        hint.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
        list.addView(hint);
        File[] dirs = Util.capturesRoot(this).listFiles(File::isDirectory);
        if (dirs == null || dirs.length == 0) {
            list.addView(Ui.text(this, "Пока пусто. Снимите первое видео.", Ui.TEXT, 15));
            return;
        }
        Arrays.sort(dirs, (a, c) -> c.getName().compareTo(a.getName()));
        for (File d : dirs) list.addView(row(d));
    }

    private LinearLayout row(File d) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(Ui.round(this, Ui.CARD, Ui.LINE, 14));
        int p = Ui.dp(this, 10);
        r.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        r.setLayoutParams(lp);
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(Ui.round(this, Ui.LINE, 0, 8));
        int s = Ui.dp(this, 72);
        r.addView(iv, new LinearLayout.LayoutParams(s, s));
        LinearLayout txt = Ui.column(this);
        txt.setPadding(Ui.dp(this, 12), 0, 0, 0);
        File video = new File(d, "video.mp4");
        String kind = d.getName().startsWith("ar-") ? "AR-проверка" : "Видео";
        String when = d.getName().replaceAll("^[a-z]+-", "").replaceFirst("(\\d{4})(\\d{2})(\\d{2})-(\\d{2})(\\d{2})(\\d{2})", "$3.$2.$1  $4:$5");
        txt.addView(Ui.text(this, kind + " · " + when, Ui.TEXT, 15));
        boolean signed = new File(d, "manifest.json").exists();
        txt.addView(Ui.text(this, (signed ? "✓ подписано" : "не подписано") + String.format(Locale.US, " · %.1f МБ", video.length() / 1048576.0), signed ? Ui.OK : Ui.WARN, 13));
        r.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
        r.setOnClickListener(v -> {
            Intent it = new Intent(this, ViewerActivity.class);
            it.putExtra("dir", d.getAbsolutePath());
            startActivity(it);
        });
        pool.execute(() -> {
            Bitmap bm = null;
            try {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                mmr.setDataSource(video.getAbsolutePath());
                bm = mmr.getFrameAtTime(500_000);
                mmr.release();
            } catch (Exception ignored) {
            }
            final Bitmap fb = bm;
            if (fb != null) runOnUiThread(() -> iv.setImageBitmap(fb));
        });
        return r;
    }
}
