package fly3d.android;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.io.File;

import fly3d.Drive;
import fly3d.Life;
import fly3d.M;
import fly3d.R;
import fly3d.Scene;
import fly3d.World;

public class GameActivity extends Activity {

    static final String PACK_URL = "https://github.com/Bullobis/drosophila-brain-life/releases/download/v1.0/flybrain.bin";

    GameView gv;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        gv = new GameView(this);
        setContentView(gv);
        hideSystemUi();
    }

    void hideSystemUi() {
        View d = getWindow().getDecorView();
        d.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) hideSystemUi();
    }

    @Override protected void onResume() { super.onResume(); gv.resume(); }
    @Override protected void onPause() { gv.pause(); super.onPause(); }
}

class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {

    // 状态机
    static final int S_LOADING = 0, S_SETUP = 1, S_PLAY = 2, S_DEAD = 3;

    final Context ctx;
    Thread thread;
    volatile boolean running;

    int RW = 480, RH = 270;
    R r;
    Bitmap bmp;
    int[] pixels;

    World world;
    Life life;
    Neural neural;
    Scene scene = new Scene();

    volatile int state = S_LOADING;
    volatile float loadProgress = 0f;

    // 相机
    float camDist = 7f, camYaw = 0f, camPitch = 0.55f;
    final float[] camSurf = new float[4];
    int camMode = 0;
    float ex, ey, ez, lx, ly, lz;
    boolean camInit = false;

    // 输入
    boolean steering = false;
    float lastTX, lastTY;
    float turnIn = 0f, fwdIn = 0f;
    volatile boolean flyHeld = false;

    boolean paused = false;
    volatile String hudErr = null;
    volatile String neuralMsg = null;
    long lastEscapeLog = 0, sweepT = 0;
    float sweepSign = 1f;
    int speedIdx = 1;
    Drive drive;
    float clock = 0f;
    String driveIntent = "";
    final float[] SPEEDS = {0.4f, 1f, 2.5f};

    // 下载
    volatile boolean downloading = false;
    volatile String dlMsg = "";
    volatile float dlProgress = 0f;
    volatile boolean packTried = false;

    // HUD
    Paint pTxt, pTxtS, pBar, pPanel, pBtn, pBtnTxt;
    float density;
    final RectF[] btn = new RectF[3];              // 视角 / 暂停 / 重来
    String[] btnLabel = {"视角", "暂停", "重来"};
    final RectF[] tool = new RectF[5];             // 食物 蜘蛛 瓢虫 障碍 拍子
    final String[] toolName = {"果块", "蜘蛛", "瓢虫", "障碍", "拍子"};
    int toolSel = -1;
    final RectF[] slider = new RectF[3];           // 温度 湿度 风
    final String[] sliderName = {"温度", "湿度", "风"};
    int dragSlider = -1;
    float[] lastVp = null;
    int vw = 1, vh = 1;

    GameView(Context c) {
        super(c);
        ctx = c;
        getHolder().addCallback(this);
        setFocusable(true);
        density = c.getResources().getDisplayMetrics().density;
        for (int i = 0; i < btn.length; i++) btn[i] = new RectF();
        for (int i = 0; i < tool.length; i++) tool[i] = new RectF();
        for (int i = 0; i < slider.length; i++) slider[i] = new RectF();
        initPaints();
    }

    void initPaints() {
        pTxt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pTxt.setColor(0xFFF2ECE0);
        pTxt.setTextSize(13 * density);
        pTxt.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        pTxt.setShadowLayer(3 * density, 0, 1 * density, 0xCC000000);

        pTxtS = new Paint(pTxt);
        pTxtS.setTextSize(10.5f * density);
        pTxtS.setColor(0xFFCFC6B6);

        pBar = new Paint(Paint.ANTI_ALIAS_FLAG);
        pPanel = new Paint(Paint.ANTI_ALIAS_FLAG);
        pPanel.setColor(0xC8121416);
        pBtn = new Paint(Paint.ANTI_ALIAS_FLAG);
        pBtn.setColor(0x99202628);
        pBtnTxt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pBtnTxt.setColor(0xFFF0E8DA);
        pBtnTxt.setTextSize(12 * density);
        pBtnTxt.setTextAlign(Paint.Align.CENTER);
    }

