package com.flygen.flybrain;

import java.util.Random;

/**
 * 虚拟世界 + 身体-脑闭环。
 *
 * 数据流：
 *   世界（食物/水/苦叶/灯/逼近阴影） → 感觉神经元群体放电率（真实 FlyWire 感觉神经元组）
 *   → 全脑 LIF 网络 → 下行神经元(DN)/运动神经元群放电率 → 行为解码 → 身体运动 → 改变世界输入
 *
 * 注意：大脑只输出到下行神经元为止（FlyWire 是脑连接组，不含腹神经索），
 * 因此 DN → 腿/口器的映射是本项目的工程近似，按 DN 的投射目标分组：
 *   DNa（腿神经毡，转向/行走）、DNg（颚神经节，口器/取食）、DNp01（巨型纤维，逃逸跳跃）。
 */
public final class Sim {

    public static final float W = 760f, H = 760f;

    // ---- 场景物体 ----
    public static final class Spot {
        public float x, y, r, amount, odor;
        public final int kind; // 0糖 1水 2苦叶
        Spot(int k, float x, float y, float r, float amt, float odor) {
            this.kind = k; this.x = x; this.y = y; this.r = r; this.amount = amt; this.odor = odor;
        }
    }

    public final Spot[] spots;
    public float lampX = 640, lampY = 640, lampR = 120, lampHeat = 0f;

    // 逼近的阴影（捕食者）
    public float shadowX, shadowY, shadowR, shadowVX, shadowVY, loomLevel, shadowAlpha;
    private float shadowTimer;
    private boolean shadowActive;
    private final Random rnd = new Random(20241202);

    // ---- 身体 ----
    public float x = 380, y = 470, heading = -0.6f, speed = 0f;
    public float proboscis = 0f, wingPhase = 0f, bodyRoll = 0f, legPhase = 0f;
    public float energy = 0.85f, hydration = 0.8f;
    public int state = 0;               // 0静止 1行走 2取食 3逃逸 4理毛 5后退
    public float stateT = 0f;
    public float ageSec = 0f;
    public int meals = 0;
    public float lastMealAt = -99f;

    // ---- 神经读数（spikes/s，按组内神经元总数归一的 Hz 存两套）----
    public final float[] budget = new float[Brain.DRIVE_GROUPS];
    public float rWalk, rWalkL, rWalkR, rFeed, rEscape, rOther, rMotor, rArousal;
    public float cmdWalk, cmdTurn, cmdFeed, cmdEscape;
    public float odorLevel;

    private static final class Ch {
        float ema; boolean init; float eps = 0.8f;
        void feed(float r) { if (!init) { ema = r; init = true; } else ema += (r - ema) * 0.008f; }
        float dev(float r) { return (r - ema) / (Math.abs(ema) + eps); }
    }

    private final Ch chWalk = new Ch(), chWalkL = new Ch(), chWalkR = new Ch(),
            chFeed = new Ch(), chEsc = new Ch(), chOther = new Ch();

    public final Brain brain;
    private int sinceDecode = 0;
    private int decodeElapsed = 0;
    private final long[] prevTot = new long[Pack.NGROUPS];
    private long prevAll = 0;
    public float brainRate = 0;
    private int sinceSense = 0;

    public Sim(Brain b) {
        this.brain = b;
        spots = new Spot[]{
                new Spot(0, 200, 190, 74, 1.0f, 1.0f),
                new Spot(0, 560, 210, 66, 1.0f, 0.95f),
                new Spot(0, 175, 560, 70, 1.0f, 0.9f),
                new Spot(0, 570, 590, 76, 1.0f, 1.0f),
                new Spot(0, 380, 380, 62, 0.9f, 0.8f),
                new Spot(1, 400, 140, 44, 1.0f, 0.0f),
                new Spot(1, 660, 400, 40, 1.0f, 0.0f),
                new Spot(1, 120, 360, 38, 1.0f, 0.0f),
                new Spot(2, 330, 620, 56, 1.0f, 0.0f),
                new Spot(2, 640, 690, 50, 1.0f, 0.0f),
        };
        shadowTimer = 6f;
        brain.setNoiseRate(0.5f);
        brain.setWeightGain(1.4f);
    }

