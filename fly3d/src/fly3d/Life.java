package fly3d;

import java.util.ArrayList;

/**
 * 一生：卵 → 幼虫（三龄）→ 蛹 → 成虫 → 死亡。
 * 生物钟：1 真实秒 = 1 生物小时（3600 倍），所以一整套命约 20 分钟走完。
 */
public final class Life {

    public static final float SEC_PER_BIO_HOUR = 3600f;

    public final World w;
    public final Critter c = new Critter();
    public Scene sc = new Scene();

    public int stage = Critter.EGG;
    public float stageBioH = 0f;      // 该阶段已过的生物小时
    public float bioHours = 0f;       // 出生以来的生物小时
    public float energy = 0.85f, water = 0.85f, temp = 22f;
    // ===== 玩家（环境之手）可以调的东西 =====
    public float tempTarget = 22f;     // 室温 ℃
    public float humidity = 60f;       // 相对湿度 %
    public float windSpeed = 0f;       // mm/s
    public float windDir = 0f;         // 弧度
    public final ArrayList<float[]> extraFood = new ArrayList<>();   // {x,z,r}
    public final ArrayList<float[]> obstacles = new ArrayList<>();   // {x,z,r}
    public final ArrayList<float[]> hunters = new ArrayList<>();     // {x,z,phase}
    public float devHours = 0f;
    int lastCompeteHour = -1;        // 按温度加权的发育小时数
    public float health = 1f;
    /** 由脑内运动神经元放电率调制进食效率（1.0 = 无脑基线，最高 2.5）。 */
    public float brainFeedBoost = 1f;
    public boolean mated = false, dead = false;
    public String deathCause = "";
    public int eggsLaid = 0;
    public int meals = 0;

    // 运动
    public float heading = 0f;
    public float speed = 0f;
    public boolean flying = false;
    public float flyY = 0f;
    private float tgtX, tgtZ;

    // 事件
    public final ArrayList<String> log = new ArrayList<>();
    public float shake = 0f;          // 屏幕震动
    public float flash = 0f;          // 闪光（闪电/被拍）
    public int level = 0;             // 关卡进度（0..4）

    // 危险物
    public float spiderX = -150, spiderZ = 150, spiderPhase = 0f;
    static final float SPIDER_HOME_X = -150f, SPIDER_HOME_Z = 150f;
    public float ladyX = 180, ladyZ = -40, ladyPhase = 0f;
    public float mateX = 0, mateZ = 0, matePhase = 0f;
    boolean courted = false;
    public boolean mateActive = false;
    public float swatTimer = -1f, swatX, swatY, swatZ, swatPhase = 0f;
    boolean swatWarned = false;
    public float cleanTimer = -1f;
    public float otherLarvaPhase = 0f;

    public float[] surf = new float[4];
    private float logCooldown = 0f;

    public Life(World w) {
        this.w = w;
        reset();
    }

    public void reset() {
        stage = Critter.EGG;
        c.stage = Critter.EGG;
        c.x = -8f; c.z = -18f;
        w.surface(c.x, c.z, surf);
        c.y = surf[0];
        c.heading = 0.4f;
        bioHours = 0f; stageBioH = 0f;
        energy = 0.85f; water = 0.85f; health = 1f; temp = 25f;
        courted = false; mated = false; dead = false; deathCause = ""; eggsLaid = 0; meals = 0;
        level = 0; flying = false; speed = 0f; devHours = 0f;
        log.clear();
        addLog("妈妈把你产在一颗裂开的苹果上");
        spiderX = -170; spiderZ = 170; ladyX = 200; ladyZ = -60;
        mateActive = false; swatTimer = -1f; cleanTimer = -1f; swatWarned = false;
    }

    public void addLog(String s) {
        log.add(s);
        if (log.size() > 40) log.remove(0);
    }

