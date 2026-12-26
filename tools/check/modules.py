"""业务模块隔离检查：模块之间只能通过 domain/contract 交互。规范见 docs/guide/module-interaction.md

一个包默认自成一个模块（domain 和 ui 里同名的包算同一个），新业务不用登记；几个包属于同一块业务时写进 GROUPS。
"""
import re

DOMAIN = 'shared-domain/src/commonMain/kotlin/com/carai/app/domain/'
UI = 'shared-ui-kuikly/src/commonMain/kotlin/com/carai/app/ui/'
GRAPH = DOMAIN + 'AppGraph.kt'

# 同一块业务的几个包，彼此可以直接用
GROUPS = {
    '爱车': {'vehicle', 'charging', 'scene', 'sentry', 'ota', 'trip', 'report', 'car', 'history'},
    '精选': {'mall', 'order', 'benefit'},
    '我的': {'user', 'me', 'feedback'},
}
# 公共能力：谁都能用；它们不能反过来依赖业务模块
BASE = {
    'domain': {'contract', 'common', 'session', 'auth', 'agreement', 'config', 'env', 'router', 'upload', 'settings', 'assistant', 'genui', 'web'},
    'ui': {'base', 'common', 'contract', 'router', 'genui'},
}
# 组装的地方：可以引用所有模块，但业务模块不能引用它们
ASSEMBLY = {
    'domain': {'', 'api', 'host', 'realtime', 'push'},
    'ui': {'main', 'runtime', 'search', 'assistant', 'debug', 'demo', 'toolbox', 'pages', 'web', 'agreement'},
}

# 整个 App 的入口胶水：页面基类要拿到运行时
ALLOWED = {('ui/base/AppPage.kt', 'runtime')}


def owner(layer, package):
    """→ (种类, 模块名)"""
    if package in BASE[layer]:
        return 'base', package
    if package in ASSEMBLY[layer]:
        return 'assembly', package
    return 'module', next((name for name, packages in GROUPS.items() if package in packages), package)


def graph_members(source):
    """AppGraph 的成员 → 它的类型所在的包"""
    types = {name: path.split('.')[0] for path, name in re.findall(r'^import com\.carai\.app\.domain\.(?=[\w.]+$)([\w.]+)\.(\w+)$', source, re.M)}
    members = {}
    for name, declared, body in re.findall(r'^    va[lr] (\w+)(?:: (\w+))?(?: by lazy \{| get\(\) = )(.*)', source, re.M):
        kind = declared or next(iter(re.findall(r'\b([A-Z]\w+)\(', body)), None)
        if kind in types:
            members[name] = types[kind]
    return members


def check(files, lines, read, fail):
    members = graph_members(read(GRAPH))
    for f in files:
        layer, root = ('domain', DOMAIN) if f.startswith(DOMAIN) else ('ui', UI) if f.startswith(UI) else (None, '')
        if layer is None or not f.endswith('.kt'):
            continue
        relative = f[len(root):]
        kind, name = owner(layer, relative.split('/')[0] if '/' in relative else '')
        if kind == 'assembly':
            continue
        for i, line in lines(f):
            used = [(m[1], m[2], f'{m[2]}.{m[3]}') for m in re.finditer(r'\bcom\.carai\.app\.(domain|ui)\.([a-z]\w*)\.([\w.]+)', line) if not line.startswith('package')]
            used += [('domain', members[m], f'graph.{m}') for m in re.findall(r'\bgraph\.(\w+)', line) if m in members]
            for target_layer, package, what in used:
                target_kind, target = owner(target_layer, package)
                if target_kind == 'base' or (target_kind, target) == (kind, name) or (f'{layer}/{relative}', target) in ALLOWED:
                    continue
                who = f'「{name}」模块' if kind == 'module' else f'公共的 {name}'
                fail(f'{f}:{i}', f'{who}不能直接用「{target}」的 {what}，改用 domain/contract 里的接口、事件或路由（docs/guide/module-interaction.md）')
