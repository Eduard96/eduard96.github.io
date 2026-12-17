package am.hanis.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Разбор проверок прямо на телефоне. Каждая проверка даёт строку: статус|название|пояснение. */
final class Analyzer {
    private Analyzer() {}

    static final class Frame {
        final long tMs;
        final int phase; // 0 выкл, 1 вкл (короткие вспышки), 2 долгая вспышка
        final double[] b;
        Frame(long t, int ph, double[] b) { tMs = t; phase = ph; this.b = b; }
    }

    static String line(String st, String title, String detail) {
        return st + "|" + title + "|" + detail.replace("|", "/").replace("\n", " ");
    }

    static double median(double[] a) {
        if (a.length == 0) return 0;
        double[] c = a.clone();
        Arrays.sort(c);
        return c[c.length / 2];
    }

    static double[] avg(List<Frame> fr, int phase, long fromMs, long toMs) {
        double[] s = new double[48];
        int n = 0;
        for (Frame f : fr) {
            if (f.phase != phase || f.tMs < fromMs || f.tMs > toMs) continue;
            for (int i = 0; i < 48; i++) s[i] += f.b[i];
            n++;
        }
        if (n == 0) return null;
        for (int i = 0; i < 48; i++) s[i] /= n;
        return s;
    }

    static double[] gaussSolve(double[][] A, double[] b) {
        int n = b.length;
        double[][] M = new double[n][n + 1];
        for (int i = 0; i < n; i++) { System.arraycopy(A[i], 0, M[i], 0, n); M[i][n] = b[i]; }
        for (int c = 0; c < n; c++) {
            int p = c;
            for (int r = c + 1; r < n; r++) if (Math.abs(M[r][c]) > Math.abs(M[p][c])) p = r;
            if (Math.abs(M[p][c]) < 1e-12) return null;
            double[] t = M[c]; M[c] = M[p]; M[p] = t;
            for (int r = 0; r < n; r++) {
                if (r == c) continue;
                double f = M[r][c] / M[c][c];
                for (int k = c; k <= n; k++) M[r][k] -= f * M[c][k];
            }
        }
        double[] x = new double[n];
        for (int i = 0; i < n; i++) x[i] = M[i][n] / M[i][i];
        return x;
    }

