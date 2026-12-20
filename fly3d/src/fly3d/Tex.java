package fly3d;

/** 程序化纹理：全部按需生成，不占安装包体积。 */
public final class Tex {
    public static final int S = 128;

    public static int[] marble() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float u = x / (float) S, v = y / (float) S;
                float grain = M.fbm(u * 20f, v * 20f, 11, 3);
                float fine = M.fbm(u * 64f, v * 64f, 12, 2);
                float micro = (M.hash(x, y, 31) - 0.5f) * 0.045f;
                // 大理石纹：细而深的一层脉络 + 淡的一层底纹
                float w1 = (float) Math.sin((u * 3.2f + v * 1.1f) * 6.2832f + grain * 4.6f);
                float vein1 = (float) Math.pow(Math.abs(w1), 0.30);
                float w2 = (float) Math.sin((u * 7.4f - v * 3.6f) * 6.2832f + grain * 2.2f);
                float vein2 = (float) Math.pow(Math.abs(w2), 0.12);
                float base = 0.60f - 0.16f * (1f - vein1) - 0.05f * (1f - vein2)
                        + 0.05f * fine + micro;
                if (M.hash(x, y, 13) > 0.975f) base *= 0.80f;
                int r = (int) (M.clamp(base * 1.00f, 0, 1) * 255);
                int g = (int) (M.clamp(base * 0.988f, 0, 1) * 255);
                int b = (int) (M.clamp(base * 0.972f, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    public static int[] wood() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float u = x / 16f, v = y / 40f;
                float rings = (float) Math.sin((v * 8f + M.fbm(u * 2f, v, 3, 3) * 2.2f) * 3.14f);
                float g = 0.52f + 0.16f * rings + 0.1f * M.fbm(u * 6f, v * 6f, 7, 3);
                int r = (int) (M.clamp(g * 1.25f, 0, 1) * 255);
                int gg = (int) (M.clamp(g * 0.86f, 0, 1) * 255);
                int b = (int) (M.clamp(g * 0.55f, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (gg << 8) | b;
            }
        }
        return t;
    }

    public static int[] apple() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float u = x / (float) S, v = y / (float) S;
                float streak = M.fbm(u * 26f, v * 3f, 21, 4);
                float fine = M.fbm(u * 70f, v * 70f, 22, 2);
                float speck = M.hash(x * 3, y * 3, 5) > 0.965f ? 0.45f : 1f;
                float dot = M.hash(x / 2, y / 2, 9) > 0.992f ? 0.55f : 1f;   // 果皮上的小点
                float base = 0.60f + 0.30f * streak + 0.07f * fine;
                int r = (int) (M.clamp(base * 0.96f * speck * dot, 0, 1) * 255);
                int g = (int) (M.clamp(base * 0.16f * speck * dot, 0, 1) * 255);
                int b = (int) (M.clamp(base * 0.18f * speck * dot, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    public static int[] banana() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float u = x / (float) S, v = y / (float) S;
                float rib = (float) Math.pow(Math.abs(Math.sin(u * 3.14159f * 5f)), 20f) * 0.22f;
                float n = M.fbm(u * 6f, v * 6f, 31, 3);
                float freck = M.hash(x, y, 9) > 0.985f ? 0.45f : 1f;
                float base = (0.86f + 0.10f * n - rib) * freck;
                int r = (int) (M.clamp(base * 1.02f, 0, 1) * 255);
                int g = (int) (M.clamp(base * 0.93f, 0, 1) * 255);
                int b = (int) (M.clamp(base * 0.44f, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    public static int[] grape() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float u = x / (float) S, v = y / (float) S;
                float n = M.fbm(u * 10f, v * 10f, 41, 4);
                float bloom = 0.72f + 0.52f * n;   // 果霜
                int r = (int) (M.clamp(0.30f * bloom, 0, 1) * 255);
                int g = (int) (M.clamp(0.16f * bloom, 0, 1) * 255);
                int b = (int) (M.clamp(0.34f * bloom, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    public static int[] pit() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float u = x / 10f, v = y / 10f;
                float ridge = (float) Math.abs(Math.sin((u + M.fbm(u, v, 61, 3) * 1.6f) * 6.2f));
                ridge = (float) Math.pow(ridge, 2.2f);
                float base = 0.34f + 0.20f * ridge + 0.10f * M.fbm(u * 4f, v * 4f, 63, 3);
                int r = (int) (M.clamp(base * 1.15f, 0, 1) * 255);
                int g = (int) (M.clamp(base * 0.78f, 0, 1) * 255);
                int b = (int) (M.clamp(base * 0.52f, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    public static int[] ceramic() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float u = x / (float) S, v = y / (float) S;
                float n = M.fbm(u * 6f, v * 6f, 71, 3);
                float base = 0.80f + 0.12f * n;
                int r = (int) (M.clamp(base * 0.96f, 0, 1) * 255);
                int g = (int) (M.clamp(base * 0.95f, 0, 1) * 255);
                int b = (int) (M.clamp(base * 0.90f, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    public static int[] leaf() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float u = x / (float) S, v = y / (float) S;
                float vein = (float) Math.pow(Math.abs(Math.sin(u * 14f + M.fbm(u, v * 3f, 81, 2) * 2f)), 8f);
                float n = M.fbm(u * 12f, v * 12f, 83, 3);
                float base = 0.30f + 0.22f * n + 0.22f * vein;
                int r = (int) (M.clamp(base * 0.55f, 0, 1) * 255);
                int g = (int) (M.clamp(base * 1.15f, 0, 1) * 255);
                int b = (int) (M.clamp(base * 0.60f, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    /** 果蝇腹部：黄褐底 + 深色横带。 */
    public static int[] abdomen() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float v = y / (float) S;
                float k = (v * 5f) % 1f;                       // 5 节
                float d = k > 0.80f ? (k - 0.80f) / 0.17f : 0f;  // 后缘黑带（窄）
                if (d > 1f) d = 1f;
                d = d * d * (3 - 2 * d);
                float n = M.fbm(x / 10f, y / 10f, 91, 3);
                float br = 0.60f + 0.10f * n, bg = 0.38f + 0.07f * n, bb = 0.17f + 0.04f * n;
                br = br * (1 - d) + 0.10f * d;
                bg = bg * (1 - d) + 0.07f * d;
                bb = bb * (1 - d) + 0.05f * d;
                t[y * S + x] = 0xFF000000 | ((int) (M.clamp(br, 0, 1) * 255) << 16)
                        | ((int) (M.clamp(bg, 0, 1) * 255) << 8) | (int) (M.clamp(bb, 0, 1) * 255);
            }
        }
        return t;
    }

    public static int[] wing() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float u = x / (float) S, v = y / (float) S;
                // 沿翅长方向的 3 条主脉 + 少量横脉
                float v1 = (float) Math.pow(Math.abs(v - (0.22f + 0.10f * u)), 40f);
                float v2 = (float) Math.pow(Math.abs(v - (0.48f + 0.06f * u)), 40f);
                float v3 = (float) Math.pow(Math.abs(v - (0.74f - 0.05f * u)), 40f);
                float cross = (float) Math.pow(Math.abs(Math.sin(u * 3.14159f * 5f)), 60f) * 0.25f;
                float dark = Math.min(1f, v1 + v2 + v3 + cross);
                float a = 0.06f + 0.42f * dark;
                int r = (int) (M.clamp(0.55f - dark * 0.30f, 0, 1) * 255);
                int g = (int) (M.clamp(0.56f - dark * 0.28f, 0, 1) * 255);
                int b = (int) (M.clamp(0.54f - dark * 0.26f, 0, 1) * 255);
                t[y * S + x] = ((int) (a * 255) << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    /** 玻璃/液面用的浅色。 */
    public static int[] glass() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float u = x / (float) S, v = y / (float) S;
                float streak = (float) Math.pow(Math.abs(Math.sin(u * 8f)), 18f);
                float base = 0.72f + 0.22f * streak + 0.06f * M.fbm(u * 4f, v * 4f, 101, 2);
                int r = (int) (M.clamp(base * 0.90f, 0, 1) * 255);
                int g = (int) (M.clamp(base * 0.96f, 0, 1) * 255);
                int b = (int) (M.clamp(base, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    /** 醋+糖的液体。 */
    public static int[] liquid() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float u = x / (float) S, v = y / (float) S;
                float n = M.fbm(u * 5f, v * 5f, 111, 4);
                float bub = M.hash(x, y, 113) > 0.990f ? 0.5f : 0f;
                float base = 0.24f + 0.18f * n + bub;
                int r = (int) (M.clamp(base * 1.10f, 0, 1) * 255);
                int g = (int) (M.clamp(base * 0.78f, 0, 1) * 255);
                int b = (int) (M.clamp(base * 0.42f, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    /** 面粉/糖霜一类的浅色颗粒（另一种食物）。 */
    public static int[] crumb() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float n = M.fbm(x / 9f, y / 9f, 121, 4);
                float g0 = 0.52f + 0.34f * n;
                int r = (int) (M.clamp(g0 * 1.05f, 0, 1) * 255);
                int g = (int) (M.clamp(g0 * 0.88f, 0, 1) * 255);
                int b = (int) (M.clamp(g0 * 0.62f, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    /** 蜘蛛体表：深褐带细毛感。 */
    public static int[] spider() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float n = M.fbm(x / 6f, y / 6f, 131, 4);
                float hair = M.hash(x, y, 133) > 0.90f ? 0.35f : 0f;
                float base = 0.20f + 0.22f * n + hair;
                int r = (int) (M.clamp(base * 1.20f, 0, 1) * 255);
                int g = (int) (M.clamp(base * 0.85f, 0, 1) * 255);
                int b = (int) (M.clamp(base * 0.60f, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    /** 瓢虫：红底黑点。 */
    public static int[] ladybug() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float u = x / (float) S, v = y / (float) S;
                float spot = 0f;
                float[][] pts = {{0.30f, 0.32f}, {0.68f, 0.30f}, {0.26f, 0.62f}, {0.70f, 0.64f}, {0.48f, 0.82f}};
                for (float[] p : pts) {
                    float d = (float) Math.hypot(u - p[0], v - p[1]);
                    if (d < 0.11f) spot = 1f;
                }
                int r = (int) ((1f - spot) * 0.78f * 255);
                int g = (int) ((1f - spot) * 0.10f * 255);
                int b = (int) ((1f - spot) * 0.08f * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    /** 拍子/塑料网格（镂空用 alpha）。 */
    public static int[] mesh() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                boolean bar = ((x % 12) < 4) || ((y % 12) < 4);
                int c = bar ? 0xFFE8E4DA : 0x00000000;
                t[y * S + x] = bar ? c : 0x40C8C0B4;
            }
        }
        return t;
    }

    /** 幼虫体表：乳白半透 + 口钩深色。 */
    public static int[] larva() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float n = M.fbm(x / 7f, y / 7f, 141, 3);
                float base = 0.80f + 0.16f * n;
                int r = (int) (M.clamp(base * 1.0f, 0, 1) * 255);
                int g = (int) (M.clamp(base * 0.95f, 0, 1) * 255);
                int b = (int) (M.clamp(base * 0.86f, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    /** 蛹壳：红褐色带环纹。 */
    public static int[] pupa() {
        int[] t = new int[S * S];
        for (int y = 0; y < S; y++) {
            for (int x = 0; x < S; x++) {
                float v = y / (float) S;
                float ring = (float) Math.pow(Math.abs(Math.sin(v * 20f)), 6f);
                float n = M.fbm(x / 8f, y / 8f, 151, 3);
                float base = 0.42f + 0.16f * n + 0.10f * ring;
                int r = (int) (M.clamp(base * 1.25f, 0, 1) * 255);
                int g = (int) (M.clamp(base * 0.68f, 0, 1) * 255);
                int b = (int) (M.clamp(base * 0.36f, 0, 1) * 255);
                t[y * S + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        return t;
    }

    /** 单色渐变（碗内阴影等）。 */
    public static int[] flat(int rgb) {
        int[] t = new int[16];
        java.util.Arrays.fill(t, 0xFF000000 | rgb);
        return t;
    }
}
