#!/usr/bin/env python3
"""Claude Code 每次改完文件后自动运行（.claude/settings.json）：只报告这个文件的违规，让 AI 当场改掉。"""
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
if not path.endswith(('.kt', '.m', '.swift', '.ets', '.md', '.toml')):
    sys.exit(0)
out = subprocess.run([sys.executable, ROOT + '/tools/check/rules.py'], capture_output=True, text=True, encoding='utf-8').stdout
# 占位标记在提交时再查，写的过程中不打扰
found = [line for line in out.split('\n') if line.startswith((path + ':', path + ' ')) and 'TODO' not in line and '脚手架' not in line]
if found:
    print('违反工程铁律，请现在改掉：\n' + '\n'.join(found), file=sys.stderr)
    sys.exit(2)
