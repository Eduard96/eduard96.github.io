package am.eduard.vozduh;

import android.media.Image;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.List;

/** Everything drawn over the camera picture. */
final class Gfx {
    static final int SIDES = 10;
    static final class Mesh { int vbo, ibo, count; }
    int cameraTexture, depthTexture;
    private int bg, bgPos, bgTex, prog, aPos, aNor;
    private int uMvp, uMv, uColor, uLight, uFlat, uHit, uWave, uDepthOn, uDepth, uO, uDu, uDv, uView;
    boolean depthReady;
    float light = 1;
    final float[] uv = new float[8];
    private final FloatBuffer quad = floats(new float[]{-1, -1, 1, -1, -1, 1, 1, 1});
    private int viewW = 1, viewH = 1;
    private ByteBuffer depthBuf;

    static FloatBuffer floats(float[] a) {
        FloatBuffer b = ByteBuffer.allocateDirect(a.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(a).position(0);
        return b;
    }

    void create() {
        int[] t = new int[2];
        GLES20.glGenTextures(2, t, 0);
        cameraTexture = t[0];
        depthTexture = t[1];
        depthReady = false;
        tex(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexture, GLES20.GL_LINEAR);
        tex(GLES20.GL_TEXTURE_2D, depthTexture, GLES20.GL_NEAREST);
        bg = program("attribute vec4 p;attribute vec2 t;varying vec2 v;void main(){gl_Position=p;v=t;}",
            "#extension GL_OES_EGL_image_external : require\nprecision mediump float;varying vec2 v;uniform samplerExternalOES s;void main(){gl_FragColor=texture2D(s,v);}");
        bgPos = GLES20.glGetAttribLocation(bg, "p");
        bgTex = GLES20.glGetAttribLocation(bg, "t");
        prog = program("precision highp float;attribute vec3 p;attribute vec3 n;uniform mat4 mvp,mv;uniform vec3 hit,wave;varying vec3 vn,ve;"
                + "void main(){vec3 d=p-hit;vec3 q=p+wave*exp(-dot(d,d)*180.0);vec4 e=mv*vec4(q,1.0);ve=e.xyz;vn=(mv*vec4(n,0.0)).xyz;gl_Position=mvp*vec4(q,1.0);}",
            "precision highp float;varying vec3 vn,ve;uniform vec4 color;uniform float light,flat_,depthOn;uniform sampler2D depth;uniform vec2 o,du,dv,view;"
                + "void main(){float a=color.a;if(depthOn>0.5){vec2 s=gl_FragCoord.xy/view;vec4 t=texture2D(depth,o+du*s.x+dv*s.y);float mm=(t.r+t.a*256.0)*255.0;float z=-ve.z*1000.0;"
                + "if(mm>100.0)a*=1.0-0.88*smoothstep(mm*1.05+60.0,mm*1.12+130.0,z);}"
                + "if(flat_>0.5){gl_FragColor=vec4(color.rgb*a,a);return;}"
                + "vec3 n=normalize(vn),e=normalize(-ve),l=normalize(vec3(0.35,0.8,0.5));float f=0.55+0.45*max(dot(n,l),0.0)+0.12*n.y;float s=pow(max(dot(n,normalize(l+e)),0.0),40.0);float r=pow(1.0-max(dot(n,e),0.0),3.0);"
                + "gl_FragColor=vec4((color.rgb*f*light+vec3(s*0.45+r*0.18))*a,a);}");
        aPos = GLES20.glGetAttribLocation(prog, "p");
        aNor = GLES20.glGetAttribLocation(prog, "n");
        uMvp = u("mvp"); uMv = u("mv"); uColor = u("color"); uLight = u("light"); uFlat = u("flat_"); uHit = u("hit"); uWave = u("wave");
        uDepthOn = u("depthOn"); uDepth = u("depth"); uO = u("o"); uDu = u("du"); uDv = u("dv"); uView = u("view");
    }

    private int u(String n) { return GLES20.glGetUniformLocation(prog, n); }

    private static void tex(int kind, int id, int filter) {
        GLES20.glBindTexture(kind, id);
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_MIN_FILTER, filter);
        GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_MAG_FILTER, filter);
    }

    private static int program(String vs, String fs) {
        int p = GLES20.glCreateProgram();
        for (int i = 0; i < 2; i++) {
            int s = GLES20.glCreateShader(i == 0 ? GLES20.GL_VERTEX_SHADER : GLES20.GL_FRAGMENT_SHADER);
            GLES20.glShaderSource(s, i == 0 ? vs : fs);
            GLES20.glCompileShader(s);
            int[] ok = new int[1];
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
            if (ok[0] == 0) throw new IllegalStateException("shader: " + GLES20.glGetShaderInfoLog(s));
            GLES20.glAttachShader(p, s);
        }
        GLES20.glLinkProgram(p);
        return p;
    }

    void size(int w, int h) { viewW = w; viewH = h; GLES20.glViewport(0, 0, w, h); }

    void background() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glUseProgram(bg);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTexture);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glEnableVertexAttribArray(bgPos);
        GLES20.glEnableVertexAttribArray(bgTex);
        GLES20.glVertexAttribPointer(bgPos, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glVertexAttribPointer(bgTex, 2, GLES20.GL_FLOAT, false, 0, floats(uv));
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(bgPos);
        GLES20.glDisableVertexAttribArray(bgTex);
    }

    /** Real distances in millimetres, packed into two channels. */
    void depth(Image d) {
        int w = d.getWidth(), h = d.getHeight(), row = d.getPlanes()[0].getRowStride();
        ByteBuffer src = d.getPlanes()[0].getBuffer();
        if (depthBuf == null || depthBuf.capacity() != w * h * 2) depthBuf = ByteBuffer.allocateDirect(w * h * 2);
        depthBuf.clear();
        for (int y = 0; y < h; y++) {
            src.limit(Math.min(src.capacity(), y * row + w * 2));
            src.position(y * row);
            depthBuf.put(src);
        }
        depthBuf.position(0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTexture);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE_ALPHA, w, h, 0, GLES20.GL_LUMINANCE_ALPHA, GLES20.GL_UNSIGNED_BYTE, depthBuf);
        depthReady = true;
    }

    void begin(boolean occlusion) {
        GLES20.glUseProgram(prog);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthFunc(GLES20.GL_LESS);
        GLES20.glDepthMask(true);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, depthTexture);
        GLES20.glUniform1i(uDepth, 0);
        GLES20.glUniform1f(uDepthOn, occlusion && depthReady ? 1 : 0);
        GLES20.glUniform2f(uO, uv[0], uv[1]);
        GLES20.glUniform2f(uDu, uv[2] - uv[0], uv[3] - uv[1]);
        GLES20.glUniform2f(uDv, uv[4] - uv[0], uv[5] - uv[1]);
        GLES20.glUniform2f(uView, viewW, viewH);
        GLES20.glUniform1f(uLight, light);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glEnableVertexAttribArray(aNor);
    }

    void end() {
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aNor);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        GLES20.glColorMask(true, true, true, true);
    }

    void draw(Mesh m, float[] mvp, float[] mv, int color, float alpha, boolean flat, float[] hit, float[] wave) {
        if (m == null || m.count == 0) return;
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
        GLES20.glUniformMatrix4fv(uMv, 1, false, mv, 0);
        GLES20.glUniform4f(uColor, (color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, alpha);
        GLES20.glUniform1f(uFlat, flat ? 1 : 0);
        GLES20.glUniform3f(uHit, hit[0], hit[1], hit[2]);
        GLES20.glUniform3f(uWave, wave[0], wave[1], wave[2]);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, m.vbo);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, m.ibo);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, 0);
        GLES20.glVertexAttribPointer(aNor, 3, GLES20.GL_FLOAT, false, 24, 12);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, m.count, GLES20.GL_UNSIGNED_SHORT, 0);
    }

    static void free(Mesh m) {
        if (m != null) GLES20.glDeleteBuffers(2, new int[]{m.vbo, m.ibo}, 0);
    }

    /** Round tube with rounded ends along a line; a single point becomes a ball. */
    static Mesh tube(Mesh m, List<float[]> pts, float r) {
        if (m == null) {
            m = new Mesh();
            int[] b = new int[2];
            GLES20.glGenBuffers(2, b, 0);
            m.vbo = b[0];
            m.ibo = b[1];
        }
        int n = pts.size();
        m.count = 0;
        if (n == 0) return m;
        int rings = n + 6;
        float[] v = new float[rings * SIDES * 6];
        short[] ix = new short[(rings - 1) * SIDES * 6];
        float[] side = null;
        int at = 0;
        for (int k = 0; k < rings; k++) {
            int i = Math.max(0, Math.min(n - 1, k - 3));
            float[] c = pts.get(i), t = V.norm(V.sub(pts.get(Math.min(n - 1, i + 1)), pts.get(Math.max(0, i - 1))));
            if (V.len(t) < 0.5f) t = V.v(0, 1, 0);
            if (side == null) side = V.norm(V.cross(t, Math.abs(t[1]) < 0.9f ? V.v(0, 1, 0) : V.v(1, 0, 0)));
            float[] s = V.mad(side, t, -V.dot(side, t));
            if (V.len(s) < 1e-3f) s = V.cross(t, Math.abs(t[1]) < 0.9f ? V.v(0, 1, 0) : V.v(1, 0, 0));
            side = V.norm(s);
            float[] up = V.cross(t, side);
            double ang = k < 3 ? -Math.PI / 2 * (3 - k) / 3.0 : k >= n + 3 ? Math.PI / 2 * (k - n - 2) / 3.0 : 0;
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            for (int j = 0; j < SIDES; j++) {
                double a = 2 * Math.PI * j / SIDES;
                float[] nr = V.mad(V.mul(V.add(V.mul(side, (float) Math.cos(a)), V.mul(up, (float) Math.sin(a))), cs), t, sn);
                for (int x = 0; x < 3; x++) { v[at + x] = c[x] + nr[x] * r; v[at + 3 + x] = nr[x]; }
                at += 6;
            }
        }
        int q = 0;
        for (int k = 0; k < rings - 1; k++) for (int j = 0; j < SIDES; j++) {
            int a = k * SIDES + j, b = k * SIDES + (j + 1) % SIDES, c = a + SIDES, d = b + SIDES;
            ix[q++] = (short) a; ix[q++] = (short) b; ix[q++] = (short) c; ix[q++] = (short) b; ix[q++] = (short) d; ix[q++] = (short) c;
        }
        ShortBuffer sb = ByteBuffer.allocateDirect(ix.length * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
        sb.put(ix).position(0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, m.vbo);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, v.length * 4, floats(v), GLES20.GL_DYNAMIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, m.ibo);
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, ix.length * 2, sb, GLES20.GL_DYNAMIC_DRAW);
        m.count = ix.length;
        return m;
    }
}
