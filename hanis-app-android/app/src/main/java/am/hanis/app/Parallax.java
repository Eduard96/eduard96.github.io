package am.hanis.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Параллакс во время записи.
 * Три независимых свидетельства:
 * 1) картинка: ближнее и дальнее смещаются по-разному (остаток после подгонки «плоскости» — гомографии);
 * 2) датчики: поворот по гироскопу совпадает со сдвигом картинки во времени;
 * 3) случайные команды: «направьте камеру вправо», «сдвиньте телефон влево»… — выполнены и по датчикам, и по картинке.
 * Все методы вызываются из одного рабочего потока; итог читается после остановки.
 */
final class Parallax {
    static final int W = 144, H = 256;
    private static final int B = 12;
    static final String[] DIR_NAMES = {"влево", "вправо", "вверх", "вниз"};
    static final String[] DIR_ARROWS = {"←", "→", "↑", "↓"};
    static final long LEAD_MS = 1200, WIN_MS = 2600, GAP_MS = 400;
    static final int N_CH = 3;

    private final boolean front;
    private final long t0;
    final int[] seq = new int[N_CH];
    /** true — повернуть камеру (гироскоп), false — сдвинуть телефон (объём сцены). */
    final boolean[] turn = new boolean[N_CH];
    private double rX, rY;                                       // накопленный поворот, рад
    private final int[] seen = new int[N_CH], tracked = new int[N_CH];

    // кадры
    private final int[][] ring = new int[4][];
    private final long[] ringT = new long[4];
    private int nFrames;

    // гироскоп между кадрами
    private double gx, gy, rotTotal;
    private long lastGyroNs;
    // ускорение → скорость → смещение (с утечкой, чтобы дрейф не копился)
    private double vx, vy, vz, px, py, pz, path;
    private long lastAccNs;

    // по парам кадров
    private final List<double[]> steps = new ArrayList<>();      // t, dx, dy, gx, gy (соседние кадры)
    private final List<double[]> parPairs = new ArrayList<>();   // t, medRes, medMag, n (через 3 кадра)
    final StringBuilder csv = new StringBuilder("t_ms,kind,dx_or_res,dy_or_mag,gyro_x_rad,gyro_y_rad,vectors\n");

    // команды
    private final double[][] chStart = new double[N_CH][];
    final double[] chImuCm = new double[N_CH], chImuOther = new double[N_CH], chVisPx = new double[N_CH], chVisOther = new double[N_CH];
    final int[] chResult = new int[N_CH]; // -1 ещё идёт, 0 нет, 1 частично, 2 да

    Parallax(boolean front, long t0Ms) {
        this.front = front;
        this.t0 = t0Ms;
        Random r = new Random();
        seq[0] = r.nextInt(4);
        for (int i = 1; i < N_CH; i++) do { seq[i] = r.nextInt(4); } while (seq[i] == seq[i - 1]);
        int shift = r.nextInt(N_CH);                             // один сдвиг на случайном месте, остальные — повороты
        for (int i = 0; i < N_CH; i++) turn[i] = i != shift;
        Arrays.fill(chResult, -1);
    }

    String order(int i) { return (turn[i] ? "направьте камеру " : "сдвиньте телефон ") + DIR_NAMES[seq[i]]; }

    static long totalMs() { return LEAD_MS + N_CH * WIN_MS + (N_CH - 1) * GAP_MS; }

    /** Какая команда сейчас: индекс или -1; в prog — доля времени окна. */
    static int active(long rel, float[] prog) {
        for (int i = 0; i < N_CH; i++) {
            long s = LEAD_MS + i * (WIN_MS + GAP_MS);
            if (rel >= s && rel < s + WIN_MS) { prog[0] = (rel - s) / (float) WIN_MS; return i; }
        }
        prog[0] = 0;
        return -1;
    }

    // ---------- датчики ----------
    void gyro(long ns, float x, float y) {
        if (lastGyroNs != 0) {
            double dt = (ns - lastGyroNs) / 1e9;
            if (dt > 0 && dt < 0.2) { gx += x * dt; gy += y * dt; rX += x * dt; rY += y * dt; rotTotal += Math.hypot(x, y) * dt; }
        }
        lastGyroNs = ns;
    }

