package fly3d;

/** 场景：厨房台面上的一碗水果，加上果蝇一生会遇到的东西。单位：毫米。 */
public final class World {

    // ---- 布局 ----
    public static final float BOWL_R = 62f;      // 碗口半径
    public static final float BOWL_H = 44f;      // 碗高
    public static final float APPLE_R = 33f;
    public static final float APPLE_X = -12f, APPLE_Z = 4f;
    public static final float BOARD_Y = 8f;
    public static final float APPLE_Y = BOARD_Y + 40f;

    // ---- 网格 ----
    public M.Mesh counter;        // 台面（可换分辨率）
    public M.Mesh bowl, apple, banana, grapes, pit, cake, plate, crumb;
    public M.Mesh jar, jarLiquid, jarRim, drop;
    public M.Mesh dust, hair, fiber;
    public M.Mesh shadowSoft;
    public boolean drawShadows = true;
    public M.Mesh spiderBody, spiderLeg, ladybugBody, ladybugLeg, swatter, hand;
    public M.Mesh windowFrame, wall, bin, board, puddle;

    private int counterDiv = 26;
    private float counterSize = 1200f;

    public final float[] jarPos = {158f, 0f, -66f};

    public World() {
        build();
    }

    private void build() {
        int[] marble = Tex.marble(), ceramic = Tex.ceramic(), appleT = Tex.apple();
        int[] bananaT = Tex.banana(), grapeT = Tex.grape(), pitT = Tex.pit();
        int[] crumbT = Tex.crumb(), glassT = Tex.glass(), liqT = Tex.liquid();

        M.Builder b = new M.Builder();
        M.plane(b, counterSize * 0.5f, counterSize * 0.5f, counterDiv);
        counter = b.build(); counter.tex = marble; counter.tw = Tex.S; counter.th = Tex.S;
        ensureCounter(60f);

        // 碗：外壁 + 内壁 + 底
        b = new M.Builder();
        float[][] prof = {
                {0f, 0.6f}, {20f, 1.0f}, {38f, 3.0f}, {50f, 7.0f}, {58f, 14f},
                {BOWL_R - 3f, 26f}, {BOWL_R - 0.6f, 38f}, {BOWL_R, BOWL_H}, {BOWL_R - 2.6f, BOWL_H - 0.8f},
                {BOWL_R - 4.4f, 37f}, {BOWL_R - 9f, 25f}, {50f, 12f}, {38f, 8.4f}, {20f, 7.0f}, {0f, 6.6f}
        };
        M.lathe(b, prof, 40);
        bowl = b.build(); bowl.tex = ceramic; bowl.tw = Tex.S; bowl.th = Tex.S;

        // 苹果：带一点凹陷的椭球
        b = new M.Builder();
        M.ellipsoid(b, APPLE_R, APPLE_R * 0.94f, APPLE_R, 64, 40);
        int nv0 = b.nv;
        for (int i = 0; i < nv0; i++) {
            float x = b.px[i], y = b.py[i], z = b.pz[i];
            float d = (float) Math.sqrt(x * x + z * z) / APPLE_R;
            if (y > 0) b.py[i] = y - 6f * d * d;       // 顶部凹
            if (y < 0) b.py[i] = y + 5f * d * d;       // 底部凹
        }
        apple = b.build(); apple.tex = appleT; apple.tw = Tex.S; apple.th = Tex.S;
        scaleUv(apple, 7f);      // 果蝇视角下 UV 要密：否则一个纹素铺满半个屏幕

        // 香蕉：弧形粗管
        b = new M.Builder();
        int N = 14;
        float[][] path = new float[N][];
        float[] radii = new float[N];
        for (int i = 0; i < N; i++) {
            float t = i / (float) (N - 1);
            float a = (t - 0.5f) * 2.4f;
            path[i] = new float[]{(float) Math.sin(a) * 74f, (float) Math.cos(a) * -34f, (float) (t - 0.5f) * 16f};
            float rr = (float) Math.sin(Math.PI * (0.12f + 0.76f * t));
            radii[i] = 6f + 7f * rr;
        }
        M.tube(b, path, radii, 16, true);
        banana = b.build(); banana.tex = bananaT; banana.tw = Tex.S; banana.th = Tex.S;
        scaleUv(banana, 3f);

        // 一串葡萄
        b = new M.Builder();
        float[][] gp = {{0, 0, 0}, {13, -2, 3}, {-13, -2, 2}, {6, -11, -6}, {-7, -12, 6}, {0, -19, 0}, {17, -14, -3}, {-16, -14, 3}, {9, -24, 2}, {-9, -25, -2}, {0, -8, 12}, {2, -16, -12}, {0, -31, 0}};
        for (float[] p : gp) {
            int base = b.nv;
            M.ellipsoid(b, 9.5f, 10.5f, 9.5f, 12, 8);
            for (int i = base; i < b.nv; i++) { b.px[i] += p[0]; b.py[i] += p[1]; b.pz[i] += p[2]; }
        }
        grapes = b.build(); grapes.tex = grapeT; grapes.tw = Tex.S; grapes.th = Tex.S;
        scaleUv(grapes, 3f);

        // 桃核
        b = new M.Builder();
        M.ellipsoid(b, 15f, 20f, 12f, 18, 14);
        pit = b.build(); pit.tex = pitT; pit.tw = Tex.S; pit.th = Tex.S;

        // 蛋糕（另一种食物）
        b = new M.Builder();
        M.box(b, 22f, 13f, 22f);
        cake = b.build(); cake.tex = crumbT; cake.tw = Tex.S; cake.th = Tex.S;

        // 散落的面包屑（很小，提供地面细节）
        b = new M.Builder();
        M.ellipsoid(b, 1.0f, 0.55f, 0.85f, 10, 7);
        for (int i = 0; i < b.nv; i++) {           // 捏成不规则碎块
            float k = 0.78f + M.hash((int) (b.px[i] * 97), (int) (b.pz[i] * 61), 5) * 0.5f;
            b.px[i] *= k; b.py[i] *= k; b.pz[i] *= k;
        }
        crumb = b.build(); crumb.tex = crumbT; crumb.tw = Tex.S; crumb.th = Tex.S;

        // 盘子
        b = new M.Builder();
        M.lathe(b, new float[][]{{0, 1f}, {40f, 1f}, {70f, 3f}, {84f, 7f}, {86f, 9f}, {80f, 9.5f}, {66f, 6.5f}, {40f, 4.5f}, {0, 4.5f}}, 36);
        plate = b.build(); plate.tex = ceramic; plate.tw = Tex.S; plate.th = Tex.S;

        // 醋罐（陷阱）
        b = new M.Builder();
        M.lathe(b, new float[][]{{0, 0.5f}, {34f, 0.5f}, {36f, 3f}, {36f, 86f}, {33f, 90f}, {30f, 90.5f}, {30f, 86f}, {29.5f, 4f}, {29.5f, 0.8f}, {0, 0.8f}}, 32);
        jar = b.build(); jar.tex = glassT; jar.tw = Tex.S; jar.th = Tex.S;

        b = new M.Builder();
        M.disk(b, 29.5f, 28);
        jarLiquid = b.build(); jarLiquid.tex = liqT; jarLiquid.tw = Tex.S; jarLiquid.th = Tex.S;

        b = new M.Builder();
        M.lathe(b, new float[][]{{30f, 89f}, {30.6f, 90.6f}, {29.4f, 90.8f}, {29f, 89.2f}}, 32);
        jarRim = b.build(); jarRim.tex = glassT; jarRim.tw = Tex.S; jarRim.th = Tex.S;

        // 水滩
        b = new M.Builder();
        M.disk(b, 30f, 26);
        puddle = b.build(); puddle.tex = liqT; puddle.tw = Tex.S; puddle.th = Tex.S;

        // 水滴
        b = new M.Builder();
        M.ellipsoid(b, 3.2f, 2.2f, 3.2f, 14, 10);
        drop = b.build(); drop.tex = glassT; drop.tw = Tex.S; drop.th = Tex.S;

        // 灰尘颗粒 / 纤维 / 毛发
        b = new M.Builder();
        M.ellipsoid(b, 0.18f, 0.14f, 0.18f, 6, 5);
        dust = b.build(); dust.tex = Tex.flat(0xB0A490);

        fiber = M.limb(1.6f, 0.05f, 0.03f, 5); fiber.tex = Tex.flat(0xD8D2C4);

        b = new M.Builder();
        float[][] hp = new float[8][];
        for (int i = 0; i < 8; i++) {
            float t = i / 7f;
            hp[i] = new float[]{t * 26f, (float) Math.sin(t * 6f) * 1.2f, (float) Math.cos(t * 3f) * 0.8f};
        }
        M.tube(b, hp, new float[]{0.06f, 0.06f, 0.055f, 0.05f, 0.05f, 0.045f, 0.04f, 0.03f}, 6, true);
        hair = b.build(); hair.tex = Tex.flat(0x2A1C12);

        // 柔和阴影
        b = new M.Builder();
        M.shadowDisk(b, 1f, 0.6f, 22);
        shadowSoft = b.build();

        // 蜘蛛
        int[] spT = Tex.spider();
        b = new M.Builder();
        M.ellipsoid(b, 8f, 6f, 10f, 16, 12);
        spiderBody = b.build(); spiderBody.tex = spT; spiderBody.tw = Tex.S; spiderBody.th = Tex.S;
        spiderLeg = M.limb(30f, 1.1f, 0.7f, 6); spiderLeg.tex = spT; spiderLeg.tw = Tex.S; spiderLeg.th = Tex.S;

        // 瓢虫
        int[] lbT = Tex.ladybug();
        b = new M.Builder();
        M.ellipsoid(b, 7f, 4.6f, 8f, 18, 12);
        ladybugBody = b.build(); ladybugBody.tex = lbT; ladybugBody.tw = Tex.S; ladybugBody.th = Tex.S;
        ladybugLeg = M.limb(9f, 0.55f, 0.35f, 5); ladybugLeg.tex = Tex.flat(0x1A1410);

        // 拍子（人手的苍蝇拍）与手
        b = new M.Builder();
        M.box(b, 46f, 1.2f, 60f);
        swatter = b.build(); swatter.tex = Tex.mesh(); swatter.tw = Tex.S; swatter.th = Tex.S;
        hand = M.limb(120f, 7f, 5f, 8); hand.tex = Tex.flat(0xD8A583);

        // 背景：墙 + 窗
        b = new M.Builder();
        M.plane(b, 900f, 900f, 4);
        wall = b.build(); wall.tex = Tex.flat(0x2A2E33);
        b = new M.Builder();
        M.box(b, 180f, 130f, 4f);
        windowFrame = b.build(); windowFrame.tex = Tex.flat(0xE8F0F6);

        // 台面上的一滩水
        b = new M.Builder();
        M.disk(b, 30f, 26);
        puddle = b.build(); puddle.tex = Tex.liquid(); puddle.tw = Tex.S; puddle.th = Tex.S;

        // 木砧板
        b = new M.Builder();
        M.box(b, 168f, 4f, 112f);
        board = b.build(); board.tex = Tex.wood(); board.tw = Tex.S; board.th = Tex.S;
        scaleUv(board, 6f);   // 果蝇就走在砧板上，木纹必须细到能看见

        // 垃圾桶（远景）
        b = new M.Builder();
        M.lathe(b, new float[][]{{0, 0f}, {150f, 0f}, {152f, 240f}, {146f, 244f}, {144f, 240f}, {144f, 12f}, {0, 10f}}, 30);
        bin = b.build(); bin.tex = Tex.flat(0x50565C);
    }

