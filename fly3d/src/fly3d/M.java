package fly3d;

/** 4x4 矩阵（列主序）、向量、噪声、网格构建。全部与平台无关，可在 JVM 上跑。 */
public final class M {

    // ---------------- 矩阵 ----------------
    public static float[] id() {
        float[] m = new float[16];
        m[0] = m[5] = m[10] = m[15] = 1f;
        return m;
    }

    public static void copy(float[] d, float[] s) { System.arraycopy(s, 0, d, 0, 16); }

    /** 4x4 逆矩阵（同一个列主序约定），用于屏幕点反投影到世界。 */
    public static float[] inv(float[] m) {
        double[] a = new double[16];
        for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) a[r * 4 + c] = m[c * 4 + r];
        double[] d = new double[16];
        for (int i = 0; i < 4; i++) d[i * 4 + i] = 1;
        for (int col = 0; col < 4; col++) {
            int piv = col;
            for (int r = col + 1; r < 4; r++) if (Math.abs(a[r * 4 + col]) > Math.abs(a[piv * 4 + col])) piv = r;
            if (Math.abs(a[piv * 4 + col]) < 1e-12) return null;
            if (piv != col) {
                for (int k = 0; k < 4; k++) {
                    double t = a[col * 4 + k]; a[col * 4 + k] = a[piv * 4 + k]; a[piv * 4 + k] = t;
                    t = d[col * 4 + k]; d[col * 4 + k] = d[piv * 4 + k]; d[piv * 4 + k] = t;
                }
            }
            double f = a[col * 4 + col];
            for (int k = 0; k < 4; k++) { a[col * 4 + k] /= f; d[col * 4 + k] /= f; }
            for (int r = 0; r < 4; r++) {
                if (r == col) continue;
                double g = a[r * 4 + col];
                if (g == 0) continue;
                for (int k = 0; k < 4; k++) { a[r * 4 + k] -= g * a[col * 4 + k]; d[r * 4 + k] -= g * d[col * 4 + k]; }
            }
        }
        float[] out = new float[16];
        for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) out[c * 4 + r] = (float) d[r * 4 + c];
        return out;
    }

    public static float[] mul(float[] a, float[] b) {  // a*b
        float[] o = new float[16];
        mul(o, a, b);
        return o;
    }

    public static void mul(float[] o, float[] a, float[] b) {
        for (int c = 0; c < 4; c++) {
            int ci = c * 4;
            float b0 = b[ci], b1 = b[ci + 1], b2 = b[ci + 2], b3 = b[ci + 3];
            o[ci]     = a[0] * b0 + a[4] * b1 + a[8]  * b2 + a[12] * b3;
            o[ci + 1] = a[1] * b0 + a[5] * b1 + a[9]  * b2 + a[13] * b3;
            o[ci + 2] = a[2] * b0 + a[6] * b1 + a[10] * b2 + a[14] * b3;
            o[ci + 3] = a[3] * b0 + a[7] * b1 + a[11] * b2 + a[15] * b3;
        }
    }

    public static float[] trs(float tx, float ty, float tz) {
        float[] m = id();
        m[12] = tx; m[13] = ty; m[14] = tz;
        return m;
    }

    public static float[] scl(float x, float y, float z) {
        float[] m = id();
        m[0] = x; m[5] = y; m[10] = z;
        return m;
    }

    public static float[] rotX(float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        float[] m = id();
        m[5] = c; m[6] = s; m[9] = -s; m[10] = c;
        return m;
    }

    public static float[] rotY(float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        float[] m = id();
        m[0] = c; m[2] = -s; m[8] = s; m[10] = c;
        return m;
    }

    public static float[] rotZ(float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        float[] m = id();
        m[0] = c; m[1] = s; m[4] = -s; m[5] = c;
        return m;
    }

    public static float[] persp(float fovyDeg, float aspect, float near, float far) {
        float f = 1f / (float) Math.tan(Math.toRadians(fovyDeg) * 0.5);
        float[] m = new float[16];
        m[0] = f / aspect;
        m[5] = f;
        m[10] = (far + near) / (near - far);
        m[11] = -1f;
        m[14] = 2f * far * near / (near - far);
        return m;
    }

    public static float[] lookAt(float ex, float ey, float ez, float cx, float cy, float cz, float ux, float uy, float uz) {
        float fx = cx - ex, fy = cy - ey, fz = cz - ez;
        float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
        if (fl < 1e-6f) { fl = 1f; fz = -1f; }
        fx /= fl; fy /= fl; fz /= fl;
        float sx = fy * uz - fz * uy, sy = fz * ux - fx * uz, sz = fx * uy - fy * ux;
        float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (sl < 1e-6f) { sx = 1f; sy = 0f; sz = 0f; sl = 1f; }
        sx /= sl; sy /= sl; sz /= sl;
        float vx = sy * fz - sz * fy, vy = sz * fx - sx * fz, vz = sx * fy - sy * fx;
        float[] m = new float[16];
        m[0] = sx; m[4] = sy; m[8] = sz;
        m[1] = vx; m[5] = vy; m[9] = vz;
        m[2] = -fx; m[6] = -fy; m[10] = -fz;
        m[12] = -(sx * ex + sy * ey + sz * ez);
        m[13] = -(vx * ex + vy * ey + vz * ez);
        m[14] = (fx * ex + fy * ey + fz * ez);
        m[15] = 1f;
        return m;
    }

    /** 变换点（含透视除法前的 w）。 */
    public static void xformP(float[] m, float x, float y, float z, float[] out) {
        out[0] = m[0] * x + m[4] * y + m[8] * z + m[12];
        out[1] = m[1] * x + m[5] * y + m[9] * z + m[13];
        out[2] = m[2] * x + m[6] * y + m[10] * z + m[14];
        out[3] = m[3] * x + m[7] * y + m[11] * z + m[15];
    }

    // ---------------- 噪声 ----------------
    public static float hash(int x, int y, int seed) {
        int h = x * 374761393 + y * 668265263 + seed * 2147483647;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFF) / 16777215f;
    }

    /** 值噪声，带双线性插值。 */
    public static float vnoise(float x, float y, int seed) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
        float fx = x - xi, fy = y - yi;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        float a = hash(xi, yi, seed), b = hash(xi + 1, yi, seed);
        float c = hash(xi, yi + 1, seed), d = hash(xi + 1, yi + 1, seed);
        return (a + (b - a) * fx) * (1 - fy) + (c + (d - c) * fx) * fy;
    }

    public static float fbm(float x, float y, int seed, int oct) {
        float s = 0f, a = 0.5f, t = 1f;
        for (int i = 0; i < oct; i++) {
            s += a * vnoise(x * t, y * t, seed + i * 31);
            t *= 2.03f;
            a *= 0.5f;
        }
        return s;
    }

    public static float clamp(float v, float a, float b) { return v < a ? a : (v > b ? b : v); }
    public static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    // ---------------- 网格 ----------------
    public static final class Mesh {
        public int nv, nt;
        public float[] px, py, pz, nx, ny, nz, tu, tv, va;
        public int[] tri;
        public int[] tex;
        public int tw, th;
        public boolean alphaTex;
        public float meanR = -1f, meanG, meanB;   // 纹理平均色（延迟计算的缓存）
        public Mesh(int nv, int nt, boolean uv) {
            this.nv = 0; this.nt = 0;
            px = new float[nv]; py = new float[nv]; pz = new float[nv];
            nx = new float[nv]; ny = new float[nv]; nz = new float[nv];
            tu = new float[nv]; tv = new float[nv]; va = new float[nv];
            java.util.Arrays.fill(va, 1f);
            tri = new int[nt * 3];
            this.tw = 0;
        }
        public void trim() {
            if (px.length == nv) return;
            px = java.util.Arrays.copyOf(px, nv); py = java.util.Arrays.copyOf(py, nv); pz = java.util.Arrays.copyOf(pz, nv);
            nx = java.util.Arrays.copyOf(nx, nv); ny = java.util.Arrays.copyOf(ny, nv); nz = java.util.Arrays.copyOf(nz, nv);
            tu = java.util.Arrays.copyOf(tu, nv); tv = java.util.Arrays.copyOf(tv, nv);
            va = java.util.Arrays.copyOf(va, nv);
            tri = java.util.Arrays.copyOf(tri, nt * 3);
        }
    }

    /** 构建器：动态增长，最后 build() 得到紧凑网格。 */
    public static final class Builder {
        float[] px = new float[1024], py = new float[1024], pz = new float[1024];
        float[] nx = new float[1024], ny = new float[1024], nz = new float[1024];
        float[] tu = new float[1024], tv = new float[1024], va = new float[1024];
        int[] tri = new int[2048];
        int nv = 0, nt = 0;
        public int tw, th;
        public int[] tex;
        public boolean alphaTex;

        public void tex(int[] t, int w, int h) { tex = t; tw = w; th = h; }

        void ensureV(int n) {
            if (nv + n <= px.length) return;
            int cap = Math.max(px.length * 2, nv + n);
            px = java.util.Arrays.copyOf(px, cap); py = java.util.Arrays.copyOf(py, cap); pz = java.util.Arrays.copyOf(pz, cap);
            nx = java.util.Arrays.copyOf(nx, cap); ny = java.util.Arrays.copyOf(ny, cap); nz = java.util.Arrays.copyOf(nz, cap);
            tu = java.util.Arrays.copyOf(tu, cap); tv = java.util.Arrays.copyOf(tv, cap); va = java.util.Arrays.copyOf(va, cap);
        }

        void ensureT(int n) {
            if ((nt + n) * 3 <= tri.length) return;
            tri = java.util.Arrays.copyOf(tri, Math.max(tri.length * 2, (nt + n) * 3));
        }

        public int v(float x, float y, float z, float a, float b, float c, float u, float w) {
            ensureV(1);
            px[nv] = x; py[nv] = y; pz[nv] = z;
            nx[nv] = a; ny[nv] = b; nz[nv] = c;
            tu[nv] = u; tv[nv] = w; va[nv] = 1f;
            return nv++;
        }

        public void t(int a, int b, int c) {
            ensureT(1);
            tri[nt * 3] = a; tri[nt * 3 + 1] = b; tri[nt * 3 + 2] = c;
            nt++;
        }

        public Mesh build() {
            Mesh m = new Mesh(nv, nt, true);
            System.arraycopy(px, 0, m.px, 0, nv); System.arraycopy(py, 0, m.py, 0, nv); System.arraycopy(pz, 0, m.pz, 0, nv);
            System.arraycopy(nx, 0, m.nx, 0, nv); System.arraycopy(ny, 0, m.ny, 0, nv); System.arraycopy(nz, 0, m.nz, 0, nv);
            System.arraycopy(tu, 0, m.tu, 0, nv); System.arraycopy(tv, 0, m.tv, 0, nv);
            System.arraycopy(va, 0, m.va, 0, nv);
            System.arraycopy(tri, 0, m.tri, 0, nt * 3);
            m.nv = nv; m.nt = nt; m.tex = tex; m.tw = tw; m.th = th; m.alphaTex = alphaTex;
            return m;
        }
    }

    /** 椭球（rx,ry,rz）。 */
    public static void ellipsoid(Builder b, float rx, float ry, float rz, int seg, int ring) {
        int base = b.nv;
        for (int i = 0; i <= ring; i++) {
            float v = (float) i / ring;
            float phi = (float) (Math.PI * v);        // 0..pi
            float sp = (float) Math.sin(phi), cp = (float) Math.cos(phi);
            for (int j = 0; j <= seg; j++) {
                float u = (float) j / seg;
                float th = (float) (2 * Math.PI * u);
                float sx = (float) Math.sin(th) * sp, sy = cp, sz = (float) Math.cos(th) * sp;
                float x = rx * sx, y = ry * sy, z = rz * sz;
                // 法线按椭球梯度
                float nx = sx / Math.max(1e-4f, rx), ny = sy / Math.max(1e-4f, ry), nz = sz / Math.max(1e-4f, rz);
                float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                b.v(x, y, z, nx / nl, ny / nl, nz / nl, u, v);
            }
        }
        for (int i = 0; i < ring; i++) {
            for (int j = 0; j < seg; j++) {
                int a = base + i * (seg + 1) + j;
                int c = a + seg + 1;
                b.t(a, c, a + 1);
                b.t(a + 1, c, c + 1);
            }
        }
    }

    /** 管（沿路径），r0..r1 半径渐变，两端是否封口。 */
    public static void tube(Builder b, float[][] path, float[] radii, int seg, boolean cap) {
        int n = path.length;
        int base = b.nv;
        float[] prevT = new float[3];
        for (int i = 0; i < n; i++) {
            float[] p = path[i];
            float[] pa = path[Math.max(0, i - 1)], pb = path[Math.min(n - 1, i + 1)];
            float tx = pb[0] - pa[0], ty = pb[1] - pa[1], tz = pb[2] - pa[2];
            float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (tl < 1e-6f) { tl = 1f; }
            tx /= tl; ty /= tl; tz /= tl;
            // 任取一个与切线不平行的参考向量
            float rxx = 0, rxy = 0, rxz = 0;
            if (Math.abs(ty) < 0.9f) { rxx = 0; rxy = 1; rxz = 0; } else { rxx = 1; rxy = 0; rxz = 0; }
            float sx = rxy * tz - rxz * ty, sy = rxz * tx - rxx * tz, sz = rxx * ty - rxy * tx;
            float sl = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
            sx /= sl; sy /= sl; sz /= sl;
            float ux = ty * sz - tz * sy, uy = tz * sx - tx * sz, uz = tx * sy - ty * sx;
            float r = radii[i];
            for (int j = 0; j <= seg; j++) {
                float a = (float) (2 * Math.PI * j / seg);
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                float nx = ca * sx + sa * ux, ny = ca * sy + sa * uy, nz = ca * sz + sa * uz;
                b.v(p[0] + nx * r, p[1] + ny * r, p[2] + nz * r, nx, ny, nz, (float) j / seg, (float) i / (n - 1));
            }
        }
        for (int i = 0; i < n - 1; i++) {
            for (int j = 0; j < seg; j++) {
                int a = base + i * (seg + 1) + j;
                int c = a + seg + 1;
                b.t(a, c, a + 1);
                b.t(a + 1, c, c + 1);
            }
        }
        if (cap) {
            // 端盖
            int[] ends = {0, n - 1};
            for (int e = 0; e < 2; e++) {
                int i = ends[e];
                float[] p = path[i];
                float[] pa = path[Math.max(0, i - 1)], pb = path[Math.min(n - 1, i + 1)];
                float dx = pb[0] - pa[0], dy = pb[1] - pa[1], dz = pb[2] - pa[2];
                float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                dx /= dl; dy /= dl; dz /= dl;
                if (e == 0) { dx = -dx; dy = -dy; dz = -dz; }
                int c0 = b.v(p[0] + dx * radii[i] * 0.35f, p[1] + dy * radii[i] * 0.35f, p[2] + dz * radii[i] * 0.35f, dx, dy, dz, 0.5f, e);
                int ring0 = base + i * (seg + 1);
                for (int j = 0; j < seg; j++) {
                    if (e == 0) b.t(c0, ring0 + j + 1, ring0 + j);
                    else b.t(c0, ring0 + j, ring0 + j + 1);
                }
            }
        }
    }

    /** 沿两点的圆柱（半径可两端不同）。 */
    public static void cyl(Builder b, float[] a, float[] c, float ra, float rc, int seg, boolean cap) {
        float[][] path = new float[2][];
        path[0] = a; path[1] = c;
        tube(b, path, new float[]{ra, rc}, seg, cap);
    }

    /** 轴对齐的盒子（中心原点）。 */
    public static void box(Builder b, float hx, float hy, float hz) {
        // 每个面显式给出 4 个角（逆时针，朝外）
        float[][] P = {
            {-1,-1, 1}, { 1,-1, 1}, { 1, 1, 1}, {-1, 1, 1},   // +z
            { 1,-1,-1}, {-1,-1,-1}, {-1, 1,-1}, { 1, 1,-1},   // -z
            { 1,-1, 1}, { 1,-1,-1}, { 1, 1,-1}, { 1, 1, 1},   // +x
            {-1,-1,-1}, {-1,-1, 1}, {-1, 1, 1}, {-1, 1,-1},   // -x
            {-1, 1, 1}, { 1, 1, 1}, { 1, 1,-1}, {-1, 1,-1},   // +y
            {-1,-1,-1}, { 1,-1,-1}, { 1,-1, 1}, {-1,-1, 1}    // -y
        };
        float[][] N = {{0,0,1},{0,0,-1},{1,0,0},{-1,0,0},{0,1,0},{0,-1,0}};
        for (int f = 0; f < 6; f++) {
            int i0 = b.nv;
            for (int k = 0; k < 4; k++) {
                float[] p = P[f * 4 + k];
                b.v(p[0] * hx, p[1] * hy, p[2] * hz, N[f][0], N[f][1], N[f][2],
                        (k == 1 || k == 2) ? 1f : 0f, (k >= 2) ? 1f : 0f);
            }
            b.t(i0, i0 + 1, i0 + 2); b.t(i0, i0 + 2, i0 + 3);
        }
    }

    /** 细长条（用作腿段/毛），沿 -y 生长，长度 len。 */
    public static Mesh limb(float len, float r0, float r1, int seg) {
        Builder b = new Builder();
        float[][] path = {{0, 0, 0}, {0, -len * 0.5f, 0}, {0, -len, 0}};
        tube(b, path, new float[]{r0, (r0 + r1) * 0.5f, r1}, seg, true);
        return b.build();
    }

    /** 旋转体：profile 为 (r, y) 序列，绕 y 轴。 */
    public static void lathe(Builder b, float[][] profile, int seg) {
        int n = profile.length;
        int base = b.nv;
        for (int i = 0; i < n; i++) {
            float r = profile[i][0], y = profile[i][1];
            float[] prev = profile[Math.max(0, i - 1)], next = profile[Math.min(n - 1, i + 1)];
            float dr = next[0] - prev[0], dy = next[1] - prev[1];
            // 2D 法线 (dy, -dr) 归一
            float nl = (float) Math.sqrt(dr * dr + dy * dy);
            if (nl < 1e-6f) nl = 1f;
            float nr = dy / nl, nyv = -dr / nl;
            for (int j = 0; j <= seg; j++) {
                float a = (float) (2 * Math.PI * j / seg);
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                b.v(r * ca, y, r * sa, nr * ca, nyv, nr * sa, (float) j / seg, (float) i / (n - 1));
            }
        }
        for (int i = 0; i < n - 1; i++) {
            for (int j = 0; j < seg; j++) {
                int a = base + i * (seg + 1) + j;
                int c = a + seg + 1;
                b.t(a, c, a + 1);
                b.t(a + 1, c, c + 1);
            }
        }
    }

    /** 平面（中心原点，法线 +y）。 */
    public static void plane(Builder b, float sx, float sz, int div) {
        int base = b.nv;
        for (int i = 0; i <= div; i++) {
            for (int j = 0; j <= div; j++) {
                float u = (float) i / div, w = (float) j / div;
                b.v(-sx + 2 * sx * u, 0, -sz + 2 * sz * w, 0, 1, 0, u * 2f, w * 2f);
            }
        }
        for (int i = 0; i < div; i++) {
            for (int j = 0; j < div; j++) {
                int a = base + i * (div + 1) + j;
                int c = a + div + 1;
                b.t(a, a + 1, c);
                b.t(a + 1, c + 1, c);
            }
        }
    }

    /** 圆盘（中心原点，法线 +y），半径内同心。 */
    public static void disk(Builder b, float r, int seg) {
        int c0 = b.v(0, 0, 0, 0, 1, 0, 0.5f, 0.5f);
        int base = b.nv;
        for (int j = 0; j <= seg; j++) {
            float a = (float) (2 * Math.PI * j / seg);
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            b.v(r * ca, 0, r * sa, 0, 1, 0, 0.5f + 0.5f * ca, 0.5f + 0.5f * sa);
        }
        for (int j = 0; j < seg; j++) b.t(c0, base + j, base + j + 1);
    }

    /** 柔和阴影盘：中心 alpha=a0，边缘 0，贴在地面。 */
    public static void shadowDisk(Builder b, float r, float a0, int seg) {
        int c0 = b.v(0, 0, 0, 0, 1, 0, 0.5f, 0.5f);
        b.va[c0] = a0;
        int base = b.nv;
        int rings = 3;
        for (int k = 1; k <= rings; k++) {
            float rr = r * k / rings;
            float al = a0 * (1f - (float) k / rings) * 0.85f;
            for (int j = 0; j <= seg; j++) {
                float ang = (float) (2 * Math.PI * j / seg);
                int id = b.v(rr * (float) Math.cos(ang), 0, rr * (float) Math.sin(ang), 0, 1, 0, 0.5f, 0.5f);
                b.va[id] = al;
            }
        }
        int ring0 = base;
        for (int j = 0; j < seg; j++) b.t(c0, ring0 + j, ring0 + j + 1);
        for (int k = 1; k < rings; k++) {
            int r0 = ring0 + (k - 1) * (seg + 1), r1 = ring0 + k * (seg + 1);
            for (int j = 0; j < seg; j++) {
                b.t(r0 + j, r1 + j, r0 + j + 1);
                b.t(r0 + j + 1, r1 + j, r1 + j + 1);
            }
        }
    }

    /** 双面四边形（用于翅膀/叶片）。 */
    public static void quad2(Builder b, float x0, float z0, float x1, float z1, float nx, float ny, float nz) {
        int a = b.v(x0, 0, z0, nx, ny, nz, 0, 0);
        int c = b.v(x1, 0, z0, nx, ny, nz, 1, 0);
        int d = b.v(x1, 0, z1, nx, ny, nz, 1, 1);
        int e = b.v(x0, 0, z1, nx, ny, nz, 0, 1);
        b.t(a, c, d); b.t(a, d, e);
        b.t(a, d, c); b.t(a, e, d);
    }
}
