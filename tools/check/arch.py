#!/usr/bin/env python3
"""架构体检报告：把「要不要拆、有没有越界的苗头」需要的数据列出来，给 architecture-check skill 用。只报告，不拦截。

用法：
  python3 tools/check/arch.py            看这次改动（没提交的改动；没有就看最后一次提交）
  python3 tools/check/arch.py --base X   看从 X 到现在的改动
  python3 tools/check/arch.py --all      看整个工程
会拦截提交的硬规则在 rules.py。
"""
import argparse
import os
import re
import subprocess
import sys
from collections import defaultdict

sys.dont_write_bytecode = True
import modules
from modules import DOMAIN, GRAPH, UI

for stream in (sys.stdout, sys.stderr):
    stream.reconfigure(encoding='utf-8')  # Windows 控制台默认不是 UTF-8
os.chdir(os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../..'))

CONTRACT = DOMAIN + 'contract/'
FILE_WARN = 450       # 硬上限 600
STATES = 6            # 一个页面文件里的 mutableStateOf
WRITES = 3            # 一个页面文件里会改数据的操作
API_MEMBERS = 8       # 一个对外接口的成员数


def git(*args):
    return subprocess.run(['git', '-c', 'core.quotePath=false', *args], capture_output=True, text=True, encoding='utf-8').stdout


def read(f):
    with open(f, encoding='utf-8', errors='replace') as h:
        return h.read()


def module_of(f):
    for layer, root in (('domain', DOMAIN), ('ui', UI)):
        if f.startswith(root):
            rest = f[len(root):]
            return modules.owner(layer, rest.split('/')[0] if '/' in rest else '')
    return None, None


def changed_files(base):
    if base:
        out = git('diff', '--name-only', base)
    else:
        out = git('diff', '--name-only', 'HEAD')
    out += git('ls-files', '-o', '--exclude-standard')
    return set(out.split('\n')) - {''} or set(git('diff', '--name-only', 'HEAD~1', 'HEAD').split('\n')) - {''}


def section(title, rows, hint):
    if rows:
        print(f'\n■ {title}\n  → {hint}')
        for r in rows:
            print(f'  - {r}')


def heavy_pages(files):
    for f in files:
        # 组件目录和演示页不是业务
        if f.startswith(UI) and module_of(f)[0] == 'module' or f.startswith(UI + 'pages/'):
            s = read(f)
            states, writes = len(re.findall(r'\bmutableStateOf\b', re.sub(r'^import .*', '', s, flags=re.M))), len(re.findall(r'\bwithLoading \{|\bsubmitting = true', s))
            if not re.search(r'\brememberViewModel\b', s) and (states >= STATES or writes >= WRITES):
                yield f'{f}：{states} 个状态，{writes} 个提交操作'


def contract_usage(files):
    """对外接口 → 用到它的业务模块（不含提供方）"""
    members = {m: t for m, t in re.findall(r'^    val (\w+): (\w+Api)\b', read(GRAPH), re.M)}
    users, providers = defaultdict(set), {}
    for f in files:
        kind, name = module_of(f)
        if kind == 'module':
            s = read(f)
            for m, api in members.items():
                if re.search(rf'\) : (?:\w+, )*{api}\b', s):
                    providers[api] = name
                if re.search(rf'\bgraph\.{m}\b|\b{api}\b', s):
                    users[api].add(name)
    return {api: names - {providers.get(api)} for api, names in users.items()}


def same_names(files):
    """两个以上业务模块里同名的类和函数，多半是重复实现"""
    found = defaultdict(set)
    for f in files:
        kind, name = module_of(f)
        if kind == 'module':
            for n in re.findall(r'^(?:(?:private|internal|data|enum|sealed) )*(?:class|fun|object) (?:<[^>]*> )?(?:\w+\.)?(\w{6,})', read(f), re.M):
                found[n].add(name)
    return {n: m for n, m in found.items() if len(m) > 1}


def main():
    p = argparse.ArgumentParser()
    p.add_argument('--base')
    p.add_argument('--all', action='store_true')
    a = p.parse_args()
    kotlin = [f for f in git('ls-files', '-co', '--exclude-standard').split('\n') if f.endswith('.kt') and f.startswith('shared-') and os.path.isfile(f)]
    changed = set(kotlin) if a.all else changed_files(a.base)
    source = [f for f in kotlin if '/commonMain/' in f]
    mine = [f for f in source if f in changed]

    print('范围：' + ('整个工程' if a.all else f'{len(changed)} 个改动的文件'))
    touched = sorted({n for k, n in map(module_of, mine) if k == 'module'})
    if not a.all:
        print('涉及的业务模块：' + ('、'.join(touched) or '无'))
        section('同时改了多个业务模块', ['、'.join(touched)] if len(touched) > 1 else [], '一个需求要改几个模块，说明边界可能划错了，或该加对外接口；纯粹是接口两端一起改的可以忽略')
        section('改了公共部分', sorted(f for f in changed if module_of(f)[0] == 'base' or f.startswith(('shared-core/src/commonMain', 'shared-uikit/src/commonMain'))), '确认是真的通用：去掉业务名词还说得通，至少两处会用')
        section('改了检查规则或模块分组', sorted(f for f in changed if f.startswith('tools/check/')), '放宽规则、加例外、合并分组都要用户同意过')
        section('改了对外接口', sorted(f for f in changed if f.startswith(CONTRACT)), '只放别人真正需要的字段；改名、删字段会影响所有使用方')
    section('接近文件上限', [f'{f}：{n} 行' for f in mine if (n := read(f).count('\n')) > FILE_WARN], '按职责拆成同目录的几个文件，不要等到 600 行')
    section('状态和操作太多，又没有 ViewModel', list(heavy_pages(mine)), '考虑加 ViewModel，见 docs/guide/viewmodel.md')
    names = {n for f in mine for n in re.findall(r'\b(?:class|fun|object) (?:<[^>]*> )?(?:\w+\.)?(\w{6,})', read(f))}
    section('几个业务模块里有同名的类或函数', [f'{n}：{"、".join(sorted(m))}' for n, m in sorted(same_names(source).items()) if n in names], '内容相同就提到公共的地方；只是碰巧同名可以忽略')
    users = contract_usage(source)
    section('对外接口的使用方', [f'{api}：{"、".join(sorted(m))}' for api, m in sorted(users.items()) if a.all or m & set(touched)], '看趋势：一个模块依赖的接口越来越多，说明它的职责可能放错了')
    fat = [f'{n}：{c} 个成员' for f in source if f.startswith(CONTRACT) for n, body in re.findall(r'^interface (\w+)[^{\n]*\{\n(.*?)^\}', read(f), re.M | re.S) if (c := len(re.findall(r'^    (?:suspend )?(?:fun|val) ', body, re.M))) > API_MEMBERS]
    section('对外接口太大', fat, '按使用方拆成几个小接口')
    if a.all:
        sizes = defaultdict(lambda: [0, 0])
        for f in source:
            kind, name = module_of(f)
            if kind == 'module':
                sizes[name][0 if f.startswith(DOMAIN) else 1] += read(f).count('\n')
        section('业务模块大小（逻辑 / 界面，行）', [f'{n}：{d} / {u}' for n, (d, u) in sorted(sizes.items(), key=lambda x: -sum(x[1]))], '界面远多于逻辑时，看看有没有业务规则写在页面里；单个模块超过 8000 行考虑拆成独立的 Gradle 模块（CLAUDE.md 第 8 节）')
        print(f'\nAppGraph.kt：{read(GRAPH).count(chr(10))} 行（只有公共设施和模块清单，加业务只多一两行；明显变长说明业务写错了地方）')


if __name__ == '__main__':
    main()
