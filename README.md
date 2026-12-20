# 果蝇的一生 · Drosophila Brain Life

用**真实果蝇大脑**驱动的果蝇生命模拟：FlyWire 成年果蝇全脑连接组（**138,639 个神经元 / 2,700,513 条突触**，FAFB v783）加上 LIF（漏电积分放电）仿真，跑在 Android 手机上。

你不是果蝇——**你是这个厨房的主人**。你能放食物、放蜘蛛、放瓢虫、放障碍、挥拍子、调温度、调湿度、吹风；它自己决定吃不吃、往哪走、飞不飞、躲不躲。

| 3D：上帝之手 | 3D：成虫 | 3D：卵在苹果皮上 |
|---|---|---|
| ![over](fly3d/preview/hero_over.png) | ![fly](fly3d/preview/hero_fly.png) | ![egg](fly3d/preview/play0.png) |

| 幼虫 | 围蛹 | 成虫在苹果上 |
|---|---|---|
| ![larva](fly3d/preview/play3.png) | ![pupa](fly3d/preview/play21.png) | ![adult](fly3d/preview/play27.png) |

---

## 下载

去 [Releases](../../releases) 下载：

| 文件 | 说明 |
|---|---|
| `FlyLife3D.apk` | **3D 上帝之手版**（89 KB，minSdk 26） |
| `FlyBrain.apk` | 2D 神经运行器（最早的版本，117 KB） |
| `flybrain.bin` | 神经内核：连接组连接包（20 MB，APK 首次启动时自动下载） |

首次启动 APK 会下载 20 MB 的连接包（存在应用私有目录，之后可离线使用）。没有它游戏不会开始：飞行、取食、逃逸都由它算。

---

## 这个"真实大脑"到底真在哪

这也是本项目最需要说清楚的部分。详版在 [`fly3d/NEURO.md`](fly3d/NEURO.md)。

### 第 1 层：数据是真的

