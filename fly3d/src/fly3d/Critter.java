package fly3d;

/** 果蝇本体的四个阶段与动画。单位 mm，成虫体长约 2.6 mm。 */
public final class Critter {

    public static final int EGG = 0, LARVA = 1, PUPA = 2, ADULT = 3;

    // ---- 状态 ----
    public int stage = ADULT;
    public float x, y, z;          // 位置（贴合表面）
    public float heading = 0f;     // 朝向（绕 y）
    public float pitch = 0f;       // 贴在斜面上时的俯仰
    public float[] normal = {0, 1, 0};
    public int act = 0;            // 0 静止 1 行走 2 取食 3 逃逸 4 理毛 5 飞行
    public float age = 0f;         // 该阶段的生物年龄（秒，仿真内）
    public float walkPhase = 0f;
    public float wing = 0f;        // 翅膀开合 0..1
    public float flap = 0f;        // 扇翅相位
    public float size = 1f;        // 幼虫体长缩放
    public float glow = 0f;

    // ---- 网格（每实例构建，尺寸随阶段） ----
    M.Mesh head, eye, thorax, abdomen, scutellum, proboscis, antenna;
    M.Mesh wingM, legSeg, tarsus, bristle;
    M.Mesh larvaSeg, mouthHook, pupaM, eggM, eggFil;

    public Critter() {
        build();
    }

    private void build() {
        M.Builder b = new M.Builder();
        M.ellipsoid(b, 0.30f, 0.27f, 0.24f, 20, 14);
        head = b.build(); head.tex = Tex.flat(0x8A6A44);

        b = new M.Builder();
        M.ellipsoid(b, 0.165f, 0.19f, 0.135f, 20, 14);
        eye = b.build(); eye.tex = Tex.flat(0x5E1A12);

        b = new M.Builder();
        M.ellipsoid(b, 0.34f, 0.31f, 0.56f, 26, 18);
        thorax = b.build(); thorax.tex = Tex.flat(0x7A5636);

        b = new M.Builder();
        M.ellipsoid(b, 0.34f, 0.62f, 0.40f, 26, 20);
        for (int i = 0; i < b.nv; i++) {           // 长轴转到 z（体轴）
            float yy = b.py[i], zz = b.pz[i];
            b.py[i] = -zz; b.pz[i] = yy;
            float ny0 = b.ny[i], nz0 = b.nz[i];
            b.ny[i] = -nz0; b.nz[i] = ny0;
        }
        abdomen = b.build(); abdomen.tex = Tex.abdomen(); abdomen.tw = Tex.S; abdomen.th = Tex.S;

        b = new M.Builder();
        M.ellipsoid(b, 0.19f, 0.10f, 0.16f, 14, 10);
        scutellum = b.build(); scutellum.tex = Tex.flat(0x7A5C3C);

        b = new M.Builder();
        M.ellipsoid(b, 0.10f, 0.16f, 0.10f, 10, 8);
        proboscis = b.build(); proboscis.tex = Tex.flat(0x4A3A2A);

        antenna = M.limb(0.24f, 0.03f, 0.018f, 5); antenna.tex = Tex.flat(0x3A2E22);

        b = new M.Builder();
        M.ellipsoid(b, 0.30f, 0.006f, 1.02f, 22, 6);   // 扁椭圆＝真正的翅形
        for (int i = 0; i < b.nv; i++) b.pz[i] += 1.02f;  // 从翅基往后伸
        wingM = b.build(); wingM.tex = Tex.wing(); wingM.tw = Tex.S; wingM.th = Tex.S;

        legSeg = M.limb(1f, 0.048f, 0.034f, 6); legSeg.tex = Tex.flat(0x6B573F);

        tarsus = M.limb(1f, 0.030f, 0.020f, 5); tarsus.tex = Tex.flat(0x554534);

        // 幼虫：一节体节（沿 z 拉长的椭球）
        b = new M.Builder();
        M.ellipsoid(b, 0.30f, 0.26f, 0.26f, 14, 10);
        larvaSeg = b.build(); larvaSeg.tex = Tex.larva(); larvaSeg.tw = Tex.S; larvaSeg.th = Tex.S;

        bristle = M.limb(0.26f, 0.018f, 0.004f, 4); bristle.tex = Tex.flat(0x241A10);

        mouthHook = M.limb(0.10f, 0.035f, 0.012f, 5); mouthHook.tex = Tex.flat(0x241A12);

        // 蛹
        b = new M.Builder();
        M.lathe(b, new float[][]{
                {0f, 0f}, {0.42f, 0.05f}, {0.52f, 0.30f}, {0.55f, 0.9f}, {0.55f, 2.1f},
                {0.50f, 2.7f}, {0.42f, 3.0f}, {0.30f, 3.05f}, {0f, 3.05f}}, 22);
        pupaM = b.build(); pupaM.tex = Tex.pupa(); pupaM.tw = Tex.S; pupaM.th = Tex.S;

        // 卵：白色小胶囊 + 4 根呼吸丝
        b = new M.Builder();
        M.ellipsoid(b, 0.11f, 0.26f, 0.11f, 14, 10);
        eggM = b.build(); eggM.tex = Tex.flat(0xF2EDE2);

        eggFil = M.limb(0.22f, 0.012f, 0.008f, 4); eggFil.tex = Tex.flat(0xE8E0D2);
    }

