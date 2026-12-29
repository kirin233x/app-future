#!/bin/bash
# 提交前的完整检查：铁律 → 单测 → Android 打包 → 鸿蒙 Kotlin 编译。任何一步失败就停下。
#   scripts/verify.sh          全部
#   scripts/verify.sh --host   再加 Android 宿主测试（改了 androidApp、路由、页面栈时）
set -eo pipefail
cd "$(dirname "$0")/.."
python3 tools/check/rules.py
python3 tools/check/test_rules.py
python3 tools/protocol/test_contract.py
python3 tools/release/test_release.py
python3 tools/perf/test_compare.py
TASKS=(:shared-core:jvmTest :shared-domain:jvmTest :androidApp:assembleDebug)
[ "${1:-}" = "--host" ] && TASKS+=(:androidApp:testDebugUnitTest)
./gradlew "${TASKS[@]}" --console=plain
./gradlew -c settings.ohos.gradle.kts :shared-umbrella:compileKotlinOhosArm64 --console=plain
echo "✓ 全部通过。iOS 编译由推送后的 GitHub Actions 检查；鸿蒙打包、真机需要另外验证（docs/TESTING.md 第 5 节）"
