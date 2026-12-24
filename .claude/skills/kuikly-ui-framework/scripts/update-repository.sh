#!/bin/bash
# 本工程固定 Kuikly 版本：下载与工程一致的源码，不拉取最新代码
exec "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)/scripts/setup.sh"
