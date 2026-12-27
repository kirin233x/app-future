#!/usr/bin/env python3
"""根据 shared-core/protocol/*.json 生成 Kotlin 类型、测试样例和 docs/modules/bridge.md 的表格。

用法：改完协议文件后运行 python3 tools/protocol/gen.py，再改三端实现；rules.py 会检查有没有漏。
只写带「由 tools/protocol/gen.py 生成」的文件和文档标记之间的部分，不碰手写代码。
"""
import os
import sys

sys.dont_write_bytecode = True
import contract

os.chdir(os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../..'))
with open(contract.DOC, encoding='utf-8') as h:
    files = contract.outputs(contract.load(), h.read())
for path, body in files.items():
    os.makedirs(os.path.dirname(path), exist_ok=True)
    old = open(path, encoding='utf-8').read() if os.path.isfile(path) else None
    if old != body:
        with open(path, 'w', encoding='utf-8', newline='\n') as h:
            h.write(body)
        print('更新', path)
