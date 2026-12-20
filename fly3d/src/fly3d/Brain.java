package fly3d;

import java.util.Arrays;

/**
 * 全脑 LIF 脉冲网络（Shiu et al. 2024 的 α-突触模型）的移动端实现。
 *
 * 神经元动力学（与 model.py 一致）：
 *   dv/dt = (v0 - v + g) / tau_m      g 为突触电流(以 mV 计)
 *   dg/dt = -g / tau_syn
 *   阈值 v_th，复位 v0 且 g=0，不应期 2.2 ms，突触延迟 1.8 ms
 *   每条突触权重 = 0.275 mV × 突触数（符号来自预测神经递质）
 * 时间步 dt 默认 1 ms（论文用 0.1 ms；1 ms 在保持 1.8 ms 延迟近似的前提下快 10 倍）。
 */
public final class Brain {

    public static final float W_POI_FACTOR = 250f;
    /** 测试用：强制线程数（0=自动）。 */
    public static int FORCE_THREADS = 0;   // 外部输入的等效突触数(model.py f_poi)

    public final Pack p;
    public final int n, e;
    public final float dt;

    final float v0, wsyn;
    final float[] thr;        // vth + adapt
    final float[] v, g, refc, tref, adapt;
    final float[] ws;         // 每条边的权重(mV)
    final int[] off, post;
    final float[] pos;

    // 延迟环（稀疏，按需扩容）
    private final int ndly;
    private final int[][] bufIdx;
    private final float[][] bufW;
    private final int[] bufN;
    private int head;
    /** 突触权重整体增益：用于补偿"≥5 突触"剪枝损失的总突触量。 */
    private float weightGain = 1f;
    /** 稳态抑制参数（工程近似，见关于页说明）。 */
    public float homeoTarget = 8000f;   // 目标全脑放电率(峰/s)
    public float homeoGain = 0.08f;     // 每超出目标 1000 峰/s 压低多少 mV
    private float rateEma = 0f, fI = 0f;
    private int lastNs = 0;
    public float homeoCurrent() { return rateEma; }

    public void setWeightGain(float g) {
        weightGain = g;
        for (int i = 0; i < e; i++) ws[i] = p.wsynCnt[i] * wsyn * g;
    }

    public float weightGain() { return weightGain; }

    private int[] spikeList;
    int nSpike;

    // 外部驱动通道（左右嗅觉分开，以便用气味梯度产生转向）
    public static final int DRIVE_GROUPS = 11;
    public static final int D_SUGAR = 0, D_BITTER = 1, D_SALT = 2, D_ORN_L = 3, D_ORN_R = 4,
            D_PHOTO = 5, D_LOOM = 6, D_MECH = 7, D_HYGRO = 8, D_THERMO = 9, D_GRN_OTHER = 10;
    private static final int[] DRIVE_G = {
            Pack.G_SUGAR, Pack.G_BITTER, Pack.G_SALT, Pack.G_ORN, Pack.G_ORN, Pack.G_PHOTO,
            Pack.G_LOOM, Pack.G_MECH, Pack.G_HYGRO, Pack.G_THERMO, Pack.G_GRN_OTHER};
    private static final int[] DRIVE_SIDE = {-1, -1, -1, 0, 1, -1, -1, -1, -1, -1, -1};
    private final int[][] driveIdx = new int[DRIVE_GROUPS][];
    private final float[] driveRate = new float[DRIVE_GROUPS];
    private int[] noiseIdx;
    private float noiseRate = 0f;

    // 统计
    public final int[] groupSize = new int[Pack.NGROUPS];
    public final int[] sizeL = new int[Pack.NGROUPS];
    public final int[] sizeR = new int[Pack.NGROUPS];
    public final int[] winCount = new int[Pack.NGROUPS];
    public final int[] winL = new int[Pack.NGROUPS];
    public final int[] winR = new int[Pack.NGROUPS];
    public final long[] totCount = new long[Pack.NGROUPS];
    private final byte[] fired;
    public final int[] winNeuron;
    public final long[] totNeuron;
    public int winActive, totSpikes, winSpikes;
    public float simMs;
    private int windowMs = 60;
    private int winT;

    private int rngState = 0x9E3779B9;

    // ---- 多线程膜电位积分 ----
    private final int nThreads;
    private final java.util.concurrent.CyclicBarrier barrier;
    private final int[] partFrom, partTo;
    private final int[][] partSpikes;
    private final int[] partN;
    private final int[] partActive;
    private volatile float fA, fGdec, fAdec, fD;
    private int[] spikeListReal;
    private volatile boolean alive = true;
    private final Thread[] workers;

