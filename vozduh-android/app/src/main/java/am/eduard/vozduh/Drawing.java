package am.eduard.vozduh;

import java.util.ArrayList;
import java.util.List;

/** One drawing: strokes in local coordinates plus a light body that can be pushed, spun and carried. */
final class Drawing {
    static final class Stroke {
        final List<float[]> pts = new ArrayList<>();
        int color;
        float width;
        boolean dirty = true;
        Object mesh;
    }
    static final class Hit { float[] local, world; float gap; }

    final List<Stroke> strokes = new ArrayList<>();
    float[] p = V.v(0, 0, 0), q = {0, 0, 0, 1}, vel = V.v(0, 0, 0), w = V.v(0, 0, 0);
    float[] home = V.v(0, 0, 0), homeQ = {0, 0, 0, 1};
    float radius = 0.05f;
    boolean held;
    float[] waveAt = V.v(0, 0, 0), waveDir = V.v(0, 0, 0);
    float waveAge = 9;
    long finished;

    float[] toLocal(float[] a) { return V.rot(V.qinv(q), V.sub(a, p)); }
    float[] toWorld(float[] a) { return V.add(p, V.rot(q, a)); }

    /** Moves the origin to the middle of the strokes without moving anything visible. */
    void recentre() {
        float[] lo = {9e9f, 9e9f, 9e9f}, hi = {-9e9f, -9e9f, -9e9f};
        for (Stroke s : strokes) for (float[] a : s.pts) for (int i = 0; i < 3; i++) { lo[i] = Math.min(lo[i], a[i]); hi[i] = Math.max(hi[i], a[i]); }
        if (lo[0] > hi[0]) return;
        float[] c = V.mul(V.add(lo, hi), 0.5f);
        radius = 0.02f;
        for (Stroke s : strokes) {
            for (int i = 0; i < s.pts.size(); i++) { float[] a = V.sub(s.pts.get(i), c); s.pts.set(i, a); radius = Math.max(radius, V.len(a) + s.width); }
            s.dirty = true;
        }
        p = V.add(p, V.rot(q, c));
        home = V.add(home, V.rot(homeQ, c));
    }

    /**
     * Closest place to a finger. One camera sees sideways position well and depth roughly,
     * so distance along the view ray counts less.
     */
    Hit nearest(float[] f, float[] eye, float depthWeight) {
        float[] ray = V.rot(V.qinv(q), V.norm(V.sub(f, eye))), a = toLocal(f);
        Hit h = null;
        for (Stroke s : strokes) {
            int n = s.pts.size();
            for (int i = 0; i < Math.max(1, n - 1) && n > 0; i++) {
                float[] u = s.pts.get(i), e = n > 1 ? V.sub(s.pts.get(i + 1), u) : V.v(0, 0, 0), d = V.sub(a, u);
                float ee = V.dot(e, e), k = ee < 1e-10f ? 0 : Math.max(0, Math.min(1, V.dot(d, e) / ee));
                float[] c = V.mad(u, e, k), g = V.sub(a, c);
                float along = V.dot(g, ray), side2 = Math.max(0, V.dot(g, g) - along * along);
                float gap = (float) Math.sqrt(side2 + along * along * depthWeight * depthWeight) - s.width;
                if (h == null || gap < h.gap) { h = new Hit(); h.gap = gap; h.local = c; }
            }
        }
        if (h != null) h.world = toWorld(h.local);
        return h;
    }

    /** Distance from a ray to the drawing: used for taps on the screen. */
    Hit nearestToRay(float[] o, float[] dir) {
        Hit h = null;
        for (Stroke s : strokes) for (float[] a : s.pts) {
            float[] wp = toWorld(a), d = V.sub(wp, o);
            float t = V.dot(d, dir);
            if (t < 0.05f) continue;
            float gap = V.len(V.mad(d, dir, -t)) - s.width;
            if (h == null || gap < h.gap) { h = new Hit(); h.gap = gap; h.local = a; h.world = wp; }
        }
        return h;
    }

