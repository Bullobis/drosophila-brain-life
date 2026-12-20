package fly3d;

import java.io.File;

/** 真实大脑探针：只给感觉群输入，看真实下降群/运动群怎么放电。 */
public class Neuro {

    static final String[] NAMES = {"OTHER", "SUGAR", "BITTER", "SALT", "GRN_OTHER", "ORN", "PHOTO",
            "LOOM", "MECH", "HYGRO", "THERMO", "DN_ESCAPE(DNp01)", "DN_BACK(DNp09)", "DN_WALK(DNa)",
            "DN_FEED(DNg)", "DN_OTHER", "ASCENDING", "CENTRAL", "OPTIC", "MOTOR", "KC", "MBON", "DAN", "CX"};

    public static void main(String[] a) throws Exception {
        String path = a.length > 0 ? a[0] : "../../out/flybrain.bin";
        float secs = a.length > 1 ? Float.parseFloat(a[1]) : 4f;
        Pack p = Pack.load(new File(path));
        Brain b = new Brain(p, 1f);
        b.setNoiseRate(0.5f);
        b.setWeightGain(1.4f);
        b.setWindowMs(200);
        System.out.println("载入 " + p.n + " 神经元 / " + p.e + " 突触边，类型 " + p.typeNames.length);

        run(b, "基线（无感觉输入）", secs, 0f, 0f, 0f);
        run(b, "糖（SUGAR GRN 6k/s）", secs, 6000f, 0f, 0f);
        run(b, "逼近（LPLC2/LC4 9k/s）", secs, 0f, 9000f, 0f);
        run(b, "糖+逼近", secs, 6000f, 9000f, 0f);
        run(b, "光（PHOTO 4k/s）", secs, 0f, 0f, 4000f);
    }

    static void run(Brain b, String tag, float secs, float sugar, float loom, float photo) {
        // 预热，让网络进入稳态
        for (int t = 0; t < 1500; t++) {
            b.setDriveTotal(Brain.D_SUGAR, sugar);
            b.setDriveTotal(Brain.D_LOOM, loom);
            b.setDriveTotal(Brain.D_PHOTO, photo);
            b.step(); b.rollWindow();
        }
        long t0 = b.totSpikes;
        int steps = (int) (secs * 1000);
        double[] acc = new double[Pack.NGROUPS];
        int accN = 0;
        for (int t = 0; t < steps; t++) {
            b.setDriveTotal(Brain.D_SUGAR, sugar);
            b.setDriveTotal(Brain.D_LOOM, loom);
            b.setDriveTotal(Brain.D_PHOTO, photo);
            b.step();
            b.rollWindow();
            if ((t & 63) == 63) {
                for (int g = 0; g < Pack.NGROUPS; g++) acc[g] += b.rate(g);
                accN++;
            }
        }
        float total = (b.totSpikes - t0) * 1000f / steps;
        System.out.println("\n== " + tag + "  全脑 " + (int) total + " 峰/s");
        System.out.printf("   %-16s %8.1f Hz%n", NAMES[Pack.G_SUGAR], acc[Pack.G_SUGAR] / accN);
        System.out.printf("   %-16s %8.1f Hz%n", NAMES[Pack.G_LOOM], acc[Pack.G_LOOM] / accN);
        System.out.printf("   %-16s %8.1f Hz%n", NAMES[Pack.G_DN_ESCAPE], acc[Pack.G_DN_ESCAPE] / accN);
        System.out.printf("   %-16s %8.1f Hz%n", NAMES[Pack.G_DN_BACK], acc[Pack.G_DN_BACK] / accN);
        System.out.printf("   %-16s %8.1f Hz%n", NAMES[Pack.G_DN_WALK], acc[Pack.G_DN_WALK] / accN);
        System.out.printf("   %-16s %8.1f Hz%n", NAMES[Pack.G_DN_FEED], acc[Pack.G_DN_FEED] / accN);
        System.out.printf("   %-16s %8.1f Hz%n", NAMES[Pack.G_DN_OTHER], acc[Pack.G_DN_OTHER] / accN);
        System.out.printf("   %-16s %8.1f Hz%n", NAMES[Pack.G_MOTOR], acc[Pack.G_MOTOR] / accN);
        System.out.printf("   %-16s %8.1f Hz%n", NAMES[Pack.G_CENTRAL], acc[Pack.G_CENTRAL] / accN);
    }
}