    // ================= 渲染 =================
    public void render(Scene sc) {
        if (stage == EGG) { renderEgg(sc); return; }
        if (stage == LARVA) { renderLarva(sc); return; }
        if (stage == PUPA) { renderPupa(sc); return; }
        renderAdult(sc);
    }

    private float[] body() {
        // 先俯仰对齐表面法线，再按 heading 旋转
        float[] m = M.rotY(heading);
        if (Math.abs(pitch) > 0.001f) m = M.mul(m, M.rotX(pitch));
        m = M.mul(M.trs(x, y, z), m);
        return m;
    }

    private void renderAdult(Scene sc) {
        float[] base = body();
        float sc0 = 1f;
        // 身体
        sc.add(head, M.mul(base, M.trs(0, 0.05f, -0.86f)), 0xFFFFFF, 1f, 0.22f, 0f, false);
        sc.add(eye, M.mul(base, M.mul(M.trs(-0.15f, 0.09f, -0.85f), M.rotY(0.30f))), 0xFFFFFF, 1f, 0.5f, 0f, false);
        sc.add(eye, M.mul(base, M.mul(M.trs(0.15f, 0.09f, -0.85f), M.rotY(-0.30f))), 0xFFFFFF, 1f, 0.5f, 0f, false);
        sc.add(thorax, M.mul(base, M.trs(0, 0, 0)), 0xFFFFFF, 1f, 0.16f, 0f, false);
        sc.add(scutellum, M.mul(base, M.mul(M.trs(0, 0.10f, 0.02f), M.scl(1f, 1f, 1f))), 0xFFFFFF, 1f, 0.3f, 0f, false);
        sc.add(thorax, M.mul(base, M.mul(M.trs(0, 0.02f, 0.26f), M.scl(0.56f, 0.56f, 0.34f))), 0xFFFFFF, 1f, 0.12f, 0f, false);
        sc.add(abdomen, M.mul(base, M.mul(M.trs(0, -0.01f, 0.62f), M.rotX(0.06f))), 0xFFFFFF, 1f, 0.13f, 0f, false);
        // 口器（取食时伸出）
        float pe = act == 2 ? 1f : 0.25f;
        sc.add(proboscis, M.mul(base, M.mul(M.mul(M.trs(0, -0.14f - 0.09f * pe, -1.02f), M.rotX(-0.5f + 0.6f * pe)), M.scl(1f, 1f + pe, 1f))), 0xFFFFFF, 1f, 0.4f, 0f, false);
        sc.add(antenna, M.mul(base, M.mul(M.trs(-0.09f, 0.20f, -0.99f), M.rotZ(0.5f))), 0xFFFFFF, 1f, 0.2f, 0f, false);
        sc.add(antenna, M.mul(base, M.mul(M.trs(0.09f, 0.20f, -0.99f), M.rotZ(-0.5f))), 0xFFFFFF, 1f, 0.2f, 0f, false);

        // 翅膀：开合 + 扇动
        float opening = 0.06f + 0.95f * wing;
        float flapA = 0.55f * (float) Math.sin(flap) * wing;
        for (int s = -1; s <= 1; s += 2) {
            float[] wm = M.mul(M.trs(s * 0.07f, 0.22f, -0.16f),
                    M.mul(M.rotY(s * (1.52f - opening * 1.40f)), M.mul(M.rotZ(s * flapA), M.rotX(0.16f - 0.5f * (1f - wing)))));
            sc.add(wingM, M.mul(base, wm), 0xFFFFFF, 0.5f, 0.75f, 0f, true);
        }

        // 刚毛
        float[][] br = {{-0.18f, 0.26f, -0.55f}, {0.18f, 0.26f, -0.55f}, {-0.22f, 0.24f, -0.25f}, {0.22f, 0.24f, -0.25f},
                {-0.14f, 0.27f, 0.00f}, {0.14f, 0.27f, 0.00f}, {0f, 0.22f, 0.10f}, {-0.09f, 0.18f, 0.18f}, {0.09f, 0.18f, 0.18f}};
        for (float[] pp : br) {
            sc.add(bristle, M.mul(base, M.mul(M.trs(pp[0], pp[1], pp[2]), M.rotX(0.4f))), 0xFFFFFF, 1f, 0.15f, 0f, false);
        }

        // 六足：三对，三角步态
        float ph = walkPhase;
        for (int i = 0; i < 3; i++) {
            for (int s = -1; s <= 1; s += 2) {
                boolean tripodA = ((i + (s > 0 ? 1 : 0)) % 2 == 0);
                float p = ph + (tripodA ? 0f : 3.14159f);
                float swing = (act == 1 || act == 3) ? (float) Math.sin(p) * 0.55f : 0f;
                float lift = (act == 1 || act == 3) ? Math.max(0f, (float) Math.sin(p + 1.2f)) * 0.35f : 0f;
                float fwd = (i - 1) * 0.26f;
                float out = s * (0.24f + 0.03f * i);
                float[] hip = M.mul(M.trs(out, -0.10f, fwd), M.mul(M.rotY(s * (0.42f + 0.16f * i)), M.mul(M.rotZ(s * (-0.70f + lift)), M.rotX(swing))));
                float[] femur = M.mul(base, M.mul(hip, M.mul(M.trs(0, 0, 0), M.scl(1f, 0.40f, 1f))));
                sc.add(legSeg, femur, 0xFFFFFF, 1f, 0.25f, 0f, false);
                float[] knee = M.mul(hip, M.mul(M.trs(0, -0.40f, 0), M.mul(M.rotX(-1.05f + swing * 0.4f), M.scl(1f, 0.38f, 1f))));
                sc.add(legSeg, M.mul(base, knee), 0xFFFFFF, 1f, 0.25f, 0f, false);
                float[] ankle = M.mul(knee, M.mul(M.trs(0, -0.38f, 0), M.mul(M.rotX(1.55f), M.scl(1f, 0.20f, 1f))));
                sc.add(tarsus, M.mul(base, ankle), 0xFFFFFF, 1f, 0.2f, 0f, false);
            }
        }
    }

