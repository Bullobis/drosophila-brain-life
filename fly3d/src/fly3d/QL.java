package fly3d;

import java.io.File;

/** 无人干预的全生命周期联调：果蝇只靠自己的脑活。 */
public class QL {
    public static void main(String[] a) throws Exception {
        float speed = a.length > 0 ? Float.parseFloat(a[0]) : 1f;
        float tempT = a.length > 1 ? Float.parseFloat(a[1]) : 22f;
        World w = new World();
        Life life = new Life(w);
        life.reset();
        life.tempTarget = tempT;
        if (a.length > 2 && a[2].equals("adult")) {   // 只测成虫觅食存活
            life.reset();
            life.stage = Critter.ADULT; life.c.stage = Critter.ADULT;
            life.level = 3; life.energy = 0.5f; life.water = 0.5f;
        }
        fly3d.android.Neural n = new fly3d.android.Neural();
        n.load(new File("flybrain.bin"));
        Drive dr = new Drive();
        System.out.println(n.status + "  speed=" + speed + "  室温=" + tempT + "℃");
        float dt = 1f / 30f, clock = 0f;
        int frames = 0, escapes = 0; String lastStage = "";
        for (long f = 0; f < 30L * 4000; f++) {
            dr.update(life, n, dt, clock);
            if (dr.intent.startsWith("巨纤维")) escapes++;
            life.update(dt * speed, dr.turn, dr.fwd, dr.hover);
            clock += dt;
            if (!life.stageName().equals(lastStage)) {
                lastStage = life.stageName();
                System.out.printf("%7.1fh %-10s E=%.2f W=%.2f T=%.1f°C level=%d 产卵=%d%n",
                        life.bioHours, lastStage, life.energy, life.water, life.temp, life.level, life.eggsLaid);
            }
            if (Float.isNaN(life.c.x) || Float.isNaN(life.energy)) { System.out.println("NaN!"); return; }
            frames++;
            if (frames % 90 == 0)
                System.out.printf("   t=%6.1fh %-8s E=%.2f W=%.2f x=%.0f z=%.0f near=%b %s%n",
                        life.bioHours, life.stageName(), life.energy, life.water, life.c.x, life.c.z,
                        life.nearFood(4f), dr.intent);
            if (life.dead) break;
        }
        System.out.printf("帧=%d 关卡=%d/5 产卵=%d 逃逸=%d 结局=%s 脑步=%d%n",
                frames, life.level, life.eggsLaid, escapes, life.dead ? life.deathCause : life.stageName(), n.steps());
    }
}
