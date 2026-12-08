package am.hanis.capture;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.util.Arrays;
import java.util.Locale;

/** Главный экран: два режима записи и отправка последней сессии. */
public class MainActivity extends Activity {
    private TextView list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 80, 40, 40);
        root.setBackgroundColor(Color.rgb(13, 16, 19));

        TextView title = new TextView(this);
        title.setText("HANIS Capture");
        title.setTextColor(Color.rgb(127, 209, 185));
        title.setTextSize(26);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Тестовое приложение: собирает всё, что телефон умеет измерить о сцене. Данные остаются на телефоне, пока вы их не отправите.");
        sub.setTextColor(Color.rgb(139, 152, 165));
        sub.setPadding(0, 10, 0, 30);
        root.addView(sub);

        root.addView(button("1 · AR-запись: глубина + движение (10 с)", () ->
                startActivity(new Intent(this, ArCaptureActivity.class))));
        root.addView(button("2 · Проверки камеры: вспышка, фокус, ISO, две камеры", () ->
                startActivity(new Intent(this, CameraChecksActivity.class))));
        root.addView(button("Отправить последнюю сессию (zip)", this::shareLatest));

        list = new TextView(this);
        list.setTextColor(Color.rgb(230, 235, 239));
        list.setPadding(0, 30, 0, 0);
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        root.addView(sv);
        setContentView(root);

        requestPermissions(new String[]{Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
    }

    private Button button(String text, Runnable r) {
        Button bt = new Button(this);
        bt.setText(text);
        bt.setAllCaps(false);
        bt.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        bt.setOnClickListener(v -> r.run());
        return bt;
    }

    @Override
    protected void onResume() {
        super.onResume();
        File[] zips = Util.sessionsRoot(this).listFiles((d, n) -> n.endsWith(".zip"));
        StringBuilder sb = new StringBuilder("Сохранённые сессии:\n");
        if (zips == null || zips.length == 0) sb.append("пока нет");
        else {
            Arrays.sort(zips, (a, c) -> Long.compare(c.lastModified(), a.lastModified()));
            for (File z : zips)
                sb.append(String.format(Locale.US, "• %s — %.1f МБ\n", z.getName(), z.length() / 1048576.0));
        }
        list.setText(sb.toString());
    }

    private void shareLatest() {
        File[] zips = Util.sessionsRoot(this).listFiles((d, n) -> n.endsWith(".zip"));
        if (zips == null || zips.length == 0) {
            Toast.makeText(this, "Сессий пока нет", Toast.LENGTH_SHORT).show();
            return;
        }
        Arrays.sort(zips, (a, c) -> Long.compare(c.lastModified(), a.lastModified()));
        Uri uri = FileProvider.getUriForFile(this, "am.hanis.capture.files", zips[0]);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("application/zip");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, "Отправить " + zips[0].getName()));
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (res.length > 0 && res[0] != PackageManager.PERMISSION_GRANTED)
            Toast.makeText(this, "Без доступа к камере приложение не сможет ничего записать", Toast.LENGTH_LONG).show();
    }
}