    // ================= 主循环 =================
    public void update(float dtReal, float turnInput, float forwardInput, boolean flyPressed) {
        if (dead) return;
        float dtBioH = dtReal * (SEC_PER_BIO_HOUR / 3600f);   // = dtReal 生物小时
        bioHours += dtBioH;

        // 室温由玩家设定，昼夜再叠 ±2.5℃；房间温度不会一秒变，所以慢慢逼近
        float hourOfDay = (bioHours % 24f);
        float dayFactor = 0.5f - 0.5f * (float) Math.cos((hourOfDay - 4f) / 24f * 6.2832f);
        float ambient = tempTarget + (dayFactor - 0.5f) * 5f;
        temp += (ambient - temp) * Math.min(1f, dtReal * 0.35f);

        // 发育速率：Q10 = 2，每升 10℃ 快一倍（果蝇真实发育速率曲线的一阶近似）
        float q10 = (float) Math.pow(2.0, (temp - 25f) / 10.0);
        stageBioH += dtBioH * q10;
        devHours += dtBioH * q10;

        // 代谢：卵和蛹在壳里，靠自身储备，几乎不耗，也不会"饿死"
        boolean dormant = stage == Critter.EGG || stage == Critter.PUPA;
        float met = dtBioH * (dormant ? 1f / 1200f : stage == Critter.ADULT ? 1f / 240f : 1f / 150f);
        energy = M.clamp(energy - met, 0f, 1f);
        float dry = 1f + (60f - humidity) / 60f * 0.9f;   // 干燥的厨房脱水更快
        water = M.clamp(water - met * 1.15f * dry, 0f, 1f);
        if (!dormant && energy <= 0f) { die("饿死了"); return; }
        if (!dormant && water <= 0f) { die("脱水死了"); return; }
        if (temp > 33f) health -= (temp - 33f) * dtBioH * 0.01f;
        if (health <= 0f) { die(energy <= 0.01f ? "饿死了" : "脱水死了"); return; }

        switch (stage) {
            case Critter.EGG: updateEgg(dtReal, dtBioH); break;
            case Critter.LARVA: updateLarva(dtReal, dtBioH, turnInput, forwardInput); break;
            case Critter.PUPA: updatePupa(dtReal, dtBioH); break;
            case Critter.ADULT: updateAdult(dtReal, dtBioH, turnInput, forwardInput, flyPressed); break;
        }
        if (!dead) applyEnvironment(dtReal);
    }

    /** 风、障碍物、玩家放进来的猎手——都是"世界"对你做的事，不经过你的意志。 */
    private void applyEnvironment(float dt) {
        if (windSpeed > 0.01f) {
            float w = windSpeed * dt * (flying ? 1.6f : 0.7f);
            c.x += (float) Math.cos(windDir) * w;
            c.z += (float) Math.sin(windDir) * w;
            keepInWorld();
        }
        for (float[] o : obstacles) {
            float d = dist2(c.x, c.z, o[0], o[1]);
            if (d < o[2] && d > 1e-3f && !flying) {          // 被挡住就贴着边
                c.x = o[0] + (c.x - o[0]) / d * o[2];
                c.z = o[1] + (c.z - o[1]) / d * o[2];
            }
        }
        for (int i = 0; i < hunters.size(); i++) {
            float[] h = hunters.get(i);
            boolean lady = h.length > 3 && h[3] > 0.5f;
            h[2] += dt * 0.8f;
            float d = dist2(c.x, c.z, h[0], h[1]);
            if (d < 120f && d > 0.001f) {
                float sp = (lady ? 8f : 30f) * dt;
                h[0] += (c.x - h[0]) / d * sp;
                h[1] += (c.z - h[1]) / d * sp;
            }
            if (d < (lady ? 5f : 8f) && !flying) {
                die(lady ? "被瓢虫吃掉了" : "被蜘蛛抓住，命运终结");
                return;
            }
        }
    }

    // ---------------- 卵 ----------------
    private void updateEgg(float dt, float dtBioH) {
        c.act = 0;
        if (stageBioH > 22f) {
            stage = Critter.LARVA;
            stageBioH = 0f;
            c.stage = Critter.LARVA;
            c.size = 0.35f;
            level = 1;
            addLog("22 小时后，你咬破卵壳钻了出来");
        }
    }

