package com.flygen.flybrain.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;

public class MainActivity extends Activity {

    /** 连接包下载地址（可用"换源"按钮修改）。 */
    public static final String PACK_URL =
            "https://github.com/Bullobis/drosophila-brain-life/releases/download/v1.0/flybrain.bin";

    private FrameLayout root;
    private GameView game;
    private TextView statusLine, title, desc, progressText;
    private ProgressBar bar;
    private LinearLayout startPanel, controlBar;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean downloading;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        setContentView(root);
        if (PackStore.ready(this)) startGame();
        else showStartPanel();
    }

    // ---------------- 启动页 ----------------
    private void showStartPanel() {
        startPanel = new LinearLayout(this);
        startPanel.setOrientation(LinearLayout.VERTICAL);
        startPanel.setGravity(Gravity.CENTER);
        startPanel.setBackgroundColor(0xFF0B0F14);
        startPanel.setPadding(dp(32), dp(24), dp(32), dp(24));

        title = new TextView(this);
        title.setText("果蝇大脑运行器");
        title.setTextColor(0xFF8FE3FF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        title.setGravity(Gravity.CENTER);
        startPanel.addView(title);

        desc = new TextView(this);
        desc.setText("首次使用需要先下载「全脑连接组」资源包（约 20 MB）。\n\n"
                + "数据来源：FlyWire FAFB v783 全脑连接组（139,255 个神经元、54,507,732 个突触），"
                + "神经元模型与参数来自 Shiu et al. 2024, Nature。\n"
                + "模型只包含脑，不含腹神经索；行为解读为工程近似。");
        desc.setTextColor(0xFF9FB3C0);
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        desc.setGravity(Gravity.CENTER);
        desc.setPadding(0, dp(18), 0, dp(18));
        startPanel.addView(desc);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setVisibility(View.GONE);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(260), dp(10));
        bp.bottomMargin = dp(10);
        startPanel.addView(bar, bp);

        progressText = new TextView(this);
        progressText.setTextColor(0xFF7E93A0);
        progressText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        progressText.setGravity(Gravity.CENTER);
        startPanel.addView(progressText);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, dp(14), 0, 0);
        row.addView(button("下载资源包", 0xFF1E88A8, new View.OnClickListener() {
            public void onClick(View v) { beginDownload(prefs().getString("url", PACK_URL)); }
        }));
        row.addView(button("换源", 0xFF2A3947, new View.OnClickListener() {
            public void onClick(View v) { editUrl(); }
        }));
        startPanel.addView(row);

        root.addView(startPanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private SharedPreferences prefs() { return getSharedPreferences("flybrain", MODE_PRIVATE); }

    private void editUrl() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        et.setText(prefs().getString("url", PACK_URL));
        new AlertDialog.Builder(this)
                .setTitle("资源包地址")
                .setView(et)
                .setPositiveButton("保存", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        prefs().edit().putString("url", et.getText().toString().trim()).apply();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void beginDownload(String url) {
        if (downloading) return;
        downloading = true;
        bar.setVisibility(View.VISIBLE);
        progressText.setText("连接中…");
        final File dst = PackStore.file(this);
        new Thread(new Runnable() {
            public void run() {
                PackStore.download(MainActivity.this, url, dst, new PackStore.Listener() {
                    public void onProgress(final long got, final long total) {
                        ui.post(new Runnable() {
                            public void run() {
                                if (total > 0) {
                                    bar.setProgress((int) (got * 1000 / total));
                                    progressText.setText(String.format("%.1f / %.1f MB",
                                            got / 1048576.0, total / 1048576.0));
                                } else {
                                    progressText.setText(String.format("%.1f MB", got / 1048576.0));
                                }
                            }
                        });
                    }

                    public void onFinished(final boolean ok, final String msg) {
                        ui.post(new Runnable() {
                            public void run() {
                                downloading = false;
                                if (ok) {
                                    startGame();
                                } else {
                                    progressText.setText("下载失败：" + msg + "\n可以点「换源」换一个地址重试，已下载部分会续传。");
                                }
                            }
                        });
                    }
                });
            }
        }, "pack-dl").start();
    }

    // ---------------- 主界面 ----------------
    private void startGame() {
        if (startPanel != null) {
            root.removeView(startPanel);
            startPanel = null;
        }
        if (game != null) return;
        game = new GameView(this);
        game.setStatus(new GameView.Status() {
            public void onLoaded(final String t) {
                ui.post(new Runnable() { public void run() { toast(t); } });
            }
            public void onError(final String m) {
                ui.post(new Runnable() { public void run() { toast(m); } });
            }
        });
        root.addView(game, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        game.load(PackStore.file(this));
        buildControls();
    }

    private void buildControls() {
        controlBar = new LinearLayout(this);
        controlBar.setOrientation(LinearLayout.HORIZONTAL);
        controlBar.setGravity(Gravity.CENTER);
        controlBar.setPadding(dp(6), dp(6), dp(6), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x66101620);
        bg.setCornerRadius(dp(18));
        controlBar.setBackground(bg);

        final Button pause = smallButton("暂停");
        pause.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean p = !game.paused();
                game.setPaused(p);
                pause.setText(p ? "继续" : "暂停");
            }
        });
        controlBar.addView(pause);

        final Button br = smallButton("脑图");
        br.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                game.toggleBrain();
                br.setText(game.brainVisible() ? "脑图" : "脑图关");
            }
        });
        controlBar.addView(br);

        final Button sp = smallButton("1×");
        sp.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                float s = game.speed();
                s = s >= 2f ? 0.5f : s >= 1f ? 2f : 1f;
                game.setSpeed(s);
                sp.setText(s == 2f ? "2×" : s == 0.5f ? "0.5×" : "1×");
            }
        });
        controlBar.addView(sp);

        Button rs = smallButton("重来");
        rs.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { game.resetSim(); }
        });
        controlBar.addView(rs);

        Button ab = smallButton("说明");
        ab.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showAbout(); }
        });
        controlBar.addView(ab);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = dp(10);
        root.addView(controlBar, lp);

        statusLine = new TextView(this);
        statusLine.setVisibility(View.GONE);
        root.addView(statusLine);
    }

    private void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle("这是什么")
                .setMessage("这是一个跑在手机上的果蝇全脑仿真：\n\n"
                        + "· 连接组：FlyWire FAFB v783（139,255 个神经元，15,091,983 条神经元间连接，"
                        + "累计 54,507,732 个突触）。本应用保留 ≥5 个突触的连接，共 2,700,513 条边。\n\n"
                        + "· 神经元：泄漏整合放电(LIF) + α 型突触，参数取自 Shiu et al. 2024, Nature"
                        + "（静息 −52 mV、阈值 −45 mV、膜时间常数 20 ms、突触时间常数 5 ms、"
                        + "不应期 2.2 ms、延迟 1.8 ms、每突触 0.275 mV）。\n\n"
                        + "· 感觉输入：糖/苦/盐味觉、嗅觉受体、光感受器、逼近探测(LPLC2/LC4)、"
                        + "机械/湿度/温度感受神经元，按世界中对应的刺激以泊松脉冲驱动。\n\n"
                        + "· 突触权重：连接数 × 0.275 mV × 增益 1.4。孤立的高通路在深度剪枝后会自激，"
                        + "因此模型额外加了一层全局稳态抑制（真实脑的反馈抑制，官方模型只跑 2 秒所以没有）。\n\n"
                        + "· 运动输出：只读下行神经元（FlyWire 是脑连接组，不含腹神经索）。"
                        + "剪枝后通往运动神经元的通路明显变弱（糖刺激下 MN9 约 10 Hz，论文同条件是 93 Hz），"
                        + "因此行为解码是「下行群相对活动 + 感觉神经元群活动 + 气味梯度」的标定映射，"
                        + "而不是逐条通路复现；转向里的 VNC 模式发生器同样是工程近似。\n\n"
                        + "· 数据许可：FlyWire 数据为 CC BY-NC 4.0（署名、非商业）。\n\n"
                        + "它不是一只真正的果蝇，也不等于完整生物仿真。")
                .setPositiveButton("知道了", null)
                .show();
    }

    // ---------------- 小工具 ----------------
    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private Button button(String label, int color, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(22));
        b.setBackground(g);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        lp.setMargins(dp(6), 0, dp(6), 0);
        b.setLayoutParams(lp);
        return b;
    }

    private Button smallButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setTextColor(0xFFCFE6F0);
        b.setMinWidth(dp(54));
        b.setMinimumWidth(dp(54));
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setBackgroundColor(Color.TRANSPARENT);
        return b;
    }

    private void toast(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }
}
