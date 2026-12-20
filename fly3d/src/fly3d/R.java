package fly3d;

/**
 * 软件 3D 渲染器：透视相机 + z 缓冲 + Gouraud 着色（逐顶点光照）+ 双线性无关的最近邻纹理采样。
 * 选择软件渲染不是为了炫技，而是因为它在云主机上也能逐帧渲染出 PNG 让我真的看见画面、贴着问题改。
 */
public final class R {
    public int W, H;
    public int[] px;
    public float[] zb;

    public float[] vp = M.id();
    public float[] cam = new float[3];
    public float near = 0.25f;

    // 光照（方向为"指向光源"的单位向量）
    public float[] L0d = {0.45f, 0.72f, 0.52f};
    public float[] L0c = {1.10f, 1.02f, 0.90f};   // 窗口暖光
    public float[] L1d = {-0.55f, 0.35f, -0.6f};
    public float[] L1c = {0.28f, 0.33f, 0.42f};   // 房间冷补光
    public float[] skyC = {0.30f, 0.33f, 0.37f};
    public float[] gndC = {0.09f, 0.075f, 0.065f};

    private boolean postDone = false;
    public float[] fogC = {0.10f, 0.095f, 0.09f};
    public float fogDen = 0.00055f;

    // 背景
    public int bgTop = 0xFF23282E, bgBot = 0xFF0E1013;
    public boolean drawBg = true;

    // 统计
    public int drawnTris;
    private boolean useTex, texAlpha;
    private float alphaPass = 1f;
    private float texMeanR = 1f, texMeanG = 1f, texMeanB = 1f;

    // 每对象临时缓冲
    private float[] sx, sy, sz, cr, cg, cb, vx, vy, vz, nx, ny, nz, sA, av, uu, vv;
    private float[] cxv, cyv, czv, cwv;   // 裁剪空间坐标（近平面裁剪用）
    private int[] ctex; private int ctw, cth;
    private int cap;

    public R(int w, int h) {
        W = w; H = h;
        px = new int[w * h];
        zb = new float[w * h];
        cap = 4096;
        alloc(cap);
    }

    private void alloc(int n) {
        cap = n;
        sx = new float[n]; sy = new float[n]; sz = new float[n];
        cr = new float[n]; cg = new float[n]; cb = new float[n];
        vx = new float[n]; vy = new float[n]; vz = new float[n];
        nx = new float[n]; ny = new float[n]; nz = new float[n];
        sA = new float[n]; av = new float[n]; uu = new float[n]; vv = new float[n];
        cxv = new float[n]; cyv = new float[n]; czv = new float[n]; cwv = new float[n];
    }

    public void begin(float[] viewProj, float cx, float cy, float cz) {
        vp = viewProj;
        cam[0] = cx; cam[1] = cy; cam[2] = cz;
        java.util.Arrays.fill(zb, 0f);
        drawnTris = 0;
        postDone = false;
        if (drawBg) {
            int topR = (bgTop >> 16) & 255, topG = (bgTop >> 8) & 255, topB = bgTop & 255;
            int botR = (bgBot >> 16) & 255, botG = (bgBot >> 8) & 255, botB = bgBot & 255;
            for (int y = 0; y < H; y++) {
                float t = (float) y / (H - 1);
                int r = (int) (topR + (botR - topR) * t);
                int g = (int) (topG + (botG - topG) * t);
                int b = (int) (topB + (botB - topB) * t);
                int c = 0xFF000000 | (r << 16) | (g << 8) | b;
                int off = y * W;
                for (int x = 0; x < W; x++) px[off + x] = c;
            }
        }
    }