    void accel(long ns, float ax, float ay, float az) {
        if (lastAccNs != 0) {
            double dt = (ns - lastAccNs) / 1e9;
            if (dt > 0 && dt < 0.2) {
                double k = Math.exp(-dt / 0.8);
                vx = (vx + ax * dt) * k;
                vy = (vy + ay * dt) * k;
                vz = (vz + az * dt) * k;
                px += vx * dt;
                py += vy * dt;
                pz += vz * dt;
                path += Math.sqrt(vx * vx + vy * vy + vz * vz) * dt;
            }
        }
        lastAccNs = ns;
    }

    // ---------- кадры ----------
    void frame(int[] argb, long tMs) {
        int[] g = new int[W * H];
        for (int i = 0; i < g.length; i++) {
            int c = argb[i];
            g[i] = (((c >> 16) & 255) * 77 + ((c >> 8) & 255) * 150 + (c & 255) * 29) >> 8;
        }
        int[] hist = new int[256];
        long sum = 0;
        for (int v : g) { hist[v]++; sum += v; }
        lumaMean = sum / (double) g.length;
        int acc = 0;
        for (int v = 255; v >= 0; v--) { acc += hist[v]; if (acc >= g.length / 10) { lumaP90 = v; break; } }
        int k = nFrames % 4;
        ring[k] = g;
        ringT[k] = tMs;
        nFrames++;
        long rel = tMs - t0;
        updateChallenges(rel);
        if (nFrames >= 2) {
            int[] prev = ring[(nFrames - 2) % 4];
            double[] m = field(prev, g, 7);
            int cj = activeIdx(rel);
            if (cj >= 0) { seen[cj]++; if (m != null) tracked[cj]++; }
            if (m != null) {
                double mdx = m[0], mdy = m[1];
                steps.add(new double[]{rel, mdx, mdy, gx, gy});
                csv.append(String.format(Locale.US, "%d,step,%.3f,%.3f,%.5f,%.5f,%d\n", rel, mdx, mdy, gx, gy, (int) m[4]));
                int ci = activeIdx(rel);
                if (ci >= 0) { visAcc[ci][0] += mdx; visAcc[ci][1] += mdy; }
            }
            gx = 0;
            gy = 0;
        }
        if (nFrames >= 4) {
            int[] old = ring[(nFrames - 4) % 4];
            double[] m = field(old, g, 13);
            if (m != null) {
                parPairs.add(new double[]{rel, m[2], m[3], m[4]});
                csv.append(String.format(Locale.US, "%d,parallax,%.3f,%.3f,,,%d\n", rel, m[2], m[3], (int) m[4]));
            }
        }
    }

    private final double[][] visAcc = new double[N_CH][2];
    private double lumaMean = -1, lumaP90 = -1;

    private int activeIdx(long rel) {
        float[] p = new float[1];
        return active(rel, p);
    }

    private void updateChallenges(long rel) {
        for (int i = 0; i < N_CH; i++) {
            long s = LEAD_MS + i * (WIN_MS + GAP_MS);
            if (chStart[i] == null && rel >= s) chStart[i] = new double[]{px, py, rX, rY};
            if (chStart[i] != null && chResult[i] < 0 && rel >= s + WIN_MS) finishChallenge(i);
        }
    }

    private void finishChallenge(int i) {
        double dX = (px - chStart[i][0]) * 100, dY = (py - chStart[i][1]) * 100; // см, оси телефона: x вправо, y вверх
        if (turn[i]) {   // градусы: камера вправо — это минус вокруг вертикали, вверх — плюс вокруг горизонтали
            dX = -Math.toDegrees(rY - chStart[i][3]);
            dY = Math.toDegrees(rX - chStart[i][2]);
            if (front) { dX = Math.abs(dX) * (seq[i] == 0 ? -1 : 1); dY = Math.abs(dY) * (seq[i] == 3 ? -1 : 1); }
        }
        double sx = visAcc[i][0], sy = visAcc[i][1];                             // px картинки: x вправо, y вниз
        double along, other, vAlong, vOther;
        switch (seq[i]) {
            case 0: along = -dX; other = dY; vAlong = sx; vOther = sy; break;   // телефон влево → сцена вправо
            case 1: along = dX; other = dY; vAlong = -sx; vOther = sy; break;
            case 2: along = dY; other = dX; vAlong = sy; vOther = sx; break;    // телефон вверх → сцена вниз
            default: along = -dY; other = dX; vAlong = -sy; vOther = sx; break;
        }
        if (front && seq[i] < 2) vAlong = Math.abs(vAlong); // фронтальная картинка может быть зеркальной
        chImuCm[i] = along;
        chImuOther[i] = other;
        chVisPx[i] = vAlong;
        chVisOther[i] = vOther;
        boolean imu = along >= (turn[i] ? 8.0 : 2.0) && along >= Math.abs(other) * 0.7;
        boolean vis = vAlong >= 10 && vAlong >= Math.abs(vOther) * 0.7;
        // при быстром повороте картинка смазывается: тогда хватает гироскопа
        if (turn[i] && imu && tracked[i] < seen[i] * 0.6) vis = true;
        chResult[i] = imu && vis ? 2 : imu || vis ? 1 : 0;
    }

