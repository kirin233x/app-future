#!/usr/bin/env python3
"""把 scripts/perf.sh 的多次日志汇总成一张表：每次的原始值 + 中位数。样本少，不算 P90 / P99。"""
import datetime
import os
import pathlib
import re
import statistics
import subprocess
import sys

name, root = sys.argv[1], pathlib.Path(sys.argv[2])
# 指标名 → 在日志里怎么找
METRICS = [
    ('冷启动到第一帧（ms）', r'Perf\]:startup (\d+)ms'),
    ('首页首帧（ms）', r'Perf\]:page (\d+)ms \{page=home'),
    ('帖子详情首帧（ms）', r'Perf\]:page (\d+)ms \{page=post_detail'),
    ('助手首帧，第一次使用（ms）', r'Perf\]:page (\d+)ms \{page=assistant'),
    ('首页首个有效内容（ms）', r'Perf\]:content (\d+)ms \{.*page=home'),
    ('帖子详情首个有效内容（ms）', r'Perf\]:content (\d+)ms \{.*page=post_detail'),
    ('首页可交互（ms）', r'Perf\]:interactive (\d+)ms \{page=home'),
    ('首页打开期间调用原生（次）', r'Perf\]:content \d+ms \{page=home.*?bridge_calls=(\d+)'),
    ('社区滚动：原生指令总数', r'PERF \[scroll\] 帧 .*? 共 (\d+)'),
    ('社区滚动：单帧指令峰值', r'PERF \[scroll\] 帧 .*?峰值 (\d+)'),
    ('社区滚动：第 1 帧的指令（开始前没做完的）', r'PERF \[scroll\] 第 1 帧 (\d+)'),
    ('社区滚动：不含第 1 帧的指令总数', r'PERF \[scroll\] 第 1 帧 .*? 共 (\d+)'),
    ('社区滚动：不含第 1 帧的单帧指令峰值', r'PERF \[scroll\] 第 1 帧 .*?峰值 (\d+)'),
    ('社区滚动：Kuikly 线程单帧中位（us）', r'PERF \[scroll\] 帧 .*?Kuikly线程 us 中位 (\d+)'),
    ('详情滚动：原生指令总数', r'PERF \[detail\] 帧 .*? 共 (\d+)'),
    ('社区滚动后内存（MB）', r'PERF \[scroll\] 内存 (\d+)'),
    ('助手打开后内存（MB）', r'PERF \[assistant\] 内存 (\d+)'),
]
logs = [(d / 'preview.log').read_text(errors='replace') for d in sorted(root.iterdir(), key=lambda d: int(d.name))]
sha = subprocess.run(['git', 'rev-parse', '--short', 'HEAD'], capture_output=True, text=True).stdout.strip()
dirty = '（有未提交改动）' if subprocess.run(['git', 'status', '--porcelain', '--untracked-files=no'], capture_output=True).stdout else ''
rows = [f'# 性能数据：{name}', '', f'{datetime.date.today()} · `{sha}`{dirty} · {len(logs)} 次 · 桌面 JVM（Robolectric，{os.cpu_count()} 核），只能同一台机器前后对比，条件见 [README](README.md)', '',
        '| 指标 | 每次 | 中位数 |', '|---|---|---|']
for label, pattern in METRICS:
    values = [int(m[1]) for log in logs if (m := re.search(pattern, log))]
    if values:
        rows.append(f"| {label} | {' / '.join(map(str, values))} | {statistics.median(values):g} |")
rows += ['', '| 安装包 | 大小（MB） |', '|---|---|']
for kind in ('debug', 'release'):
    apk = pathlib.Path(f'androidApp/build/outputs/apk/{kind}/androidApp-{kind}.apk')
    if apk.exists():
        rows.append(f'| Android {kind} | {apk.stat().st_size / 1e6:.2f} |')
out = pathlib.Path('docs/perf') / f'{name}.md'
out.write_text('\n'.join(rows) + '\n')
print('\n'.join(rows))
print(f'→ {out}')