    public Brain(Pack pack, float dtMs) {
        this.p = pack; this.n = pack.n; this.e = pack.e; this.dt = dtMs;
        this.v0 = pack.v0; this.wsyn = pack.wsyn;

        thr = new float[n]; v = new float[n]; g = new float[n];
        refc = new float[n]; tref = new float[n]; adapt = new float[n];
        for (int i = 0; i < n; i++) { thr[i] = pack.vth; v[i] = v0; tref[i] = pack.tref; }

        off = pack.offsets; post = pack.post; pos = pack.pos;
        ws = new float[e];
        for (int i = 0; i < e; i++) ws[i] = pack.wsynCnt[i] * wsyn;
        ndly = Math.max(1, Math.round(pack.tdelay / dtMs));
        bufIdx = new int[ndly][]; bufW = new float[ndly][]; bufN = new int[ndly];
        for (int i = 0; i < ndly; i++) { bufIdx[i] = new int[1 << 15]; bufW[i] = new float[1 << 15]; }
        spikeList = new int[1 << 14];
        fired = new byte[n];
        winNeuron = new int[n];
        totNeuron = new long[n];

        int cores = Runtime.getRuntime().availableProcessors();
        int want = FORCE_THREADS > 0 ? FORCE_THREADS : (n > 40000 ? Math.min(3, Math.max(1, cores)) : 1);
        nThreads = want;
        barrier = want > 1 ? new java.util.concurrent.CyclicBarrier(want) : null;
        partFrom = new int[want];
        partTo = new int[want];
        partN = new int[want];
        partActive = new int[want];
        partSpikes = new int[want][];
        int chunk = n / want;
        for (int i = 0; i < want; i++) {
            partFrom[i] = i * chunk;
            partTo[i] = (i == want - 1) ? n : (i + 1) * chunk;
            partSpikes[i] = new int[1 << 13];
        }
        workers = new Thread[Math.max(0, want - 1)];
        for (int i = 1; i < want; i++) {
            final int id = i;
            workers[i - 1] = new Thread(new Runnable() {
                public void run() { workerLoop(id); }
            }, "lif-w" + i);
            workers[i - 1].setDaemon(true);
            workers[i - 1].setPriority(Thread.NORM_PRIORITY + 1);
            workers[i - 1].start();
        }

        for (int i = 0; i < n; i++) groupSize[pack.group[i] & 0xFFFF]++;        for (int i = 0; i < n; i++) {
            int gi = pack.group[i] & 0xFFFF;
            if (pack.side[i] == 0) sizeL[gi]++;
            else if (pack.side[i] == 1) sizeR[gi]++;
        }
        buildDrive();
    }

    private void buildDrive() {
        int[] caps = {512, 256, 256, 256, 256, 256, 512, 256, 128, 128, 128};
        for (int k = 0; k < DRIVE_GROUPS; k++) {
            int gi = DRIVE_G[k];
            int wantSide = DRIVE_SIDE[k];
            // 先收集符合 (group, side) 的神经元
            int cnt = 0;
            for (int i = 0; i < n; i++)
                if ((p.group[i] & 0xFFFF) == gi && (wantSide < 0 || p.side[i] == wantSide)) cnt++;
            if (cnt == 0) { driveIdx[k] = new int[0]; continue; }
            int cap = Math.min(cnt, caps[k]);
            int[] all = new int[cnt];
            int c = 0;
            for (int i = 0; i < n; i++)
                if ((p.group[i] & 0xFFFF) == gi && (wantSide < 0 || p.side[i] == wantSide)) all[c++] = i;
            int[] sel = new int[cap];
            for (int j = 0; j < cap; j++) sel[j] = all[(int) ((long) j * cnt / cap)];
            driveIdx[k] = sel;
        }
        // 自发活动：中央脑/视叶里随机一批神经元，微弱强直泊松
        int want = Math.min(600, Math.max(120, n / 300));
        noiseIdx = new int[want];
        int picked = 0; int i = 0;
        while (picked < want && i < n) {
            int gi = p.group[i] & 0xFFFF;
            if (gi == Pack.G_CENTRAL || gi == Pack.G_OPTIC || gi == Pack.G_ASCENDING) noiseIdx[picked++] = i;
            i += 7;
        }
        if (picked < want) noiseIdx = Arrays.copyOf(noiseIdx, picked);
    }

