package com.flygen.flybrain;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;

/**
 * 连接包（flybrain.bin）读取器。
 *
 * 格式（小端）：
 *   magic "FLYBRN01" | int version | int N | int E
 *   float[7] v0, vth, tm, tsyn, wsyn, tref, tdelay
 *   int[N+1] offsets | int[E] post | short[E] wsyn_count(带符号)
 *   short[N] group | short[N] typeIdx | byte[N] side | float[3N] pos
 *   int nTypes | (short len + utf8) * nTypes
 */
public final class Pack {
    public static final byte G_OTHER = 0, G_SUGAR = 1, G_BITTER = 2, G_SALT = 3, G_GRN_OTHER = 4,
            G_ORN = 5, G_PHOTO = 6, G_LOOM = 7, G_MECH = 8, G_HYGRO = 9, G_THERMO = 10,
            G_DN_ESCAPE = 11, G_DN_BACK = 12, G_DN_WALK = 13, G_DN_FEED = 14, G_DN_OTHER = 15,
            G_ASCENDING = 16, G_CENTRAL = 17, G_OPTIC = 18, G_MOTOR = 19, G_KC = 20,
            G_MBON = 21, G_DAN = 22, G_CX = 23;
    public static final int NGROUPS = 24;

    public int version, n, e;
    public float v0, vth, tm, tsyn, wsyn, tref, tdelay;
    public int[] offsets;      // N+1
    public int[] post;         // E
    public short[] wsynCnt;    // E
    public short[] group;      // N
    public short[] typeIdx;    // N
    public byte[] side;        // N  0左 1右 2中
    public long[] rootId;      // N  FlyWire root_id
    public float[] pos;        // 3N
    public String[] typeNames;

    public static Pack load(File f) throws IOException {
        long len = f.length();
        if (len < 64 || len > (1L << 31)) throw new IOException("连接包大小异常: " + len);
        ByteBuffer bb;
        try (FileInputStream in = new FileInputStream(f);
             FileChannel ch = in.getChannel()) {
            bb = ch.map(FileChannel.MapMode.READ_ONLY, 0, len).order(ByteOrder.LITTLE_ENDIAN);
        }
        byte[] magic = new byte[8];
        bb.get(magic);
        if (!new String(magic, StandardCharsets.US_ASCII).equals("FLYBRN01"))
            throw new IOException("不是有效的连接包（magic 不匹配）");
        Pack p = new Pack();
        p.version = bb.getInt();
        p.n = bb.getInt();
        p.e = bb.getInt();
        if (p.n <= 0 || p.n > 3_000_000 || p.e < 0 || p.e > 60_000_000)
            throw new IOException("连接包头信息异常 n=" + p.n + " e=" + p.e);
        p.v0 = bb.getFloat(); p.vth = bb.getFloat(); p.tm = bb.getFloat();
        p.tsyn = bb.getFloat(); p.wsyn = bb.getFloat(); p.tref = bb.getFloat(); p.tdelay = bb.getFloat();
        p.offsets = new int[p.n + 1];
        bb.asIntBuffer().get(p.offsets); bb.position(bb.position() + 4 * (p.n + 1));
        p.post = new int[p.e];
        bb.asIntBuffer().get(p.post); bb.position(bb.position() + 4 * p.e);
        p.wsynCnt = new short[p.e];
        bb.asShortBuffer().get(p.wsynCnt); bb.position(bb.position() + 2 * p.e);
        p.group = new short[p.n];
        bb.asShortBuffer().get(p.group); bb.position(bb.position() + 2 * p.n);
        p.typeIdx = new short[p.n];
        bb.asShortBuffer().get(p.typeIdx); bb.position(bb.position() + 2 * p.n);
        p.side = new byte[p.n];
        bb.get(p.side);
        p.rootId = new long[p.n];
        bb.asLongBuffer().get(p.rootId); bb.position(bb.position() + 8 * p.n);
        p.pos = new float[p.n * 3];
        bb.asFloatBuffer().get(p.pos); bb.position(bb.position() + 12 * p.n);
        int nt = bb.getInt();
        p.typeNames = new String[nt];
        byte[] buf = new byte[256];
        for (int i = 0; i < nt; i++) {
            int l = bb.getShort();
            if (l < 0) l = 0;
            bb.get(buf, 0, Math.min(l, buf.length));
            if (l > buf.length) bb.position(bb.position() + (l - buf.length));
            p.typeNames[i] = new String(buf, 0, Math.min(l, buf.length), StandardCharsets.UTF_8);
        }
        return p;
    }

    public String typeName(int neuron) {
        int t = typeIdx[neuron];
        return (t >= 0 && t < typeNames.length) ? typeNames[t] : "";
    }

    public static String groupName(int g) {
        switch (g) {
            case G_SUGAR: return "糖感受";
            case G_BITTER: return "苦味感受";
            case G_SALT: return "低盐感受";
            case G_GRN_OTHER: return "其他味觉";
            case G_ORN: return "嗅觉受体";
            case G_PHOTO: return "光感受器";
            case G_LOOM: return "逼近探测(LPLC2/LC4)";
            case G_MECH: return "机械感受";
            case G_HYGRO: return "湿度感受";
            case G_THERMO: return "温度感受";
            case G_DN_ESCAPE: return "逃逸下行(DNp01)";
            case G_DN_BACK: return "后退下行";
            case G_DN_WALK: return "步行/转向下行(DNa)";
            case G_DN_FEED: return "取食下行(DNg)";
            case G_DN_OTHER: return "其他下行";
            case G_ASCENDING: return "上行神经元";
            case G_CENTRAL: return "中央脑";
            case G_OPTIC: return "视叶";
            case G_MOTOR: return "运动神经元";
            case G_KC: return "蘑菇体 Kenyon 细胞";
            case G_MBON: return "蘑菇体输出";
            case G_DAN: return "多巴胺能";
            case G_CX: return "中央复合体";
            default: return "未分类";
        }
    }
}
