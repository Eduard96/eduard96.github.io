package am.eduard.vozduh;

/** Small vector and quaternion helpers. Quaternions are x,y,z,w. */
final class V {
    static float[] v(float x, float y, float z) { return new float[]{x, y, z}; }
    static float[] add(float[] a, float[] b) { return v(a[0] + b[0], a[1] + b[1], a[2] + b[2]); }
    static float[] sub(float[] a, float[] b) { return v(a[0] - b[0], a[1] - b[1], a[2] - b[2]); }
    static float[] mul(float[] a, float k) { return v(a[0] * k, a[1] * k, a[2] * k); }
    static float[] mad(float[] a, float[] b, float k) { return v(a[0] + b[0] * k, a[1] + b[1] * k, a[2] + b[2] * k); }
    static float dot(float[] a, float[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    static float[] cross(float[] a, float[] b) { return v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]); }
    static float len(float[] a) { return (float) Math.sqrt(dot(a, a)); }
    static float dist(float[] a, float[] b) { return len(sub(a, b)); }
    static float[] norm(float[] a) { float l = len(a); return l < 1e-9f ? v(0, 0, 0) : mul(a, 1 / l); }
    static float[] lerp(float[] a, float[] b, float k) { return mad(mul(a, 1 - k), b, k); }

    static float[] qmul(float[] a, float[] b) {
        return new float[]{a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1], a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
            a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3], a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]};
    }
    static float[] qinv(float[] q) { return new float[]{-q[0], -q[1], -q[2], q[3]}; }
    static float[] qnorm(float[] q) {
        float l = (float) Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
        return l < 1e-9f ? new float[]{0, 0, 0, 1} : new float[]{q[0] / l, q[1] / l, q[2] / l, q[3] / l};
    }
    static float[] rot(float[] q, float[] a) {
        float[] u = v(q[0], q[1], q[2]), t = mul(cross(u, a), 2);
        return add(mad(a, t, q[3]), cross(u, t));
    }
    static float[] qlerp(float[] a, float[] b, float k) {
        float s = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3] < 0 ? -1 : 1;
        float[] r = new float[4];
        for (int i = 0; i < 4; i++) r[i] = a[i] * (1 - k) + s * b[i] * k;
        return qnorm(r);
    }
    /** Rotation vector (axis times angle) of a quaternion. */
    static float[] rotvec(float[] q) {
        float s = q[3] < 0 ? -1 : 1;
        float[] u = v(q[0] * s, q[1] * s, q[2] * s);
        float l = len(u);
        return l < 1e-6f ? mul(u, 2) : mul(u, 2 * (float) Math.atan2(l, q[3] * s) / l);
    }
    static float[] fromRotvec(float[] r) {
        float a = len(r);
        if (a < 1e-7f) return new float[]{0, 0, 0, 1};
        float s = (float) Math.sin(a / 2) / a;
        return new float[]{r[0] * s, r[1] * s, r[2] * s, (float) Math.cos(a / 2)};
    }
    /** Quaternion from an orthonormal basis given as columns. */
    static float[] fromBasis(float[] x, float[] y, float[] z) {
        float m00 = x[0], m10 = x[1], m20 = x[2], m01 = y[0], m11 = y[1], m21 = y[2], m02 = z[0], m12 = z[1], m22 = z[2], t = m00 + m11 + m22, s;
        if (t > 0) { s = (float) Math.sqrt(t + 1) * 2; return qnorm(new float[]{(m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s, s / 4}); }
        if (m00 > m11 && m00 > m22) { s = (float) Math.sqrt(1 + m00 - m11 - m22) * 2; return qnorm(new float[]{s / 4, (m01 + m10) / s, (m02 + m20) / s, (m21 - m12) / s}); }
        if (m11 > m22) { s = (float) Math.sqrt(1 + m11 - m00 - m22) * 2; return qnorm(new float[]{(m01 + m10) / s, s / 4, (m12 + m21) / s, (m02 - m20) / s}); }
        s = (float) Math.sqrt(1 + m22 - m00 - m11) * 2;
        return qnorm(new float[]{(m02 + m20) / s, (m12 + m21) / s, s / 4, (m10 - m01) / s});
    }
    private V() { }
}