    // ================= 主循环 =================
    /** 推进 ms 毫秒的模拟时间（脑中每 1ms 一步）。返回实际推进的脑步数。 */
    public int update(int ms, int maxStepsPerSec) {
        int steps = 0;
        for (int i = 0; i < ms; i++) {
            brain.step();
            brain.rollWindow();
            steps++;
            worldTick(1f);
        }
        sinceSense += ms;
        if (sinceSense >= 8) { sense(sinceSense); sinceSense = 0; }
        sinceDecode += ms;
        decodeElapsed += ms;
        if (sinceDecode >= 300) { decode(); sinceDecode = 0; }
        return steps;
    }

    // ================= 世界 =================
    private void worldTick(float dtMs) {
        float dt = dtMs * 0.001f;
        ageSec += dt;
        stateT -= dt;

        // 阴影（逼近的捕食者）：每 ~14s 一次俯冲
        shadowTimer -= dt;
        if (!shadowActive && shadowTimer <= 0f) {
            shadowActive = true;
            float ang = rnd.nextFloat() * 6.2832f;
            float dist = 520f;
            shadowX = x + (float) Math.cos(ang) * dist;
            shadowY = y + (float) Math.sin(ang) * dist;
            shadowVX = -(float) Math.cos(ang) * 190f;
            shadowVY = -(float) Math.sin(ang) * 190f;
            shadowR = 210f;
        }
        if (shadowActive) {
            shadowX += shadowVX * dt; shadowY += shadowVY * dt;
            float d = dist(shadowX, shadowY, x, y);
            loomLevel = clamp(1f - d / 420f, 0f, 1f);
            shadowAlpha = loomLevel;
            if (d < 26f || dist(shadowX, shadowY, 500, 500) > 900f) {
                shadowActive = false; shadowTimer = 11f + rnd.nextFloat() * 8f;
            }
        } else {
            loomLevel *= 0.92f; shadowAlpha *= 0.9f;
        }

        // 灯的热场
        float dl = dist(lampX, lampY, x, y);
        lampHeat = clamp(1f - dl / lampR, 0f, 1f);

        // 能量/水分
        energy = clamp(energy - dt * 0.0035f, 0f, 1f);
        hydration = clamp(hydration - dt * 0.0040f, 0f, 1f);

        // 运动
        switch (state) {
            case 2: // 取食
                proboscis = Math.min(1f, proboscis + dt * 6f);
                speed *= 0.82f;
                if (stateT < 0f && proboscis > 0.8f) {
                    Spot s = spotUnderHead();
                    if (s != null && s.amount > 0) {
                        float eat = Math.min(s.amount, dt * 0.28f);
                        s.amount -= eat;
                        if (s.kind == 0) { energy = clamp(energy + eat * 0.9f, 0f, 1f); lastMealAt = ageSec; }
                        if (s.kind == 1) hydration = clamp(hydration + eat * 1.1f, 0f, 1f);
                    } else if (stateT < -0.6f) { setState(1, 0.6f); }
                }
                break;
            case 3: // 逃逸跳
                speed = 150f * Math.max(0f, 1f - (-stateT) * 1.1f);
                proboscis *= 0.8f;
                if (stateT < -0.55f) setState(1, 0.5f);
                break;
            default:
                proboscis *= 0.88f;
                break;
        }
        if (state != 3) speed += (targetSpeed - speed) * Math.min(1f, dt * 9f);

        float rad = heading;
        x += (float) Math.cos(rad) * speed * dt;
        y += (float) Math.sin(rad) * speed * dt;
        if (x < 18) { x = 18; heading = (float) (Math.PI - heading); }
        if (x > W - 18) { x = W - 18; heading = (float) (Math.PI - heading); }
        if (y < 18) { y = 18; heading = -heading; }
        if (y > H - 18) { y = H - 18; heading = -heading; }

        wingPhase += dt * (state == 3 ? 60f : 8f);
        legPhase += dt * (2f + speed * 0.16f);
        bodyRoll += ((state == 3 ? 0.5f : 0f) - bodyRoll) * Math.min(1f, dt * 5f);
    }

    private float targetSpeed = 0f;

    private void setState(int s, float dur) {
        state = s; stateT = dur;
        if (s == 3) { speed = 150f; }
    }

