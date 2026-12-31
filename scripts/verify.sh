#!/bin/bash
# 提交前的完整检查：铁律 → 单测 → Android 打包 → 鸿蒙 Kotlin 编译。任何一步失败就停下。
#   scripts/verify.sh          全部
#   scripts/verify.sh --host   再加 Android 宿主测试（改了 androidApp、路由、页面栈时）
#   scripts/verify.sh --full   再加 Android release 打包、界面基线、iOS 编译（Mac）、鸿蒙 libshared.so（装了 SDK）
#                              只在本地开发时没有别的地方会再查一遍：每完成一个业务、每天收工前跑一次
set -eo pipefail
cd "$(dirname "$0")/.."
for a in "$@"; do case "$a" in --host|--full) ;; *) echo "不认识的参数 $a"; sed -n '2,6s/^# *//p' "$0"; exit 1 ;; esac; done
MODE="${1:-}"
python3 tools/check/rules.py
# 这几个互不影响，一起跑
PIDS=()
for t in check/test_rules hooks/test_hooks migrate/test_legacy protocol/test_contract release/test_release perf/test_compare; do python3 "tools/$t.py" & PIDS+=($!); done
for p in "${PIDS[@]}"; do wait "$p"; done
TASKS=(:shared-core:jvmTest :shared-domain:jvmTest :androidApp:assembleDebug)
[ -n "$MODE" ] && TASKS+=(:androidApp:testDebugUnitTest)
[ "$MODE" = "--full" ] && TASKS+=(:androidApp:assembleRelease)
./gradlew "${TASKS[@]}" --console=plain
./gradlew -c settings.ohos.gradle.kts :shared-umbrella:compileKotlinOhosArm64 --console=plain
SKIPPED="鸿蒙 HAP 打包、三端真机（用 skill device-verify）"
if [ "$MODE" = "--full" ]; then
  scripts/baseline.sh
  if [ "$(uname)" = "Darwin" ] && command -v xcodebuild >/dev/null; then scripts/verify_ios.sh; else SKIPPED="iOS 编译（要 Mac 和 Xcode）、$SKIPPED"; fi
  if [ -d "${OHOS_SDK_HOME:-}" ]; then ohosApp/build_shared.sh; else SKIPPED="鸿蒙 libshared.so（没有设置 OHOS_SDK_HOME）、$SKIPPED"; fi
else
  SKIPPED="Android release、界面基线、iOS 编译（用 --full）、$SKIPPED"
fi
echo "✓ 上面的都通过了。没有检查：$SKIPPED"