    Thread brainThread;
    void startBrain() {
        if (neural == null || !neural.online) return;
        if (brainThread != null) return;
        brainThread = new Thread(new Runnable() {
            public void run() { neural.runLoop(); }
        }, "brain");
        brainThread.start();
    }
    void stopBrain() {
        if (neural != null) neural.running = false;
        if (brainThread != null) { try { brainThread.join(800); } catch (Exception ignored) {} }
        brainThread = null;
    }

    void resume() {
        if (!running) { running = true; thread = new Thread(this, "render"); thread.start(); }
        if (state == S_PLAY) startBrain();     // 从后台回来，脑线程要重新起来
    }
    void pause() { stopBrain(); running = false; try { if (thread != null) thread.join(600); } catch (Exception ignored) {} thread = null; }

    @Override public void surfaceCreated(SurfaceHolder h) { resume(); }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { layoutButtons(w, hh); }
    @Override public void surfaceDestroyed(SurfaceHolder h) { running = false; }

    void layoutButtons(int w, int h) {
        float s = Math.min(w, h) * 0.105f;
        float m = s * 0.4f;
        for (int i = 0; i < 3; i++) {                       // 右侧竖排：视角/暂停/重来
            float cx = w - s * 0.72f - m;
            float cy = h * 0.17f + (s + m) * i * 0.85f + s * 0.5f;
            btn[i].set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
        }
        float ts = Math.min(w, h) * 0.085f;                  // 底部横排：五个工具
        float gap = ts * 0.22f;
        float x0 = 12 * density;
        for (int i = 0; i < 5; i++) {
            float cx = x0 + (ts + gap) * i + ts / 2;
            float cy = h - ts * 0.72f - 8 * density;
            tool[i].set(cx - ts / 2, cy - ts / 2, cx + ts / 2, cy + ts / 2);
        }
        float sw = Math.min(w * 0.19f, 150 * density), sh = 5 * density;   // 右侧三个滑条
        float sx = w - sw - 16 * density, sy = h * 0.60f;
        for (int i = 0; i < 3; i++)
            slider[i].set(sx, sy + i * 26 * density - 11 * density, sx + sw, sy + i * 26 * density + 11 * density);
    }

    /** 屏幕点 → 台面(y=8)上的世界点；打不中返回 null。 */
    float[] pickWorld(float px, float py) {
        if (lastVp == null) return null;
        float[] inv = M.inv(lastVp);
        if (inv == null) return null;
        float nx = (px / vw) * 2f - 1f, ny = 1f - (py / vh) * 2f;
        float[] p0 = unproj(inv, nx, ny, -1f), p1 = unproj(inv, nx, ny, 1f);
        if (p0 == null || p1 == null) return null;
        float dy = p1[1] - p0[1];
        if (Math.abs(dy) < 1e-6f) return null;
        float t = (8f - p0[1]) / dy;
        if (t < 0f || t > 1f) return null;
        return new float[]{p0[0] + (p1[0] - p0[0]) * t, p0[2] + (p1[2] - p0[2]) * t};
    }

    float[] unproj(float[] inv, float nx, float ny, float nz) {
        float x = inv[0] * nx + inv[4] * ny + inv[8] * nz + inv[12];
        float y = inv[1] * nx + inv[5] * ny + inv[9] * nz + inv[13];
        float z = inv[2] * nx + inv[6] * ny + inv[10] * nz + inv[14];
        float w = inv[3] * nx + inv[7] * ny + inv[11] * nz + inv[15];
        if (Math.abs(w) < 1e-6f) return null;
        return new float[]{x / w, y / w, z / w};
    }