    /** 等比放大一个网格的纹理坐标（只影响贴图密度，不动几何）。 */
    public static void scaleUv(M.Mesh m, float k) {
        if (m.tu == null) return;
        for (int i = 0; i < m.nv; i++) { m.tu[i] *= k; m.tv[i] *= k; }
    }

    /** 台面：网格铺满 1200mm（永不塌缩），只按相机距离调 UV 密度，避免近景糊成一片。 */
    public void ensureCounter(float camDist) {
        float wantUv = M.clamp(700f / Math.max(3f, camDist), 2f, 140f);
        if (counterTu0 != null && Math.abs(wantUv - counterUv) < counterUv * 0.12f) return;
        counterUv = wantUv;
        if (counterTu0 == null) {
            counterTu0 = counter.tu.clone();
            counterTv0 = counter.tv.clone();
        }
        for (int i = 0; i < counter.nv; i++) {
            counter.tu[i] = counterTu0[i] * 0.5f * wantUv;
            counter.tv[i] = counterTv0[i] * 0.5f * wantUv;
        }
    }

    private float[] counterTu0, counterTv0;
    private float counterUv = -1f;

    // ================= 表面高度场 =================
    /** 返回 {y, nx, ny, nz}；logical 表面用于果蝇行走。 */
    public float[] surface(float x, float z, float[] out) {
        float bestY = 0f, bnx = 0f, bny = 1f, bnz = 0f;
        // 砧板
        if (Math.abs(x + 6) < 168f && Math.abs(z - 8) < 112f) bestY = BOARD_Y;

        // 碗（内壁/碗沿/外壁）
        float r = (float) Math.sqrt(x * x + z * z);
        if (r < BOWL_R + 2f) {
            float y;
            float nx = 0, ny = 1, nz = 0;
            if (r < BOWL_R - 9f) {
                float t = r / (BOWL_R - 9f);
                y = BOARD_Y + 6.6f + 18f * t * t;                 // 碗内斜坡
                float dy = 36f * t / (BOWL_R - 9f);
                float l = (float) Math.sqrt(1 + dy * dy);
                nx = -(x / Math.max(1e-3f, r)) * dy / l;
                nz = -(z / Math.max(1e-3f, r)) * dy / l;
                ny = 1f / l;
            } else {
                y = BOARD_Y + BOWL_H - 0.4f;
            }
            if (y > bestY) { bestY = y; bnx = nx; bny = ny; bnz = nz; }
        }

        // 香蕉：横躺的果体，近似成一段平滑的穹顶（顶大约 40mm 高）
        float nbx = x - 132f, nbz = z - 108f;
        float bd = (float) Math.sqrt(nbx * nbx + nbz * nbz);
        if (bd < 46f) {
            float t = bd / 46f;
            float y = BOARD_Y + 2f + 38f * (1f - t * t);
            if (y > bestY) { bestY = y; bnx = bd > 1e-3f ? -nbx / bd * 0.5f : 0f; bny = 1f; bnz = bd > 1e-3f ? -nbz / bd * 0.5f : 0f; }
        }

        // 盘子上的蛋糕：顶面是平的
        float kx = x + 238f, kz = z - 62f;
        if (kx * kx + kz * kz < 32f * 32f) {
            float y = 22f;
            if (y > bestY) { bestY = y; bnx = 0; bny = 1; bnz = 0; }
        }

        // 苹果球面
        float dx = x - APPLE_X, dz = z - APPLE_Z;
        float d2 = dx * dx + dz * dz;
        float ar2 = APPLE_R * APPLE_R;
        if (d2 < ar2) {
            float y = APPLE_Y + (float) Math.sqrt(ar2 - d2) - 6f * (d2 / ar2) * (1f - 0f);
            if (y > bestY) {
                bestY = y;
                float l = (float) Math.sqrt(d2 + (y - APPLE_Y) * (y - APPLE_Y));
                if (l < 1e-3f) { bnx = 0; bny = 1; bnz = 0; }
                else { bnx = dx / l; bny = (y - APPLE_Y) / l; bnz = dz / l; }
            }
        }

        // 香蕉：按弧线附近近似成管顶
        {
            float bx = x + 0f, bz = z - 10f;
            // 局部坐标：香蕉绕 y 转了 0.6
            float c = (float) Math.cos(-0.55f), s = (float) Math.sin(-0.55f);
            float lx = bx * c - bz * s, lz = bx * s + bz * c;
            float t = (lx + 74f) / 148f;
            if (t > 0.02f && t < 0.98f) {
                float a = (t - 0.5f) * 2.4f;
                float cy = BOARD_Y + 46.9f - 34f * (1 - (float) Math.cos(a));
                float cz = (float) (Math.sin(a) * 74f);
                float rr = 6f + 7f * (float) Math.sin(Math.PI * (0.12f + 0.76f * t));
                float dd = lz - cz;
                if (Math.abs(dd) < rr * 0.9f) {
                    float y = cy + (float) Math.sqrt(Math.max(0, rr * rr - dd * dd));
                    if (y > bestY) { bestY = y; bnx = 0; bny = 1f; bnz = 0f; }
                }
            }
        }

        // 葡萄串顶部
        float gx = x - 92f, gz = z - 44f;
        float gd = (float) Math.sqrt(gx * gx + gz * gz);
        if (gd < 22f) {
            float y = BOARD_Y + BOWL_H + 26f - gd * 0.9f;
            if (y > bestY) { bestY = y; bnx = 0; bny = 1; bnz = 0; }
        }

        // 醋罐口
        float jx = x - jarPos[0], jz = z - jarPos[2];
        float jr = (float) Math.sqrt(jx * jx + jz * jz);
        if (jr < 31f && jr > 27f) {
            float y = 90.5f;
            if (y > bestY) { bestY = y; bnx = 0; bny = 1; bnz = 0; }
        }

        out[0] = bestY; out[1] = bnx; out[2] = bny; out[3] = bnz;
        return out;
    }

