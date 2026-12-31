#!/bin/bash
# 在 Mac 上编译 iOS 模拟器版本，不签名。scripts/verify.sh --full 会调用；只改了 iOS 时单独跑
set -eo pipefail
cd "$(dirname "$0")/.."
[ "$(uname)" = "Darwin" ] || { echo "要在 Mac 上跑"; exit 1; }
# 第一次，或改了 Podfile、增删了源文件（工程文件变了）之后要重新 pod install
WS=iosApp/iosApp.xcworkspace
if [ ! -d "$WS" ] || [ iosApp/Podfile -nt "$WS" ] || [ iosApp/iosApp.xcodeproj/project.pbxproj -nt "$WS" ]; then
  ./gradlew :shared-umbrella:generateDummyFramework --console=plain
  (cd iosApp && pod install) && touch "$WS"
fi
LOG=iosApp/build/verify.log; mkdir -p iosApp/build
if (cd iosApp && xcodebuild -workspace iosApp.xcworkspace -scheme iosApp -configuration Debug -sdk iphonesimulator -derivedDataPath build \
    ARCHS="$(uname -m)" ONLY_ACTIVE_ARCH=NO CODE_SIGNING_ALLOWED=NO -IDEBuildingContinueBuildingAfterErrors=YES build) > "$LOG" 2>&1; then
  echo "✓ iOS 编译通过：iosApp/build/Build/Products/Debug-iphonesimulator/iosApp.app"
else
  # 链接错误的具体符号不带 error: 字样，单独找出来
  grep -E "error:|^e: |FAILED" "$LOG" | sort -u | head -40 || true
  grep -nE -A12 'duplicate symbol|Undefined symbols|ld: ' "$LOG" | head -60 || true
  echo "✗ iOS 编译失败，完整日志 $LOG"; exit 1
fi