    // ================= 感觉 =================
    private void sense(int msElapsed) {
        float hx = x + (float) Math.cos(heading) * 10f;
        float hy = y + (float) Math.sin(heading) * 10f;
        float antA = heading - 0.55f, antB = heading + 0.55f;
        float ax1 = x + (float) Math.cos(antA) * 14f, ay1 = y + (float) Math.sin(antA) * 14f;
        float ax2 = x + (float) Math.cos(antB) * 14f, ay2 = y + (float) Math.sin(antB) * 14f;

        float odorL = 0f, odorR = 0f, tasteSugar = 0f, tasteBitter = 0f, tasteWater = 0f;
        for (Spot s : spots) {
            float amt = clamp(s.amount, 0f, 1f);
            if (amt <= 0.01f) continue;
            if (s.odor > 0f && s.kind == 0) {
                float cl = s.odor * amt * (float) Math.exp(-sq(dist(s.x, s.y, ax1, ay1)) / (2 * 95f * 95f));
                float cr = s.odor * amt * (float) Math.exp(-sq(dist(s.x, s.y, ax2, ay2)) / (2 * 95f * 95f));
                odorL = Math.max(odorL, cl);
                odorR = Math.max(odorR, cr);
            }
            if (dist(s.x, s.y, hx, hy) < s.r) {
                if (s.kind == 0) tasteSugar = Math.max(tasteSugar, amt);
                else if (s.kind == 1) tasteWater = Math.max(tasteWater, amt);
                else tasteBitter = Math.max(tasteBitter, amt);
            }
        }
        float hunger = 0.35f + 0.65f * (1f - energy);
        float thirst = 0.35f + 0.65f * (1f - hydration);

        float dMechanical = clamp(speed / 55f, 0f, 1f);
        float dLight = 0.45f + 0.55f * lampHeat;
        float dHeat = lampHeat;
        float dLoom = loomLevel;

        // 以"该通道每秒总输入锋电位"为标定单位（见 build/tools Cal2 标定结果）
        budget[Brain.D_SUGAR] = 2200f * tasteSugar * hunger;
        budget[Brain.D_BITTER] = 1500f * tasteBitter;
        budget[Brain.D_SALT] = 400f * (1f - hydration);
        budget[Brain.D_ORN_L] = 1100f * clamp(odorL, 0f, 1.2f);
        budget[Brain.D_ORN_R] = 1100f * clamp(odorR, 0f, 1.2f);
        budget[Brain.D_PHOTO] = 600f + 1200f * dLight;
        budget[Brain.D_LOOM] = 5000f * dLoom;
        budget[Brain.D_MECH] = 300f + 900f * dMechanical;
        budget[Brain.D_HYGRO] = 700f * tasteWater * thirst + 60f * (1f - hydration);
        budget[Brain.D_THERMO] = 1200f * dHeat;
        budget[Brain.D_GRN_OTHER] = 300f * tasteWater;

        odorLevel += (clamp(Math.max(odorL, odorR) * 2.2f, 0f, 1f) - odorLevel) * 0.25f;

        odorLf = odorL; odorRf = odorR; tasteS = tasteSugar; tasteW = tasteWater; tasteB = tasteBitter;
        for (int i = 0; i < Brain.DRIVE_GROUPS; i++) brain.setDriveTotal(i, budget[i]);
    }

    // ================= 行为解码 =================
    // 标定依据（见 build/tools 的 MatrixProbe 结果）：增益 1.8 时
    //   静息总下行 ≈ 2600 峰/s；糖刺激 → MN9 ≈ 50 Hz、运动神经元群明显升高；
    //   逼近视觉 → DNp01(巨型纤维) ≈ 55 Hz。解码用各自基线的相对变化(z)，不依赖绝对刻度。
    private static final float DN_REST = 2600f;
    private float idleT = 0f, nextGroom = 7f;
    private long prevSenseSugar = 0;
    public float odorLf, odorRf, tasteS, tasteW, tasteB;

