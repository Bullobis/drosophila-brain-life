package fly3d;

/** 场景对象列表（每帧重建，池化复用，避免 GC）。 */
public final class Scene {
    public static final class Obj {
        public M.Mesh mesh;
        public final float[] model = M.id();
        public int tint = 0xFFFFFF;
        public float alpha = 1f;
        public float shin = 0.2f;
        public float emis = 0f;
        public boolean twoSided = false;
        public float order = 0f;   // 混合排序用（越小越先画）
    }

    private final Obj[] pool = new Obj[1024];
    public int n;
    public int version;

    public Scene() {
        for (int i = 0; i < pool.length; i++) pool[i] = new Obj();
    }

    public void clear() { n = 0; version++; }

    public Obj add(M.Mesh m, float[] model, int tint, float alpha, float shin, float emis, boolean twoSided) {
        if (n >= pool.length) return pool[pool.length - 1];
        Obj o = pool[n++];
        o.mesh = m;
        System.arraycopy(model, 0, o.model, 0, 16);
        o.tint = tint; o.alpha = alpha; o.shin = shin; o.emis = emis; o.twoSided = twoSided;
        return o;
    }

    public Obj add(M.Mesh m, float[] model) { return add(m, model, 0xFFFFFF, 1f, 0.2f, 0f, false); }

    public Obj objs(int i) { return pool[i]; }

    public void render(R r) {
        // 不透明先画，半透明后画（简单处理，不做逐面排序）
        for (int i = 0; i < n; i++) {
            Obj o = pool[i];
            if (o.alpha >= 0.999f) r.draw(o.mesh, o.model, o.tint, 1f, o.shin, o.emis, o.twoSided);
        }
        for (int i = 0; i < n; i++) {
            Obj o = pool[i];
            if (o.alpha < 0.999f) r.draw(o.mesh, o.model, o.tint, o.alpha, o.shin, o.emis, true);
        }
    }
}
