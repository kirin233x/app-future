#!/usr/bin/env python3
"""构建记录：提交、版本、大小、摘要，和 docs/perf/baseline.md 里的包体比。只报告，不拦截。
  python3 tools/release/summary.py "Android release=androidApp/build/outputs/apk/release/androidApp-release.apk" [platform=android]
在 GitHub 上会写进这次运行的 Summary。文件不存在时直接失败。"""
import hashlib
import os
import re
import subprocess
import sys

import check

GROWTH_PERCENT = 5


def digest(path):
    """目录（iOS 的 .app）按文件名排序后一起算"""
    files = [path] if os.path.isfile(path) else sorted(os.path.join(d, f) for d, _, names in os.walk(path) for f in names)
    if not files:
        raise SystemExit(f'没有构建产物：{path}')
    h, size = hashlib.sha256(), 0
    for f in files:
        with open(f, 'rb') as s:
            data = s.read()
        h.update(data)
        size += len(data)
    return size / 1024 / 1024, h.hexdigest()[:16]


def baseline(name, text):
    m = re.search(r'^\| ' + re.escape(name) + r' \| ([\d.]+) \|$', text, re.M)
    return float(m[1]) if m else None


def row(name, path, text):
    size, sha = digest(path)
    base = baseline(name, text)
    if base is None:
        change = '没有基线'
    else:
        percent = (size - base) / base * 100
        change = f'{percent:+.1f}%' + (f' ⚠ 超过 {GROWTH_PERCENT}%，说明原因' if percent > GROWTH_PERCENT else '')
    return f'| {name} | {size:.2f} MB | {change} | `{sha}` |'


def main(args):
    os.chdir(check.ROOT)
    items = [a.split('=', 1) for a in args]
    platform = dict(items).get('platform')
    text = check.read('.', 'docs/perf/baseline.md')
    sha = subprocess.run(['git', 'rev-parse', '--short', 'HEAD'], capture_output=True, text=True, check=True).stdout.strip()
    lines = [f'### 构建记录 `{sha}`', '版本：' + '、'.join(f'{k} {v}' for k, v in check.versions('.').items()), '',
             '| 产物 | 大小 | 和基线比 | SHA-256 前 16 位 |', '|---|---|---|---|']
    lines += [row(name, path, text) for name, path in items if name != 'platform']
    if platform:
        found = check.problems('.', platform)
        lines += ['', f'**这不是正式包**，发布检查有 {len(found)} 项没通过：' if found else '发布检查通过', *('- ' + p for p in found)]
    out = '\n'.join(lines)
    print(out)
    if os.environ.get('GITHUB_STEP_SUMMARY'):
        with open(os.environ['GITHUB_STEP_SUMMARY'], 'a', encoding='utf-8') as h:
            h.write(out + '\n')


if __name__ == '__main__':
    main(sys.argv[1:])
