#!/bin/bash
# 每台电脑执行一次：打开提交前检查、下载与工程同版本的 Kuikly 源码（给 AI 查 API）、检查环境。可重复执行。
cd "$(dirname "$0")/.." || exit 1
WARN=0
warn() { echo "⚠ $1"; WARN=1; }

git config core.hooksPath tools/hooks && echo "✓ 提交前自动检查已打开"

VERSION=$(sed -n 's/^kuikly = "\([0-9.]*\)-.*/\1/p' gradle/libs.versions.toml)
DIR=.claude/skills/kuikly-compose-ui-framework/references/KuiklyUI
if [ "$(cat "$DIR/.version" 2>/dev/null)" = "$VERSION" ]; then
  echo "✓ Kuikly 源码 $VERSION 已就绪"
else
  echo "→ 下载 Kuikly 源码 $VERSION（约 200MB）"
  rm -rf "$DIR.tmp"
  if git -c advice.detachedHead=false clone -q --depth 1 --branch "$VERSION" https://github.com/Tencent-TDS/KuiklyUI.git "$DIR.tmp"; then
    rm -rf "$DIR.tmp/.git" "$DIR" && mv "$DIR.tmp" "$DIR" && echo "$VERSION" > "$DIR/.version" && echo "✓ 已放到 $DIR"
  else
    rm -rf "$DIR.tmp"; warn "下载失败，稍后重跑本脚本。没有源码时 AI 只能参考仓库里的现有用法"
  fi
fi

JAVA=$( ("${JAVA_HOME:+$JAVA_HOME/bin/}java" -version) 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)
case "$JAVA" in 17|21) echo "✓ JDK $JAVA" ;; *) warn "需要 JDK 17 或 21，当前：${JAVA:-没找到}" ;; esac
if grep -qs '^sdk\.dir=.' local.properties || [ -n "$ANDROID_HOME" ]; then echo "✓ Android SDK 已配置"; else warn "没有 local.properties：复制 local.properties.example 并填 sdk.dir"; fi
[ $WARN = 0 ] && echo "✓ 全部就绪，可以开始开发" || exit 1
