#!/usr/bin/env bash
# 编译 Kotlin 侧鸿蒙产物（伞形模块 shared-umbrella → libshared.so + libshared_api.h）并拷贝到 ohosApp/entry；
# 同时拷贝三端共用的车模、场景、Lottie 动画和选车示例图（assets/）。
# 用法（在仓库根目录或任意目录）：./ohosApp/build_shared.sh [debug|release]，默认 debug
# 还是内存不够时临时调大：GRADLE_MEMORY=12g ./ohosApp/build_shared.sh release
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
MODE="${1:-debug}"
case "$MODE" in
  debug)   TASK=linkDebugSharedOhosArm64;   OUT=debugShared;   MEMORY=4g ;;
  # release 要把所有代码放在一起优化，4g 不够，会报 garbage collector is thrashing
  release) TASK=linkReleaseSharedOhosArm64; OUT=releaseShared; MEMORY=8g ;;
  *) echo "usage: $0 [debug|release]"; exit 1 ;;
esac

cd "$ROOT"
./gradlew -c settings.ohos.gradle.kts "-Dorg.gradle.jvmargs=-Xmx${GRADLE_MEMORY:-$MEMORY} -Dfile.encoding=UTF-8" ":shared-umbrella:$TASK"

BIN="$ROOT/shared-umbrella/build/bin/ohosArm64/$OUT"
mkdir -p "$ROOT/ohosApp/entry/libs/arm64-v8a"
cp "$BIN/libshared.so" "$ROOT/ohosApp/entry/libs/arm64-v8a/libshared.so"
cp "$BIN/libshared_api.h" "$ROOT/ohosApp/entry/src/main/cpp/libshared_api.h"
for DIR in scene3d lottie; do
  RAW="$ROOT/ohosApp/entry/src/main/resources/rawfile/$DIR"
  rm -rf "$RAW"
  cp -R "$ROOT/assets/$DIR" "$RAW"
done
# 图片组件的 assets:// 在鸿蒙上从 resfile 里找，不是 rawfile
RES="$ROOT/ohosApp/entry/src/main/resources/resfile/carsale"
rm -rf "$RES"
mkdir -p "$(dirname "$RES")"
cp -R "$ROOT/assets/carsale" "$RES"
echo "copied $BIN/{libshared.so,libshared_api.h} -> ohosApp/entry"