    // ================= 渲染循环 =================
    // ================= 渲染循环 =================
    @Override
    public void run() {
        if (r == null) {
            r = new R(RW, RH);
            bmp = Bitmap.createBitmap(RW, RH, Bitmap.Config.ARGB_8888);
            pixels = new int[RW * RH];
        }
        // 先把"正在生成世界"画出来，否则构建期间是黑屏
        try {
            Canvas c0 = getHolder().lockCanvas();
            if (c0 != null) {
                state = S_LOADING; loadProgress = 0.05f;
                drawSetup(c0, getWidth(), getHeight());
                getHolder().unlockCanvasAndPost(c0);
            }
        } catch (Throwable ignored) {}
        buildWorldBlocking();
        long last = System.nanoTime();
        while (running) {
            long now = System.nanoTime();
            float dtReal = Math.min(0.08f, (now - last) / 1e9f);
            last = now;
            Canvas c = null;
            try {
                SurfaceHolder h = getHolder();
                if (!h.getSurface().isValid()) { Thread.sleep(16); continue; }
                c = h.lockCanvas();
                if (c == null) continue;
                update(dtReal);
                frame(c);
            } catch (Throwable e) {
                // 单帧异常不能让进程崩掉：记下并继续
                try { Thread.sleep(20); } catch (Exception ignored) {}
            } finally {
                if (c != null) try { getHolder().unlockCanvasAndPost(c); } catch (Exception ignored) {}
            }
        }
    }

    private void buildWorldBlocking() {
        state = S_LOADING;
        loadProgress = 0.1f;
        try {
            world = new World();
            loadProgress = 0.55f;
            life = new Life(world);
            loadProgress = 0.8f;
            neural = new Neural();
            loadProgress = 1f;
            state = S_SETUP;
            if (PackStore.ready(ctx)) {
                tryLoadPack();
            }
        } catch (Throwable e) {
            world = null;
            state = S_SETUP;
        }
    }

    void tryLoadPack() {
        if (neural == null || neural.online) return;
        new Thread(new Runnable() {
            public void run() {
                neural.load(PackStore.file(ctx));
                if (neural.online) {
                    neuralMsg = "神经内核已接入：" + neural.pack.n + " 个神经元";
                    if (state == S_PLAY) startBrain();
                }
            }
        }, "neural-load").start();
    }

    // ================= 更新 =================
    void update(float dtReal) {
        if (state != S_PLAY || life == null) return;
        if (paused) return;
        if (drive == null) { drive = new Drive(); drive.stepBrain = false; }
        float speed = SPEEDS[speedIdx];

        // 大脑按真实时间走（不受倍速影响），行为由它决定
        drive.update(life, neural, dtReal, clock);
        driveIntent = drive.intent;
        if (neural != null && neural.online)
            life.brainFeedBoost = 1f + M.clamp(neural.motor() / 12f, 0f, 1.5f);

        life.update(dtReal * speed, drive.turn, drive.fwd, drive.hover);
        life.c.tick(dtReal * speed);
        clock += dtReal;
        if (neuralMsg != null) { life.addLog(neuralMsg); neuralMsg = null; }
        if (life.dead) { state = S_DEAD; stopBrain(); }
    }


    void updateCamera(float dtReal) {
        if (life == null) return;
        float fx = life.c.x, fy = life.c.y, fz = life.c.z;
        float hd = life.c.heading;
        float dist, height, lx0, ly0, lz0;
        if (camMode == 2) {
            dist = 300f; height = 230f;
            lx0 = 0; ly0 = 40f; lz0 = 10f;
            fx = 0; fy = 0; fz = 0;
        } else if (camMode == 1) {
            dist = 2.6f; height = 1.5f; lx0 = fx; ly0 = fy + 0.25f; lz0 = fz;
        } else {
            dist = life.flying ? 9f : 6.2f;
            height = life.flying ? 3.4f : 2.4f;
            // 各阶段体型差 10 倍，镜头距离也要跟着变
            if (life.stage == fly3d.Critter.EGG) { dist = 2.0f; height = 1.3f; }
            else if (life.stage == fly3d.Critter.LARVA) { dist = 7.0f; height = 4.2f; }
            else if (life.stage == fly3d.Critter.PUPA) { dist = 7.4f; height = 4.4f; }
            lx0 = fx + (float) Math.cos(hd) * 1.2f; ly0 = fy + 0.3f; lz0 = fz + (float) Math.sin(hd) * 1.2f;
        }
        float tx = fx - (float) Math.cos(hd) * dist * (float) Math.cos(camPitch);
        float tz = fz - (float) Math.sin(hd) * dist * (float) Math.cos(camPitch);
        float ty = fy + height;
        float k = camInit ? Math.min(1f, dtReal * (camMode == 2 ? 3f : 6f)) : 1f;
        ex += (tx - ex) * k; ey += (ty - ey) * k; ez += (tz - ez) * k;
        if (camMode != 2 && world != null) {   // 别把镜头塞进苹果里（近裁剪面会产生破面）
            float[] s2 = camSurf;
            world.surface(ex, ez, s2);
            float minY = s2[0] + 1.2f;
            if (ey < minY) ey = minY;
        }
        lx += (lx0 - lx) * k; ly += (ly0 - ly) * k; lz += (lz0 - lz) * k;
        camInit = true;
    }

