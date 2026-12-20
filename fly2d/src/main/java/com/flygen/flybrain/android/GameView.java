package com.flygen.flybrain.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Interpolator;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.Log;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import com.flygen.flybrain.Brain;
import com.flygen.flybrain.Pack;
import com.flygen.flybrain.Sim;

import java.io.File;
import java.util.Random;

/** 世界渲染 + 仿真主循环（独立线程）。 */
public class GameView extends SurfaceView implements SurfaceHolder.Callback {

    public interface Status {
        void onLoaded(String text);
        void onError(String msg);
    }

    private static final String TAG = "FlyBrain";

    private Thread thread;
    private volatile boolean running;
    private volatile boolean paused;
    private volatile boolean showBrain = true;
    private volatile float speedMul = 1f;

    private Brain brain;
    private Pack pack;
    private Sim sim;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float[] brainPts;
    private Bitmap brainBmp;
    private long brainBmpAt;

    private int vw = 1, vh = 1;
    private float scale = 1f, ox = 0, oy = 0;

    // 世界装饰
    private final float[][] pebbles = new float[70][4];
    private final Random rnd = new Random(7);

    private double wallMs, simMs;
    private float brainSpeed = 0f;
    private float fps = 0f;
    private long fpsAt;
    private int frames;

    private Status status;
    private String loadError;

    public GameView(Context c) {
        super(c);
        getHolder().addCallback(this);
        setKeepScreenOn(true);
        for (float[] p : pebbles) {
            p[0] = rnd.nextFloat() * Sim.W;
            p[1] = rnd.nextFloat() * Sim.H;
            p[2] = 6 + rnd.nextFloat() * 26;
            p[3] = 0.03f + rnd.nextFloat() * 0.07f;
        }
        text.setColor(0xFFE8F4F8);
        text.setTextSize(28f);
        text.setShadowLayer(6f, 0, 2f, 0xCC000000);
    }

    public void setStatus(Status s) { status = s; }

    public void load(File packFile) {
        final File f = packFile;
        new Thread(new Runnable() {
            public void run() {
                try {
                    long t0 = SystemClock.elapsedRealtime();
                    pack = Pack.load(f);
                    brain = new Brain(pack, 1f);
                    sim = new Sim(brain);
                    long dt = SystemClock.elapsedRealtime() - t0;
                    String msg = String.format("载入完成：%s 个神经元 / %s 条突触连接（%d ms）",
                            fmt(pack.n), fmt(pack.e), dt);
                    if (status != null) status.onLoaded(msg);
                } catch (Throwable t) {
                    loadError = String.valueOf(t.getMessage());
                    Log.e(TAG, "载入失败", t);
                    if (status != null) status.onError("连接包读取失败：" + loadError);
                }
            }
        }, "pack-loader").start();
    }

    static String fmt(int v) {
        return String.format("%,d", v);
    }

    public void setPaused(boolean b) { paused = b; }
    public boolean paused() { return paused; }
    public void toggleBrain() { showBrain = !showBrain; }
    public boolean brainVisible() { return showBrain; }
    public void setSpeed(float s) { speedMul = s; }
    public float speed() { return speedMul; }
    public float brainSpeed() { return brainSpeed; }
    public Sim sim() { return sim; }
    public Brain brain() { return brain; }

    public void resetSim() {
        if (brain != null) {
            brain = new Brain(pack, brain.dt);
            sim = new Sim(brain);
            simMs = 0; wallMs = 1;
        }
    }

    // ============ 生命周期 ============
    public void surfaceCreated(SurfaceHolder h) {
        running = true;
        thread = new Thread(new Runnable() {
            public void run() { loop(); }
        }, "sim-loop");
        thread.start();
    }

    public void surfaceDestroyed(SurfaceHolder h) {
        running = false;
        try { if (thread != null) thread.join(1200); } catch (InterruptedException ignored) { }
        thread = null;
    }

    public void surfaceChanged(SurfaceHolder h, int format, int w, int hh) {
        vw = Math.max(1, w);
        vh = Math.max(1, hh);
        scale = Math.min(vw / Sim.W, vh / Sim.H);
        ox = (vw - Sim.W * scale) * 0.5f;
        oy = (vh - Sim.H * scale) * 0.5f;
        brainBmp = null;
    }

