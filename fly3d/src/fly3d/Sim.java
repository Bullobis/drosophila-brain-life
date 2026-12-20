package fly3d;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/** 时间推进的冒烟测试：跑完整一生，检查阶段切换与死亡原因，并抽帧出图。 */
public class Sim {
    public static void main(String[] a) throws Exception {
        World w = new World();
        Life life = new Life(w);
        float dt = 1f / 30f;
        int totalSec = a.length > 0 ? Integer.parseInt(a[0]) : 900;
        float turn = 0f, fwd = 1f;
        int lastStage = -1;
        long t0 = System.nanoTime();
        int frames = 0;
        for (int i = 0; i < totalSec * 30; i++) {
            // 简单“玩家”：随机转向，偶尔起飞
            // 简单觅食：饿了朝最近的果园/苹果走
            float tgx = World.APPLE_X, tgz = World.APPLE_Z;
            if (life.stage == Critter.ADULT) {
                if (!life.mated && life.mateActive) { tgx = life.mateX; tgz = life.mateZ; }
                else if (life.mated && life.eggsLaid < 3) { tgx = World.APPLE_X; tgz = World.APPLE_Z; }
                else if (life.water < 0.62f) { tgx = -160f; tgz = -90f; }
            }
            float dx = tgx - life.c.x, dz = tgz - life.c.z;
            float want = (float) Math.atan2(dz, dx);
            float d = (float) Math.hypot(dx, dz);
            if ((life.energy < 0.92f || life.water < 0.6f || (life.stage==Critter.ADULT && life.mateActive && !life.mated)) && d > 4f) {
                float diff = (float) Math.atan2(Math.sin(want - life.heading), Math.cos(want - life.heading));
                turn = M.clamp(diff, -1f, 1f);
                fwd = 1f;
            } else {
                turn = (M.hash(i / 47, 3, 7) - 0.5f) * 0.5f;
                fwd = 0.6f;
            }
            boolean fly = life.swatPhase > 0.25f || (life.stage == Critter.ADULT && life.flying && i % 240 < 90);
            life.update(dt, turn, fwd, fly);
            life.c.tick(dt);
            if (life.stage != lastStage) {
                System.out.println("t=" + i / 30 + "s 阶段=" + life.stageName() + " 生物钟=" + life.bioClock());
                lastStage = life.stage;
            }
            if (i % (30 * 20) == 0 && life.stage == Critter.ADULT) {
                System.out.printf("  t=%3ds e=%.2f w=%.2f 卵=%d 交配=%b pos=(%.0f,%.0f) 飞行=%b 食物=%b%n",
                        i / 30, life.energy, life.water, life.eggsLaid, life.mated, life.c.x, life.c.z, life.flying, life.nearFood(8f));
            }
            if (life.dead) { System.out.println("死亡于 " + life.deathCause + "  (t=" + i / 30 + "s)"); break; }
            frames++;
        }
        System.out.printf("模拟 %d 帧 / %.1f 秒真实, 生物钟=%s, 阶段=%s, 产卵=%d, 关卡=%d%n",
                frames, (System.nanoTime() - t0) / 1e9, life.bioClock(), life.stageName(), life.eggsLaid, life.level);
        // 抽一帧
        R r = new R(800, 450);
        life.render(200f);
        float[] view = M.lookAt(300, 240, 420, 0, 45, 20, 0, 1, 0);
        float[] vp = M.mul(M.persp(36f, 800f / 450f, 0.15f, 4000f), view);
        r.begin(vp, 300, 240, 420);
        life.sc.render(r);
        BufferedImage img = new BufferedImage(800, 450, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, 800, 450, r.pixels(), 0, 800);
        ImageIO.write(img, "png", new File("preview/life.png"));
        System.out.println("帧已输出 preview/life.png");
    }
}