    // ---------------- 幼虫 ----------------
    private void updateLarva(float dt, float dtBioH, float turn, float fwd) {
        // 三龄：1 龄 1 天，2 龄 1 天，3 龄 2.5 天
        float instar = stageBioH < 24f ? 1 : stageBioH < 48f ? 2 : 3;
        c.size = 0.35f + (instar - 1) * 0.33f + (stageBioH % 24f) / 24f * 0.18f;
        c.act = (fwd > 0.1f) ? 1 : 0;

        heading += turn * dt * 2.2f;
        float sp = (fwd > 0.1f ? 0.75f : 0.12f) * (0.6f + 0.4f * c.size);
        c.x += (float) Math.cos(heading) * sp * dt;
        c.z += (float) Math.sin(heading) * sp * dt;
        keepInWorld();
        w.surface(c.x, c.z, surf);
        c.y = surf[0] + 0.4f * c.size;
        c.normal[0] = surf[1]; c.normal[1] = surf[2]; c.normal[2] = surf[3];
        c.heading = heading;

        // 吃果肉：在苹果/香蕉上就能吃
        boolean onFood = nearFood(6f);
        if (onFood) {
            energy = M.clamp(energy + dtBioH * 0.85f, 0f, 1f);
            water = M.clamp(water + dtBioH * 0.35f, 0f, 1f);
            c.act = 2;
            if (M.hash((int) (bioHours * 7f), 3, 5) > 0.7f) health = M.clamp(health + 0.0005f, 0f, 1f);
        }

        // 竞争者：同果上的其他幼虫越吃越多，食物变少
        otherLarvaPhase += dt * 0.4f;
        int hh = (int) bioHours;
        if (hh != lastCompeteHour && hh > 30 && M.hash(hh, 11, 3) > 0.985f) {
            lastCompeteHour = hh;
            addLog("另一条幼虫把你这块果肉吃掉了大半");
            energy -= 0.06f;
        }

        // 危险：瓢虫在附近巡游
        ladyPhase += dt * 0.7f;
        ladyX = 150f + (float) Math.sin(ladyPhase * 0.9f) * 90f;
        ladyZ = -30f + (float) Math.cos(ladyPhase * 0.6f) * 80f;
        if (dist2(c.x, c.z, ladyX, ladyZ) < 36f && fwd < 0.1f) {
            die("被瓢虫吃掉了");
            return;
        }

        if (stageBioH > 108f) {   // 4.5 天
            stage = Critter.PUPA;
            stageBioH = 0f;
            c.stage = Critter.PUPA;
            level = 2;
            addLog("三龄幼虫爬出果肉，身体缩短硬化，成了蛹");
            // 找一个相对干燥的地方化蛹
            c.x = 30f; c.z = 40f;
            w.surface(c.x, c.z, surf);
            c.y = surf[0];
        }
    }

    // ---------------- 蛹 ----------------
    private void updatePupa(float dt, float dtBioH) {
        c.act = 0;
        if (stageBioH > 96f) {   // 4 天
            stage = Critter.ADULT;
            stageBioH = 0f;
            c.stage = Critter.ADULT;
            level = 3;
            energy = 0.7f; water = 0.75f;
            addLog("蛹壳裂开，你爬出来，翅膀还是皱的");
            mateActive = false;
            swatTimer = -1f;          // 拍子归玩家，不再自动挥
        }
    }