    // ================= 绘制 =================
    void frame(Canvas c) {
        int w = getWidth(), h = getHeight();
        c.drawColor(0xFF0B0D10);

        if (state == S_LOADING || state == S_SETUP) {
            drawSetup(c, w, h);
            return;
        }

        updateCamera(1f / 30f);
        float[] view = M.lookAt(ex, ey, ez, lx, ly, lz, 0, 1, 0);
        float aspect = (float) w / Math.max(1, h);
        float fov = camMode == 2 ? 38f : 52f;
        float[] proj = M.persp(fov, aspect, 0.08f, 5000f);
        float[] vp = M.mul(proj, view);
        lastVp = vp; vw = w; vh = h;

        float cd = (float) Math.sqrt((ex - lx) * (ex - lx) + (ey - ly) * (ey - ly) + (ez - lz) * (ez - lz));
        life.render(cd);

        // 一点相机震动（被拍/被追）
        float sh = life.shake > 0.02f ? life.shake : 0f;
        if (sh > 0f) {
            vp = withShake(vp, sh);
            life.shake *= 0.88f;
        }

        r.begin(vp, ex, ey, ez);
        life.sc.render(r);
        r.finish();
        if (life.flash > 0.01f) {
            int a = (int) (life.flash * 140);
            int[] px = r.pixels();
            for (int i = 0; i < px.length; i++) {
                int col = px[i];
                px[i] = 0xFF000000 | (Math.min(255, ((col >> 16) & 255) + a) << 16)
                        | (Math.min(255, ((col >> 8) & 255) + a) << 8) | Math.min(255, (col & 255) + a);
            }
            life.flash *= 0.9f;
        }
        bmp.setPixels(r.pixels(), 0, RW, 0, 0, RW, RH);
        Rect dst = new Rect(0, 0, w, h);
        Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(bmp, null, dst, bp);

        try {
            drawHud(c, w, h);
            if (state == S_DEAD) drawDeath(c, w, h);
        } catch (Throwable e) {          // HUD 出错不能把画面带走
            hudErr = e.toString();
        }
        if (hudErr != null) {
            pTxtS.setColor(0xFFFF8080);
            c.drawText(hudErr, 14 * density, h - 40 * density, pTxtS);
        }
    }

    float[] withShake(float[] vp, float s) {
        float dx = (float) (Math.random() - 0.5) * s * 3.5f;
        float dy = (float) (Math.random() - 0.5) * s * 3.5f;
        return M.mul(M.trs(dx, dy, 0), vp);
    }