| 项 | 来源 | 规模 |
|---|---|---|
| 神经元与突触 | FlyWire FAFB v783 `Connectivity_783.parquet` | 138,639 神经元 / 2,700,513 条 ≥5 突触的边（有符号，含抑制） |
| 细胞类型注释 | FlyWire `super_class / cell_class / cell_sub_class / cell_type` | 全脑 |
| 仿真参数 | Shiu et al. 2024（*Nature*，[Drosophila_brain_model](https://github.com/philshiu/Drosophila_brain_model)） | `v₀=-52 mV, v_th=-45 mV, τ_m=20 ms, τ_syn=5 ms, 延迟 1.8 ms, 单突触 0.275 mV, Poisson 背景 150 Hz` |

每个群是按官方注释分出来的：SUGAR 131、BITTER 42、SALT 39、ORN 2279、PHOTO 10582、LOOM（LPLC2/LC4）764、MECH 2636、HYGRO 74、THERMO 29、**DNp01 巨纤维 2**、DNa 42、DNg 840、MOTOR 106、KC 2559、中央脑 26956、视叶 84820……

### 第 2 层：神经动力学是真的（可复现）

`fly3d.Neuro` 探针实测：

| 条件 | 读出 | 数值 |
|---|---|---|
| 静息 | DNp01 / DNa / DNg / 运动神经元 | 0.00 / 0.01 / 0.00 / 0.00 Hz（全脑自发 ~243 锋/s） |
| 糖受体输入 6,000 锋/s × 4 s | 糖 GRN | 46.0 Hz |
| 同上 | DNg / 运动神经元 | 1.90 / **10.27 Hz** |
| 饥饿 + 150 ms 逼近脉冲（9,000 锋/s） | DNp01 峰值 | **10.5 / 11.0 / 9.5 Hz** |
| 糖饱 + 同样的逼近脉冲 | DNp01 峰值 | **0.0 / 0.0 / 1.8 Hz** |

要点：

- **"逼近 → LPLC2/LC4 → DNp01 巨纤维 → 起飞"是连接组里真实存在的通路**，不是代码里写的一条 `if`。喂 LOOM 群输入就放电，不喂就不放电。
- **巨纤维是强适应型**：只对 onset 响应，持续驱动 150 ms 后迅速归零（逐窗峰值 40–60 Hz，延迟 27–33 ms）。所以拍子必须做成"下降沿脉冲"——这是被实验逼出来的设计。
- **进食压制逃逸反射**：糖饱时同样的逼近脉冲，DNp01 从 ~10 Hz 掉到 ~0 Hz。这不是我编的规则，是网络自己算出来的。方向与已知的"取食时惊跳反射减弱"一致，但只应算这套 LIF 参数下的涌现行为，不等于证明了生物学机制。

### 第 3 层：脑 → 身体，这里是接口，不是解

**公开文献里没有"下降神经元放电率 → 六条腿关节角度"的解。** 全脑连接组给的是接线图，不是肌肉骨骼模型，也不是 CPG 到步态的映射。任何声称"真实大脑在控制它走路"的项目，这一步都是自己接的线。本项目把它写成显式的、可审计的接口：

| 脑读出（Hz） | 行为 |
|---|---|
| DNp01（巨纤维）> 3.5 Hz，1.6 s 不应期 | 起飞逃逸 |
| DNg（摄食下行） | 口器伸展 / 取食 |
| 运动神经元群 | 进食效率 ×(1 ~ 2.5) |
| DNa（行走下行） | 步行驱动 |

输入侧全是真实受体群：

| 游戏世界 | 送进哪个群 |
|---|---|
| 站在果肉上 | 糖 GRN 6,000 锋/s |
| 最近食物的方位 | 左右 ORN 各 5,000 锋/s（差分＝趋化信号） |
| 昼夜 | 光感受 3,000 锋/s |
| 拍子 / 蜘蛛靠近 | LPLC2/LC4 9,000 锋/s |
| 走动、飞行、风 | 机械感觉 3,000 锋/s |
| 偏离 25℃ | 温度受体 2,000 锋/s |

3.5 Hz 门限、1.6 s 不应期、趋化增益这些是标定值，写在 `fly3d/src/fly3d/Drive.java` 和 `android/GameActivity.java` 里，可以自己改。

### 无人干预跑出来的一生

`fly3d.QL`（3 倍速，室温 24℃）：卵 → 一龄幼虫（23.4h）→ 二龄（49h）→ 三龄（74.7h）→ 蛹（139h）→ 成虫（241h）→ 交配 → 产卵 3 枚（5/5 关卡）→ 老死（约 1188 生物小时）。全程只加载连接组和拨快时钟，没有按任何按钮。

---

## 你能做什么（3D 版）

| 工具 | 作用 |
|---|---|
| 果块 | 在台面任意位置放一块烂果肉 |
| 蜘蛛 / 瓢虫 | 投放捕食者，会主动靠近 |
| 障碍 | 放一块挡路的碎屑 |
| 拍子 | 在落点挥下，有 1.1 秒下压，它来得及反应 |
| 温度 8–35℃ | 发育速率 Q10=2，>33℃ 逐渐死亡 |
| 湿度 20–95% | 越干失水越快 |
| 风 0–14 | 推着它偏移，风大不能起飞 |

生物的四个阶段（卵 22h / 幼虫 4–5 天三龄 / 蛹 4 天 / 成虫约 37 天）与一生关卡（孵化、化蛹、羽化、交配、产卵）按黑腹果蝇在 25℃ 下的真实时间尺度缩放：1 真实秒 = 1 生物小时（3600 倍），一轮约 15–20 分钟。

---

## 目录

```
fly3d/                    3D「上帝之手」版
  src/fly3d/              纯 Java，无第三方依赖
    M.java  R.java        矩阵/网格 与 自写软件 3D 渲染器（无 GPU 依赖）
    Tex.java Scene.java World.java   程序化纹理、场景、世界与高度场
    Critter.java          四阶段身体模型与动画
    Life.java             一生规则层（代谢、阶段、产卵、危险物、环境）
    Pack.java Brain.java  LIF 全脑仿真（138,639 神经元）
    Drive.java            自主驾驶：只读真实神经元群放电率
    Neuro.java BrainPlay.java QL.java 探针/联调/全生命周期（JVM）
    android/              GameActivity / Neural（脑线程）/ PackStore（下载）
  NEURO.md                真与接口的分层说明
  build_apk.sh            一键打包
fly2d/                    2D 神经运行器（最早的版本）
tools/
  build_pack.py           把 FlyWire 连接组压成 20 MB 连接包
  reference_sim.py        numpy 参考实现（对照论文 v630 结果验证数值）
  build_apk_2d.sh         2D APK 构建
  make_icon.py
```

帧循环：软件光栅化 480×270 上采样到屏幕；全脑每步 0.74 ms，在独立"脑线程"里跑（33 步/批），渲染不等它。HUD 显示脑时钟倍率与四个群的实时 Hz。

---

## 从源码构建

需要：JDK 17（JDK 8+ 亦可）、Android SDK build-tools 34、platform android-35（或 34）。

```bash
export ANDROID_HOME=~/Android/Sdk      # 或 ANDROID_SDK_ROOT
# 可选覆盖：JDK=...  BUILD_TOOLS=...  ANDROID_JAR=...  KEYSTORE=...

cd fly3d && ./build_apk.sh             # → fly3d/out/FlyLife3D.apk
cd .. && ./tools/build_apk_2d.sh       # → out/FlyBrain.apk
```

不传 `KEYSTORE` 时会自动生成一个自签名调试用 keystore（`keystore/`，已在 `.gitignore` 中）。

### 数据从哪里来（连接包）

`tools/build_pack.py` 需要两个公开数据集（不随仓库分发）：

```bash
mkdir -p data && cd data
# 1) 连接组 + 完整性列表（MIT）
git clone https://github.com/philshiu/Drosophila_brain_model
# 2) FlyWire 细胞类型注释 nodes.parquet（HF: SLOP011/flywire-fafb-connectome）
#    Hugging Face 或镜像 https://hf-mirror.com/
cd .. && python3 tools/build_pack.py        # → out/flybrain.bin（约 20 MB）
```

`flybrain.bin` 格式（magic `FLYBRN01` v2）：偏移表 + `post` / 带符号 `wsynCnt`(int16) / `group` / `typeIdx` / `side` / `rootId` / 位置 / 类型名表，读端见 `fly3d/src/fly3d/Pack.java` 与 `Brain.java`。

### 用 JVM 自己验证

```bash
cd fly3d
javac -encoding UTF-8 -d build/jvm src/fly3d/*.java src/fly3d/android/Neural.java
java -Xmx1g -cp build/jvm fly3d.Neuro    ../out/flybrain.bin 4   # 静息 / 糖 / 逼近 对照
java -Xmx1g -cp build/jvm fly3d.BrainPlay ../out/flybrain.bin   # 拍子挥下 → DNp01 放电 → 起飞
java -Xmx1g -cp build/jvm fly3d.QL 3.0 24                       # 无人干预的完整一生（3 倍速约 4 分钟）
```

---

## 已知限制

- 脑 → 腿的运动解码是标定接口，不是连接组直接给出的（见上）。
- APK 的界面层（工具栏、滑条、拾取）没有在真机/模拟器上逐项点测过——开发环境无 KVM 跑不了模拟器；核心逻辑在 JVM 上跑通完整一生，APK 结构（dex/manifest/签名）已校验。
- 脑时钟在手机上约 0.4–0.7× 实时（本机 2 核实测 1.36–1.71×），HUD 会显示实时倍率（`脑时钟 x.xx`）。脑时钟慢于游戏时钟不影响反射链，但会拉长适应过程。
- 连接包首启需要联网下载 20 MB。

## 致谢与参考

- FlyWire Consortium — FAFB 成年果蝇全脑连接组（v783）与细胞类型注释：<https://flywire.ai/>
- Shiu PK, Spiller N, et al. *A leaky integrate-and-fire computational model based on the connectome of the entire adult Drosophila brain reveals insights into sensorimotor processing.*（[bioRxiv](https://www.biorxiv.org/content/10.1101/2023.05.02.539144v1) / [代码](https://github.com/philshiu/Drosophila_brain_model)）
- 3D 渲染器、世界、行为与规则层为本项目原创，未使用游戏引擎。

## 许可

原创代码与文档：MIT，见 [LICENSE](LICENSE)。第三方数据与模型代码归各自作者，按原始许可使用，详见 [NOTICE](NOTICE)；本仓库不重新分发。
