package fly3d;

import java.io.File;

/** 与 GameView.update 等价的 JVM 联调：真实大脑驱动行为，检查反射链与不崩。 */
public class BrainPlay {

    public static void main(String[] a) throws Exception {
        World w = new World();
        Life life = new Life(w);
        fly3d.android.Neural n = new fly3d.android.Neural();
        if (!n.load(new File(a.length > 0 ? a[0] : "flybrain.bin"))) {
            System.out.println("载入失败 " + n.status); return;
        }
        System.out.println(n.status);
        // 直接跳到成虫，省时间（阶段推进本身在 Sim/Play 里已验证）
        life.stage = Critter.ADULT;
        life.c.x = World.APPLE_X; life.c.z = World.APPLE_Z;
        w.surface(life.c.x, life.c.z, new float[4]);
        float dt = 1f / 30f;
        int escapeN = 0;
        long lastEscapeLog = 0;
        boolean tookOff = false;
        for (int f = 0; f < 30 * 40; f++) {
            // ---- 与 GameView.update 相同的逻辑 ----
            float[] ob = life.odorBearing();
            float rel = ob[1], str = ob[0];
            float odorL = str * M.clamp(0.55f - 0.5f * (float) Math.sin(rel) * 1.6f, 0f, 1f);
            float odorR = str * M.clamp(0.55f + 0.5f * (float) Math.sin(rel) * 1.6f, 0f, 1f);
            boolean fly = false;
            if (f > 60) {                        // 给网络 2 秒进入稳态
                n.sense(life.sugarHint(), 0f, odorL, odorR, life.lightHint(),
                        life.loomHint(), life.mechHint(), 0f);
                n.step(33, 12000000L);
                if (n.escape() > 3.5f && !life.flying && System.currentTimeMillis() - lastEscapeLog > 1600) {
                    fly = true; tookOff = true; escapeN++; lastEscapeLog = System.currentTimeMillis();
                    System.out.printf("  t=%.1fs DNp01=%.2fHz → 起飞%n", f * dt, n.escape());
                }
                // ----
                life.brainFeedBoost = 1f + M.clamp(n.motor() / 12f, 0f, 1.5f);
            }
            life.update(dt, 0f, 1f, fly);
            life.c.tick(dt);
            if (f == 30 * 8) {                   // 第 8 秒：让人挥拍子（触发逼近输入）
                life.swatPhase = 1.6f; life.swatX = life.c.x; life.swatZ = life.c.z; life.swatY = life.c.y + 40f;
                System.out.println("  [事件] 苍蝇拍挥下");
            }
            if (f % 300 == 0)
                System.out.printf("t=%4.1fs %s E=%.2f W=%.2f DNp01=%.2f DNg=%.2f MN=%.2f SUGAR=%.1f 飞=%b 蛋=%d%n",
                        f * dt, life.stageName(), life.energy, life.water, n.escape(), n.feed(), n.motor(), n.sugar(), life.flying, life.eggsLaid);
            if (life.dead) { System.out.println("死亡：" + life.deathCause); break; }
        }
        System.out.println("逃逸反射触发次数=" + escapeN + "  最终：" + (life.dead ? life.deathCause : life.stageName()));
    }
}