    void drawSetup(Canvas c, int w, int h) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFEDE4D4);
        p.setTextSize(24 * density);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText("果蝇的一生", w / 2f, h * 0.28f, p);
        p.setTextSize(13 * density);
        p.setColor(0xFF9DA6AE);
        c.drawText("你管这个厨房：食物、掠食者、温度、风", w / 2f, h * 0.28f + 26 * density, p);
        p.setTextSize(11 * density);
        p.setColor(0xFF8A949C);
        c.drawText("它管自己怎么活——13.9 万个真实神经元说了算", w / 2f, h * 0.28f + 46 * density, p);

        if (state == S_LOADING) {
            p.setTextSize(12 * density);
            p.setColor(0xFFCFC6B6);
            c.drawText("正在生成世界…", w / 2f, h * 0.52f, p);
            RectF bar = new RectF(w * 0.3f, h * 0.56f, w * 0.7f, h * 0.56f + 5 * density);
            pBar.setColor(0xFF2A3238);
            c.drawRoundRect(bar, 3 * density, 3 * density, pBar);
            pBar.setColor(0xFF6FC8D8);
            bar.right = bar.left + (bar.right - bar.left) * loadProgress;
            c.drawRoundRect(bar, 3 * density, 3 * density, pBar);
            return;
        }

        // 神经内核下载
        float y = h * 0.44f;
        p.setTextSize(12.5f * density);
        p.setColor(0xFFCFC6B6);
        String s1 = neural != null && neural.online ? "大脑已就位" : (PackStore.ready(ctx) ? "正在载入连接组…" : "需要下载真实大脑（20 MB）");
        c.drawText(s1, w / 2f, y, p);
        p.setTextSize(11 * density);
        p.setColor(0xFF8A949C);
        c.drawText("136,000 个真实神经元 / 270 万突触，FlyWire FAFB v783", w / 2f, y + 18 * density, p);
        p.setTextSize(10 * density);
        p.setColor(0xFF6E7A82);
        c.drawText("没有它就没有这局游戏：飞行、进食、逃逸都由它算", w / 2f, y + 34 * density, p);

        if (downloading) {
            RectF bar = new RectF(w * 0.25f, y + 40 * density, w * 0.75f, y + 45 * density);
            pBar.setColor(0xFF2A3238);
            c.drawRoundRect(bar, 3 * density, 3 * density, pBar);
            pBar.setColor(0xFF6FC8D8);
            bar.right = bar.left + (bar.right - bar.left) * dlProgress;
            c.drawRoundRect(bar, 3 * density, 3 * density, pBar);
            p.setTextSize(11 * density);
            p.setColor(0xFF9DA6AE);
            c.drawText(dlMsg, w / 2f, y + 62 * density, p);
        } else {
            // 按钮
            float bw = Math.min(w * 0.36f, 240 * density), bh = 40 * density;
            RectF b1 = new RectF(w / 2 - bw - 8 * density, y + 40 * density, w / 2 - 8 * density, y + 40 * density + bh);
            RectF b2 = new RectF(w / 2 + 8 * density, y + 40 * density, w / 2 + bw + 8 * density, y + 40 * density + bh);
            pBtn.setColor(0xCC1E262B);
            c.drawRoundRect(b1, 8 * density, 8 * density, pBtn);
            pBtn.setColor(0xCC2E6A72);
            c.drawRoundRect(b2, 8 * density, 8 * density, pBtn);
            pBtnTxt.setTextSize(12.5f * density);
            boolean ready = neural != null && neural.online;
            c.drawText(PackStore.ready(ctx) && !ready ? "重新载入" : "下载大脑", b1.centerX(), b1.centerY() + 4 * density, pBtnTxt);
            c.drawText(ready ? "进入世界" : "等待下载", b2.centerX(), b2.centerY() + 4 * density, pBtnTxt);
            setupBtn1 = b1; setupBtn2 = b2;
            p.setTextSize(10 * density);
            p.setColor(0xFF6E7A82);
            c.drawText(dlMsg != null && dlMsg.length() > 0 ? dlMsg : "首次进入需要联网下载一次，之后离线可用",
                    w / 2f, b2.bottom + 26 * density, p);
        }
    }

    RectF setupBtn1, setupBtn2;

    void drawHud(Canvas c, int w, int h) {
        if (btn[0].width() <= 1) layoutButtons(w, h);

        // ---- 顶部：这只果蝇的状态 ----
        pTxt.setTextSize(13f * density);
        pTxt.setColor(0xFFF2ECE0);
        c.drawText(life.stageName(), 14 * density, 24 * density, pTxt);
        pTxtS.setTextSize(10.5f * density);
        pTxtS.setColor(0xFFCFC6B6);
        c.drawText(life.bioClock() + "  ·  " + life.stageProgress() + "  ·  " + String.format("%.1f℃", life.temp),
                14 * density, 40 * density, pTxtS);
        float bw = 90 * density, by = 48 * density;
        bar(c, 14 * density, by, bw, 4 * density, life.energy, 0xFFE0A85C);
        bar(c, 14 * density, by + 7 * density, bw, 4 * density, life.water, 0xFF5CB4E0);

        // 五个关卡
        String[] lv = {"孵化", "化蛹", "羽化", "交配", "产卵"};
        pTxtS.setTextSize(9 * density);
        for (int i = 0; i < lv.length; i++) {
            boolean done = life.level > i;
            pTxtS.setColor(done ? 0xFF7FD49A : 0xFF606A72);
            c.drawText((done ? "✓" : "·") + lv[i], 14 * density + i * 36 * density, by + 22 * density, pTxtS);
        }

        // ---- 大脑读出（真实神经元群）----
        if (neural != null && neural.online) {
            pTxtS.setColor(0xFF7FD49A);
            c.drawText(String.format("DNp01 %.1f · DNg %.1f · DNa %.1f · MN %.1f Hz",
                    neural.escape(), neural.feed(), neural.walk(), neural.motor()), 14 * density, by + 36 * density, pTxtS);
            pTxtS.setColor(0xFF6E7A82);
            c.drawText("它想：" + driveIntent + String.format("   ·   脑时钟 %.2fx", neural.clockRatio),
                    14 * density, by + 50 * density, pTxtS);
        } else {
            pTxtS.setColor(0xFFE08A5C);
            c.drawText("没有大脑，它不会动", 14 * density, by + 36 * density, pTxtS);
        }

        // ---- 右侧三个滑条：温度 / 湿度 / 风 ----
        pPanel.setColor(0x8C12161A);
        c.drawRoundRect(new RectF(slider[0].left - 10 * density, slider[0].top - 2 * density,
                slider[2].right + 6 * density, slider[2].bottom + 2 * density), 8 * density, 8 * density, pPanel);
        float[] vals = {life.tempTarget, life.humidity, life.windSpeed};
        float[] maxs = {35f, 95f, 14f};
        float[] mins = {8f, 20f, 0f};
        for (int i = 0; i < 3; i++) {
            RectF r0 = slider[i];
            float cy = (r0.top + r0.bottom) / 2;
            float t = M.clamp((vals[i] - mins[i]) / (maxs[i] - mins[i]), 0f, 1f);
            pBar.setColor(0x6622282C);
            c.drawRoundRect(new RectF(r0.left, cy - 2 * density, r0.right, cy + 2 * density), 2 * density, 2 * density, pBar);
            pBar.setColor(i == 0 ? 0xFFE08A5C : i == 1 ? 0xFF5CB4E0 : 0xFF9AD0A8);
            c.drawRoundRect(new RectF(r0.left, cy - 2 * density, r0.left + (r0.right - r0.left) * t, cy + 2 * density),
                    2 * density, 2 * density, pBar);
            c.drawCircle(r0.left + (r0.right - r0.left) * t, cy, 6 * density, pBar);
            pTxtS.setColor(0xFFCFC6B6);
            pTxtS.setTextSize(9 * density);
            pTxtS.setTextAlign(Paint.Align.LEFT);
            c.drawText(sliderName[i], r0.left, cy - 9 * density, pTxtS);
            pTxtS.setTextAlign(Paint.Align.RIGHT);
            c.drawText(i == 2 ? String.format("%.0f", vals[i]) : String.format("%.0f", vals[i]),
                    r0.right, cy - 9 * density, pTxtS);
            pTxtS.setTextAlign(Paint.Align.LEFT);
        }

        // ---- 底部工具条 ----
        pTxtS.setTextSize(9.5f * density);
        for (int i = 0; i < 5; i++) {
            RectF b = tool[i];
            pBtn.setColor(toolSel == i ? 0xDD3E8F9C : 0x99181C1F);
            c.drawCircle(b.centerX(), b.centerY(), b.width() / 2, pBtn);
            pBtnTxt.setTextSize(10 * density);
            pBtnTxt.setColor(toolSel == i ? 0xFFFFFFFF : 0xFFCFC6B6);
            c.drawText(toolName[i], b.centerX(), b.centerY() + 3.5f * density, pBtnTxt);
        }
        pTxtS.setColor(0xFF8A949C);
        c.drawText(toolSel < 0 ? "点一个工具，再点台面放置" : "点台面放置：" + toolName[toolSel],
                tool[4].right + 10 * density, tool[4].centerY() + 4 * density, pTxtS);

        // ---- 右侧按钮 ----
        pBtnTxt.setColor(0xFFF0E8DA);
        for (int i = 0; i < 3; i++) {
            RectF b = btn[i];
            pBtn.setColor(0x99181C1F);
            c.drawCircle(b.centerX(), b.centerY(), b.width() / 2, pBtn);
            pBtnTxt.setTextSize(10.5f * density);
            c.drawText(i == 1 && paused ? "继续" : btnLabel[i], b.centerX(), b.centerY() + 3.5f * density, pBtnTxt);
        }

        // ---- 日志 ----
        pTxtS.setTextSize(10 * density);
        int n = life.log.size();
        for (int i = 0; i < 2 && i < n; i++) {
            pTxtS.setColor(i == 0 ? 0xFFF6EEDD : 0xFF8E8880);
            c.drawText(life.log.get(n - 1 - i), 14 * density, h - 62 * density - i * 13 * density, pTxtS);
        }

        if (paused) {
            pTxt.setTextSize(16 * density);
            pTxt.setTextAlign(Paint.Align.CENTER);
            c.drawText("已暂停", w / 2f, h / 2f, pTxt);
            pTxt.setTextAlign(Paint.Align.LEFT);
        }
    }


    void bar(Canvas c, float x, float y, float w, float h, float v, int color) {
        pBar.setColor(0x55202628);
        c.drawRect(x, y, x + w, y + h, pBar);
        pBar.setColor(color);
        c.drawRect(x, y, x + w * M.clamp(v, 0f, 1f), y + h, pBar);
    }

    void drawDeath(Canvas c, int w, int h) {
        pPanel.setColor(0xD00A0C0E);
        c.drawRect(0, h * 0.30f, w, h * 0.78f, pPanel);
        pTxt.setTextAlign(Paint.Align.CENTER);
        pTxt.setTextSize(19 * density);
        pTxt.setColor(0xFFF0E4D0);
        c.drawText("这一生结束了", w / 2f, h * 0.38f, pTxt);
        pTxtS.setTextAlign(Paint.Align.CENTER);
        pTxtS.setTextSize(13 * density);
        pTxtS.setColor(0xFFE8B27A);
        c.drawText(life.deathCause, w / 2f, h * 0.44f, pTxtS);
        pTxtS.setColor(0xFFA8B0B6);
        pTxtS.setTextSize(11.5f * density);
        c.drawText("活了 " + life.bioClock().replace("第 ", "") + " · 产卵 " + life.eggsLaid + " 枚 · 进食 " + life.meals + " 次",
                w / 2f, h * 0.49f, pTxtS);
        pTxtS.setColor(0xFF7FD49A);
        c.drawText("关卡 " + life.level + "/5", w / 2f, h * 0.53f, pTxtS);

        RectF b = new RectF(w / 2 - 70 * density, h * 0.60f, w / 2 + 70 * density, h * 0.60f + 42 * density);
        pBtn.setColor(0xCC2E6A72);
        c.drawRoundRect(b, 10 * density, 10 * density, pBtn);
        pBtnTxt.setTextSize(13 * density);
        c.drawText("再来一次", b.centerX(), b.centerY() + 4 * density, pBtnTxt);
        deathBtn = b;
        pTxt.setTextAlign(Paint.Align.LEFT);
        pTxtS.setTextAlign(Paint.Align.LEFT);
    }

    RectF deathBtn;

    // ================= 触摸 =================
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (state == S_SETUP) { handleSetup(x, y); return true; }
                if (state == S_LOADING) return true;
                if (state == S_DEAD) {
                    if (deathBtn != null && deathBtn.contains(x, y)) {
                        life.reset();
                        if (drive != null) drive.reset();
                        camInit = false;
                        state = S_PLAY;
                        startBrain();
                    }
                    return true;
                }
                if (state != S_PLAY) return true;
                if (btn[0].contains(x, y)) { camMode = (camMode + 1) % 3; camInit = false; return true; }
                if (btn[1].contains(x, y)) { paused = !paused; return true; }
                if (btn[2].contains(x, y)) { life.reset(); if (drive != null) drive.reset(); camInit = false; paused = false; return true; }
                for (int i = 0; i < 3; i++) {
                    if (slider[i].contains(x, y)) { dragSlider = i; setSlider(i, x); return true; }
                }
                for (int i = 0; i < 5; i++) {
                    if (tool[i].contains(x, y)) { toolSel = (toolSel == i ? -1 : i); return true; }
                }
                if (toolSel >= 0) {
                    float[] hit = pickWorld(x, y);
                    if (hit != null) applyTool(hit[0], hit[1]);
                    return true;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragSlider >= 0) { setSlider(dragSlider, x); return true; }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragSlider = -1;
                return true;
        }
        return true;
    }

    void setSlider(int i, float x) {
        RectF r = slider[i];
        float t = M.clamp((x - r.left) / Math.max(1f, r.right - r.left), 0f, 1f);
        if (i == 0) life.tempTarget = 8f + 27f * t;
        else if (i == 1) life.humidity = 20f + 75f * t;
        else life.windSpeed = 14f * t;
    }

    /** 上帝之手：改的是世界，不是果蝇。 */
    void applyTool(float wx, float wz) {
        wx = M.clamp(wx, -250f, 250f);
        wz = M.clamp(wz, -200f, 200f);
        switch (toolSel) {
            case 0:
                life.extraFood.add(new float[]{wx, wz, 14f});
                life.addLog("一块果肉被放在台面上");
                break;
            case 1:
                life.hunters.add(new float[]{wx, wz, 0f, 0f});
                life.addLog("一只蜘蛛落到台面上");
                break;
            case 2:
                life.hunters.add(new float[]{wx, wz, 0f, 1f});
                life.addLog("一只瓢虫落在台面上");
                break;
            case 3:
                life.obstacles.add(new float[]{wx, wz, 10f});
                life.addLog("台面上多了一个障碍");
                break;
            case 4:
                life.swatPhase = 1.6f;
                life.swatX = wx; life.swatZ = wz; life.swatY = life.c.y + 40f;
                life.shake = 0.6f;
                life.addLog("你挥下了拍子");
                break;
        }
    }


    void handleSetup(float x, float y) {
        if (downloading) return;
        if (setupBtn1 != null && setupBtn1.contains(x, y)) {
            downloading = true;
            dlMsg = "连接中…";
            dlProgress = 0f;
            new Thread(new Runnable() {
              public void run() {
                File dst = PackStore.file(ctx);
                PackStore.download(ctx, GameActivity.PACK_URL, dst, new PackStore.Listener() {
                    public void onProgress(long got, long total) {
                        dlProgress = total > 0 ? got / (float) total : 0f;
                        dlMsg = String.format("%.1f / %.1f MB", got / 1048576f, total / 1048576f);
                    }
                    public void onFinished(boolean ok, String msg) {
                        downloading = false;
                        dlMsg = msg;
                        if (ok) tryLoadPack();
                    }
                });
              }
            }, "pack-dl").start();
            return;
        }
        if (setupBtn2 != null && setupBtn2.contains(x, y)) {
            if (neural == null || !neural.online) {   // 没有真实大脑就不进世界
                dlMsg = "还没有大脑：先下载连接组";
                return;
            }
            state = S_PLAY;
            life.reset();
            if (drive == null) { drive = new Drive(); drive.stepBrain = false; }
            drive.reset();
            camInit = false;
            startBrain();
        }
    }
}
