#!/usr/bin/env python3
"""底座锁：影响整个 App 的文件记在 base.lock 里，内容变了、多了、少了，检查就不通过，直到负责人确认。

  python3 tools/check/lock.py                 看哪些锁住的文件变了
  python3 tools/check/lock.py accept "原因"    看过改动后确认（要本人在终端里输入「同意」）

业务开发不需要改这些文件。AI 助手不能自己执行 accept：先说明要改什么、为什么，得到用户同意，由用户执行。
范围和理由见 docs/RULES.md 第 1 节。
"""
import datetime
import hashlib
import os
import subprocess
import sys

LOCK = 'tools/check/base.lock'
CORE = 'shared-core/src/'
DOMAIN = 'shared-domain/src/commonMain/kotlin/com/carai/app/domain/'
UIKIT = 'shared-uikit/src/commonMain/kotlin/com/carai/app/uikit/'
UI = 'shared-ui-kuikly/src/commonMain/kotlin/com/carai/app/ui/'

# (说明, 以这些开头的文件)
AREAS = [
    ('规则与检查', ('AGENTS.md', 'CLAUDE.md', 'docs/RULES.md', '.claude/settings.json', '.github/', 'scripts/verify.sh', 'scripts/baseline.sh',
               'tools/check/', 'tools/hooks/', 'tools/protocol/', 'tools/release/')),
    ('构建与版本', ('gradle/', 'gradle.properties', 'settings.gradle.kts', 'settings.ohos.gradle.kts', 'iosApp/Podfile', 'ohosApp/entry/oh-package.json5')),
    ('能力层和它的测试', (CORE,)),
    ('原生协议', ('shared-core/protocol/',)),
    ('登录、权限和高风险确认', tuple(DOMAIN + d for d in ('session/', 'auth/', 'router/', 'verify/'))),
    ('助手引擎', (DOMAIN + 'assistant/',)),
    ('界面底座', tuple(UIKIT + d for d in ('bridge/', 'page/', 'router/', 'theme/'))),
    ('运行时', (UI + 'base/', UI + 'runtime/', 'shared-umbrella/')),
    ('界面基线截图', ('androidApp/src/test/baselines/',)),
]
# 在锁住的目录里，但加业务时本来就要改的登记处
OPEN = (LOCK, UI + 'runtime/ModuleAssembly.kt')


def area(f):
    if f in OPEN:
        return None
    if f.endswith('.gradle.kts'):
        return '构建与版本'
    return next((name for name, prefixes in AREAS if f.startswith(prefixes)), None)


def digest(f):
    with open(f, 'rb') as h:
        # Windows 上 git 可能把换行改成 CRLF，不算改动
        return hashlib.sha256(h.read().replace(b'\r\n', b'\n')).hexdigest()[:16]


def recorded():
    if not os.path.isfile(LOCK):
        return {}
    with open(LOCK, encoding='utf-8') as h:
        return {path: value for value, path in (line.rstrip('\n').split('  ', 1) for line in h if line.strip() and not line.startswith('#'))}


def changes(files):
    """→ [(文件, 改了什么)]"""
    now, before = {f: digest(f) for f in files if area(f)}, recorded()
    return sorted([(f, '改动') for f in now if f in before and now[f] != before[f]]
                  + [(f, '新增') for f in now if f not in before]
                  + [(f, '删除') for f in before if f not in now])


def check(files, fail):
    for f, what in changes(files):
        fail(f, f'锁住的底座文件有{what}（{area(f)}），还没有得到负责人确认。AI：撤掉这个改动；确实需要就停下来说明理由，'
                f'用户同意后由用户执行 python3 tools/check/lock.py accept "原因"')


def accept(files, reason):
    found = changes(files)
    if not found:
        return print('✓ 没有要确认的改动')
    print('\n'.join(f'  {what}  {f}' for f, what in found))
    # 云端会话没有终端，用户在对话里同意后由助手执行；本地必须本人输入
    cloud = os.environ.get('CLAUDE_CODE_REMOTE') == 'true'
    if not cloud:
        if not sys.stdin.isatty():
            sys.exit('✗ 要由用户本人在终端里执行。AI 助手到这里就停下，把上面的清单和理由告诉用户')
        if input('以上改动会影响整个 App。看过 git diff，确认要改就输入「同意」：').strip() != '同意':
            sys.exit('没有确认')
    with open(LOCK, 'w', encoding='utf-8', newline='\n') as h:
        h.write('# 由 tools/check/lock.py 生成，不要手改。每次确认的原因看这个文件的 git 历史\n')
        h.write(f'# 最近一次：{datetime.date.today()} · {"云端会话" if cloud else "本人"}确认 · {" ".join(reason.split())}\n')
        h.writelines(f'{digest(f)}  {f}\n' for f in sorted(files) if area(f))
    print(f'✓ 已确认 {len(found)} 个文件，把 {LOCK} 和改动一起提交')


def main():
    for stream in (sys.stdout, sys.stderr):
        stream.reconfigure(encoding='utf-8')  # Windows 控制台默认不是 UTF-8
    os.chdir(os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../..'))
    out = subprocess.check_output(['git', 'ls-files', '-co', '--exclude-standard', '-z']).decode()
    files = sorted({f for f in out.split('\0') if f and os.path.isfile(f)})
    if len(sys.argv) == 3 and sys.argv[1] == 'accept' and sys.argv[2].strip():
        return accept(files, sys.argv[2])
    if len(sys.argv) > 1:
        sys.exit(__doc__)
    found = changes(files)
    print('\n'.join(f'{what}  {f}（{area(f)}）' for f, what in found) or '✓ 锁住的文件都没有变')


if __name__ == '__main__':
    main()
