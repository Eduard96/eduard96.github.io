package am.hanis.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Главный экран: снять, галерея, AR-проверка глубины, что проверяется. */
public class MainActivity extends Activity {
    private TextView perms;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.column(this);
        int p = Ui.dp(this, 20);
        root.setPadding(p, Ui.dp(this, 36), p, p);
        root.addView(Ui.title(this, "HANIS"));
        TextView sub = Ui.text(this, "Здесь и сейчас. Видео, снятое только этим приложением, с проверками «живая сцена, не экран» и подписью защищённого чипа телефона.", Ui.MUTED, 14);
        sub.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 16));
        root.addView(sub);

        root.addView(Ui.tile(this, "●  Снять видео", "Выбор камеры, проверки перед записью (≈8 с), запись со звуком и датчиками, подпись.", Ui.BAD,
                v -> startActivity(new Intent(this, CaptureActivity.class))));
        root.addView(Ui.tile(this, "▦  Галерея HANIS", "Ваши подписанные съёмки: просмотр, итоги проверок, проверка подписи, отправка, копия в галерею телефона.", Ui.OK,
                v -> startActivity(new Intent(this, GalleryActivity.class))));
        root.addView(Ui.tile(this, "◈  AR-проверка глубины", "10 с: карта глубины ARCore, путь телефона в метрах, кадры, датчики. Для проверки «объём или плоскость».", Ui.WARN,
                v -> startActivity(new Intent(this, ArCaptureActivity.class))));
        root.addView(Ui.tile(this, "?  Что проверяется", "Список всех проверок: что делает телефон, что сделает сервер.", Ui.MUTED,
                v -> startActivity(new Intent(this, InfoActivity.class))));

        perms = Ui.text(this, "", Ui.MUTED, 12);
        perms.setPadding(0, Ui.dp(this, 12), 0, 0);
        root.addView(perms);
        sv.addView(root);
        setContentView(sv);
        askPermissions();
    }

    static String[] wanted() {
        List<String> l = new ArrayList<>();
        l.add(Manifest.permission.CAMERA);
        l.add(Manifest.permission.RECORD_AUDIO);
        l.add(Manifest.permission.ACCESS_FINE_LOCATION);
        l.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        l.add(Manifest.permission.READ_PHONE_STATE);
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.NEARBY_WIFI_DEVICES);
        return l.toArray(new String[0]);
    }

    private void askPermissions() {
        List<String> need = new ArrayList<>();
        for (String s : wanted()) if (checkSelfPermission(s) != PackageManager.PERMISSION_GRANTED) need.add(s);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
    }

    @Override
    protected void onResume() {
        super.onResume();
        StringBuilder sb = new StringBuilder("Доступы: ");
        String[] names = {"камера", "микрофон", "точное место", "примерное место", "сотовая сеть", "Wi-Fi рядом"};
        String[] w = wanted();
        for (int i = 0; i < w.length; i++)
            sb.append(names[i]).append(checkSelfPermission(w[i]) == PackageManager.PERMISSION_GRANTED ? " ✓  " : " ✗  ");
        perms.setText(sb.toString());
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        onResume();
    }
}
