#!/bin/bash
# 果蝇的一生·上帝之手 —— APK 构建（aapt2 → javac → d8 → 签名）
#
# 依赖：JDK 8+（javac/keytool）、Android SDK build-tools 34、platform android-35（或 34）
# 用环境变量指定路径，例如：
#   ANDROID_HOME=~/Android/Sdk ./build_apk.sh
set -e
cd "$(dirname "$0")"
ROOT=$(cd .. && pwd)

SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
BT=${BUILD_TOOLS:-$(ls -d "$SDK"/build-tools/34.* 2>/dev/null | tail -1)}
AJ=${ANDROID_JAR:-$(ls "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1)}
if [ -n "$JDK" ]; then JBIN="$JDK/bin"; else JBIN=$(dirname "$(command -v javac)"); fi

for f in "$JBIN/javac" "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$AJ"; do
  [ -e "$f" ] || { echo "找不到 $f —— 请设置 ANDROID_HOME / BUILD_TOOLS / JDK 环境变量"; exit 1; }
done

KS=${KEYSTORE:-$ROOT/keystore/flybrain.keystore}
if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  "$JBIN/keytool" -genkeypair -keystore "$KS" -alias flybrain -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass flybrain -keypass flybrain \
    -dname "CN=FlyBrain Runner, O=FlyGen, C=CN" >/dev/null 2>&1
  echo "已生成自签名 keystore：$KS（调试/自用签名，发布请换成自己的）"
fi

OUT=out
rm -rf build/cls build/res build/dex build/base.apk build/unaligned.apk build/aligned.apk
mkdir -p build/cls build/res build/dex $OUT
echo "[1/6] 资源编译"
$BT/aapt2 compile --dir res -o build/res.zip
echo "[2/6] 链接"
$BT/aapt2 link -o build/base.apk -I "$AJ" --manifest AndroidManifest.xml \
  --min-sdk-version 26 --target-sdk-version 34 build/res.zip
echo "[3/6] javac"
# 只编 APK 需要的类（Preview/Sim/Play/QL 依赖 java.awt，Android 上没有）
SRC="src/fly3d/M.java src/fly3d/R.java src/fly3d/Tex.java src/fly3d/Scene.java src/fly3d/World.java src/fly3d/Critter.java src/fly3d/Life.java src/fly3d/Pack.java src/fly3d/Brain.java src/fly3d/Drive.java"
if ! "$JBIN/javac" -encoding UTF-8 -source 8 -target 8 -bootclasspath "$AJ" -d build/cls $SRC src/fly3d/android/*.java > build/javac.log 2>&1; then
  echo "javac 失败："; grep -v '^Note' build/javac.log | head -20; exit 1
fi
echo "[4/6] d8"
$BT/d8 --lib "$AJ" --min-api 26 --output build/dex $(find build/cls -name "*.class")
(cd build/dex && zip -q ../base.apk classes.dex)
echo "[5/6] zipalign + 签名"
$BT/zipalign -f -p 4 build/base.apk build/aligned.apk
$BT/apksigner sign --ks "$KS" --ks-pass pass:flybrain --key-pass pass:flybrain \
  --ks-key-alias flybrain --out $OUT/FlyLife3D.apk build/aligned.apk
echo "[6/6] 校验"
$BT/aapt2 dump badging $OUT/FlyLife3D.apk | head -2
$BT/apksigner verify --print-certs $OUT/FlyLife3D.apk | head -2
ls -lh $OUT/FlyLife3D.apk