    /** 按"该通道每秒总输入锋电位"设置驱动（ength 归一化到组成员的平均放电率）。 */
    public void setDriveTotal(int k, float spikesPerSec) {
        if (k < 0 || k >= DRIVE_GROUPS) return;
        int c = Math.max(1, driveIdx[k].length);
        driveRate[k] = Math.max(0f, spikesPerSec) / c;
    }

    public void setDrive(int k, float rateHz) { if (k >= 0 && k < DRIVE_GROUPS) driveRate[k] = rateHz; }
    public float getDrive(int k) { return k >= 0 && k < DRIVE_GROUPS ? driveRate[k] : 0f; }
    public void setNoiseRate(float hz) { noiseRate = hz; }
    public int[] driveNeurons(int k) { return driveIdx[k]; }
    public void setWindowMs(int ms) { windowMs = Math.max(10, ms); }

    private float rnd() {
        int x = rngState;
        x ^= x << 13; x ^= x >>> 17; x ^= x << 5;
        rngState = x;
        return (x >>> 8) * 0x1p-24f;
    }

    /** 推进 1 个时间步（dt 毫秒）。 */
    public int step() {
        float d = dt;
        // 1) 应用到达的突触电流
        float[] bi = null; float[] bw = null; int bn = 0;
        int[] ii = bufIdx[head]; float[] ww = bufW[head]; bn = bufN[head];
        for (int k = 0; k < bn; k++) g[ii[k]] += ww[k];
        bufN[head] = 0;

        // 2) 外部驱动（泊松，直接抬升膜电位，与 model.py 的 target_var='v' 一致）
        float wpoi = wsyn * W_POI_FACTOR;
        for (int k = 0; k < DRIVE_GROUPS; k++) {
            float r = driveRate[k];
            if (r <= 0f) continue;
            float prob = r * d * 0.001f;
            int[] idx = driveIdx[k];
            if (prob >= 1f) { for (int j = 0; j < idx.length; j++) v[idx[j]] += wpoi; continue; }
            for (int j = 0; j < idx.length; j++) if (rnd() < prob) v[idx[j]] += wpoi;
        }
        if (noiseRate > 0f) {
            float prob = noiseRate * d * 0.001f;
            for (int j = 0; j < noiseIdx.length; j++) if (rnd() < prob) v[noiseIdx[j]] += wpoi;
        }

        // 3) 膜电位积分 + 阈值判定（可按核并行，各段互不重叠）
        fA = d / p.tm;
        fGdec = d / p.tsyn;
        fAdec = d / 120f;              // 自适应电流时间常数 120 ms
        fD = d;
        // 全局稳态抑制：真实脑有强反馈抑制；官方模型只跑 2s 所以没有。
        // 令总放电率稳定在 target 附近，避免在多模态同时输入时进入自激。
        rateEma += (lastNs * 1000f - rateEma) / 1500f;
        fI = homeoGain * Math.max(0f, rateEma - homeoTarget) / 1000f;
        int ns;
        if (nThreads > 1) {
            try {
                barrier.await();
                stepRange(0);
                barrier.await();
            } catch (Exception e) {
                stepRange(0);
                for (int i = 1; i < nThreads; i++) stepRange(i);
            }
        } else {
            stepRange(0);
        }
        int total = 0;
        for (int i = 0; i < nThreads; i++) total += partN[i];
        lastNs = total;
        int[] sl = spikeList;
        if (total > sl.length) { sl = java.util.Arrays.copyOf(sl, Math.max(total * 2, 1 << 14)); spikeList = sl; }
        ns = 0;
        for (int i = 0; i < nThreads; i++) {
            int m = partN[i];
            if (m > 0) System.arraycopy(partSpikes[i], 0, sl, ns, m);
            ns += m;
        }
        spikeListReal = sl;
        winActive += partActive[0];
        for (int i = 1; i < nThreads; i++) winActive += partActive[i];
        nSpike = ns;
        sl = spikeListReal;
        winSpikes += ns;
        totSpikes += ns;

        // 4) 事件驱动地派发到延迟环
        int[] oi = bufIdx[head]; float[] ow = bufW[head];
        int on = bufN[head];
        if (oi.length - on < ns * 4) {
            int cap = Math.max(oi.length * 2, on + ns * 4);
            bufIdx[head] = oi = java.util.Arrays.copyOf(oi, cap);
            bufW[head] = ow = java.util.Arrays.copyOf(ow, cap);
        }
        for (int s = 0; s < ns; s++) {
            int i = sl[s];
            int gi = p.group[i] & 0xFFFF;
            winCount[gi]++; totCount[gi]++;
            winNeuron[i]++; totNeuron[i]++;
            if (p.side[i] == 0) winL[gi]++; else if (p.side[i] == 1) winR[gi]++;
            int from = off[i], to = off[i + 1];
            for (int k = from; k < to; k++) {
                if (on >= oi.length) {
                    int cap = oi.length * 2;
                    bufIdx[head] = oi = java.util.Arrays.copyOf(oi, cap);
                    bufW[head] = ow = java.util.Arrays.copyOf(ow, cap);
                }
                oi[on] = post[k]; ow[on] = ws[k]; on++;
            }
        }
        bufN[head] = on;
        head = (head + 1) % ndly;
        simMs += d;
        winT += (int) d;
        return ns;
    }

