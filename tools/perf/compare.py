#!/usr/bin/env python3
"""比较两次性能数据的中位数，变差超过提醒线就标 ⚠。只提醒，不拦截（退出码总是 0）。
  python3 tools/perf/compare.py baseline after"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2] / 'docs/perf'
# 指标名里有这些字 → 变差多少（%）算需要解释。耗时受机器影响大，放宽；指令数和机器无关，收紧。调试包增量编译时大小会变
LIMITS = [('指令', 10), ('调用原生', 10), ('内存', 15), ('Android debug', 15), ('Android', 5), ('', 30)]


def load(text):
    """指标名 → 中位数（表格最后一列）"""
    out = {}
    for line in text.splitlines():
        m = re.match(r'^\| (.+?) \|(?:.*\|)? ([\d.]+) \|$', line)
        if m:
            out[m[1]] = float(m[2])
    return out


def compare(old, new):
    """每个指标一行：(名称, 旧, 新, 变化%, 是否提醒)；只在一边有的不比"""
    rows = []
    for name in new:
        if not old.get(name):
            continue
        percent = (new[name] - old[name]) / old[name] * 100
        limit = next(v for word, v in LIMITS if word in name)
        rows.append((name, old[name], new[name], percent, percent > limit))
    return rows


def report(a, b, old, new):
    rows = compare(old, new)
    lines = [f'| 指标 | {a} | {b} | 变化 |', '|---|---|---|---|']
    lines += [f"| {n} | {x:g} | {y:g} | {p:+.1f}%{' ⚠' if bad else ''} |" for n, x, y, p, bad in rows]
    bad = sum(r[-1] for r in rows)
    lines += ['', f'⚠ {bad} 项变差超过提醒线，在提交说明里写清原因' if bad else '没有指标超过提醒线']
    skipped = [n for n in {**old, **new} if n not in {r[0] for r in rows}]
    if skipped:
        lines.append('只有一次有、没有比较：' + '、'.join(skipped))
    return '\n'.join(lines)


if __name__ == '__main__':
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    a, b = sys.argv[1:]
    print(report(a, b, *(load((ROOT / f'{n}.md').read_text(encoding='utf-8')) for n in (a, b))))