    /** Вспышка: отражение умножает свет, излучение экрана добавляет вуаль. Плюс долгая вспышка — автояркость. */
    static List<String> flash(List<Frame> fr, long onStartHold, long holdMs, boolean exposureLocked) {
        List<String> out = new ArrayList<>();
        // короткие циклы: беру вторую половину каждого отрезка, чтобы переходы не мешали
        List<Frame> off = new ArrayList<>(), on = new ArrayList<>();
        int i = 0;
        while (i < fr.size()) {
            int j = i;
            while (j < fr.size() && fr.get(j).phase == fr.get(i).phase) j++;
            for (int k = i + (j - i) / 2; k < j; k++) {
                if (fr.get(k).phase == 0) off.add(fr.get(k));
                else if (fr.get(k).phase == 1) on.add(fr.get(k));
            }
            i = j;
        }
        if (off.isEmpty() || on.isEmpty()) {
            out.add(line("na", "Ответ на наш свет", "мало кадров"));
            return out;
        }
        double[] bOff = avg(off, 0, 0, Long.MAX_VALUE), bOn = avg(on, 1, 0, Long.MAX_VALUE);
        double[] gain = new double[48], delta = new double[48];
        double mo = 0, md = 0;
        for (int k = 0; k < 48; k++) {
            delta[k] = bOn[k] - bOff[k];
            gain[k] = delta[k] / Math.max(bOff[k], 4);
            mo += bOff[k] / 48;
            md += delta[k] / 48;
        }
        double G = median(gain);
        int bright = 0;
        for (double g : gain) if (g > 0.15) bright++;
        double brightShare = bright / 48.0;
        // прибавка = k·светлота + плавная вуаль (плоскость, квадраты, два «колокола» в центре)
        double[][] A = new double[9][9];
        double[] bb = new double[9];
        for (int k = 0; k < 48; k++) {
            double X = (k % 8) / 7.0 - 0.5, Y = (k / 8) / 5.0 - 0.5, r2 = X * X + Y * Y;
            double[] row = {bOff[k] / mo, 1, X, Y, X * X, X * Y, Y * Y, Math.exp(-r2 / 0.02), Math.exp(-r2 / 0.08)};
            for (int p = 0; p < 9; p++) { bb[p] += row[p] * delta[k]; for (int q = 0; q < 9; q++) A[p][q] += row[p] * row[q]; }
        }
        for (int p = 0; p < 9; p++) A[p][p] += 1e-4;
        double[] sol = gaussSolve(A, bb);
        double mult = sol != null && md > 0.5 ? sol[0] / md : 0;
        String base = String.format(Locale.US, "прибавка света: медиана %.0f%%, заметно ответило %.0f%% кадра, доля «умножения» %.2f (живое ≈1, экран ≈0)%s",
                G * 100, brightShare * 100, mult, exposureLocked ? "" : "; экспозицию зафиксировать не удалось");
        if (md <= 0.5) out.add(line("warn", "Ответ на наш свет", "кадр не посветлел: сцена далеко или это экран. " + base));
        else if (mult > 0.5 && mult < 2 && brightShare >= 0.7) out.add(line("ok", "Ответ на наш свет", "свет отразился от предметов всей площадью: живая поверхность. " + base));
        else if (mult < 0.2) out.add(line("bad", "Ответ на наш свет", "свет лёг вуалью, картинка светит сама: похоже на экран. " + base));
        else out.add(line("warn", "Ответ на наш свет", "смешанный ответ (возможно, живые края вокруг экрана). " + base));

        // долгая вспышка: догоняет ли картинка свет (автояркость экрана)
        double[] early = avg(fr, 2, onStartHold + 250, onStartHold + 700), late = avg(fr, 2, onStartHold + holdMs - 600, onStartHold + holdMs);
        double[] before = avg(fr, 0, onStartHold - 600, onStartHold);
        if (early != null && late != null && before != null) {
            double e = 0, l = 0, b0 = 0;
            for (int k = 0; k < 48; k++) { e += early[k] / 48; l += late[k] / 48; b0 += before[k] / 48; }
            double jump = e - b0, drift = l - e, ratio = drift / (Math.abs(jump) + 1);
            String d = String.format(Locale.US, "скачок сразу %.1f, дрейф за %.1f с %.1f, дрейф/скачок %.2f (живое ≈0, экран с автояркостью >1)", jump, holdMs / 1000.0, drift, ratio);
            out.add(line(ratio > 1 ? "bad" : ratio > 0.4 ? "warn" : "ok", "Поведение после вспышки", d));
        }
        return out;
    }

    /** Прогон фокуса: на каком расстоянии резок каждый участок. */
    static List<String> focus(List<double[]> sharp, List<Float> diopters, StringBuilder mapOut) {
        List<String> out = new ArrayList<>();
        if (sharp.isEmpty()) { out.add(line("na", "Глубина по фокусу", "камера не даёт ручной фокус")); return out; }
        int[] best = new int[48];
        double[] bestV = new double[48];
        for (int s = 0; s < sharp.size(); s++)
            for (int k = 0; k < 48; k++) if (sharp.get(s)[k] > bestV[k]) { bestV[k] = sharp.get(s)[k]; best[k] = s; }
        double[] cm = new double[48];
        for (int k = 0; k < 48; k++) {
            float d = diopters.get(best[k]);
            cm[k] = d > 0.05 ? 100.0 / d : 9999;
        }
        for (int y = 0; y < 6; y++) {
            for (int x = 0; x < 8; x++) { double v = cm[y * 8 + x]; mapOut.append(v >= 9999 ? " ∞ " : String.format(Locale.US, "%3.0f", v)).append(' '); }
            mapOut.append('\n');
        }
        double[] fin = Arrays.stream(cm).filter(v -> v < 9999).toArray();
        String d;
        if (fin.length < 10) d = "большая часть кадра дальше ~2 м (резкость на бесконечности)";
        else {
            double[] s = fin.clone();
            Arrays.sort(s);
            d = String.format(Locale.US, "участки резки от %.0f до %.0f см (10–90%%). Карта сохранена. Сантиметры приблизительные: фокус телефона некалиброван", s[s.length / 10], s[s.length * 9 / 10]);
        }
        out.add(line("info", "Глубина по фокусу", d));
        return out;
    }