    float[] pointVel(float[] world) { return V.add(vel, V.cross(w, V.sub(world, p))); }

    /** Pushes the drawing at a point so that this point gains speed dv along n. */
    void push(float[] at, float[] n, float dv) {
        float[] r = V.sub(at, p), rn = V.cross(r, n);
        float in = 1 / (0.4f * Math.max(0.0025f, radius * radius));
        float j = dv / (1 + V.dot(rn, rn) * in);
        vel = V.mad(vel, n, j);
        w = V.mad(w, rn, j * in);
        float s = V.len(vel), a = V.len(w);
        if (s > 3) vel = V.mul(vel, 3 / s);
        if (a > 14) w = V.mul(w, 14 / a);
    }

    void wave(float[] local, float[] worldDir, float size) {
        waveAt = local;
        waveDir = V.mul(V.rot(V.qinv(q), V.norm(worldDir)), Math.min(0.03f, size));
        waveAge = 0;
    }

    void step(float dt, boolean returns) {
        waveAge += dt;
        if (held) return;
        for (float left = dt; left > 0; left -= 1 / 240f) {
            float h = Math.min(left, 1 / 240f);
            if (returns) {
                vel = V.add(vel, V.mul(V.sub(V.mul(V.sub(home, p), 28), V.mul(vel, 2.8f)), h));
                float[] e = V.rotvec(V.qmul(homeQ, V.qinv(q)));
                w = V.add(w, V.mul(V.sub(V.mul(e, 26), V.mul(w, 2.6f)), h));
            } else {
                vel = V.mul(vel, Math.max(0, 1 - 1.6f * h));
                w = V.mul(w, Math.max(0, 1 - 1.3f * h));
            }
            p = V.mad(p, vel, h);
            q = V.qnorm(V.qmul(V.fromRotvec(V.mul(w, h)), q));
        }
        if (!returns) { home = p.clone(); homeQ = q.clone(); }
    }

    /** Follows the room when tracking corrects itself. */
    void shift(float[] dq, float[] dt) {
        p = V.add(V.rot(dq, p), dt); q = V.qnorm(V.qmul(dq, q));
        home = V.add(V.rot(dq, home), dt); homeQ = V.qnorm(V.qmul(dq, homeQ));
        vel = V.rot(dq, vel); w = V.rot(dq, w);
    }

    /** Evens out hand shake; a nearly flat sketch also gets its depth noise pressed down. */
    static void tidy(Stroke s, float[] viewDir) {
        for (int k = 0; k < 2 && s.pts.size() > 4; k++) {
            List<float[]> o = new ArrayList<>();
            int n = s.pts.size();
            o.add(s.pts.get(0));
            for (int i = 1; i < n - 1; i++) o.add(V.add(V.mul(s.pts.get(i), 0.5f), V.mul(V.add(s.pts.get(i - 1), s.pts.get(i + 1)), 0.25f)));
            o.add(s.pts.get(n - 1));
            s.pts.clear();
            s.pts.addAll(o);
        }
        if (viewDir != null && s.pts.size() > 4) {
            float m = 0, lo = 9e9f, hi = -9e9f;
            for (float[] a : s.pts) { float d = V.dot(a, viewDir); m += d; lo = Math.min(lo, d); hi = Math.max(hi, d); }
            m /= s.pts.size();
            float size = 0;
            for (float[] a : s.pts) size = Math.max(size, V.dist(a, s.pts.get(0)));
            if (hi - lo < 0.05f || hi - lo < size * 0.35f)
                for (int i = 0; i < s.pts.size(); i++) { float[] a = s.pts.get(i); s.pts.set(i, V.mad(a, viewDir, (m - V.dot(a, viewDir)) * 0.75f)); }
        }
        s.dirty = true;
    }
}