    /** 画一个网格；alpha<1 走混合（不写深度），twoSided 时不做背面剔除。 */
    public void draw(M.Mesh m, float[] model, int tint, float alpha, float shin, float emis, boolean twoSided) {
        int nv = m.nv;
        if (nv + 8 > cap) alloc(Math.max(nv * 2, nv + 8));
        float tr = ((tint >> 16) & 255) / 255f;
        float tg = ((tint >> 8) & 255) / 255f;
        float tb = (tint & 255) / 255f;
        int[] tex = m.tex;
        int tw = m.tw, th = m.th;
        if (tex != null && (tw <= 0 || th <= 0)) {
            int n = (int) Math.round(Math.sqrt(tex.length));
            tw = Math.max(1, n); th = Math.max(1, n);
        }

        // ---- 顶点处理 ----
        for (int i = 0; i < nv; i++) {
            float x = m.px[i], y = m.py[i], z = m.pz[i];
            float wx = model[0] * x + model[4] * y + model[8] * z + model[12];
            float wy = model[1] * x + model[5] * y + model[9] * z + model[13];
            float wz = model[2] * x + model[6] * y + model[10] * z + model[14];
            float nnx = model[0] * m.nx[i] + model[4] * m.ny[i] + model[8] * m.nz[i];
            float nny = model[1] * m.nx[i] + model[5] * m.ny[i] + model[9] * m.nz[i];
            float nnz = model[2] * m.nx[i] + model[6] * m.ny[i] + model[10] * m.nz[i];
            float nl = (float) Math.sqrt(nnx * nnx + nny * nny + nnz * nnz);
            if (nl > 1e-6f) { nnx /= nl; nny /= nl; nnz /= nl; }
            vx[i] = wx; vy[i] = wy; vz[i] = wz;
            nx[i] = nnx; ny[i] = nny; nz[i] = nnz;

            float cx = vp[0] * wx + vp[4] * wy + vp[8] * wz + vp[12];
            float cy = vp[1] * wx + vp[5] * wy + vp[9] * wz + vp[13];
            float cz = vp[2] * wx + vp[6] * wy + vp[10] * wz + vp[14];
            float cw = vp[3] * wx + vp[7] * wy + vp[11] * wz + vp[15];
            cxv[i] = cx; cyv[i] = cy; czv[i] = cz; cwv[i] = cw;
            if (cw < near) {
                sy[i] = 1e9f;                    // 投影留给近平面裁剪处理
            } else {
                float iw = 1f / cw;
                sx[i] = (cx * iw * 0.5f + 0.5f) * W;
                sy[i] = (1f - (cy * iw * 0.5f + 0.5f)) * H;
                sz[i] = iw;
            }

            // ---- 光照 ----
            float baseR = tr, baseG = tg, baseB = tb;
            uu[i] = m.tu[i] * tw; vv[i] = m.tv[i] * th;
            if (tex != null) {
                int u = (int) uu[i], v = (int) vv[i];
                u = ((u % tw) + tw) % tw; v = ((v % th) + th) % th;
                int c = tex[v * tw + u];
                baseR = ((c >> 16) & 255) / 255f;
                baseG = ((c >> 8) & 255) / 255f;
                baseB = (c & 255) / 255f;
            }
            float amb = 0.5f + 0.5f * nny;
            float ar = gndC[0] + (skyC[0] - gndC[0]) * amb;
            float ag = gndC[1] + (skyC[1] - gndC[1]) * amb;
            float ab = gndC[2] + (skyC[2] - gndC[2]) * amb;
            float d0 = nnx * L0d[0] + nny * L0d[1] + nnz * L0d[2];
            if (d0 < 0) d0 = 0;
            float d1 = nnx * L1d[0] + nny * L1d[1] + nnz * L1d[2];
            if (d1 < 0) d1 = 0;
            float lr = ar + L0c[0] * d0 + L1c[0] * d1;
            float lg = ag + L0c[1] * d0 + L1c[1] * d1;
            float lb = ab + L0c[2] * d0 + L1c[2] * d1;
            float r = baseR * lr, g = baseG * lg, b = baseB * lb;

            // 高光
            if (shin > 0f) {
                float ex = cam[0] - wx, ey = cam[1] - wy, ez = cam[2] - wz;
                float el = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
                if (el > 1e-4f) {
                    ex /= el; ey /= el; ez /= el;
                    float hx = L0d[0] + ex, hy = L0d[1] + ey, hz = L0d[2] + ez;
                    float hl = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);
                    float sp = (nnx * hx + nny * hy + nnz * hz) / Math.max(1e-4f, hl);
                    if (sp > 0f) {
                        float s = (float) Math.pow(sp, 24f) * shin;
                        r += s * L0c[0]; g += s * L0c[1]; b += s * L0c[2];
                    }
                }
            }
            r += emis; g += emis; b += emis;

            // 距离雾
            float dx = wx - cam[0], dy = wy - cam[1], dz = wz - cam[2];
            float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float f = 1f - (float) Math.exp(-dist * fogDen);
            if (f > 0.85f) f = 0.85f;
            r = r + (fogC[0] - r) * f;
            g = g + (fogC[1] - g) * f;
            b = b + (fogC[2] - b) * f;

            cr[i] = r; cg[i] = g; cb[i] = b;
            av[i] = alpha * (m.va != null ? m.va[i] : 1f);
        }

