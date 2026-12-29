#!/usr/bin/env python3
"""Claude Code 每次改完文件后自动运行（.claude/settings.json）：只报告这个文件的违规，让 AI 当场改掉；改了底座就提醒一句。"""
import json
import os
import subprocess
import sys

for stream in (sys.stdout, sys.stderr):
    stream.reconfigure(encoding='utf-8')  # Windows 控制台默认不是 UTF-8
ROOT = os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../..')
try:
    path = json.load(sys.stdin).get('tool_input', {}).get('file_path', '')
    path = os.path.relpath(os.path.join(ROOT, path), ROOT).replace(os.sep, '/')
except (ValueError, AttributeError):
    sys.exit(0)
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