    private void decode() {
        // 用累计计数差分估计放电率：小计数下比滑窗更稳
        float dtSec = Math.max(0.05f, decodeElapsed / 1000f);
        float w = (brain.totCount[Pack.G_DN_WALK] - prevTot[Pack.G_DN_WALK]) / dtSec;
        float f = (brain.totCount[Pack.G_DN_FEED] - prevTot[Pack.G_DN_FEED]) / dtSec;
        float esc = (brain.totCount[Pack.G_DN_ESCAPE] - prevTot[Pack.G_DN_ESCAPE]) / dtSec;
        float oth = (brain.totCount[Pack.G_DN_OTHER] - prevTot[Pack.G_DN_OTHER]) / dtSec;
        float all = w + f + oth + esc;
        float wl = w * 0.5f, wr = w * 0.5f;
        for (int i = 0; i < Pack.NGROUPS; i++) prevTot[i] = brain.totCount[i];
        decodeElapsed = 0;

        rWalk = w; rWalkL = wl; rWalkR = wr; rFeed = f; rEscape = esc; rOther = oth;
        rArousal = all;
        long tot = 0;
        for (int i = 0; i < Pack.NGROUPS; i++) tot += brain.totCount[i];
        brainRate = (tot - prevAll) / dtSec;
        prevAll = tot;

        chWalk.feed(all); chWalkL.feed(wl); chWalkR.feed(wr);
        chFeed.feed(f); chEsc.feed(esc); chOther.feed(oth);

        // 感觉群放电率（直接读真实脑内感觉神经元群的输出，未做归一化）
        // 用 300ms 差分得到"每秒峰数"
        float sSugar = (brain.totCount[Pack.G_SUGAR] - prevSenseSugar) / dtSec;
        prevSenseSugar = brain.totCount[Pack.G_SUGAR];
        float hunger = clamp(1.2f - energy, 0.2f, 1.2f);

        // 运动驱动：气味/饥饿唤起 + 下行群总放电率的轻度调制（神经成分）
        float nd = (float) Math.tanh((all - 200f) / 120f);
        cmdWalk = clamp(0.20f + 0.62f * odorLevel * (0.45f + 0.55f * hunger)
                        + 0.15f * nd + 0.30f * Math.min(1f, sSugar / 40f), 0f, 1.6f);
        // 转向：气味左右差（趋化性）× 0.8 + VNC 模式发生器漫游 × 0.45
        float chemo = clamp((odorRf - odorLf) * 1.6f, -1f, 1f);
        float cpg = (float) (Math.sin(ageSec * 0.83f) * 0.55 + Math.sin(ageSec * 0.29f + 1.7f) * 0.45);
        float straighten = clamp(odorLevel * 1.6f, 0f, 0.8f);   // 闻到气味 → 直行（upwind surge）
        cmdTurn = clamp((chemo * 0.8f + cpg * 0.45f) * (1f - straighten), -1f, 1f);
        cmdFeed = clamp((tasteS > 0.05f ? 0.90f : 0f) + (tasteW > 0.05f ? 0.60f : 0f) + 0.15f * nd, -1f, 2f);
        cmdEscape = clamp(loomLevel * 1.6f + 0.25f * nd, -1f, 3f);

        // ---- 行为状态机 ----
        boolean danger = rEscape > 9f || loomLevel > 0.80f;
        if (state != 3 && danger) {
            setState(3, 0.8f);
        } else if (state == 3) {
            if (stateT < -0.6f) setState(1, 0.5f);
        } else if (state == 4) {
            if (stateT < -0.2f) setState(0, 0.1f);
        } else if (state == 2) {
            Spot u = spotUnderHead();
            boolean still = u != null && u.amount > 0.02f && u.kind != 2;
            boolean full = u != null && ((u.kind == 0 && energy > 0.98f) || (u.kind == 1 && hydration > 0.99f));
            if (!still || full) { meals++; setState(1, 0.3f); }
        } else {
            idleT += 0.3f;
            Spot under = spotUnderHead();
            boolean onFood = under != null && under.amount > 0.02f && under.kind != 2;
            if (onFood && (cmdFeed > 0.12f || energy < 0.45f || (under.kind == 1 && hydration < 0.5f))) {
                setState(2, 0.3f);
            } else if (cmdWalk > (state == 1 ? 0.33f : 0.45f)) {   // 迟滞：行走时不易停
                state = 1; idleT = 0f;
                heading += cmdTurn * 2.9f * 0.024f;
            } else {
                state = 0;
                if (idleT > nextGroom) {   // 空闲久了理毛（果蝇的清洁行为）
                    idleT = 0f; nextGroom = 5f + rnd.nextFloat() * 12f;
                    setState(4, 1.2f + rnd.nextFloat() * 1.6f);
                }
            }
        }
        targetSpeed = state == 1 ? clamp(12f + 40f * cmdWalk, 0f, 58f) : 0f;
    }

    private Spot spotUnderHead() {
        float hx = x + (float) Math.cos(heading) * 8f;
        float hy = y + (float) Math.sin(heading) * 8f;
        for (Spot s : spots) {
            if (dist(s.x, s.y, hx, hy) < s.r && s.amount > 0.001f) return s;
        }
        return null;
    }

    // ================= 工具 =================
    static float dist(float x1, float y1, float x2, float y2) {
        float dx = x1 - x2, dy = y1 - y2;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    static float sq(float v) { return v * v; }

    public static float clamp(float v, float a, float b) { return v < a ? a : (v > b ? b : v); }
}
