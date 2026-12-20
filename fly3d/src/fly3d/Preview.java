package fly3d;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/** JVM 预览：把画面渲染成 PNG，用来肉眼检查 3D 效果（Android 上用同一套渲染器）。 */
public final class Preview {

    public static void main(String[] a) throws Exception {
        int W = a.length > 0 ? Integer.parseInt(a[0]) : 800;
        int H = a.length > 1 ? Integer.parseInt(a[1]) : 450;
        String out = a.length > 2 ? a[2] : "preview/shot.png";
        String mode = a.length > 3 ? a[3] : "over";

        R r = new R(W, H);
        Scene sc = new Scene();
        World w = new World();
        Critter c = new Critter();

        float[] surf = new float[4];
        w.surface(-14f, -26f, surf);
        c.x = -14f; c.z = -26f; c.y = surf[0];
        c.normal[0] = surf[1]; c.normal[1] = surf[2]; c.normal[2] = surf[3];
        c.heading = 0.6f;
        c.wing = 0.25f;
        c.act = 1;
        c.walkPhase = 0.8f;

        float ex, ey, ez, tx, ty, tz, fov;
        if (mode.equals("studio")) { c.heading = 0.35f; ex = 3.1f; ey = 1.5f; ez = 1.2f; tx = 0; ty = 0; tz = 0.1f; fov = 36f; }
        else if (mode.equals("studioside")) { c.heading = 0f; ex = 4.4f; ey = 0.25f; ez = 0.05f; tx = 0; ty = 0; tz = 0f; fov = 30f; }
        else if (mode.equals("studiotop")) { c.heading = 0f; ex = 0.04f; ey = 4.0f; ez = 0.6f; tx = 0; ty = 0; tz = 0f; fov = 30f; }
        else if (mode.equals("fly")) {
            ex = c.x - 2.2f; ey = c.y + 1.7f; ez = c.z - 3.0f;
            tx = c.x; ty = c.y + 0.2f; tz = c.z;
            fov = 42f;
        } else if (mode.equals("side")) {
            c.heading = 0f;
            ex = c.x + 4.6f; ey = c.y + 0.9f; ez = c.z + 0.2f;
            tx = c.x; ty = c.y + 0.05f; tz = c.z;
            fov = 34f;
        } else if (mode.equals("top")) {
            c.heading = 0f;
            ex = c.x + 0.05f; ey = c.y + 3.2f; ez = c.z + 0.9f;
            tx = c.x; ty = c.y; tz = c.z;
            fov = 34f;
        } else if (mode.equals("macro")) {
            ex = c.x - 9f; ey = c.y + 5.5f; ez = c.z - 8f;
            tx = c.x; ty = c.y; tz = c.z;
            fov = 40f;
        } else {
            ex = 330f; ey = 250f; ez = 400f;
            tx = 0f; ty = 45f; tz = 20f;
            fov = 36f;
        }

        float[] view = M.lookAt(ex, ey, ez, tx, ty, tz, 0, 1, 0);
        float[] proj = M.persp(fov, W / (float) H, 0.15f, 4000f);
        float[] vp = M.mul(proj, view);

        long t0 = System.nanoTime();
        r.begin(vp, ex, ey, ez);
        float camDist = (float) Math.sqrt((ex - tx) * (ex - tx) + (ey - ty) * (ey - ty) + (ez - tz) * (ez - tz));
        boolean studio = mode.startsWith("studio");
        if (!studio) w.render(sc, camDist, 0f); else { r.bgTop = 0xFF87909A; r.bgBot = 0xFF5A626B; }
        if (studio) { c.x = 0; c.y = 0; c.z = 0; }
        c.render(sc);
        if (!studio) {
            float[] s2 = new float[4];
            w.surface(c.x, c.z, s2);
            if (camDist > 9f) w.addShadow(sc, c.x, s2[0], c.z, 1.5f, 0.45f);
        }
        sc.render(r);
        r.finish();
        long t1 = System.nanoTime();

        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, W, H, r.pixels(), 0, W);
        File f = new File(out);
        f.getParentFile().mkdirs();
        ImageIO.write(img, "png", f);
        System.out.printf("%dx%d 着色像素=%d  渲染=%.1f ms  -> %s%n", W, H, r.drawnTris, (t1 - t0) / 1e6, out);
    }
}
