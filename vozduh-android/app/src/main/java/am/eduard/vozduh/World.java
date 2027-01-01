package am.eduard.vozduh;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.Image;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.util.Log;
import com.google.ar.core.Anchor;
import com.google.ar.core.AugmentedImage;
import com.google.ar.core.Camera;
import com.google.ar.core.CameraIntrinsics;
import com.google.ar.core.Config;
import com.google.ar.core.Coordinates2d;
import com.google.ar.core.Frame;
import com.google.ar.core.LightEstimate;
import com.google.ar.core.Plane;
import com.google.ar.core.Pose;
import com.google.ar.core.Session;
import com.google.ar.core.TrackingState;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** The room with drawings. Everything here lives on the drawing thread unless marked volatile. */
final class World implements GLSurfaceView.Renderer {
    interface Listener { void hint(String s); void searching(Bitmap b); void tick(boolean strong); }
    static final float AIM_VIEW = 0.72f;
    private static final int[] TIPS = {8, 12, 16, 20, 4, 7, 11, 9};
    private static final int[][] FINGERS = {{0, 1, 2, 3, 4}, {0, 5, 6, 7, 8}, {5, 9, 10, 11, 12}, {9, 13, 14, 15, 16}, {0, 17, 18, 19, 20}, {13, 17}, {0, 9}, {0, 13}};
    private static final float[] ZERO = {0, 0, 0};

    volatile Session session;
    volatile boolean drawing = true, returns = true, hasDepth, demo, aiming;
    volatile int color, widthStep = 1, rotation = 90;
    final Room room;
    private final Listener ui;
    private final HandAi ai;
    private final Gfx g = new Gfx();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<Drawing> all = new ArrayList<>();
    private final float[] view = new float[16], proj = new float[16], vp = new float[16];
    private int w = 1, h = 1;
    private boolean geometry, tracking, dirty;
    private long last, lastSave;
    private float[] eye = {0, 0, 0}, eyeQ = {0, 0, 0, 1};
    private Frame frame;
    private Anchor root;
    private Pose rootPose;
    private float now;
    private String said = "";

    // hand
    private HandAi.Hand hand;
    private float[][] joints, before;
    private long handTime;
    private float handAge = 9, tickAge = 9;
    private boolean pinch;
    private final HandMath.Smooth[] smooth = new HandMath.Smooth[63];
    private Drawing.Stroke live;
    private boolean liveByHand;
    private Drawing held;
    private float[] heldOffset, heldQ, palmQ;
    private Gfx.Mesh liveMesh, ball;
    private final Gfx.Mesh[] handMesh = new Gfx.Mesh[FINGERS.length];

    // screen
    private float screenX, screenY, screenDepth;
    private boolean screenDown;

    private final java.io.File files;

    World(Context c, Listener l) {
        ui = l;
        files = c.getExternalFilesDir(null);
        room = new Room(c.getFilesDir());
        ai = new HandAi(c);
        for (int i = 0; i < 63; i++) smooth[i] = i % 3 == 2 ? new HandMath.Smooth(0.9f, 7f) : new HandMath.Smooth(1.8f, 14f);
    }

    @Override public void onSurfaceCreated(GL10 a, EGLConfig b) {
        GLES20.glClearColor(0, 0, 0, 1);
        g.create();
        liveMesh = null;
        Arrays.fill(handMesh, null);
        List<float[]> one = new ArrayList<>();
        one.add(V.v(0, 0, 0));
        ball = Gfx.tube(null, one, 1);
        for (Drawing d : all) for (Drawing.Stroke s : d.strokes) { s.mesh = null; s.dirty = true; }
        geometry = false;
    }

    @Override public void onSurfaceChanged(GL10 a, int w, int h) { this.w = w; this.h = h; g.size(w, h); geometry = false; }