    /** Поле движения блоками. Возвращает {медиана dx, медиана dy, медиана остатка гомографии, медиана сдвига, число векторов}. */
    private static double[] field(int[] a, int[] b, int R) {
        int m = R + 2;
        int cols = 6, rows = 10;
        double stepX = (W - 2 * m - B) / (double) (cols - 1), stepY = (H - 2 * m - B) / (double) (rows - 1);
        List<double[]> v = new ArrayList<>();
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++) {
                int x0 = (int) Math.round(m + c * stepX), y0 = (int) Math.round(m + r * stepY);
                double[] mv = match(a, b, x0, y0, R);
                if (mv != null) v.add(new double[]{x0 + B / 2.0, y0 + B / 2.0, mv[0], mv[1]});
            }
        if (v.size() < 12) return null;
        double[] dxs = new double[v.size()], dys = new double[v.size()], mags = new double[v.size()];
        for (int i = 0; i < v.size(); i++) { dxs[i] = v.get(i)[2]; dys[i] = v.get(i)[3]; mags[i] = Math.hypot(dxs[i], dys[i]); }
        double res = homographyResidual(v);
        return new double[]{median(dxs), median(dys), res, median(mags), v.size()};
    }

    /** Поиск блока: SAD, проверка текстуры и однозначности, доля пикселя по параболе. */
    private static double[] match(int[] a, int[] b, int x0, int y0, int R) {
        double mean = 0, var = 0;
        for (int y = 0; y < B; y++) for (int x = 0; x < B; x++) mean += a[(y0 + y) * W + x0 + x];
        mean /= B * B;
        for (int y = 0; y < B; y++) for (int x = 0; x < B; x++) { double d = a[(y0 + y) * W + x0 + x] - mean; var += d * d; }
        if (Math.sqrt(var / (B * B)) < 7) return null;
        int S = 2 * R + 1;
        int[] sad = new int[S * S];
        int best = Integer.MAX_VALUE, bi = 0;
        long sum = 0;
        for (int dy = -R; dy <= R; dy++)
            for (int dx = -R; dx <= R; dx++) {
                int s = 0;
                for (int y = 0; y < B; y++) {
                    int ra = (y0 + y) * W + x0, rb = (y0 + y + dy) * W + x0 + dx;
                    for (int x = 0; x < B; x++) s += Math.abs(a[ra + x] - b[rb + x]);
                }
                int idx = (dy + R) * S + dx + R;
                sad[idx] = s;
                sum += s;
                if (s < best) { best = s; bi = idx; }
            }
        double avg = sum / (double) (S * S);
        if (best > 0.55 * avg) return null;
        int bx = bi % S, by = bi / S;
        if (bx == 0 || by == 0 || bx == S - 1 || by == S - 1) return null; // упёрлись в край поиска
        double fx = sub(sad[by * S + bx - 1], best, sad[by * S + bx + 1]);
        double fy = sub(sad[(by - 1) * S + bx], best, sad[(by + 1) * S + bx]);
        return new double[]{bx - R + fx, by - R + fy};
    }

    private static double sub(double l, double c, double r) {
        double d = l - 2 * c + r;
        if (d <= 0) return 0;
        double o = (l - r) / (2 * d);
        return Math.max(-0.5, Math.min(0.5, o));
    }

    /** Подгонка гомографии (плоскость под любым поворотом и сдвигом) и медиана остатка в пикселях. */
    private static double homographyResidual(List<double[]> v) {
        double s = W / 2.0;
        double[][] A = new double[8][8];
        double[] bb = new double[8];
        for (double[] p : v) {
            double x = (p[0] - W / 2.0) / s, y = (p[1] - H / 2.0) / s;
            double u = x + p[2] / s, w = y + p[3] / s;
            double[] r1 = {x, y, 1, 0, 0, 0, -x * u, -y * u};
            double[] r2 = {0, 0, 0, x, y, 1, -x * w, -y * w};
            for (int i = 0; i < 8; i++) {
                bb[i] += r1[i] * u + r2[i] * w;
                for (int j = 0; j < 8; j++) A[i][j] += r1[i] * r1[j] + r2[i] * r2[j];
            }
        }
        for (int i = 0; i < 8; i++) A[i][i] += 1e-6;
        double[] h = Analyzer.gaussSolve(A, bb);
        if (h == null) return Double.NaN;
        double[] res = new double[v.size()];
        for (int k = 0; k < v.size(); k++) {
            double[] p = v.get(k);
            double x = (p[0] - W / 2.0) / s, y = (p[1] - H / 2.0) / s;
            double den = h[6] * x + h[7] * y + 1;
            double u = (h[0] * x + h[1] * y + h[2]) / den, w = (h[3] * x + h[4] * y + h[5]) / den;
            double eu = (u - x) * s - p[2], ew = (w - y) * s - p[3];
            res[k] = Math.hypot(eu, ew);
        }
        return median(res);
    }

    static double median(double[] a) {
        if (a.length == 0) return 0;
        double[] c = a.clone();
        Arrays.sort(c);
        return c[c.length / 2];
    }

    private static double corr(double[] a, double[] b) {
        int n = a.length;
        double ma = 0, mb = 0;
        for (int i = 0; i < n; i++) { ma += a[i] / n; mb += b[i] / n; }
        double sab = 0, saa = 0, sbb = 0;
        for (int i = 0; i < n; i++) { sab += (a[i] - ma) * (b[i] - mb); saa += (a[i] - ma) * (a[i] - ma); sbb += (b[i] - mb) * (b[i] - mb); }
        if (saa < 1e-12 || sbb < 1e-12) return 0;
        return sab / Math.sqrt(saa * sbb);
    }

    // ---------- итог ----------
    static final class Report {
        double parallaxPx, planarShare, coupling, rx, ry, slope, pathCm, rotDeg;
        int pairsUsed, steps;
        double P, C, Q, M, lumaMean, lumaP90;
        boolean planar;
        String json;
        List<String> lines = new ArrayList<>();
    }

    Report finish() {
        long nowRel = ringT[(Math.max(nFrames, 1) - 1) % 4] - t0;
        for (int i = 0; i < N_CH; i++) if (chResult[i] < 0 && chStart[i] != null) finishChallenge(i);
        Report r = new Report();
        r.steps = steps.size();
        r.lumaMean = lumaMean;
        r.lumaP90 = lumaP90;
        r.pathCm = path * 100;
        r.rotDeg = Math.toDegrees(rotTotal);

        List<Double> res = new ArrayList<>();
        int planarN = 0;
        for (double[] p : parPairs) {
            if (p[2] < 1.2 || Double.isNaN(p[1])) continue;
            res.add(p[1]);
            if (p[1] < 0.5) planarN++;
        }
        r.pairsUsed = res.size();
        double[] ra = new double[res.size()];
        for (int i = 0; i < ra.length; i++) ra[i] = res.get(i);
        r.parallaxPx = median(ra);
        r.planarShare = ra.length == 0 ? 0 : planarN / (double) ra.length;

        int n = steps.size();
        if (n >= 8) {
            double[] dx = new double[n], dy = new double[n], gX = new double[n], gY = new double[n];
            double ex = 0, ey = 0, sxy = 0, syy = 0;
            for (int i = 0; i < n; i++) {
                double[] s = steps.get(i);
                dx[i] = s[1]; dy[i] = s[2]; gX[i] = s[3]; gY[i] = s[4];
                ex += gY[i] * gY[i];
                ey += gX[i] * gX[i];
                sxy += dx[i] * gY[i];
                syy += gY[i] * gY[i];
            }
            r.rx = corr(dx, gY);
            r.ry = corr(dy, gX);
            double w = ex + ey;
            r.coupling = w < 1e-9 ? 0 : (ex * Math.abs(r.rx) + ey * Math.abs(r.ry)) / w;
            r.slope = syy < 1e-9 ? 0 : Math.abs(sxy / syy);
        }

        r.P = r.pairsUsed < 4 ? 0 : clamp((r.parallaxPx - 0.45) / 0.9);
        r.C = clamp((r.coupling - 0.3) / 0.5);
        double q = 0;
        for (int i = 0; i < N_CH; i++) q += Math.max(chResult[i], 0) / 2.0;
        r.Q = q / N_CH;
        r.M = clamp(Math.min(r.pathCm / 6.0, r.rotDeg / 6.0));
        r.planar = r.pairsUsed >= 5 && r.parallaxPx < 0.5 && r.planarShare > 0.5 && r.pathCm >= 3;

        String par = String.format(Locale.US, "остаток после подгонки плоскости: медиана %.2f px по %d парам кадров (плоскость даёт ≈0.2–0.4 px), путь телефона ≈ %.0f см, поворот ≈ %.0f°",
                r.parallaxPx, r.pairsUsed, r.pathCm, r.rotDeg);
        if (r.pairsUsed < 4) r.lines.add(Analyzer.line("warn", "Параллакс", "мало движения или текстуры в кадре. " + par));
        else if (r.planar) r.lines.add(Analyzer.line("bad", "Параллакс", "телефон двигался, а сцена сместилась как одна плоскость: экран или фото. " + par));
        else if (r.P >= 0.5) r.lines.add(Analyzer.line("ok", "Параллакс", "ближнее и дальнее смещаются по-разному: объёмная сцена. " + par));
        else r.lines.add(Analyzer.line("warn", "Параллакс", "объём заметен слабо: сцена далеко или сдвиг маленький. " + par));

        String cp = String.format(Locale.US, "связь поворота и сдвига картинки: %.2f (по горизонтали %.2f, по вертикали %.2f), масштаб ≈ %.0f px/рад, шагов %d",
                r.coupling, r.rx, r.ry, r.slope, n);
        r.lines.add(Analyzer.line(n < 8 ? "na" : r.coupling >= 0.6 ? "ok" : r.coupling >= 0.35 ? "warn" : "bad", "Картинка = датчики", cp));

        StringBuilder ch = new StringBuilder();
        for (int i = 0; i < N_CH; i++)
            ch.append(String.format(Locale.US, "%s«%s»: датчики %.1f %s, картинка %.0f px → %s", i > 0 ? "; " : "", order(i), chImuCm[i], turn[i] ? "°" : "см", chVisPx[i],
                    chResult[i] == 2 ? "да" : chResult[i] == 1 ? "частично" : chResult[i] == 0 ? "нет" : "—"));
        r.lines.add(Analyzer.line(r.Q >= 0.99 ? "ok" : r.Q >= 0.5 ? "warn" : "bad", "Случайные команды", ch.toString()));

        StringBuilder j = new StringBuilder("{");
        j.append(String.format(Locale.US, "\"duration_ms\":%d,\"frames\":%d,\"parallax_px\":%.3f,\"pairs\":%d,\"planar_share\":%.2f,\"planar\":%b,", nowRel, nFrames, r.parallaxPx, r.pairsUsed, r.planarShare, r.planar));
        j.append(String.format(Locale.US, "\"coupling\":%.3f,\"r_x\":%.3f,\"r_y\":%.3f,\"slope_px_per_rad\":%.1f,\"path_cm\":%.1f,\"rotation_deg\":%.1f,", r.coupling, r.rx, r.ry, r.slope, r.pathCm, r.rotDeg));
        j.append(String.format(Locale.US, "\"scores\":{\"parallax\":%.2f,\"coupling\":%.2f,\"challenges\":%.2f,\"motion\":%.2f},\"challenges\":[", r.P, r.C, r.Q, r.M));
        for (int i = 0; i < N_CH; i++)
            j.append(String.format(Locale.US, "%s{\"dir\":\"%s\",\"kind\":\"%s\",\"imu\":%.2f,\"imu_other\":%.2f,\"visual_px\":%.1f,\"visual_other_px\":%.1f,\"result\":%d}",
                    i > 0 ? "," : "", DIR_NAMES[seq[i]], turn[i] ? "turn_deg" : "shift_cm", chImuCm[i], chImuOther[i], chVisPx[i], chVisOther[i], chResult[i]));
        j.append("]}");
        r.json = j.toString();
        return r;
    }

    private static double clamp(double v) { return Math.max(0, Math.min(1, v)); }
}
