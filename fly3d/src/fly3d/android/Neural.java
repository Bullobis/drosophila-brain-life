package fly3d.android;

import java.io.File;

import fly3d.Brain;
import fly3d.Pack;

/**
 * 真实大脑接口。
 *
 * 输入侧全部写进真实细胞群：糖/苦/盐味觉受体神经元、左右嗅觉受体神经元、
 * 光感受、LPLC2/LC4 逼近探测、机械感觉、湿度、温度（FlyWire FAFB v783 的分类注释）。
 *
 * 输出侧只读真实神经元群：DNp01（巨纤维，逃逸）、DNa（行走下行）、DNg（摄食相关下行）、
 * 脑内运动神经元。行为由这些群的放电率决定，中间不做"想当然"的映射。
 *
 * 唯一不是数据给的，是"放电率 → 关节角度/位移速度"这一步：
 * 全脑连接组到腿部运动学的解码目前没有公开解，这里是标定出来的接口（见 NEURO.md）。
 */
public final class Neural {

    public Brain brain;
    public Pack pack;
    public boolean online = false;
    public String status = "离线";

    private volatile float escapeHz, feedHz, walkHz, motorHz, sugarHz, arousalHz;
    private volatile long lastTot;
    private int stepsTotal;
    // 游戏线程写、脑线程读的输入（每次一批步之前统一生效，避免读到半新半旧）
    private volatile float inSugar, inBitter, inOdorL, inOdorR, inPhoto, inLoom, inMech, inThermo;
    public volatile boolean running = false;
    public volatile float clockRatio = 0f;   // 脑时钟相对实时的倍率

    public boolean load(File f) {
        try {
            long t0 = System.currentTimeMillis();
            pack = Pack.load(f);
            brain = new Brain(pack, 1f);
            brain.setNoiseRate(0.5f);
            brain.setWeightGain(1.4f);
            brain.setWindowMs(100);       // 100ms 一窗：逃逸反射只有 ~150ms 宽度
            brain.homeoGain = 0f;         // 与实验条件一致，先不加我自己的稳态项
            online = true;
            status = "在线 · " + pack.n + " 神经元 / " + pack.e + " 突触";
            long ms = System.currentTimeMillis() - t0;
            if (ms > 4000) status += "（载入 " + (ms / 1000) + "s）";
            return true;
        } catch (Throwable e) {
            online = false;
            status = "载入失败：" + e.getClass().getSimpleName();
            return false;
        }
    }

    /** 单线程模式（JVM 测试用）：在给定的墙钟预算内推进神经时间。 */
    public void step(int bioMs, long budgetNanos) {
        if (!online) return;
        applyInputs();
        long start = System.nanoTime();
        for (int i = 0; i < bioMs; i++) {
            brain.step();
            brain.rollWindow();
            if ((i & 15) == 15 && System.nanoTime() - start > budgetNanos) break;
        }
        stepsTotal += bioMs;
        pull();
    }

    /** 感官输入：全部落到真实受体群（速率单位＝该群每秒总输入锋电位）。 */
    public void sense(float sugar, float bitter, float odorL, float odorR,
                      float photo, float loom, float mech, float thermo) {
        inSugar = sugar; inBitter = bitter; inOdorL = odorL; inOdorR = odorR;
        inPhoto = photo; inLoom = loom; inMech = mech; inThermo = thermo;
    }

    /** 把当前输入写进各受体群的驱动通道。 */
    private void applyInputs() {
        Brain b = brain;
        b.setDriveTotal(Brain.D_SUGAR, 6000f * clamp01(inSugar));
        b.setDriveTotal(Brain.D_BITTER, 4000f * clamp01(inBitter));
        b.setDriveTotal(Brain.D_ORN_L, 5000f * clamp01(inOdorL));
        b.setDriveTotal(Brain.D_ORN_R, 5000f * clamp01(inOdorR));
        b.setDriveTotal(Brain.D_PHOTO, 3000f * clamp01(inPhoto));
        b.setDriveTotal(Brain.D_LOOM, 9000f * clamp01(inLoom));
        b.setDriveTotal(Brain.D_MECH, 3000f * clamp01(inMech));
        b.setDriveTotal(Brain.D_THERMO, 2000f * clamp01(inThermo));
    }

    /** 脑线程主循环：按生物毫秒推进，自己管节奏，不等渲染。 */
    public void runLoop() {
        running = true;
        long t0 = System.currentTimeMillis();
        long done = 0;
        while (running) {
            if (!online) { sleepMs(20); continue; }
            try {
                applyInputs();
                for (int i = 0; i < 33; i++) { brain.step(); brain.rollWindow(); }
                done += 33;
                pull();
                long el = System.currentTimeMillis() - t0;
                if (el > 500) { clockRatio = done / (float) el; done = 0; t0 = System.currentTimeMillis(); }
            } catch (Throwable e) {
                sleepMs(50);
            }
        }
    }

    /** — 只从脑线程调用 — */
    public void pull() {
        escapeHz = brain.rateSmooth(Pack.G_DN_ESCAPE);
        feedHz = brain.rateSmooth(Pack.G_DN_FEED);
        walkHz = brain.rateSmooth(Pack.G_DN_WALK);
        motorHz = brain.rateSmooth(Pack.G_MOTOR);
        sugarHz = brain.rateSmooth(Pack.G_SUGAR);
        long tot = brain.totSpikes;
        float r = (tot - lastTot) * 1000f / 33f;
        arousalHz += (r - arousalHz) * 0.15f;
        lastTot = tot;
    }

    static void sleepMs(int ms) { try { Thread.sleep(ms); } catch (Exception ignored) {} }

    // ---- 读出的都是真实神经元群的放电率（Hz） ----
    public float escape() { return escapeHz; }     // DNp01 巨纤维
    public float feed() { return feedHz; }         // DNg
    public float walk() { return walkHz; }         // DNa
    public float motor() { return motorHz; }       // 脑内运动神经元
    public float sugar() { return sugarHz; }       // 糖 GRN
    public float arousal() { return arousalHz; }   // 全脑峰电位率
    public float arousal01() { return clamp01(arousalHz / 60000f); }
    public int steps() { return stepsTotal; }

    static float clamp01(float v) { return v < 0f ? 0f : (v > 1f ? 1f : v); }
}
