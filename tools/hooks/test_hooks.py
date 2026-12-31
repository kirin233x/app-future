#!/usr/bin/env python3
"""检查钩子自己的测试：改文件后的检查在主目录和 worktree 里都有效。约 10 秒，在临时副本里跑。"""
import json
import os
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor

for stream in (sys.stdout, sys.stderr):
    stream.reconfigure(encoding='utf-8')  # Windows 控制台默认不是 UTF-8
ROOT = os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../..')
sys.dont_write_bytecode = True
sys.path.insert(0, ROOT + '/tools/check')
from test_rules import CORE, UI, prepare

wrong = []


def expect(name, code, out, want_code, want_text=''):
    if code != want_code or want_text not in out:
        wrong.append(f'✗ {name}：应该退出 {want_code} 并提到「{want_text}」，实际 {code}：{out[:300]}')


def edited(main, path):
    """模拟 Claude Code 改完一个文件；钩子总是从主目录运行"""
    r = subprocess.run([sys.executable, main + '/tools/hooks/after_edit.py'], input=json.dumps({'tool_input': {'file_path': path}}), capture_output=True, text=True, encoding='utf-8')
    return r.returncode, r.stderr


with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as tmp:
    c = prepare(os.path.join(tmp, 'main'))
    tree = c.root + '/.claude/worktrees/t'
    c.git('worktree', 'add', '-q', tree, '-b', 't')
    bad, base, good = UI + 'mall/Wrong.kt', CORE + 'CoreGraph.kt', UI + 'me/MePage.kt'
    cases = []
    for where, root in (('主目录', c.root), ('worktree', tree)):
        with open(f'{root}/{bad}', 'w', encoding='utf-8') as h:
            h.write('package com.carai.app.ui.mall\n\nval x = Color(0xFF000000)\n')
        cases += [(f'{where}里违规', f'{root}/{bad}', 2, '颜色用 AppColors'), (f'{where}里改底座', f'{root}/{base}', 2, '是底座文件'), (f'{where}里正常改', f'{root}/{good}', 0, '')]
    other = os.path.join(tmp, 'legacy', 'A.kt')
    os.makedirs(os.path.dirname(other))
    open(other, 'w').close()
    cases.append(('别的工程的文件', other, 0, ''))
    with ThreadPoolExecutor(min(4, os.cpu_count() or 1)) as pool:
        for (name, _, code, text), result in zip(cases, pool.map(lambda case: edited(c.root, case[1]), cases)):
            expect(name, *result, code, text)
print('\n'.join(wrong) or '✓ 改文件后的检查在主目录和 worktree 里都有效')
sys.exit(1 if wrong else 0)
