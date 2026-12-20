package com.flygen.flybrain.android;

import android.content.Context;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** 连接包（资源）的下载与本地校验。 */
public final class PackStore {

    public static final String PACK_NAME = "flybrain.bin";
    public static final long MIN_SIZE = 5L * 1024 * 1024;

    public static File file(Context c) {
        return new File(c.getFilesDir(), PACK_NAME);
    }

    public static boolean ready(Context c) {
        File f = file(c);
        return f.isFile() && f.length() > MIN_SIZE;
    }

    public interface Listener {
        void onProgress(long got, long total);
        void onFinished(boolean ok, String message);
    }

    /** 断点式下载：写到 .part，校验大小后改名。 */
    public static void download(Context ctx, String urlStr, File dst, Listener l) {
        File part = new File(dst.getParentFile(), PACK_NAME + ".part");
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "FlyBrain/1.0");
            long have = part.isFile() ? part.length() : 0;
            if (have > 0) conn.setRequestProperty("Range", "bytes=" + have + "-");
            int code = conn.getResponseCode();
            if (code != 200 && code != 206) throw new IOException("HTTP " + code);
            long total = conn.getContentLength() + (code == 206 ? have : 0);
            InputStream in = new BufferedInputStream(conn.getInputStream(), 1 << 16);
            FileOutputStream out = new FileOutputStream(part, code == 206);
            byte[] buf = new byte[1 << 16];
            long got = code == 206 ? have : 0;
            int n;
            long lastCb = 0;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                got += n;
                if (System.currentTimeMillis() - lastCb > 120) {
                    lastCb = System.currentTimeMillis();
                    l.onProgress(got, total);
                }
            }
            out.getFD().sync();
            out.close();
            in.close();
            if (got < MIN_SIZE) throw new IOException("文件不完整 (" + got + " 字节)");
            if (dst.exists()) dst.delete();
            if (!part.renameTo(dst)) throw new IOException("写入文件失败");
            l.onFinished(true, "ok");
        } catch (Exception e) {
            l.onFinished(false, String.valueOf(e.getMessage()));
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