        // ---- 光栅化 ----
        ctex = tex; ctw = tw; cth = th;
        useTex = (tex != null);
        if (useTex && m.meanR < 0f) {
            // 纹理平均色：作为还原光照因子的基准（用单个顶点纹素会在大倍率下产生面片色差）
            long ar = 0, ag = 0, ab = 0; int cnt = 0;
            for (int i = 0; i < tex.length; i += 3) {
                int c0 = tex[i];
                ar += (c0 >> 16) & 255; ag += (c0 >> 8) & 255; ab += c0 & 255; cnt++;
            }
            m.meanR = (float) ar / cnt / 255f;
            m.meanG = (float) ag / cnt / 255f;
            m.meanB = (float) ab / cnt / 255f;
        }
        texMeanR = useTex ? m.meanR : 1f; texMeanG = useTex ? m.meanG : 1f; texMeanB = useTex ? m.meanB : 1f;
        texAlpha = m.alphaTex;
        int[] tri = m.tri;
        boolean blend = alpha < 0.999f;
        alphaPass = alpha;
        for (int k = 0; k < m.nt; k++) {
            int a = tri[k * 3], b = tri[k * 3 + 1], c = tri[k * 3 + 2];
            boolean ina = cwv[a] >= near, inb = cwv[b] >= near, inc = cwv[c] >= near;
            if (!ina && !inb && !inc) continue;
            if (!(ina && inb && inc)) {
                // 跨近平面的三角形：裁成 1~2 个，否则剪影处会缺一块
                emitClipped(a, b, c, ina, inb, inc, nv, twoSided, blend);
                continue;
            }
            // 背面剔除：用法线是否朝向相机判断（与三角形绕序无关，手写网格更稳）
            if (!twoSided && !blend) {
                float mx = (nx[a] + nx[b] + nx[c]) * 0.3333f;
                float my = (ny[a] + ny[b] + ny[c]) * 0.3333f;
                float mz = (nz[a] + nz[b] + nz[c]) * 0.3333f;
                float dx = cam[0] - vx[a], dy = cam[1] - vy[a], dz = cam[2] - vz[a];
                float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (dl < 1e-6f) dl = 1e-6f;
                // 只剔除明确背向的三角形：轮廓上的三角形 dot≈0，剔了会在剪影处留锯齿洞
                if ((mx * dx + my * dy + mz * dz) / dl < -0.35f) continue;   // 保守剔除：法线可能有偏差，宁多画
            }
            float area = (sx[b] - sx[a]) * (sy[c] - sy[a]) - (sx[c] - sx[a]) * (sy[b] - sy[a]);
            if (Math.abs(area) < 1e-6f) continue;
            raster(a, b, c, blend || texAlpha || av[a] < 0.999f || av[b] < 0.999f || av[c] < 0.999f, alpha);
        }
    }


    /** 用一个新顶点插值 p、q 之间 t 处的所有属性，并投影，返回其索引。 */
    private int mkVert(int p, int q, float t, int slot) {
        cxv[slot] = cxv[p] + (cxv[q] - cxv[p]) * t;
        cyv[slot] = cyv[p] + (cyv[q] - cyv[p]) * t;
        czv[slot] = czv[p] + (czv[q] - czv[p]) * t;
        cwv[slot] = cwv[p] + (cwv[q] - cwv[p]) * t;
        vx[slot] = vx[p] + (vx[q] - vx[p]) * t;
        vy[slot] = vy[p] + (vy[q] - vy[p]) * t;
        vz[slot] = vz[p] + (vz[q] - vz[p]) * t;
        nx[slot] = nx[p] + (nx[q] - nx[p]) * t;
        ny[slot] = ny[p] + (ny[q] - ny[p]) * t;
        nz[slot] = nz[p] + (nz[q] - nz[p]) * t;
        cr[slot] = cr[p] + (cr[q] - cr[p]) * t;
        cg[slot] = cg[p] + (cg[q] - cg[p]) * t;
        cb[slot] = cb[p] + (cb[q] - cb[p]) * t;
        av[slot] = av[p] + (av[q] - av[p]) * t;
        uu[slot] = uu[p] + (uu[q] - uu[p]) * t;
        vv[slot] = vv[p] + (vv[q] - vv[p]) * t;
        float iw = 1f / Math.max(1e-6f, cwv[slot]);
        sx[slot] = (cxv[slot] * iw * 0.5f + 0.5f) * W;
        sy[slot] = (1f - (cyv[slot] * iw * 0.5f + 0.5f)) * H;
        sz[slot] = iw;
        return slot;
    }

    private final int[] polyBuf = new int[4];

    /** 把跨近平面的三角形裁剪后重新光栅化（Sutherland–Hodgman，对 w>=near 平面）。 */
    private void emitClipped(int a, int b, int c, boolean ina, boolean inb, boolean inc,
                             int nvBase, boolean twoSided, boolean blend) {
        int[] v = {a, b, c};
        boolean[] in = {ina, inb, inc};
        int n = 0;
        int slot = nvBase;
        for (int i = 0; i < 3; i++) {
            int p = v[i], q = v[(i + 1) % 3];
            boolean pin = in[i], qin = in[(i + 1) % 3];
            if (pin) polyBuf[n++] = p;
            if (pin != qin) {
                float t = (near - cwv[p]) / (cwv[q] - cwv[p]);
                polyBuf[n++] = mkVert(p, q, t, slot++);
            }
        }
        if (n < 3) return;
        for (int i = 1; i + 1 < n; i++) {
            int x0 = polyBuf[0], x1 = polyBuf[i], x2 = polyBuf[i + 1];
            if (!twoSided && !blend) {
                float mx = (nx[x0] + nx[x1] + nx[x2]) * 0.3333f;
                float my = (ny[x0] + ny[x1] + ny[x2]) * 0.3333f;
                float mz = (nz[x0] + nz[x1] + nz[x2]) * 0.3333f;
                float dx = cam[0] - vx[x0], dy = cam[1] - vy[x0], dz = cam[2] - vz[x0];
                float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (dl < 1e-6f) dl = 1e-6f;
                if ((mx * dx + my * dy + mz * dz) / dl < -0.35f) continue;   // 保守剔除：法线可能有偏差，宁多画
            }
            float area = (sx[x1] - sx[x0]) * (sy[x2] - sy[x0]) - (sx[x2] - sx[x0]) * (sy[x1] - sy[x0]);
            if (Math.abs(area) < 1e-6f) continue;
            raster(x0, x1, x2, blend || texAlpha || av[x0] < 0.999f || av[x1] < 0.999f || av[x2] < 0.999f, alphaPass);
        }
    }

    private void raster(int a, int b, int c, boolean blend, float alpha0) {
        // 按 y 排序
        int t;
        if (sy[a] > sy[b]) { t = a; a = b; b = t; }
        if (sy[b] > sy[c]) { t = b; b = c; c = t; }
        if (sy[a] > sy[b]) { t = a; a = b; b = t; }
        float y0 = sy[a], y1 = sy[b], y2 = sy[c];
        int yStart = (int) Math.ceil(y0 - 0.5f);
        int yEnd = (int) Math.floor(y2 - 0.5f);
        if (yStart < 0) yStart = 0;
        if (yEnd > H - 1) yEnd = H - 1;
        if (yStart > yEnd) return;
        float x0 = sx[a], x1 = sx[b], x2 = sx[c];
        float z0 = sz[a], z1 = sz[b], z2 = sz[c];
        float ar = cr[a], ag = cg[a], ab = cb[a];
        float br = cr[b], bg = cg[b], bb = cb[b];
        float dr = cr[c], dg = cg[c], db = cb[c];
        float aa0 = av[a], aa1 = av[b], aa2 = av[c];
        float u0 = uu[a], u1 = uu[b], u2 = uu[c];
        float w0 = vv[a], w1 = vv[b], w2 = vv[c];
        float dyAC = (y2 - y0) < 1e-5f ? 1e-5f : (y2 - y0);
        float dyAB = (y1 - y0) < 1e-5f ? 1e-5f : (y1 - y0);
        float dyBC = (y2 - y1) < 1e-5f ? 1e-5f : (y2 - y1);
        for (int y = yStart; y <= yEnd; y++) {
            float yc = y + 0.5f;
            float tAC = (yc - y0) / dyAC;
            if (tAC < 0) tAC = 0; else if (tAC > 1) tAC = 1;
            float xa2 = x0 + (x2 - x0) * tAC;
            float za2 = z0 + (z2 - z0) * tAC;
            float ra2 = ar + (dr - ar) * tAC, ga2 = ag + (dg - ag) * tAC, ba2 = ab + (db - ab) * tAC;
            float aA = av[a] + (av[c] - av[a]) * tAC;
            float uA = u0 + (u2 - u0) * tAC, vA = w0 + (w2 - w0) * tAC;

            float xb2, zb2, rb2, gb2, bb2, aB, uB, vB;
            if (yc <= y1) {
                float tt = (yc - y0) / dyAB;
                if (tt < 0) tt = 0; else if (tt > 1) tt = 1;
                xb2 = x0 + (x1 - x0) * tt;
                zb2 = z0 + (z1 - z0) * tt;
                rb2 = ar + (br - ar) * tt; gb2 = ag + (bg - ag) * tt; bb2 = ab + (bb - ab) * tt;
                aB = av[a] + (av[b] - av[a]) * tt;
                uB = u0 + (u1 - u0) * tt; vB = w0 + (w1 - w0) * tt;
            } else {
                float tt = (yc - y1) / dyBC;
                if (tt < 0) tt = 0; else if (tt > 1) tt = 1;
                xb2 = x1 + (x2 - x1) * tt;
                zb2 = z1 + (z2 - z1) * tt;
                rb2 = br + (dr - br) * tt; gb2 = bg + (dg - bg) * tt; bb2 = bb + (db - bb) * tt;
                aB = av[b] + (av[c] - av[b]) * tt;
                uB = u1 + (u2 - u1) * tt; vB = w1 + (w2 - w1) * tt;
            }
            float xl = xa2, xr = xb2, zl = za2, zr = zb2;
            float rl = ra2, gl = ga2, bl = ba2, rr = rb2, gr = gb2, bl2 = bb2;
            float al0 = aA, al1 = aB, uL = uA, uR = uB, vL = vA, vR = vB;
            if (xl > xr) {
                float f = xl; xl = xr; xr = f;
                f = zl; zl = zr; zr = f;
                f = rl; rl = rr; rr = f;
                f = al0; al0 = al1; al1 = f;
                f = uL; uL = uR; uR = f;
                f = vL; vL = vR; vR = f;
                f = gl; gl = gr; gr = f;
                f = bl; bl = bl2; bl2 = f;
            }
            int ix0 = (int) Math.ceil(xl - 0.5f);
            int ix1 = (int) Math.floor(xr - 0.5f);
            if (ix0 < 0) ix0 = 0;
            if (ix1 > W - 1) ix1 = W - 1;
            if (ix0 > ix1) continue;
            float dxs = (xr - xl);
            float inv = dxs > 1e-6f ? 1f / dxs : 0f;
            int rowOff = y * W;
            for (int x = ix0; x <= ix1; x++) {
                float ts = ((x + 0.5f) - xl) * inv;
                if (ts < 0) ts = 0; else if (ts > 1) ts = 1;
                float z = zl + (zr - zl) * ts;
                int idx = rowOff + x;
                if (z <= zb[idx]) continue;
                float r = rl + (rr - rl) * ts;
                float g = gl + (gr - gl) * ts;
                float b2v = bl + (bl2 - bl) * ts;
                float aHere = al0 + (al1 - al0) * ts;
                float uHere = uL + (uR - uL) * ts, vHere = vL + (vR - vL) * ts;
                if (useTex && ctex != null) {
                    // 逐像素纹素 × 逐顶点光照（光照在顶点上已含纹理色，这里用比值还原光照因子）
                    // 双线性采样：近景（果蝇视角）纹素会被放大上百倍，最近邻会变成大色块
                    int fx = (int) Math.floor(uHere), fy = (int) Math.floor(vHere);
                    float fu = uHere - fx, fv = vHere - fy;
                    int tx0 = fx % ctw; if (tx0 < 0) tx0 += ctw;
                    int tx1 = tx0 + 1 >= ctw ? 0 : tx0 + 1;
                    int ty0 = fy % cth; if (ty0 < 0) ty0 += cth;
                    int ty1 = ty0 + 1 >= cth ? 0 : ty0 + 1;
                    int c00 = ctex[ty0 * ctw + tx0], c10 = ctex[ty0 * ctw + tx1];
                    int c01 = ctex[ty1 * ctw + tx0], c11 = ctex[ty1 * ctw + tx1];
                    float w00 = (1 - fu) * (1 - fv), w10 = fu * (1 - fv), w01 = (1 - fu) * fv, w11 = fu * fv;
                    if (texAlpha) {
                        float aa = (((c00 >>> 24) & 255) * w00 + ((c10 >>> 24) & 255) * w10
                                + ((c01 >>> 24) & 255) * w01 + ((c11 >>> 24) & 255) * w11) / 255f;
                        aHere *= aa;
                    }
                    float pr = (((c00 >> 16) & 255) * w00 + ((c10 >> 16) & 255) * w10
                            + ((c01 >> 16) & 255) * w01 + ((c11 >> 16) & 255) * w11) / 255f;
                    float pg = (((c00 >> 8) & 255) * w00 + ((c10 >> 8) & 255) * w10
                            + ((c01 >> 8) & 255) * w01 + ((c11 >> 8) & 255) * w11) / 255f;
                    float pb = ((c00 & 255) * w00 + (c10 & 255) * w10
                            + (c01 & 255) * w01 + (c11 & 255) * w11) / 255f;
                    float bpr = texMeanR, bpg = texMeanG, bpb = texMeanB;
                    // 用亮度比还原光照因子：逐通道比值会在暗纹素上爆炸（出现亮斑），必须夹住
                    float lbase = 0.30f * bpr + 0.59f * bpg + 0.11f * bpb;
                    float lpix = 0.30f * r + 0.59f * g + 0.11f * b2v;
                    float kk = lbase > 0.06f ? lpix / lbase : 1f;
                    if (kk > 2.4f) kk = 2.4f; else if (kk < 0.35f) kk = 0.35f;
                    r = pr * kk; g = pg * kk; b2v = pb * kk;
                }
                // 必须在纹理混合之后再转 8 位，否则纹理细节会被丢掉
                int ir = (int) (r * 255f); if (ir < 0) ir = 0; else if (ir > 255) ir = 255;
                int ig = (int) (g * 255f); if (ig < 0) ig = 0; else if (ig > 255) ig = 255;
                int ib = (int) (b2v * 255f); if (ib < 0) ib = 0; else if (ib > 255) ib = 255;
                if (blend) {
                    float alpha = aHere;
                    int d = px[idx];
                    int dr0 = (d >> 16) & 255, dg0 = (d >> 8) & 255, db0 = d & 255;
                    ir = (int) (ir * alpha + dr0 * (1 - alpha));
                    ig = (int) (ig * alpha + dg0 * (1 - alpha));
                    ib = (int) (ib * alpha + db0 * (1 - alpha));
                } else {
                    zb[idx] = z;
                }
                px[idx] = 0xFF000000 | (ir << 16) | (ig << 8) | ib;
                drawnTris++;
            }
        }
    }

    /** 输出到 ARGB 数组（给 Bitmap.setPixels 用）。 */
    /** 收尾后处理：暗角 + 轻微胶片曲线。每帧只做一次。 */
    public void finish() {
        if (postDone) return;
        postDone = true;
        float hw = W * 0.5f, hh = H * 0.5f;
        float inv = 1f / (hw * hw + hh * hh);
        for (int y = 0; y < H; y++) {
            float dy = (y - hh) * 1.06f;
            int off = y * W;
            for (int x = 0; x < W; x++) {
                float dx = (x - hw) * 1.06f;
                int c = px[off + x];
                float rr = (dx * dx + dy * dy) * inv;
                float vig = 1f - 0.34f * rr;
                int R2 = (int) (((c >> 16) & 255) * vig);
                int G2 = (int) (((c >> 8) & 255) * vig);
                int B2 = (int) ((c & 255) * vig);
                // 高光轻压、暗部提一点，避免死白
                R2 = R2 - (R2 * R2 >> 9);
                G2 = G2 - (G2 * G2 >> 9);
                B2 = B2 - (B2 * B2 >> 9);
                px[off + x] = 0xFF000000 | (R2 << 16) | (G2 << 8) | B2;
            }
        }
    }

    public int[] pixels() { return px; }
}
