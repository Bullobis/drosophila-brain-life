#!/bin/bash
# 果蝇大脑运行器（2D）—— APK 构建：aapt2 → javac → d8 → zipalign → apksigner
#
# 用环境变量指定路径，例如：ANDROID_HOME=~/Android/Sdk ./build_apk_2d.sh
set -e
ROOT=$(cd "$(dirname "$0")/.." && pwd)
APP=$ROOT/fly2d
BUILD=$ROOT/build-2d
OUT=$ROOT/out
mkdir -p "$BUILD/gen" "$BUILD/apk-classes" "$BUILD/dex" "$OUT"

SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
BT=${BUILD_TOOLS:-$(ls -d "$SDK"/build-tools/34.* 2>/dev/null | tail -1)}
PLAT=${ANDROID_JAR:-$(ls "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1)}
if [ -n "$JDK" ]; then JBIN="$JDK/bin"; else JBIN=$(dirname "$(command -v javac)"); fi
for f in "$JBIN/javac" "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$PLAT"; do
  [ -e "$f" ] || { echo "找不到 $f —— 请设置 ANDROID_HOME / BUILD_TOOLS / JDK 环境变量"; exit 1; }
done

echo "== 1. 编译资源"
rm -f "$BUILD/res.zip"
"$BT/aapt2" compile --dir "$APP/src/main/res" -o "$BUILD/res.zip"

echo "== 2. 链接资源"
"$BT/aapt2" link \
  -o "$BUILD/base.apk" \
  -I "$PLAT" \
  --manifest "$APP/src/main/AndroidManifest.xml" \
  -R "$BUILD/res.zip" \
  --java "$BUILD/gen" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0 \
  --auto-add-overlay

echo "== 3. 编译 Java"
rm -rf "$BUILD/apk-classes"; mkdir -p "$BUILD/apk-classes"
"$JBIN/javac" -encoding UTF-8 -source 8 -target 8 -bootclasspath "$PLAT" \
  -d "$BUILD/apk-classes" \
  $(find "$APP/src/main/java" "$BUILD/gen" -name '*.java') 2>&1 | grep -v "^警告\|warning" || true

echo "== 4. dex"
rm -rf "$BUILD/dex"; mkdir -p "$BUILD/dex"
"$BT/d8" --release --min-api 26 --lib "$PLAT" --output "$BUILD/dex" \
  $(find "$BUILD/apk-classes" -name '*.class')

echo "== 5. 组装"
cp "$BUILD/base.apk" "$BUILD/unaligned.apk"
(cd "$BUILD/dex" && zip -q -X "$BUILD/unaligned.apk" classes.dex)

echo "== 6. 对齐"
"$BT/zipalign" -f 4 "$BUILD/unaligned.apk" "$BUILD/aligned.apk"

echo "== 7. 签名"
KS=${KEYSTORE:-$ROOT/keystore/flybrain.keystore}
if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  "$JBIN/keytool" -genkeypair -keystore "$KS" -alias flybrain -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass flybrain -keypass flybrain \
    -dname "CN=FlyBrain Runner, O=FlyGen, C=CN" >/dev/null 2>&1
fi
rm -f "$OUT/FlyBrain.apk"
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:flybrain --key-pass pass:flybrain \
  --v1-signing-enabled true --v2-signing-enabled true \
  --out "$OUT/FlyBrain.apk" "$BUILD/aligned.apk"

echo "== 完成"
ls -lh "$OUT/FlyBrain.apk"
