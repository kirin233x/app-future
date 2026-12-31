#!/usr/bin/env python3
"""Claude Code 每次改完文件后自动运行（.claude/settings.json）：只报告这个文件的违规，让 AI 当场改掉；改了底座就提醒一句。"""
import json
import os
import subprocess
import sys

for stream in (sys.stdout, sys.stderr):
    stream.reconfigure(encoding='utf-8')  # Windows 控制台默认不是 UTF-8
MAIN = os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../..')


def common_dir(d):
    """同一个仓库的所有 worktree，这个目录都一样"""
    r = subprocess.run(['git', 'rev-parse', '--git-common-dir'], cwd=d, capture_output=True, text=True, encoding='utf-8')
    return os.path.realpath(os.path.join(d, r.stdout.strip())) if r.returncode == 0 else None


def root_of(path):
    """文件在哪份工作区里。子 agent 会在 .claude/worktrees/ 下改，要用那一份的规则查那一份的代码；别的工程的文件不管"""
    d = os.path.dirname(path)
    while not os.path.isfile(d + '/tools/check/rules.py'):
        if os.path.dirname(d) == d:
            return None
        d = os.path.dirname(d)
    return d if os.path.samefile(d, MAIN) or common_dir(d) == common_dir(MAIN) else None


try:
    path = os.path.join(MAIN, json.load(sys.stdin).get('tool_input', {}).get('file_path', ''))
except (ValueError, AttributeError):
    sys.exit(0)
ROOT = root_of(path)
if not ROOT:
    sys.exit(0)
path = os.path.relpath(path, ROOT).replace(os.sep, '/')
sys.dont_write_bytecode = True
sys.path.insert(0, ROOT + '/tools/check')
import base
area = base.area(path)
if area:
    print(f'提醒：{path} 是底座文件（{area}），会影响整个 App。业务需求一般不用改它，先查 docs/CAPABILITIES.md 有没有现成用法；'
          '确实是任务要求的就继续，并在汇报里写明改了什么、为什么。', file=sys.stderr)
if not path.endswith(('.kt', '.m', '.swift', '.ets', '.md', '.toml')):
    sys.exit(2 if area else 0)
out = subprocess.run([sys.executable, ROOT + '/tools/check/rules.py'], capture_output=True, text=True, encoding='utf-8').stdout
# 占位标记在提交时再查，写的过程中不打扰
found = [line for line in out.split('\n') if line.startswith((path + ':', path + ' ')) and 'TODO' not in line and '脚手架' not in line]
if found:
    print('违反工程铁律，请现在改掉：\n' + '\n'.join(found), file=sys.stderr)
if found or area:
    sys.exit(2)  # 2 = 把上面的话告诉 AI，不会打断用户