    // ================= 每帧把场景塞进渲染队列 =================
    public void render(Scene sc, float camDist, float time) {
        ensureCounter(camDist);
        float[] I = M.id();

        // 背景墙（远处，不参与深度竞争）
        sc.add(wall, M.mul(M.trs(0, 300, -520f), M.rotX(1.5708f)), 0xFFFFFF, 1f, 0f, 0.06f, true);
        sc.add(windowFrame, M.trs(240, 420, -515f), 0xFFFFFF, 1f, 0f, 0.85f, false);
        sc.add(bin, M.trs(-520, 0, -430f), 0xFFFFFF, 1f, 0.05f, 0f, false);

        sc.add(counter, M.trs(0, 0, 0), 0xFFFFFF, 1f, 0.22f, 0f, false);
        sc.add(board, M.trs(-6, BOARD_Y * 0.5f, 8), 0xFFFFFF, 1f, 0.16f, 0f, false);
        sc.add(bowl, M.trs(0, BOARD_Y, 0), 0xFFFFFF, 1f, 0.30f, 0f, false);
        sc.add(apple, M.trs(APPLE_X, APPLE_Y, APPLE_Z), 0xFFFFFF, 1f, 0.45f, 0f, false);
        sc.add(banana, M.mul(M.trs(132, BOARD_Y + 46.9f, 108), M.rotY(-0.62f)), 0xFFFFFF, 1f, 0.30f, 0f, false);
        sc.add(grapes, M.trs(92, BOARD_Y + BOWL_H + 26f, 44), 0xFFFFFF, 1f, 0.35f, 0f, false);
        sc.add(pit, M.trs(-54, BOARD_Y + 16, 30), 0xFFFFFF, 1f, 0.25f, 0f, false);

        sc.add(plate, M.trs(-238, 0, 62), 0xFFFFFF, 1f, 0.35f, 0f, false);
        sc.add(cake, M.trs(-238, 18, 62), 0xFFFFFF, 1f, 0.12f, 0f, false);

        // 醋罐：玻璃 + 液体 + 淡雾
        sc.add(jar, M.trs(jarPos[0], 0, jarPos[2]), 0xFFFFFF, 0.34f, 1.1f, 0f, true);
        sc.add(jarLiquid, M.trs(jarPos[0], 66f, jarPos[2]), 0xFFFFFF, 0.92f, 0.5f, 0f, false);
        sc.add(jarRim, M.trs(jarPos[0], 0, jarPos[2]), 0xFFFFFF, 0.4f, 1.0f, 0f, true);

        // 水滩
        sc.add(puddle, M.mul(M.trs(-160f, 0.5f, -90f), M.scl(1f, 1f, 0.72f)), 0xA8D8E8, 0.55f, 1.4f, 0f, true);

        // 水滴
        for (int i = 0; i < 5; i++) {
            float ang = i * 1.7f;
            float px = (float) Math.cos(ang) * (110 + i * 26), pz = (float) Math.sin(ang) * (90 + i * 18);
            sc.add(drop, M.trs(px, 1.2f, pz), 0xFFFFFF, 0.42f, 1.2f, 0f, true);
        }

        // 灰尘 / 纤维 / 毛发（提供尺度感）
        for (int i = 0; i < 340; i++) {
            float a1 = M.hash(i, 1, 7), a2 = M.hash(i, 2, 7);
            float px = (a1 - 0.5f) * 520f, pz = (a2 - 0.5f) * 440f;
            float s = 0.5f + M.hash(i, 3, 7) * 1.4f;
            sc.add(dust, M.mul(M.trs(px, 0.15f, pz), M.scl(s, s, s)), 0xFFFFFF, 1f, 0.3f, 0f, false);
        }
        for (int i = 0; i < 68; i++) {
            float a1 = M.hash(i, 11, 3), a2 = M.hash(i, 12, 3);
            float px = (a1 - 0.5f) * 420f, pz = (a2 - 0.5f) * 420f;
            sc.add(fiber, M.mul(M.mul(M.trs(px, 0.1f, pz), M.rotY(a1 * 6.28f)), M.rotZ(1.5708f)), 0xFFFFFF, 1f, 0.1f, 0f, false);
        }
        // 面包屑：台面上到处都是，也是幼虫可能的口粮
        for (int i = 0; i < 34; i++) {
            float a1 = M.hash(i, 21, 5), a2 = M.hash(i, 22, 5), s2 = 0.6f + M.hash(i, 23, 5) * 2.2f;
            float px = (a1 - 0.5f) * 460f, pz = (a2 - 0.5f) * 380f;
            if (Math.abs(px) < 60 && Math.abs(pz) < 50) continue;   // 别压在主视觉区
            sc.add(crumb, M.mul(M.trs(px, 0.6f + s2 * 0.5f, pz), M.mul(M.rotY(a1 * 6.28f), M.scl(s2, s2 * 0.8f, s2))),
                    0xFFFFFF, 1f, 0.15f, 0f, false);
        }
        sc.add(hair, M.mul(M.trs(-210, 0.15f, -150f), M.rotY(0.7f)), 0xFFFFFF, 1f, 0.1f, 0f, false);
        sc.add(hair, M.mul(M.trs(120, 0.15f, 180f), M.rotY(-2.1f)), 0xFFFFFF, 1f, 0.1f, 0f, false);

        // 静态阴影
        addShadow(sc, APPLE_X, BOARD_Y + 1f, APPLE_Z, APPLE_R * 0.95f, 0.55f);
        addShadow(sc, 0, BOARD_Y + 0.4f, 0, BOWL_R * 0.95f, 0.45f);
        addShadow(sc, -190, 6.5f, 40, 86f, 0.4f);
        addShadow(sc, jarPos[0], 0.6f, jarPos[2], 44f, 0.45f);
        addShadow(sc, 132, BOARD_Y + 0.5f, 108, 92f, 0.30f);

        // 掠影（果蝇自己的影子由 Life 负责）
    }

    public void addShadow(Scene sc, float x, float y, float z, float r, float a) {
        if (drawShadows)
            sc.add(shadowSoft, M.mul(M.trs(x, y + 0.06f, z), M.scl(r, 1f, r)), 0x1A1208, 1f, 0f, 0f, false);
    }
}
