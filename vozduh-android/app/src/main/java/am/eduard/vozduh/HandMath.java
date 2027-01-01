package am.eduard.vozduh;

/** Turns the model's flat landmarks plus its metric hand shape into real distances from one camera. */
final class HandMath {
    /**
     * @param uv    21 pairs: ray slopes (x/z, y/z) in the upright image, x right, y down
     * @param shape 21 triples in metres, hand centred, same axes, z away from the camera
     * @return 21 points in metres in the upright camera frame, or null
     */
    static float[][] solve(float[] uv, float[] shape) {
        double a00 = 0, a02 = 0, a12 = 0, a22 = 0, b0 = 0, b1 = 0, b2 = 0;
        int n = uv.length / 2;
        for (int i = 0; i < n; i++) {
            double u = uv[2 * i], v = uv[2 * i + 1], x = shape[3 * i], y = shape[3 * i + 1], z = shape[3 * i + 2];
            double p = u * z - x, q = v * z - y;
            a00++; a02 -= u; a12 -= v; a22 += u * u + v * v;
            b0 += p; b1 += q; b2 -= u * p + v * q;
        }
        double det = a22 - (a02 * a02 + a12 * a12) / a00;
        if (det < 1e-9) return null;
        double tz = (b2 - (a02 * b0 + a12 * b1) / a00) / det;
        if (!(tz > 0.08 && tz < 2.5)) return null;
        float[][] r = new float[n][];
        for (int i = 0; i < n; i++) {
            float z = (float) Math.max(0.05, tz + shape[3 * i + 2]);
            r[i] = V.v(uv[2 * i] * z, uv[2 * i + 1] * z, z);
        }
        return r;
    }

    /** Adaptive smoothing: calm when still, quick when moving (1-euro filter). */
    static final class Smooth {
        private float x, dx;
        private boolean has;
        private final float min, beta;
        Smooth(float min, float beta) { this.min = min; this.beta = beta; }
        float next(float v, float dt) {
            if (!has) { has = true; x = v; dx = 0; return v; }
            dx += k(1f, dt) * ((v - x) / dt - dx);
            x += k(min + beta * Math.abs(dx), dt) * (v - x);
            return x;
        }
        void x(float v) { x = v; }
        void reset() { has = false; }
        private static float k(float f, float dt) { float r = (float) (2 * Math.PI * f * dt); return r / (1 + r); }
    }
    private HandMath() { }
}
