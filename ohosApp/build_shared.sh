#!/usr/bin/env bash
# 编译 Kotlin 侧鸿蒙产物（伞形模块 shared-umbrella → libshared.so + libshared_api.h）并拷贝到 ohosApp/entry；
# 同时拷贝三端共用的车模和场景（assets/scene3d）。
# 用法（在仓库根目录或任意目录）：./ohosApp/build_shared.sh [debug|release]，默认 debug
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
MODE="${1:-debug}"
case "$MODE" in
  debug)   TASK=linkDebugSharedOhosArm64;   OUT=debugShared ;;
  release) TASK=linkReleaseSharedOhosArm64; OUT=releaseShared ;;
  *) echo "usage: $0 [debug|release]"; exit 1 ;;
esac

cd "$ROOT"
./gradlew -c settings.ohos.gradle.kts ":shared-umbrella:$TASK"

BIN="$ROOT/shared-umbrella/build/bin/ohosArm64/$OUT"
mkdir -p "$ROOT/ohosApp/entry/libs/arm64-v8a"
cp "$BIN/libshared.so" "$ROOT/ohosApp/entry/libs/arm64-v8a/libshared.so"
cp "$BIN/libshared_api.h" "$ROOT/ohosApp/entry/src/main/cpp/libshared_api.h"
RAW="$ROOT/ohosApp/entry/src/main/resources/rawfile/scene3d"
rm -rf "$RAW"
cp -R "$ROOT/assets/scene3d" "$RAW"
echo "copied $BIN/{libshared.so,libshared_api.h} -> ohosApp/entry"