    private void renderLarva(Scene sc) {
        float[] base = body();
        // 体节从前到后，越往后越细；有蠕动波
        int n = 11;
        float segLen = 0.24f * size;
        float bodyLen = segLen * n;
        for (int i = 0; i < n; i++) {
            float t = (float) i / (n - 1);
            float wave = (float) Math.sin(age * 5.5f - t * 4.2f) * 0.06f * (act == 1 ? 1f : 0.35f);
            float sx = (1.00f - 0.34f * t) * size;
            float sy = (1.00f - 0.24f * t) * size;
            float zz = -bodyLen * 0.5f + t * bodyLen;
            float yy = wave + (float) Math.sin(t * 3.1f) * 0.02f * size;
            sc.add(larvaSeg, M.mul(base, M.mul(M.trs(0, yy, zz), M.scl(sx * 0.9f, sy * 0.9f, segLen * 1.5f))), 0xFFFFFF, 0.94f, 0.5f, 0f, false);
        }
        // 口钩
        float[] hook = M.mul(base, M.trs(0, -0.02f * size, -bodyLen * 0.5f - 0.10f * size));
        sc.add(mouthHook, M.mul(hook, M.mul(M.rotX(-1.9f), M.scl(1f, 1f, 1f))), 0x303030, 1f, 0.6f, 0f, false);
        sc.add(mouthHook, M.mul(hook, M.mul(M.trs(0.08f * size, 0, 0), M.rotX(-1.9f))), 0x303030, 1f, 0.6f, 0f, false);
    }

    private void renderPupa(Scene sc) {
        float[] base = body();
        // 围蛹是横躺的：网格沿 +y 生成，绕 X 转 90° 让它沿身体轴，并抬高一个半径贴地
        sc.add(pupaM, M.mul(base, M.mul(M.trs(0, 0.55f, -1.5f), M.rotX(1.5708f))), 0xFFFFFF, 1f, 0.35f, 0f, false);
        // 前端两枚呼吸角
        sc.add(antenna, M.mul(base, M.mul(M.trs(-0.16f, 0.3f, -1.6f), M.rotZ(0.7f))), 0xFFFFFF, 1f, 0.3f, 0f, false);
        sc.add(antenna, M.mul(base, M.mul(M.trs(0.16f, 0.3f, -1.6f), M.rotZ(-0.7f))), 0xFFFFFF, 1f, 0.3f, 0f, false);
    }

    private void renderEgg(Scene sc) {
        float[] m = M.mul(M.trs(x, y + 0.22f, z), M.mul(M.rotY(heading), M.rotX(0.35f)));
        sc.add(eggM, m, 0xFFFFFF, 0.96f, 0.7f, 0f, false);
        for (int i = 0; i < 4; i++) {
            float a = i * 1.57f + 0.4f;
            sc.add(eggFil, M.mul(m, M.mul(M.trs((float) Math.cos(a) * 0.06f, 0.24f, (float) Math.sin(a) * 0.06f), M.rotZ((float) Math.cos(a) * 0.5f))), 0xFFFFFF, 0.9f, 0.4f, 0f, false);
        }
    }

    public void tick(float dt) {
        age += dt;
        if (act == 1 || act == 3) walkPhase += dt * (act == 3 ? 26f : 11f);
        if (wing > 0.02f) flap += dt * 190f;
    }
}
