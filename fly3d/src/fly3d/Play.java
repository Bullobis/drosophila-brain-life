package fly3d;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** 用与 GameView 完全相同的每帧流程跑一生，检查 NaN / 异常 / 帧率，并出图。 */
public class Play {
    public static void main(String[] a) throws Exception {
        int W = 480, H = 270;
        World w = new World();
        Life life = new Life(w);
        R r = new R(W, H);
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        int[] px = new int[W * H];
        float camMode = 0, ex = 0, ey = 0, ez = 0, lx = 0, ly = 0, lz = 0;
        boolean camInit = false;
        int frames = 0, shots = 0, nanFrames = 0;
        long t0 = System.currentTimeMillis();
        float dt = 1f / 30f;
        // 模拟玩家：朝食物走 + 偶尔起飞 + 定时转向
        for (int f = 0; f < 30 * 60 * 22; f++) {
            // 模拟人类玩家：成虫未交配朝配偶走，已交配朝最近的果实走
            float turn = (float) Math.sin(f * 0.0021) * 0.8f;
            float fwd = 1f;
            boolean fly = false;
            float tgtX = 0, tgtZ = 0;
            boolean hasTgt = false;
            if (life.stage == Critter.ADULT) {
                if (!life.mated) { tgtX = life.mateX; tgtZ = life.mateZ; hasTgt = true; fly = false; }
                else if (life.eggsLaid < 3) { tgtX = World.APPLE_X; tgtZ = World.APPLE_Z; hasTgt = true; fly = false; }
            }
            if (life.spiderDist() < 70f && life.stage == Critter.ADULT) {
                double away = Math.atan2(life.c.z - life.spiderZ(), life.c.x - life.spiderX());
                double d2 = away - life.c.heading;
                while (d2 > Math.PI) d2 -= 2 * Math.PI;
                while (d2 < -Math.PI) d2 += 2 * Math.PI;
                turn = (float) Math.max(-1, Math.min(1, d2 * 2.2));
                hasTgt = false;
            }
            if (hasTgt) {
                double want = Math.atan2(tgtZ - life.c.z, tgtX - life.c.x);
                double d = want - life.c.heading;
                while (d > Math.PI) d -= 2 * Math.PI;
                while (d < -Math.PI) d += 2 * Math.PI;
                turn = (float) Math.max(-1, Math.min(1, d * 2.2));
            }
            // 玩家反应：按住起飞键悬停，躲拍子和蜘蛛
            fly = life.swatPhase > 0f || life.spiderDist() < 42f;
            life.update(dt, turn, fwd, fly);
            life.c.tick(dt);
            frames++;
            float fx = life.c.x, fy = life.c.y, fz = life.c.z, hd = life.c.heading;
            if (Float.isNaN(fx) || Float.isNaN(fy) || Float.isNaN(hd)) { nanFrames++; if (nanFrames > 3) break; }
            float dist = life.flying ? 9f : 6.2f, height = life.flying ? 3.4f : 2.4f;
            if (life.stage == Critter.EGG) { dist = 2.0f; height = 1.3f; }
            else if (life.stage == Critter.LARVA) { dist = 7.0f; height = 4.2f; }
            else if (life.stage == Critter.PUPA) { dist = 7.4f; height = 4.4f; }
            float lx0 = fx + (float) Math.cos(hd) * 1.2f, ly0 = fy + 0.3f, lz0 = fz + (float) Math.sin(hd) * 1.2f;
            float tx = fx - (float) Math.cos(hd) * dist * 0.85f;
            float tz = fz - (float) Math.sin(hd) * dist * 0.85f;
            float ty = fy + height;
            float k = camInit ? Math.min(1f, dt * 6f) : 1f;
            ex += (tx - ex) * k; ey += (ty - ey) * k; ez += (tz - ez) * k;
            { float[] s2 = new float[4]; w.surface(ex, ez, s2); if (ey < s2[0] + 1.2f) ey = s2[0] + 1.2f; }
            lx += (lx0 - lx) * k; ly += (ly0 - ly) * k; lz += (lz0 - lz) * k;
            camInit = true;
            if (Float.isNaN(ex) || Float.isNaN(ey)) { nanFrames++; continue; }
            if (f % 30 == 0 || life.dead) {
                float[] view = M.lookAt(ex, ey, ez, lx, ly, lz, 0, 1, 0);
                float[] proj = M.persp(52f, (float) W / H, 0.08f, 5000f);
                float[] vp = M.mul(proj, view);
                float cd = (float) Math.sqrt((ex-lx)*(ex-lx)+(ey-ly)*(ey-ly)+(ez-lz)*(ez-lz));
                life.render(cd);
                r.begin(vp, ex, ey, ez);
                life.sc.render(r);
                r.finish();
                if (f % 300 == 0 || life.dead) {
                    for (int i = 0; i < px.length; i++) {
                        int c = r.pixels()[i];
                        img.setRGB(i % W, i / W, 0xFF000000 | c);
                    }
                    ImageIO.write(img, "png", new File("preview/play" + (shots++) + ".png"));
                }
            }
            if (life.dead) { System.out.println("死亡 @" + f + " 帧 " + life.deathCause); break; }
            if (f % 600 == 0) System.out.println(life.bioClock() + " " + life.stageName() + " 关卡" + life.level
                    + " 蛋" + life.eggsLaid + " pos=" + (int) fx + "," + (int) fz);
        }
        long ms = System.currentTimeMillis() - t0;
        System.out.println("frames=" + frames + " nan=" + nanFrames + " " + ms + "ms 均 " + (ms / Math.max(1, frames)) + "ms/帧");
    }
}