    /** Полосы мерцания при короткой выдержке: в каком месте кадра бегут полосы. */
    static List<String> flicker(List<double[][]> profiles, boolean manual) {
        List<String> out = new ArrayList<>();
        if (profiles.size() < 4) { out.add(line("na", "Полосы мерцания", "мало кадров")); return out; }
        int[] hits = new int[3];
        for (int st = 0; st < 3; st++)
            for (int f = 1; f < profiles.size(); f++) {
                double[] a = profiles.get(f)[st], b = profiles.get(f - 1)[st];
                int n = a.length;
                double[] d = new double[n];
                for (int i = 0; i < n; i++) d[i] = a[i] - b[i];
                double best = 0;
                double[] pw = new double[57];
                for (int k = 4; k <= 60; k++) {
                    double re = 0, im = 0;
                    for (int i = 0; i < n; i++) { double ang = 2 * Math.PI * k * i / n; re += d[i] * Math.cos(ang); im -= d[i] * Math.sin(ang); }
                    pw[k - 4] = re * re + im * im;
                    best = Math.max(best, pw[k - 4]);
                }
                if (best / Math.max(median(pw), 1e-9) > 14) hits[st]++;
            }
        int need = (profiles.size() - 1) / 2 + 1, on = 0;
        for (int h : hits) if (h >= need) on++;
        String d = String.format(Locale.US, "полосы по частям кадра (лево/центр/право): %d/%d/%d из %d кадров; выдержка %s",
                hits[0], hits[1], hits[2], profiles.size() - 1, manual ? "короткая ручная" : "автоматическая");
        if (on == 0) out.add(line("ok", "Полосы мерцания", "бегущих полос нет. " + d));
        else if (on == 3) out.add(line("warn", "Полосы мерцания", "мерцает весь кадр ровно: скорее светодиодная лампа. " + d));
        else out.add(line("warn", "Полосы мерцания", "полосы бегут в части кадра: там мерцает экран — или лампа светит только на эту часть. " + d));
        return out;
    }

    /** Абсолютная яркость по настоящим выдержке, ISO и диафрагме. */
    static String brightness(double meanLuma, double p90Luma, long expNs, int iso, float aperture, double sunEl) {
        if (expNs <= 0 || iso <= 0 || aperture <= 0) return line("na", "Потолок яркости экрана", "камера не отдала выдержку/ISO");
        double t = expNs / 1e9, lmid = 12.5 * aperture * aperture / (t * iso);
        double lmed = lmid * lin(meanLuma) / 0.18, lbright = lmid * lin(p90Luma) / 0.18;
        String d = String.format(Locale.US, "яркие места ≈ %.0f кд/м², середина ≈ %.0f кд/м² (выдержка 1/%.0f с, ISO %d, f/%.1f). Потолок экранов ≈ 1000–1500 кд/м²", lbright, lmed, 1 / t, iso, aperture);
        if (lbright > 3000) return line("ok", "Потолок яркости экрана", "сцена ярче любого экрана: живой свет. " + d);
        if (!Double.isNaN(sunEl) && sunEl > 8 && lbright < 1500) return line("info", "Потолок яркости экрана", String.format(Locale.US, "солнце на %.0f°, но сцена тусклая: помещение, тень или экран. ", sunEl) + d);
        return line("info", "Потолок яркости экрана", d);
    }

    static double lin(double v) {
        v /= 255;
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }
}
