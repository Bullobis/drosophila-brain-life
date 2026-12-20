package fly3d;

/**
 * 自主驾驶层：果蝇不再由玩家操纵。
 *
 * 这里的每个决策都只读真实神经元群的放电率（FlyWire FAFB v783 → LIF）：
 *   糖 GRN / 左右 ORN  → 趋化（找烂果）
 *   DNp01 巨纤维       → 起飞逃逸
 *   DNg                → 摄食驱动
 *   DNa                → 步行驱动
 * 唯一不是数据给的是"放电率 → 转向量/位移"这一步，见 NEURO.md 第 3 层。
 */
public final class Drive {

    public boolean stepBrain = true;   // 独立脑线程时置 false
    public float turn = 0f, fwd = 0f;
    public boolean hover = false;
    public String intent = "静息";

    private float hoverUntil = 0f, sweepClock = 0f, sweepSign = 1f, wanderSeed = 0f;
    private float odorL, odorR, odorS, loomIn;

    public void reset() {
        turn = fwd = 0f; hover = false; hoverUntil = 0f; wanderSeed = (float) Math.random() * 10f;
    }

    /** 每帧：先给感受器送输入，再推一步脑，再按放电率决定动作。 */
    public void update(Life life, fly3d.android.Neural n, float dt, float clock) {
        if (n == null || !n.online) { turn = 0f; fwd = 0f; hover = false; intent = "没有大脑"; return; }

        // ---------- 感觉输入（全部落到真实受体群） ----------
        float[] ob = life.odorBearing();
        float rel = ob[1], str = ob[0];
        odorS = str;
        odorL = str * M.clamp(0.55f - 0.5f * (float) Math.sin(rel) * 1.6f, 0f, 1f);
        odorR = str * M.clamp(0.55f + 0.5f * (float) Math.sin(rel) * 1.6f, 0f, 1f);

        float[] th = life.threatBearing();
        loomIn = th[0];
        n.sense(life.sugarHint(), 0f, odorL, odorR, life.lightHint(), loomIn,
                life.mechHint() + M.clamp(life.windSpeed / 12f, 0f, 0.6f),
                M.clamp(Math.abs(life.temp - 25f) / 8f, 0f, 1f));
        if (stepBrain) n.step((int) (dt * 1000f), 12000000L);

        float dn = n.escape(), dng = n.feed(), dna = n.walk();

        // ---------- 决策 ----------
        // 渴了也回湿的果肉：果蝇的水主要从果汁里来，糖 GRN 对它同样是"水源信号"
        // 幼虫永远在找吃的（它没有"吃饱了休息"这个状态）
        boolean hungry = life.energy < 0.86f || life.water < 0.62f || life.stage == Critter.LARVA;
        boolean onFood = life.nearFood(4f);
        boolean gravid = life.mated && life.stageBioH > 56f && life.eggsLaid < 3;
        boolean canFly = life.stage == Critter.ADULT && life.temp > 8f && life.windSpeed < 9f;

        // 1) 巨纤维放电 → 逃逸（只对 onset 响应，所以给一段悬停窗口）
        if (canFly && dn > 3.5f) {
            hoverUntil = clock + 1.1f;
            intent = String.format("巨纤维 %.1fHz 逃逸", dn);
        }
        hover = canFly && clock < hoverUntil;

        // 卵：壳里什么都做不了
        if (life.stage == Critter.EGG) { fwd = 0f; turn = 0f; intent = "卵壳里"; return; }

        // 幼虫：不吃饱就一直在果肉里钻食，不存在"吃饱了去巡游"这回事
        if (life.stage == Critter.LARVA && onFood) {
            fwd = 0f;
            turn = (float) Math.sin(clock * 1.7f) * 0.15f;   // 口钩在原地捣果肉
            intent = dng > 1f ? String.format("钻在果肉里取食 DNg %.1fHz", dng) : "钻在果肉里取食";
            return;
        }

        // 2) 逃逸时朝远离威胁的方向飞
        if (hover && th[0] > 0.05f) {
            float away = th[1] + (float) Math.PI;
            float d = norm(away - life.heading);
            turn = M.clamp(d * 1.4f, -1f, 1f);
            fwd = 1f;
            return;
        }

        // 3) 在果肉上：停下来舐吸（吃这件事由 Life 按 DNg 调制的效率执行）
        if (onFood && (hungry || gravid)) {
            fwd = 0f;
            turn = (float) Math.sin(clock * 2.3f) * 0.08f;   // 口器在果面上扫
            intent = dng > 1f ? String.format("取食 DNg %.1fHz", dng) : "取食";
            return;
        }

        // 4) 饿 / 要产卵：靠左右 ORN 的输入差趋化；正后方时用扫掠破对称
        if (hungry || gravid) {
            sweepClock += dt;
            if (sweepClock > 1.2f) { sweepClock = 0f; sweepSign = -sweepSign; }
            float diff = odorR - odorL;
            if (odorS > 0.25f) {
                // 气味强：目标在正前方时左右差为 0，那就是"直走"，不能当成没信号去扫掠
                turn = M.clamp(diff * (odorS > 0.55f ? 0.9f : 1.2f), -0.8f, 0.8f);
            } else {
                // 气味弱：左右扫掠搜索（幼虫真实的 klinokinesis）
                turn = sweepSign * 0.55f;
            }
            fwd = (dna > 0.05f || life.stage != Critter.ADULT) ? 1f : 0.75f;
            intent = String.format("趋化 ORN %.2f/%.2f", odorL, odorR);
            return;
        }

        // 5) 饱 + 夜里冷：歇着（真实果蝇低温不动）
        if (life.temp < 12f || (life.lightHint() < 0.3f && life.temp < 18f)) {
            turn = 0f; fwd = 0f; intent = "低温静伏"; return;
        }

        // 6) 其余时间：走动、梳翅、乱逛
        turn = (float) Math.sin(clock * 0.7f + wanderSeed) * 0.45f;
        fwd = 0.45f;
        intent = "巡游";
    }

    static float norm(float a) {
        while (a > Math.PI) a -= 2 * Math.PI;
        while (a < -Math.PI) a += 2 * Math.PI;
        return a;
    }
}
