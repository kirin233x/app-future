#!/bin/bash
# 性能对比：同一组场景重复跑几遍，输出每次的原始值和中位数。条件和怎么看结果见 docs/perf/README.md
#   scripts/perf.sh 名称 [次数]      结果写到 docs/perf/<名称>.md，并和 baseline 比较，变差的标 ⚠（只提醒）
set -eo pipefail
cd "$(dirname "$0")/.."
NAME=${1:?用法：scripts/perf.sh 名称 [次数]}; TIMES=${2:-5}
OUT=$(mktemp -d)
./gradlew -q :androidApp:assembleDebug :androidApp:assembleRelease
for i in $(seq "$TIMES"); do
  OUT="$OUT/$i" scripts/preview.sh \
    'home?tab=community perf:scroll swipe:200,700,200,200 wait:600 swipe:200,700,200,200 wait:600 swipe:200,700,200,200 wait:600 perf' \
    'post_detail?id=recommend-1 perf:detail swipe:200,700,200,200 wait:600 perf' \
    'assistant perf:assistant wait:500 perf' > /dev/null
  echo "第 $i 次完成"
done
python3 tools/perf/summary.py "$NAME" "$OUT"
[ "$NAME" = baseline ] || { echo; python3 tools/perf/compare.py baseline "$NAME"; }
