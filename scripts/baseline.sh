#!/bin/bash
# 代表页面（社区、爱车、登录 × 浅色、深色、特大字号、大屏）和基线截图比较。说明见 docs/TESTING.md 第 2 节
#   scripts/baseline.sh                        比较，有差别就失败，对比图在 androidApp/build/baselines/
#   scripts/baseline.sh accept car-dark        看过对比图、确认是想要的变化后，更新这一张（可以写多个名字）
set -eo pipefail
cd "$(dirname "$0")/.."
NEW=androidApp/build/baselines; BASE=androidApp/src/test/baselines
if [ "${1:-}" = "accept" ]; then
  shift
  # 基线只能由人确认：不提供「全部更新」，CI 里不能更新
  [ -z "${CI:-}" ] || { echo "CI 里不能更新基线"; exit 1; }
  [ $# -gt 0 ] || { echo "写上要更新的名字，例如 car-dark"; exit 1; }
  for n in "$@"; do [ -f "$NEW/$n.png" ] || { echo "没有 $NEW/$n.png，先运行 scripts/baseline.sh"; exit 1; }; done
  mkdir -p "$BASE"
  for n in "$@"; do cp "$NEW/$n.png" "$BASE/$n.png"; echo "已更新 $n"; done
  exit
fi
rm -rf "$NEW"
LOG=$(mktemp)
if ./gradlew :androidApp:testDebugUnitTest --tests '*VisualBaselineTest' --rerun -Ppreview.baseline=1 --console=plain > "$LOG" 2>&1; then
  echo "✓ 和基线一致"
else
  grep -E "^e: |BASELINE " "$LOG" | sed 's/^ *BASELINE //' | sort -u
  echo "有差别。对比图（旧、新、差别）：$NEW/*-diff.png，完整日志 $LOG"
  exit 1
fi