    // ---------------- 成虫 ----------------
    private void updateAdult(float dt, float dtBioH, float turn, float fwd, boolean flyPressed) {
        if (flyPressed && !flying && temp > 8f) {
            flying = true;
            flyY = c.y + 4f;
            addLog("你振翅起飞");
        }

        heading += turn * dt * (flying ? 3.4f : 2.6f);
        float sp = flying ? 26f : (fwd > 0.1f ? 9f : 1.2f);
        if (flying) sp = 30f;
        float dx = (float) Math.cos(heading) * sp * dt;
        float dz = (float) Math.sin(heading) * sp * dt;
        c.x += dx; c.z += dz;
        keepInWorld();

        w.surface(c.x, c.z, surf);
        if (flying) {
            if (flyPressed) {
                float want = surf[0] + 20f + 6f * (float) Math.sin(bioHours * 3f);
                flyY += (want - flyY) * Math.min(1f, dt * 3f);
                c.y = flyY;
            } else {
                // 收翅下降
                c.y += (surf[0] + 0.3f - c.y) * Math.min(1f, dt * 2.2f);
                if (c.y - surf[0] < 1.0f) { flying = false; c.y = surf[0]; }
            }
            c.wing = 1f;
        } else {
            c.y += (surf[0] - c.y) * Math.min(1f, dt * 8f);
            c.wing += ((fwd > 0.1f ? 0.18f : 0.05f) - c.wing) * Math.min(1f, dt * 5f);
        }
        c.normal[0] = surf[1]; c.normal[1] = surf[2]; c.normal[2] = surf[3];
        c.heading = heading;
        c.act = flying ? 5 : (fwd > 0.1f ? 1 : (nearFood(4f) ? 2 : 0));
        if (c.act == 5) c.wing = 1f;

        // 舐吸取食
        if (!flying && nearFood(4f)) {
            energy = M.clamp(energy + dtBioH * 0.55f * brainFeedBoost, 0f, 1f);
            water = M.clamp(water + dtBioH * 0.30f, 0f, 1f);
            if (meals == 0) addLog("你找到发酵的果肉，把口器伸进去舔汁液");
            meals++;
        }
        // 喝水
        if (!flying && dist2(c.x, c.z, -160f, -90f) < 22f) {
            water = M.clamp(water + dtBioH * 0.55f, 0f, 1f);
            if (water < 0.99f && M.hash((int) bioHours, 2, 8) > 0.9f) addLog("你在水滩边吸水");
        }

        // 醋罐陷阱：饿的时候被发酵味吸引
        float jd = dist2(c.x, c.z, w.jarPos[0], w.jarPos[2]);
        if (jd < 40f && energy < 0.55f) {
            addLog("醋味太诱人，你朝罐口飞去——碗里还加了洗洁精");
            die("掉进醋碗里，翅膀被洗洁精糊住，淹死了");
            return;
        }

        // 配偶：在羽化点附近自己活动
        if (!mated) {
            if (!mateActive) {
                mateActive = true;
                mateX = c.x + 55f; mateZ = c.z + 30f;
            }
            matePhase += dt * 0.9f;
            mateX += (float) Math.cos(matePhase * 1.3f) * 5f * dt;
            mateZ += (float) Math.sin(matePhase * 0.8f) * 5f * dt;
            mateX = M.clamp(mateX, -300f, 300f);
            mateZ = M.clamp(mateZ, -260f, 260f);
            // 雄蝇会主动追过来（真果蝇就是这个行为），否则玩家很难撞上
            float md = dist2(c.x, c.z, mateX, mateZ);
            if (md < 80f && md > 2.5f) {
                if (!courted) { courted = true; addLog("一只雄蝇绕着你转圈、振动翅膀"); }
                float msp = 7.5f * dt;
                mateX += (c.x - mateX) / md * msp;
                mateZ += (c.z - mateZ) / md * msp;
                md = dist2(c.x, c.z, mateX, mateZ);
            }
            if (md < 6.5f && !flying) {
                mated = true;
                mateActive = false;
                level = 4;
                addLog("你振动翅膀追上了配偶，完成交配");
            }
        }
        // 产卵
        if (mated && stageBioH > 56f && eggsLaid < 3 && !flying && nearFood(8f)) {
            eggsLaid++;
            addLog("你把第 " + eggsLaid + " 枚卵产在果皮下");
            if (eggsLaid >= 3 && level < 5) {
                level = 5;
                addLog("一生产下 3 枚卵——接力棒交出去了");
            }
        }

        // 苍蝇拍：定时事件（提前给玩家预警）
        if (swatTimer > 0f) {
            swatTimer -= dt;
            if (!swatWarned && swatTimer < 7f) {
                swatWarned = true;
                addLog("空气一晃：有人举起了苍蝇拍");
            }
            if (swatTimer <= 0f) {
                swatPhase = 1.6f;
                swatX = c.x; swatZ = c.z; swatY = c.y + 40f;
                shake = 1f;
                swatTimer = 40f + M.hash((int) bioHours, 7, 2) * 40f;
                swatWarned = false;
                addLog("一片阴影压下来——挥拍了！起飞才能躲开");
            }
        }
        if (swatPhase > 0f) {
            swatPhase -= dt * 1.2f;
            if (swatPhase <= 0.35f && swatPhase > 0.20f) {
                if (dist2(c.x, c.z, swatX, swatZ) < 20f && !flying) {
                    die("被拍死在水果旁边，留下一小点体液");
                    return;
                }
            }
        }

        // 蜘蛛：台面上的猎手，靠近就追
        spiderPhase += dt * 0.5f;
        float spd = 26f * dt;
        float toFly = (float) Math.atan2(c.z - spiderZ, c.x - spiderX);
        float sd = dist2(c.x, c.z, spiderX, spiderZ);
        float wander = (float) Math.sin(spiderPhase * 1.7f) * 1.2f;
        float dh = dist2(spiderX, spiderZ, SPIDER_HOME_X, SPIDER_HOME_Z);
        if (dh > 160f) {                       // 离窝太远就不再追，自己走回去
            float hA = (float) Math.atan2(SPIDER_HOME_Z - spiderZ, SPIDER_HOME_X - spiderX);
            spiderX += (float) Math.cos(hA) * spd * 0.7f;
            spiderZ += (float) Math.sin(hA) * spd * 0.7f;
        } else if (sd < 110f) {
            spiderX += (float) Math.cos(toFly + wander * 0.1f) * spd;
            spiderZ += (float) Math.sin(toFly + wander * 0.1f) * spd;
        } else {
            spiderX += (float) Math.cos(spiderPhase + wander) * spd * 0.5f;
            spiderZ += (float) Math.sin(spiderPhase * 0.8f) * spd * 0.5f;
        }
        spiderX = M.clamp(spiderX, -300f, 300f);
        spiderZ = M.clamp(spiderZ, -260f, 260f);
        if (sd < 7f && !flying) {
            die("被蜘蛛抓住，命运终结");
            return;
        }

        // 夜间清洁：抹布擦台面（已停用——世界归玩家，不再有脚本化的处决）
        if (false && hourOfDayClean(bioHours) && cleanTimer < 0f) {
            cleanTimer = 6f;
            addLog("有人在擦台面");
        }
        if (cleanTimer > 0f) {
            cleanTimer -= dt;
            if (cleanTimer <= 0f) {
                if (c.y < 3f && !flying) {      // 只在台面上才被擦到
                    die("被抹布一起擦进了垃圾桶");
                    return;
                }
                cleanTimer = -1f;
            }
        }

        // 老死
        if (stageBioH > 888f) {
            die("老了。翅膀发抖，趴在果皮上再也动不了");
            return;
        }
        // 温度过低
        if (temp < 8f && flying) {
            flying = false;
            addLog("太冷了，你飞不动了");
        }
    }