    // ============ 主循环 ============
    private void loop() {
        long last = System.nanoTime();
        while (running) {
            long now = System.nanoTime();
            double frameMs = (now - last) / 1e6;
            last = now;
            if (frameMs > 200) frameMs = 200;

            if (sim != null && !paused) {
                double budget = frameMs * speedMul;
                if (budget > 60) budget = 60;
                int ms = (int) Math.round(budget);
                if (ms > 0) {
                    simMs += ms;
                    sim.update(ms, 0);
                }
            }
            wallMs += frameMs;

            Canvas c = null;
            try {
                c = getHolder().lockCanvas();
                if (c != null) drawFrame(c);
            } catch (Throwable t) {
                Log.e(TAG, "draw", t);
            } finally {
                if (c != null) {
                    try { getHolder().unlockCanvasAndPost(c); } catch (Throwable ignored) { }
                }
            }

            frames++;
            long t = SystemClock.elapsedRealtime();
            if (t - fpsAt > 500) {
                fps = frames * 1000f / (t - fpsAt);
                frames = 0; fpsAt = t;
                brainSpeed = (float) (simMs / Math.max(1, wallMs));
            }
            try {
                long spent = (System.nanoTime() - now) / 1000000L;
                long sleep = 16 - spent;
                if (sleep > 0) Thread.sleep(sleep);
            } catch (InterruptedException ignored) { }
        }
    }

    // ============ 绘制 ============
    private void drawFrame(Canvas c) {
        c.drawColor(0xFF0B0F14);
        if (sim == null) {
            paint.reset();
            paint.setColor(0xFF2A3947);
            c.drawRect(0, 0, vw, vh, paint);
            text.setTextSize(34f);
            drawCentered(c, loadError != null ? "载入失败：" + loadError : "正在载入连接组…");
            return;
        }

        c.save();
        c.translate(ox, oy);
        c.scale(scale, scale);

        drawGround(c);
        drawSpots(c);
        drawLamp(c);
        drawShadow(c);
        drawFly(c);

        c.restore();

        drawHud(c);
        if (showBrain) drawBrainPanel(c);
    }

