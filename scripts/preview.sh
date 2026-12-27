#!/bin/bash
# 渲染 Kuikly 页面并截图（JVM，无需手机）。说明见 docs/guide/page-preview.md
#   scripts/preview.sh 'home?tab=me' 'component_demo?id=icons swipe:200,700,200,100 wait:500'
#   UI_LANG=en SKIN=teal FONT=xlarge scripts/preview.sh settings
#   SIZE=890x626 scripts/preview.sh 'home?tab=car'        # iPhone Duo 展开；合上 466x678
#   THEME=dark GUEST=1 OUT=/tmp/shots scripts/preview.sh home
cd "$(dirname "$0")/.." || exit 1
OUT=${OUT:-$PWD/androidApp/build/previews}; mkdir -p "$OUT"; LOG="$OUT/preview.log"
PAGES=$(IFS=';'; echo "$*")
./gradlew :androidApp:testDebugUnitTest --tests '*PagePreviewTest.capture' --rerun \
  -Ppreview.pages="$PAGES" -Ppreview.out="$OUT" -Ppreview.theme="${THEME:-light}" -Ppreview.guest="${GUEST:-0}" \
  -Ppreview.lang="${UI_LANG:-zh-Hans}" -Ppreview.skin="${SKIN:-default}" -Ppreview.font="${FONT:-standard}" -Ppreview.size="${SIZE:-}" >"$LOG" 2>&1
CODE=$?
grep -E "PREVIEW |A11Y |^e: |FAILED|KRException|onUnhandledException|error:|went wrong" "$LOG" | awk '!s[$0]++' | cut -c1-300 | head -200
# 页面异常后会自动显示错误页或恢复，截图未必看得出来，这里直接判失败
CRASHES=$(grep -c "onUnhandledException" "$LOG"); if [ "$CRASHES" -gt 0 ]; then echo "!! 页面异常 $CRASHES 次"; CODE=1; fi
echo "exit $CODE（完整日志 $LOG）"; exit $CODE