    private boolean hourOfDayClean(float h) {
        float hh = h % 24f;
        return hh > 22.5f && hh < 22.6f;
    }

    private void keepInWorld() {
        c.x = M.clamp(c.x, -250f, 250f);   // 别让玩家跑到空台面上去
        c.z = M.clamp(c.z, -200f, 200f);
    }

    public boolean nearFood(float r) {
        // 统一判据：踩的东西比台面高（说明站在果体上），且 xz 在它的范围内。
        // 以前每个果子写死一个 y 阈值，站在边缘就判不到——实测会让它在果边绕圈脱水。
        boolean up = c.y > World.BOARD_Y + 2.5f;
        if (!up) return false;
        if (dist2(c.x, c.z, World.APPLE_X, World.APPLE_Z) < World.APPLE_R + r * 0.5f) return true;
        if (dist2(c.x, c.z, 132f, 108f) < 46f + r) return true;
        if (dist2(c.x, c.z, 92f, 44f) < 24f + r) return true;
        if (dist2(c.x, c.z, -238f, 62f) < 32f + r) return true;
        for (float[] f : extraFood)
            if (dist2(c.x, c.z, f[0], f[1]) < f[2] + r * 0.5f) return true;
        return false;
    }

    static float dist2(float x1, float z1, float x2, float z2) {
        float dx = x1 - x2, dz = z1 - z2;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    public void die(String cause) {
        if (dead) return;
        dead = true;
        deathCause = cause;
        addLog(cause);
        flash = 1f;
    }

    // ================= 渲染 =================
    public void render(float camDist) {
        sc.clear();
        w.render(sc, camDist, 0f);

        // 竞争者幼虫（同一颗苹果上）
        if (stage == Critter.LARVA) {
            for (int i = 0; i < 3; i++) {
                float a = otherLarvaPhase + i * 2.1f;
                float lx = World.APPLE_X + (float) Math.cos(a) * 18f;
                float lz = World.APPLE_Z + (float) Math.sin(a * 1.3f) * 16f;
                w.surface(lx, lz, surf);
                renderLarvaAt(lx, surf[0], lz, a);
            }
        }
        // 别的成虫
        if (stage == Critter.ADULT) {
            renderFlyAt(c.x + 26f, c.z + 18f, mateActive ? mateX : c.x + 40f, mateActive ? mateZ : c.z + 30f, 0.8f, false);
            if (!mateActive) renderFlyAt(c.x - 34f, c.z + 22f, c.x - 30f, c.z + 26f, 0.6f, false);
        }

        // 蜘蛛
        if (stage == Critter.ADULT || stage == Critter.LARVA) {
            float sy = 0f;
            w.surface(spiderX, spiderZ, surf);
            sy = Math.max(surf[0], 0f) + 9f;
            renderSpider(spiderX, sy, spiderZ, (float) Math.atan2(c.z - spiderZ, c.x - spiderX));
        }
        // 瓢虫
        if (stage == Critter.LARVA) {
            w.surface(ladyX, ladyZ, surf);
            renderLadybug(ladyX, surf[0] + 4.6f, ladyZ, ladyPhase);
        }
        // 拍子
        if (swatPhase > 0f) {
            float h = M.clamp(swatPhase, 0f, 1.6f) * 55f;
            float[] m = M.mul(M.trs(swatX, swatY - 40f + h * 0.2f, swatZ), M.mul(M.rotX(0.5f + (1.6f - swatPhase) * 0.5f), M.rotY(0.4f)));
            sc.add(w.swatter, m, 0xFFFFFF, 0.92f, 0.3f, 0f, false);
            sc.add(w.hand, M.mul(m, M.trs(0, 4f, 62f)), 0xFFFFFF, 1f, 0.2f, 0f, false);
        }

        // 玩家放进世界的东西
        for (float[] f : extraFood) {
            float fy;
            w.surface(f[0], f[1], surf);
            fy = Math.max(surf[0], 0f) + f[2] * 0.55f;
            float k = f[2] / 14f;
            sc.add(w.apple, M.mul(M.trs(f[0], fy, f[1]), M.scl(k, k * 0.85f, k)), 0xB4302E, 1f, 0.35f, 0f, false);
            w.addShadow(sc, f[0], Math.max(surf[0], 0f) + 0.05f, f[1], k * 2.4f, 0.35f);
        }
        for (float[] o : obstacles) {
            float k = o[2] / 10f;
            w.surface(o[0], o[1], surf);
            sc.add(w.crumb, M.mul(M.trs(o[0], Math.max(surf[0], 0f) + o[2] * 0.45f, o[1]), M.scl(k, k, k)),
                    0xC9B48E, 1f, 0.2f, 0f, false);
        }
        for (float[] h : hunters) {
            float hy;
            w.surface(h[0], h[1], surf);
            boolean lady = h.length > 3 && h[3] > 0.5f;
            hy = Math.max(surf[0], 0f) + (lady ? 4.6f : 9f);
            if (lady) renderLadybug(h[0], hy, h[1], h[2]);
            else renderSpider(h[0], hy, h[1], (float) Math.atan2(c.z - h[1], c.x - h[0]));
        }

        // 本体
        c.render(sc);
        if (!flying) {
            w.surface(c.x, c.z, surf);
            float sc0 = stage == Critter.ADULT ? 1.3f : 1.2f;
            w.addShadow(sc, c.x, flying ? surf[0] : c.y + 0.05f, c.z, sc0, 0.4f);
        }
    }

    private void renderFlyAt(float x, float z, float tx, float tz, float s, boolean flap) {
        float[] sv = new float[4];
        w.surface(x, z, sv);
        Critter o = sharedFly();
        o.stage = Critter.ADULT;
        o.x = x; o.y = sv[0]; o.z = z;
        o.heading = (float) Math.atan2(tz - z, tx - x);
        o.act = 1; o.walkPhase = bioHours * 6f;
        o.wing = 0.2f + 0.6f * (float) Math.abs(Math.sin(bioHours * 2f));
        o.render(sc);
    }

    private void renderLarvaAt(float x, float y, float z, float a) {
        Critter o = sharedFly();
        o.stage = Critter.LARVA;
        o.x = x; o.y = y; o.z = z; o.heading = a; o.size = 0.75f;
        o.act = 1; o.age = bioHours * 3f + a;
        o.render(sc);
    }

    private Critter spare;

    private Critter sharedFly() {
        if (spare == null) spare = new Critter();
        return spare;
    }

    private void renderSpider(float x, float y, float z, float dir) {
        float[] base = M.mul(M.trs(x, y, z), M.rotY(dir));
        sc.add(w.spiderBody, M.mul(base, M.trs(0, 0, 0)), 0xFFFFFF, 1f, 0.25f, 0f, false);
        sc.add(w.spiderBody, M.mul(base, M.mul(M.trs(0, 1.5f, -11f), M.scl(0.8f, 0.8f, 0.8f))), 0xFFFFFF, 1f, 0.25f, 0f, false);
        for (int i = 0; i < 4; i++) {
            for (int s = -1; s <= 1; s += 2) {
                float ph = spiderPhase * 2.2f + i * 0.9f + (s > 0 ? 3.14f : 0f);
                float a = 0.5f + i * 0.30f;
                float[] m = M.mul(base, M.mul(M.trs(s * 4.5f, -1f, -6f + i * 3.4f),
                        M.mul(M.rotY(s * (0.9f + i * 0.22f)), M.mul(M.rotZ(-s * 0.55f), M.mul(M.rotX((float) Math.sin(ph) * 0.18f), M.scl(1f, 0.85f, 1f))))));
                sc.add(w.spiderLeg, m, 0xFFFFFF, 1f, 0.15f, 0f, false);
            }
        }
    }

    private void renderLadybug(float x, float y, float z, float dir) {
        float[] base = M.mul(M.trs(x, y, z), M.rotY(dir));
        sc.add(w.ladybugBody, base, 0xFFFFFF, 1f, 0.5f, 0f, false);
        for (int i = 0; i < 3; i++) {
            for (int s = -1; s <= 1; s += 2) {
                float ph = ladyPhase * 3f + i * 1.1f;
                float[] m = M.mul(base, M.mul(M.trs(s * 3.5f, -2.2f, -4f + i * 3.6f), M.mul(M.rotY(s * 1.1f), M.rotX((float) Math.sin(ph) * 0.25f))));
                sc.add(w.ladybugLeg, m, 0xFFFFFF, 1f, 0.2f, 0f, false);
            }
        }
    }

    /** 最近的威胁（拍子/猎手/蜘蛛）→ {强度 0..1, 方位角} */
    public float[] threatBearing() {
        float best = 1e9f, bx = 0f, bz = 0f;
        if (swatPhase > 0f) { best = dist2(c.x, c.z, swatX, swatZ); bx = swatX; bz = swatZ; }
        if (stage == Critter.ADULT || stage == Critter.LARVA) {
            float d = dist2(c.x, c.z, spiderX, spiderZ);
            if (d < best) { best = d; bx = spiderX; bz = spiderZ; }
        }
        for (float[] h : hunters) {
            float d = dist2(c.x, c.z, h[0], h[1]);
            if (d < best) { best = d; bx = h[0]; bz = h[1]; }
        }
        if (best > 200f) return new float[]{0f, 0f};
        return new float[]{M.clamp(1f - best / 200f, 0f, 1f), (float) Math.atan2(bz - c.z, bx - c.x)};
    }

    /** 最近的食物方位（用于左右嗅觉差）→ {强度, 相对方位角} */
    public float[] odorBearing() {
        float[][] food = {{World.APPLE_X, World.APPLE_Z, World.APPLE_R}, {132f, 108f, 46f},
                {92f, 44f, 34f}, {-238f, 62f, 40f}, {-54f, 30f, 18f}};
        float bestD = 1e9f, bx = 0, bz = 0;
        for (float[] f : food) {
            float d = dist2(c.x, c.z, f[0], f[1]);
            if (d - f[2] < bestD) { bestD = d - f[2]; bx = f[0]; bz = f[1]; }
        }
        float bearing = (float) Math.atan2(bz - c.z, bx - c.x);
        float rel = bearing - c.heading;
        while (rel > Math.PI) rel -= 2 * Math.PI;
        while (rel < -Math.PI) rel += 2 * Math.PI;
        float strength = M.clamp(1f - bestD / 300f, 0f, 1f);
        return new float[]{strength, rel};
    }

    /** 正站在含糖果肉上（真实触角/唇瓣味觉受体的输入）。 */
    public float sugarHint() { return nearFood(3f) ? 1f : 0f; }

    /** 厨房光照：白天 1，夜里 0.15。 */
    public float lightHint() {
        float h = bioHours % 24f;
        return (h > 6f && h < 20f) ? 1f : 0.15f;
    }

    public float mechHint() { return flying ? 0.35f : (actWalk() ? 0.5f : 0.1f); }

    boolean actWalk() { return c.act == 1; }

    /** 给神经内核的感觉线索 0..1（工程映射，不是真实受体放电）。 */
    public float tasteHint() { return nearFood(3f) ? 1f : 0f; }

    public float odorHint() {
        float d1 = dist2(c.x, c.z, World.APPLE_X, World.APPLE_Z) / World.APPLE_R;
        float d2 = dist2(c.x, c.z, 132f, 108f) / 60f;
        float d3 = dist2(c.x, c.z, 92f, 44f) / 34f;
        float best = Math.min(1f, Math.min(d1, Math.min(d2, d3)));
        return M.clamp(1.25f - best, 0f, 1f);
    }

    public float loomHint() {
        float s = 0f;
        if (swatPhase > 0f) s = 1f;
        if (stage == Critter.ADULT) {
            float d = dist2(c.x, c.z, spiderX, spiderZ);
            s = Math.max(s, M.clamp(1f - d / 80f, 0f, 1f));
        }
        return s;
    }

    public float spiderX() { return spiderX; }
    public float spiderZ() { return spiderZ; }

    public float spiderDist() { return dist2(c.x, c.z, spiderX, spiderZ); }

    /** 当前该干什么（给玩家的提示行）。 */
    public String hint() {
        if (dead) return "";
        switch (stage) {
            case Critter.EGG: return "卡在果肉里，什么都做不了——等它自己破壳";
            case Critter.LARVA: return "在果肉里猛吃：水果被清理、被别的幼虫抢光都会要命";
            case Critter.PUPA: return "静止不动，身体在里面被拆开重装";
            default:
                if (swatPhase > 0f) return "拍子下来了——巨纤维正在放电，能飞就飞";
                if (!mated) return "顺着气味找同类（浅色那只正朝它靠近）";
                if (eggsLaid < 3) return "在找果肉产卵  进度 " + eggsLaid + "/3";
                return "该做的都做完了：躲拍子、躲蜘蛛、别掉进那碗醋";
        }
    }

    // ================= HUD 文本 =================
    public String stageName() {
        switch (stage) {
            case Critter.EGG: return "卵";
            case Critter.LARVA: {
                float i = stageBioH < 24f ? 1 : stageBioH < 48f ? 2 : 3;
                return "幼虫（" + (int) i + "龄）";
            }
            case Critter.PUPA: return "蛹";
            default: return flying ? "成虫（飞行中）" : "成虫";
        }
    }

    public String bioClock() {
        int d = (int) (bioHours / 24f) + 1;
        int h = (int) (bioHours % 24f);
        int m = (int) ((bioHours % 1f) * 60f);
        return "第 " + d + " 天 " + String.format("%02d:%02d", h, m);
    }

    public String stageProgress() {
        float dur, t = stageBioH;
        switch (stage) {
            case Critter.EGG: dur = 22f; break;
            case Critter.LARVA: dur = 108f; break;
            case Critter.PUPA: dur = 96f; break;
            default: dur = 888f; break;
        }
        int pct = (int) M.clamp(t / dur * 100f, 0f, 100f);
        return pct + "%";
    }
}