    @Override public void onDrawFrame(GL10 a) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        Session s = session;
        if (s == null) return;
        try {
            if (!geometry) { s.setDisplayGeometry(0, w, h); s.setCameraTextureName(g.cameraTexture); geometry = true; }
            frame = s.update();
            if (frame.getTimestamp() == 0) return;
            FloatBuffer q = Gfx.floats(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}), t = Gfx.floats(new float[8]);
            frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, q, Coordinates2d.TEXTURE_NORMALIZED, t);
            t.position(0);
            t.get(g.uv);
            g.background();
            long n = System.nanoTime();
            float dt = last == 0 ? 0.016f : Math.min(0.1f, (n - last) / 1e9f);
            last = n;
            now += dt;
            tick(s, frame, dt);
        } catch (Exception e) {
            Log.w("Vozduh", "frame", e);
        }
    }

    private void tick(Session s, Frame f, float dt) {
        Camera cam = f.getCamera();
        tracking = cam.getTrackingState() == TrackingState.TRACKING;
        if (!tracking && demo && (fake || (waited += dt) > 30)) {
            if (!fake) Log.i("Vozduh", "DEMO without tracking: " + cam.getTrackingFailureReason());
            fake = tracking = true;
        } else if (fake && tracking) fake = false;
        guide();
        if (!tracking) { if (live != null) finish(); release(); return; }
        cam.getViewMatrix(view, 0);
        cam.getProjectionMatrix(proj, 0, 0.05f, 40f);
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);
        Pose dp = cam.getDisplayOrientedPose();
        eye = dp.getTranslation();
        eyeQ = dp.getRotationQuaternion();
        if (root == null && !all.isEmpty() && !fake) try { setRoot(s, new Pose(all.get(0).p, new float[]{0, 0, 0, 1})); } catch (Exception e) { root = null; }
        followRoom(s);
        if (hasDepth) try (Image d = f.acquireDepthImage16Bits()) { g.depth(d); } catch (Exception ignored) { }
        LightEstimate le = f.getLightEstimate();
        if (le.getState() == LightEstimate.State.VALID) g.light += (Math.max(0.55f, Math.min(1.25f, 0.55f + le.getPixelIntensity())) - g.light) * 0.05f;
        lookForMarker(s, f);
        lookForHand(f, cam);
        if (demo) demo();
        screenFrame();
        for (Drawing d : all) d.step(dt, returns);
        if (dirty && room.state == Room.State.READY && now - lastSaveAt > 4) save(false);
        paint(s);
    }

    private float lastSaveAt, waited;
    private boolean fake;

    // ---------- the room ----------
    private void followRoom(Session s) {
        if (root == null) return;
        if (root.getTrackingState() != TrackingState.TRACKING) return;
        Pose p = root.getPose();
        if (rootPose != null) {
            Pose d = p.compose(rootPose.inverse());
            if (V.len(d.getTranslation()) > 1e-5f || V.len(V.rotvec(d.getRotationQuaternion())) > 1e-5f)
                for (Drawing x : all) x.shift(d.getRotationQuaternion(), d.getTranslation());
        }
        rootPose = p;
    }

    private void setRoot(Session s, Pose p) {
        if (root != null) root.detach();
        root = s.createAnchor(p);
        rootPose = root.getPose();
    }

    private Room.State backState = Room.State.NONE;
    private Bitmap backMarker;

    void captureMarker() {
        if (frame == null || !tracking) { say("Поводи телефоном по комнате и попробуй ещё раз"); return; }
        try (Image img = frame.acquireCameraImage()) {
            Bitmap b = ai.upright(img, rotation);
            int side = Math.min(b.getWidth(), Math.round(Math.min(b.getWidth(), b.getHeight() * (float) w / h) * AIM_VIEW * 1.05f));
            side = Math.max(Math.min(320, b.getWidth()), side);
            Bitmap c = Bitmap.createBitmap(b, (b.getWidth() - side) / 2, (b.getHeight() - side) / 2, side, side);
            backState = room.state;
            backMarker = room.marker;
            room.learn(c);
            if (!images(true)) { room.forgetAttempt(backState, backMarker); images(backState == Room.State.SEARCH); toastHint("Этой метке мало деталей. Возьми более пёструю картинку: постер, обложку, упаковку"); }
        } catch (Exception e) { toastHint("Кадр пока не получился, попробуй ещё раз"); }
    }

    private boolean images(boolean on) {
        try {
            Config c = session.getConfig();
            c.setAugmentedImageDatabase(on ? room.database(session) : null);
            session.configure(c);
            return true;
        } catch (Exception e) { Log.w("Vozduh", "marker", e); return false; }
    }

    private void lookForMarker(Session s, Frame f) {
        if (room.state != Room.State.SEARCH && room.state != Room.State.LEARN) return;
        for (AugmentedImage im : f.getUpdatedTrackables(AugmentedImage.class)) {
            if (im.getTrackingState() != TrackingState.TRACKING || im.getTrackingMethod() != AugmentedImage.TrackingMethod.FULL_TRACKING) continue;
            if (!room.see(im)) continue;
            boolean known = room.state == Room.State.SEARCH;
            setRoot(s, room.place());
            if (known) all.addAll(room.load(rootPose));
            room.state = Room.State.READY;
            images(false);
            ui.searching(null);
            if (known) { toastHint("Нашёл! Рисунки на своих местах"); dirty = true; }
            else save(true);
            ui.tick(true);
            return;
        }
        if (room.state == Room.State.LEARN && System.currentTimeMillis() - room.since > 15000) {
            room.forgetAttempt(backState, backMarker);
            images(backState == Room.State.SEARCH);
            toastHint("Метка пока не распозналась. Подойди ближе и встань прямо напротив неё");
        }
    }

    void save(boolean speak) {
        if (room.state != Room.State.READY || rootPose == null) return;
        String j = room.pack(all, rootPose);
        Bitmap m = room.marker;
        io.execute(() -> room.write(j, m));
        dirty = false;
        lastSaveAt = now;
        if (speak) toastHint("Запомнил. В следующий раз посмотри камерой на метку, и рисунки вернутся");
    }

    // ---------- drawing ----------
    private float width() { return new float[]{0.0025f, 0.005f, 0.010f}[widthStep]; }

    private void start(float[] at, boolean byHand) {
        live = new Drawing.Stroke();
        live.color = color;
        live.width = width();
        live.pts.add(at);
        liveByHand = byHand;
        ui.tick(false);
    }

    private void extend(float[] at) {
        float[] e = live.pts.get(live.pts.size() - 1);
        float d = V.dist(e, at);
        if (d > 0.004f && live.pts.size() < 3000) { live.pts.add(at); live.dirty = true; }
    }

    private void finish() {
        Drawing.Stroke s = live;
        live = null;
        if (s == null) return;
        if (liveByHand && s.pts.size() < 4) return;
        Drawing.tidy(s, liveByHand ? V.norm(V.sub(s.pts.get(s.pts.size() / 2), eye)) : null);
        Drawing d = all.isEmpty() ? null : all.get(all.size() - 1);
        long t = System.currentTimeMillis();
        boolean join = d != null && t - d.finished < 6000 && d.nearest(s.pts.get(0), eye, 0.5f).gap < 0.15f;
        if (join) for (int i = 0; i < s.pts.size(); i++) s.pts.set(i, d.toLocal(s.pts.get(i)));
        else { d = new Drawing(); all.add(d); }
        d.strokes.add(s);
        d.recentre();
        d.finished = t;
        dirty = true;
    }

    void undo() {
        if (live != null) { live = null; return; }
        if (all.isEmpty()) return;
        Drawing d = all.get(all.size() - 1);
        Gfx.free((Gfx.Mesh) d.strokes.remove(d.strokes.size() - 1).mesh);
        if (d.strokes.isEmpty()) all.remove(d); else d.recentre();
        dirty = true;
    }

    void clear() {
        for (Drawing d : all) for (Drawing.Stroke s : d.strokes) Gfx.free((Gfx.Mesh) s.mesh);
        all.clear();
        live = null;
        held = null;
        dirty = true;
    }

    // ---------- hand ----------
    private void lookForHand(Frame f, Camera cam) {
        if (!ai.busy && !aiming) {
            try {
                Image img = f.acquireCameraImage();
                CameraIntrinsics ci = cam.getImageIntrinsics();
                Pose p = cam.getPose();
                ai.submit(img, ci.getFocalLength(), ci.getPrincipalPoint(), p.getTranslation(), p.getRotationQuaternion(), rotation);
            } catch (Exception ignored) { }
        }
        HandAi.Hand n = ai.latest;
        handAge = n == null ? 9 : (System.nanoTime() - n.time) / 1e9f;
        if (n == null || handAge > 0.35f) {
            if (hand != null) { hand = null; joints = null; pinch = false; for (HandMath.Smooth s : smooth) s.reset(); if (live != null && liveByHand) finish(); release(); }
            return;
        }
        if (n == hand) return;
        float dt = handTime == 0 || hand == null ? 0.05f : Math.max(0.01f, Math.min(0.2f, (n.time - handTime) / 1e9f));
        handTime = n.time;
        hand = n;
        useHand(n, dt);
    }

    private void useHand(HandAi.Hand n, float dt) {
        before = joints;
        joints = new float[21][];
        float[] inv = V.qinv(eyeQ);
        for (int i = 0; i < 21; i++) {
            float[] a = n.world[i], o = new float[3];
            // smooth sideways and depth separately, in the direction the person is looking
            float[] v = V.rot(inv, a);
            float[] old = before == null ? null : V.rot(inv, before[i]);
            for (int k = 0; k < 3; k++) {
                if (old != null) smooth[3 * i + k].x(old[k]);
                o[k] = smooth[3 * i + k].next(v[k], dt);
            }
            joints[i] = V.rot(eyeQ, o);
        }
        boolean was = pinch;
        pinch = was ? n.pinch < 0.042f : n.pinch < 0.026f;
        float[] tip = V.lerp(joints[4], joints[8], 0.5f);
        if (screenDown) return;
        if (drawing) {
            release();
            if (pinch && !was) start(tip, true);
            else if (pinch && live != null && liveByHand) extend(tip);
            else if (!pinch && live != null && liveByHand) finish();
            return;
        }
        if (live != null && liveByHand) finish();
        float[] pq = palm();
        if (pinch && !was) {
            Drawing best = null;
            float gap = 0.035f;
            for (Drawing d : all) { Drawing.Hit x = d.nearest(tip, n.eye, 0.35f); if (x != null && x.gap < gap) { gap = x.gap; best = d; } }
            if (best != null) {
                held = best;
                held.held = true;
                palmQ = pq;
                heldQ = best.q.clone();
                heldOffset = V.sub(best.p, tip);
                ui.tick(true);
            }
        }
        if (held != null) {
            if (!pinch) { release(); return; }
            float[] dq = V.qnorm(V.qmul(pq, V.qinv(palmQ))), np = V.add(tip, V.rot(dq, heldOffset)), nq = V.qnorm(V.qmul(dq, heldQ));
            np = V.lerp(held.p, np, 0.6f);
            nq = V.qlerp(held.q, nq, 0.4f);
            held.vel = V.lerp(held.vel, V.mul(V.sub(np, held.p), 1 / dt), 0.5f);
            held.p = np;
            held.q = nq;
            return;
        }
        if (before == null) return;
        for (int i : TIPS) {
            float[] v = V.mul(V.sub(joints[i], before[i]), 1 / dt);
            for (Drawing d : all) touch(d, joints[i], v, n.eye);
        }
    }

    private float[] palm() {
        float[] y = V.norm(V.sub(joints[9], joints[0])), x = V.sub(joints[17], joints[5]);
        x = V.norm(V.mad(x, y, -V.dot(x, y)));
        return V.fromBasis(x, y, V.cross(x, y));
    }

    private void release() {
        if (held == null) return;
        held.held = false;
        held.w = V.v(0, 0, 0);
        float s = V.len(held.vel);
        if (s > 1.5f) held.vel = V.mul(held.vel, 1.5f / s);
        held = null;
        dirty = true;
    }

    private void touch(Drawing d, float[] f, float[] v, float[] from) {
        if (V.dist(f, d.p) > d.radius + 0.3f) return;
        Drawing.Hit x = d.nearest(f, from, 0.35f);
        if (x == null || x.gap > 0.014f) return;
        float speed = V.len(v);
        float[] n = V.norm(V.sub(x.world, f));
        n = speed > 0.12f ? V.norm(V.add(V.mul(V.norm(v), 0.75f), V.mul(n, 0.25f))) : n;
        if (V.len(n) < 0.5f) return;
        float dv = V.dot(v, n) - V.dot(d.pointVel(x.world), n) + 0.1f;
        if (dv <= 0.02f) return;
        d.push(x.world, n, Math.min(2.2f, dv * 1.1f));
        if (speed > 0.15f && d.waveAge > 0.15f) { d.wave(x.local, n, 0.006f + speed * 0.018f); ui.tick(speed > 0.6f); }
        dirty = true;
    }

    // ---------- finger on the glass ----------
    void screen(int action, float x, float y) {
        screenX = x;
        screenY = y;
        if (!tracking) return;
        if (action == 0) {
            screenDown = true;
            if (drawing) {
                if (live != null) finish();
                screenDepth = 0.6f;
                try {
                    for (com.google.ar.core.HitResult r : frame.hitTest(x, y)) {
                        float d = r.getDistance();
                        if (d > 0.15f && d < 3f) { screenDepth = d - 0.01f; break; }
                    }
                } catch (Exception ignored) { }
                start(under(screenDepth), false);
            } else {
                float[] dir = ray();
                Drawing best = null;
                Drawing.Hit bh = null;
                for (Drawing d : all) { Drawing.Hit q = d.nearestToRay(eye, dir); if (q != null && q.gap < 0.04f && (bh == null || q.gap < bh.gap)) { bh = q; best = d; } }
                if (best != null) { best.push(bh.world, dir, 1.3f); best.wave(bh.local, dir, 0.024f); ui.tick(true); dirty = true; }
            }
        } else if (action == 1 || action == 3) {
            screenDown = false;
            if (live != null && !liveByHand) finish();
        }
    }

    private void screenFrame() { if (screenDown && live != null && !liveByHand) extend(under(screenDepth)); }

    private float[] ray() {
        float[] c = {(2 * screenX / w - 1 + proj[8]) / proj[0], (1 - 2 * screenY / h + proj[9]) / proj[5], -1};
        return V.norm(V.rot(eyeQ, c));
    }

    private float[] under(float d) { return V.mad(eye, ray(), d); }

    // ---------- words on the screen ----------
    private float sayUntil;

    private void toastHint(String s) { sayUntil = now + 5; said = s; ui.hint(s); }
    private void say(String s) { if (now >= sayUntil && !s.equals(said)) { said = s; ui.hint(s); } }
    void refreshHint() { said = ""; }

    private void guide() {
        if (!tracking) say("Медленно поводи телефоном: запоминаю комнату");
        else if (room.state == Room.State.LEARN) say("Держи камеру на метке…");
        else if (ai.error != null && ai.latest == null) say("Рисуй пальцем по экрану. ИИ руки пока молчит: " + ai.error);
        else if (drawing) say(hand == null ? "Сведи большой и указательный пальцы перед камерой и рисуй. Или веди пальцем по экрану" : pinch ? "Рисую. Разведи пальцы, чтобы закончить" : "Вижу руку. Сведи два пальца, чтобы рисовать");
        else say(all.isEmpty() ? "Сначала нарисуй что-нибудь" : held != null ? "Держишь. Разведи пальцы, чтобы отпустить" : "Толкни рисунок рукой или возьми его двумя пальцами. Можно ткнуть и по экрану");
    }

    // ---------- picture ----------
    private void paint(Session s) {
        if (room.state == Room.State.SEARCH || room.state == Room.State.LEARN) { /* drawings stay visible while the marker is searched */ }
        float[] m = new float[16], mv = new float[16], mvp = new float[16];
        for (Drawing d : all) for (Drawing.Stroke k : d.strokes) if (k.dirty) { k.mesh = Gfx.tube((Gfx.Mesh) k.mesh, k.pts, k.width); k.dirty = false; }
        // shadows on the floor and tables
        g.begin(false);
        GLES20.glDepthMask(true);
        for (Drawing d : all) {
            Float y = under(s, d.p);
            if (y == null) continue;
            matrix(d, m);
            float[] flat = {1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, y + 0.002f, 0, 1}, fm = new float[16];
            Matrix.multiplyMM(fm, 0, flat, 0, m, 0);
            Matrix.multiplyMM(mv, 0, view, 0, fm, 0);
            Matrix.multiplyMM(mvp, 0, proj, 0, mv, 0);
            float al = Math.max(0.08f, 0.34f - (d.p[1] - y) * 0.16f);
            for (Drawing.Stroke k : d.strokes) g.draw((Gfx.Mesh) k.mesh, mvp, mv, 0, al, true, ZERO, ZERO);
        }
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
        // the real hand hides what is behind it
        if (joints != null && !drawing) {
            GLES20.glColorMask(false, false, false, false);
            for (int i = 0; i < FINGERS.length; i++) {
                List<float[]> l = new ArrayList<>();
                for (int j : FINGERS[i]) l.add(V.mad(joints[j], V.norm(V.sub(joints[j], eye)), 0.03f));
                handMesh[i] = Gfx.tube(handMesh[i], l, i < 5 ? 0.009f : 0.014f);
                g.draw(handMesh[i], vp, view, 0, 1, true, ZERO, ZERO);
            }
            GLES20.glColorMask(true, true, true, true);
        }
        g.end();
        g.begin(true);
        for (Drawing d : all) {
            matrix(d, m);
            Matrix.multiplyMM(mv, 0, view, 0, m, 0);
            Matrix.multiplyMM(mvp, 0, proj, 0, mv, 0);
            float k = d.waveAge < 2 ? (float) (Math.exp(-3.2 * d.waveAge) * Math.sin(26 * d.waveAge + 0.6)) : 0;
            for (Drawing.Stroke x : d.strokes) g.draw((Gfx.Mesh) x.mesh, mvp, mv, d == held ? light(x.color) : x.color, 1, false, d.waveAt, V.mul(d.waveDir, k));
        }
        g.end();
        g.begin(false);
        if (live != null) {
            if (live.dirty || liveMesh == null) { liveMesh = Gfx.tube(liveMesh, live.pts, live.width); live.dirty = false; }
            g.draw(liveMesh, vp, view, live.color, 1, false, ZERO, ZERO);
        }
        if (joints != null) {
            float[] tip = drawing || pinch ? V.lerp(joints[4], joints[8], 0.5f) : joints[8];
            float r = drawing ? (pinch ? width() * 1.5f : width() + 0.003f) : 0.005f;
            Matrix.setIdentityM(m, 0);
            Matrix.translateM(m, 0, tip[0], tip[1], tip[2]);
            Matrix.scaleM(m, 0, r, r, r);
            Matrix.multiplyMM(mv, 0, view, 0, m, 0);
            Matrix.multiplyMM(mvp, 0, proj, 0, mv, 0);
            g.draw(ball, mvp, mv, drawing ? color : 0xFFFFFFFF, pinch ? 1 : 0.6f, true, ZERO, ZERO);
        }
        g.end();
    }

    private static int light(int c) {
        int r = c >> 16 & 255, gr = c >> 8 & 255, b = c & 255;
        return 0xFF000000 | (r + 255) / 2 << 16 | (gr + 255) / 2 << 8 | (b + 255) / 2;
    }

    private static void matrix(Drawing d, float[] m) { new Pose(d.p, d.q).toMatrix(m, 0); }

    private Float under(Session s, float[] p) {
        Float best = null;
        for (Plane q : s.getAllTrackables(Plane.class)) {
            if (q.getTrackingState() != TrackingState.TRACKING || q.getSubsumedBy() != null || q.getType() != Plane.Type.HORIZONTAL_UPWARD_FACING) continue;
            float y = q.getCenterPose().ty();
            if (y > p[1] || best != null && y < best) continue;
            if (q.isPoseInPolygon(Pose.makeTranslation(p[0], y, p[2]))) best = y;
        }
        return best;
    }

    // ---------- self-check on an emulator, debug builds only ----------
    private float[] touchFrom;
    private int demoStep;
    private float demoAt;

    private void demo() {
        if (demoAt == 0) demoAt = now + 1;
        if (now < demoAt) return;
        if (demoStep == 0) {
            int[] c = {0xFFFF6FA5, 0xFF6BE3C1};
            for (int k = 0; k < 2; k++) {
                color = c[k];
                for (int i = 0; i <= 90; i++) {
                    double t = i / 90.0 * 2 * Math.PI;
                    float x = k == 0 ? (float) (16 * Math.pow(Math.sin(t), 3)) * 0.006f - 0.08f : (float) Math.cos(3 * t) * 0.05f + 0.13f;
                    float y = k == 0 ? (float) (13 * Math.cos(t) - 5 * Math.cos(2 * t) - 2 * Math.cos(3 * t) - Math.cos(4 * t)) * 0.006f : (float) t * 0.04f - 0.12f;
                    float z = -0.8f + (k == 0 ? 0 : (float) Math.sin(3 * t) * 0.05f);
                    float[] at = V.add(eye, V.rot(eyeQ, V.v(x, y, z)));
                    if (i == 0) start(at, false); else extend(at);
                }
                finish();
                all.get(all.size() - 1).finished = 0;
            }
            Log.i("Vozduh", "DEMO drawn " + all.size() + " depth=" + hasDepth + " ai=" + ai.error + " ms=" + ai.millis + " rot=" + rotation);
            demoStep = 1; demoAt = now + 6;
        } else if (demoStep == 1) {
            returns = false;
            Drawing d = all.get(0);
            float[] dir = V.rot(eyeQ, V.v(0.3f, 0, -1));
            Drawing.Hit x = d.nearestToRay(eye, V.norm(V.sub(d.toWorld(d.strokes.get(0).pts.get(10)), eye)));
            d.push(x.world, V.norm(dir), 1.6f);
            d.wave(x.local, dir, 0.03f);
            Log.i("Vozduh", "DEMO pushed");
            demoStep = 2; demoAt = now + 6;
        } else if (demoStep == 2) {
            Log.i("Vozduh", "DEMO after push moved=" + V.dist(all.get(0).p, all.get(1).p) + " ms=" + ai.millis + " hand=" + (hand != null));
            try {
                Pose m = new Pose(new float[]{0.4f, -0.2f, 1}, V.fromRotvec(V.v(0.2f, 1, 0)));
                room.write(room.pack(all, m), null);
                List<Drawing> back = room.load(m);
                float[] u = all.get(0).toWorld(all.get(0).strokes.get(0).pts.get(5)), v = back.get(0).toWorld(back.get(0).strokes.get(0).pts.get(5));
                Log.i("Vozduh", "DEMO saved and loaded " + back.size() + " error m=" + V.dist(u, v));
            } catch (Exception e) { Log.e("Vozduh", "DEMO room", e); }
            drawing = false;
            touchFrom = all.get(0).p.clone();
            demoStep = 3; demoAt = now + 1;
        } else if (demoStep < 33) {
            // a made-up hand sweeps through the drawing from right to left
            HandAi.Hand n = new HandAi.Hand();
            n.world = new float[21][];
            n.eye = eye;
            n.pinch = 0.08f;
            float x = 0.22f - 0.02f * (demoStep - 3);
            for (int i = 0; i < 21; i++) n.world[i] = V.add(touchFrom, V.rot(eyeQ, V.v(x + (i % 4) * 0.01f, (i / 4) * 0.015f - 0.03f, 0.02f)));
            useHand(n, 0.05f);
            if (demoStep++ == 32) { Log.i("Vozduh", "DEMO hand sweep moved the drawing by " + V.dist(touchFrom, all.get(0).p)); joints = null; }
            demoAt = now + 0.05f;
        } else if (demoStep == 33) {
            Log.i("Vozduh", "DEMO finally " + V.dist(touchFrom, all.get(0).p));
            demoStep++; demoAt = now + 9999;
        }
    }

    void checkPhoto() { ai.check(new java.io.File(files, "hand.jpg").getPath()); }

    void close() { ai.close(); io.shutdown(); }
}