    /** 单段膜电位积分（供并行调用）。 */
    public static long DBG_CALLS;

    private void stepRange(int part) {
        DBG_CALLS++;
        final int from = partFrom[part], to = partTo[part];
        final float a = fA, gdec = fGdec, adec = fAdec, d = fD, inh = fI;
        final float vth = p.vth, tr = p.tref;
        int[] sl = partSpikes[part];
        final float[] vv = v, gg = g, rr = refc, aa = adapt;
        final byte[] ff = fired;
        int ns = 0, act = 0;
        for (int i = from; i < to; i++) {
            float rf = rr[i];
            if (rf > 0f) { rr[i] = rf - d; continue; }
            float vi = vv[i] + a * (v0 - vv[i] + gg[i]) - inh;
            gg[i] -= gdec * gg[i];
            float ad = aa[i] - adec * aa[i];
            aa[i] = ad;
            vv[i] = vi;
            if (vi > vth + ad) {
                vv[i] = v0; gg[i] = 0f; rr[i] = tr; aa[i] = ad + 0.6f;
                if (ns >= sl.length) sl = partSpikes[part] = java.util.Arrays.copyOf(sl, sl.length * 2);
                sl[ns++] = i;
                if (ff[i] == 0) { ff[i] = 1; act++; }
            }
        }
        partN[part] = ns;
        partActive[part] = act;
    }

    private void workerLoop(int id) {
        while (alive) {
            try {
                barrier.await();
                stepRange(id);
                barrier.await();
            } catch (InterruptedException e) {
                return;
            } catch (java.util.concurrent.BrokenBarrierException e) {
                return;
            }
        }
    }

    /** 滑窗内的放电率（Hz，按该组神经元数量归一）。 */
    public float rate(int group) {
        int sz = groupSize[group];
        if (sz == 0) return 0f;
        return winCount[group] * 1000f / (windowMs * sz);
    }

    public float rateSide(int group, int side) {
        int sz = side == 0 ? sizeL[group] : sizeR[group];
        if (sz == 0) return 0f;
        int c = side == 0 ? winL[group] : winR[group];
        return c * 1000f / (windowMs * sz);
    }

    /** 每个群最近若干个窗口的平滑放电率（每窗口更新一次，避免在窗口边界读到 0）。 */
    public final float[] grpEma = new float[Pack.NGROUPS];

    public float rateSmooth(int g) { return grpEma[g]; }

    public void rollWindow() {
        if (winT < windowMs) return;
        for (int g = 0; g < Pack.NGROUPS; g++) {
            float sz = Math.max(1, groupSize[g]);
            float r = winCount[g] * 1000f / (windowMs * sz);
            grpEma[g] += (r - grpEma[g]) * 0.35f;
        }
        Arrays.fill(winCount, 0);
        Arrays.fill(winL, 0);
        Arrays.fill(winR, 0);
        Arrays.fill(winNeuron, 0);
        Arrays.fill(fired, (byte) 0);
        winActive = 0; winSpikes = 0; winT = 0;
    }

    public float[] voltage() { return v; }
    /** 最近一个统计窗口内是否发放（供脑图高亮）。 */
    public byte[] firedFlags() { return fired; }
    public float[] positions() { return pos; }
    public int[] offsets() { return off; }
    public int[] posts() { return post; }
    public int edgesOut(int i) { return off[i + 1] - off[i]; }
}