    private void drawGround(Canvas c) {
        paint.reset();
        paint.setShader(new LinearGradient(0, 0, 0, Sim.H,
                new int[]{0xFF16202A, 0xFF101820, 0xFF0C1218}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, Sim.W, Sim.H, paint);
        paint.setShader(null);
        for (float[] p : pebbles) {
            paint.setColor(Color.argb((int) (p[3] * 255), 150, 180, 200));
            c.drawCircle(p[0], p[1], p[2], paint);
        }
        // 边界
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        paint.setColor(0x33A8D8F0);
        c.drawRect(6, 6, Sim.W - 6, Sim.H - 6, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private Shader[] spotShader;
    private float[] spotAlpha;

    private void drawSpots(Canvas c) {
        if (spotShader == null || spotShader.length != sim.spots.length) {
            spotShader = new Shader[sim.spots.length];
            spotAlpha = new float[sim.spots.length];
        }
        for (int si = 0; si < sim.spots.length; si++) {
            Sim.Spot s = sim.spots[si];
            float a = Math.max(0f, s.amount);
            int base;
            if (s.kind == 0) base = 0xFFE0A03A;
            else if (s.kind == 1) base = 0xFF3E9BD6;
            else base = 0xFF3F7A46;
            int alpha = s.kind == 2 ? 200 : (int) (90 + 130 * a);
            if (spotShader[si] == null || Math.abs(spotAlpha[si] - alpha) > 8) {
                spotAlpha[si] = alpha;
                spotShader[si] = new RadialGradient(s.x, s.y, s.r,
                        new int[]{Color.argb(alpha, Color.red(base), Color.green(base), Color.blue(base)),
                                Color.argb(alpha / 3, Color.red(base), Color.green(base), Color.blue(base)),
                                0x00000000}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP);
            }
            paint.setShader(spotShader[si]);
            c.drawCircle(s.x, s.y, s.r, paint);
            paint.setShader(null);
            if (s.kind == 0) {
                paint.setColor(0x55FFE0A0);
                for (int i = 0; i < 7; i++) {
                    double ang = i * 0.9 + s.x * 0.01;
                    float rr = s.r * (0.25f + 0.5f * ((i * 37 % 11) / 11f));
                    c.drawCircle(s.x + (float) Math.cos(ang) * rr, s.y + (float) Math.sin(ang) * rr,
                            2.2f + (i % 3), paint);
                }
            }
        }
    }

    private void drawLamp(Canvas c) {
        float h = sim.lampHeat;
        paint.setShader(new RadialGradient(sim.lampX, sim.lampY, sim.lampR * 1.4f,
                new int[]{Color.argb(150, 255, 190, 90), Color.argb(60, 255, 150, 60), 0x00000000},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(sim.lampX, sim.lampY, sim.lampR * 1.4f, paint);
        paint.setShader(null);
        paint.setColor(Color.argb((int) (120 + 100 * h), 255, 220, 150));
        c.drawCircle(sim.lampX, sim.lampY, 9, paint);
    }

    private void drawShadow(Canvas c) {
        if (sim.shadowAlpha < 0.03f) return;
        int a = (int) (Math.min(1f, sim.shadowAlpha) * 170);
        paint.setShader(new RadialGradient(sim.shadowX, sim.shadowY, sim.shadowR,
                new int[]{Color.argb(a, 0, 0, 0), Color.argb(a / 2, 0, 0, 0), 0x00000000},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(sim.shadowX, sim.shadowY, sim.shadowR, paint);
        paint.setShader(null);
    }

    private void drawFly(Canvas c) {
        c.save();
        c.translate(sim.x, sim.y);
        c.rotate((float) Math.toDegrees(sim.heading));

        float bob = (float) Math.sin(sim.legPhase * 2f) * 0.8f;

        // 腿
        paint.setColor(0xCC1A1410);
        paint.setStrokeWidth(1.8f);
        for (int i = 0; i < 3; i++) {
            float bx = -1f + i * 2.2f;
            for (int sgn = -1; sgn <= 1; sgn += 2) {
                float ph = (float) Math.sin(sim.legPhase * 6f + i * 1.7f + (sgn > 0 ? 0 : 3.14f));
                float ex = bx + ph * 2f;
                float ey = sgn * (9f + Math.abs(ph) * 1.5f);
                c.drawLine(bx, sgn * 3f, ex, ey, paint);
            }
        }

        // 翅膀
        float flap = (float) Math.abs(Math.sin(sim.wingPhase * 3f));
        paint.setColor(Color.argb(90 + (int) (60 * flap), 200, 230, 245));
        float wy = 0.6f - 0.3f * flap;
        c.save();
        c.rotate(-14f - 10f * flap);
        rect.set(-9f, -17f, 7f, -2f);
        c.drawOval(rect, paint);
        c.restore();
        c.save();
        c.rotate(14f + 10f * flap);
        rect.set(-9f, 2f, 7f, 17f);
        c.drawOval(rect, paint);
        c.restore();

        // 腹部 / 胸 / 头
        paint.setColor(0xFF2B2118);
        rect.set(-13f, -4.6f + bob, 2f, 4.6f + bob);
        c.drawOval(rect, paint);
        paint.setColor(0xFF6B4A2A);
        rect.set(-1.5f, -5.2f + bob, 6.5f, 5.2f + bob);
        c.drawOval(rect, paint);
        paint.setColor(0xFF8A6236);
        rect.set(5.5f, -4.2f + bob, 11f, 4.2f + bob);
        c.drawOval(rect, paint);
        // 复眼
        paint.setColor(0xFFB3272D);
        c.drawCircle(9.4f, -2.4f + bob, 1.7f, paint);
        c.drawCircle(9.4f, 2.4f + bob, 1.7f, paint);

        // 口器（取食时伸出）
        if (sim.proboscis > 0.05f) {
            paint.setColor(0xFFE8C58A);
            paint.setStrokeWidth(1.6f);
            float len = 3f + sim.proboscis * 6f;
            c.drawLine(10.5f, 0f, 10.5f + len, 0f, paint);
            c.drawCircle(10.5f + len, 0f, 1.3f, paint);
        }
        c.restore();

        // 逃逸时的冲击环
        if (sim.state == 3) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            paint.setColor(0x66FFB27A);
            c.drawCircle(sim.x, sim.y, 16f + (float) (System.currentTimeMillis() % 300) * 0.12f, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    // ---- HUD ----
    private void drawHud(Canvas c) {
        float pad = 18f * getResources().getDisplayMetrics().density;
        text.setTextSize(pad * 1.05f);
        float x = pad, y = pad + pad;
        String st = stateName(sim.state);
        paint.setColor(0x99101820);
        rect.set(pad * 0.6f, pad * 0.5f, pad * 0.6f + pad * 21f, y + pad * 4.2f);
        c.drawRoundRect(rect, pad * 0.5f, pad * 0.5f, paint);

        text.setColor(0xFF8FE3FF);
        c.drawText("果蝇大脑运行器", x, y, text);
        text.setColor(0xFFE8F4F8);
        y += pad * 1.15f;
        c.drawText(String.format("状态 %s   能量 %.0f%%   水分 %.0f%%", st, sim.energy * 100, sim.hydration * 100), x, y, text);
        y += pad * 1.05f;
        c.drawText(String.format("脑速 %.2f×   帧率 %.0f   已活 %.0f 秒", brainSpeed, fps, sim.ageSec), x, y, text);
        y += pad * 1.05f;
        c.drawText(String.format("全脑 %s 神经元 · %s 连接", fmt(pack.n), fmt(pack.e)), x, y, text);
    }

    private void drawBrainPanel(Canvas c) {
        long now = SystemClock.elapsedRealtime();
        int w = (int) (vh * 0.62f), h = (int) (w * 0.72f);
        if (brainBmp == null || brainBmp.getWidth() != w) {
            brainBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            brainBmpAt = 0;
        }
        if (now - brainBmpAt > 110) {
            brainBmpAt = now;
            renderBrain(brainBmp, now);
        }
        float dx = vw - w - 16 * getResources().getDisplayMetrics().density;
        float dy = vh - h - 16 * getResources().getDisplayMetrics().density;
        paint.setColor(0xAA0A0F14);
        rect.set(dx - 6, dy - 6, dx + w + 6, dy + h + 6);
        c.drawRoundRect(rect, 10, 10, paint);
        c.drawBitmap(brainBmp, dx, dy, null);

        // 关键神经读数
        text.setTextSize(14f * getResources().getDisplayMetrics().density);
        text.setColor(0xFF9FE8B0);
        float ty = dy - 14 * getResources().getDisplayMetrics().density;
        c.drawText(String.format("下行 %d 峰/s · 逃逸 %.0f Hz · 取食 %.0f",
                (int) (sim.rWalk + sim.rFeed + sim.rOther), sim.rEscape, sim.rFeed), dx, ty, text);
    }

    private void renderBrain(Bitmap bmp, long now) {
        Canvas c = new Canvas(bmp);
        c.drawColor(0xFF06080B);
        float[] pos = brain.positions();
        float[] v = brain.voltage();
        byte[] fired = brain.firedFlags();
        int n = brain.n;
        int w = bmp.getWidth(), h = bmp.getHeight();
        float sx = w / 2.2f, sy = h / 2.2f;
        int step = 10;
        if (brainPts == null || brainPts.length < (n / step + 2) * 3)
            brainPts = new float[(n / step + 2) * 3];
        float[] pts = brainPts;
        Paint p = new Paint();
        p.setStrokeWidth(2.0f);
        p.setStrokeCap(Paint.Cap.ROUND);
        // 0..2: 亚阈电位分档；3: 刚刚发放（最近 60ms）
        for (int b = 0; b < 4; b++) {
            int cnt = 0;
            for (int i = 0; i < n; i += step) {
                float dev = v[i] - pack.v0;
                int k;
                if (fired[i] != 0) k = 3;
                else k = dev < 0.6f ? 0 : dev < 2.2f ? 1 : 2;
                if (k != b) continue;
                pts[cnt * 3] = w * 0.5f + pos[i * 3] * sx;
                pts[cnt * 3 + 1] = h * 0.5f + pos[i * 3 + 2] * sy;
                cnt++;
            }
            if (cnt == 0) continue;
            p.setColor(b == 0 ? 0xFF16303C : b == 1 ? 0xFF2A6E80 : b == 2 ? 0xFF66C8DC : 0xFFFFE9A8);
            p.setStrokeWidth(b == 3 ? 3.4f : 2.0f);
            c.drawPoints(pts, 0, cnt * 3, p);
        }
    }

    private void drawCentered(Canvas c, String s) {
        float w = text.measureText(s);
        c.drawText(s, (vw - w) / 2, vh / 2, text);
    }

    static String stateName(int s) {
        switch (s) {
            case 1: return "行走";
            case 2: return "取食";
            case 3: return "逃逸";
            case 4: return "理毛";
            default: return "静止";
        }
    }
}
