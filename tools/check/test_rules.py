#!/usr/bin/env python3
"""检查自己的测试：在临时副本里逐个故意写错，确认 rules.py 会拦下来（改底座是提醒），并且正常加业务不会被误报。约半分钟。

加一条规则时，在 CASES 里加一例。跑完后你的工作区不会有任何变化。
"""
import os
import queue
import shutil
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor

for stream in (sys.stdout, sys.stderr):
    stream.reconfigure(encoding='utf-8')  # Windows 控制台默认不是 UTF-8
ROOT = os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../..')
PKG = 'src/commonMain/kotlin/com/carai/app/'
CORE, DOMAIN, UIKIT, UI = 'shared-core/' + PKG + 'core/', 'shared-domain/' + PKG + 'domain/', 'shared-uikit/' + PKG + 'uikit/', 'shared-ui-kuikly/' + PKG + 'ui/'
BASE = '改动了底座文件'


class Copy:
    """一份可以随便改的工程副本"""

    def __init__(self, root):
        self.root = root

    def git(self, *args):
        subprocess.run(['git', '-c', 'user.name=t', '-c', 'user.email=t@localhost', '-c', 'commit.gpgsign=false', '-c', 'core.hooksPath=/dev/null', *args], cwd=self.root, check=True, capture_output=True)

    def write(self, path, text):
        full = os.path.join(self.root, path)
        os.makedirs(os.path.dirname(full), exist_ok=True)
        with open(full, 'w', encoding='utf-8', newline='\n') as h:
            h.write(text)

    def read(self, path):
        with open(os.path.join(self.root, path), encoding='utf-8') as h:
            return h.read()

    def edit(self, path, old, new):
        text = self.read(path)
        assert old in text, f'{path} 里没有「{old}」，更新这条用例'
        self.write(path, text.replace(old, new, 1))

    def rules(self):
        r = subprocess.run([sys.executable, 'tools/check/rules.py'], cwd=self.root, capture_output=True, text=True, encoding='utf-8')
        return r.returncode, r.stdout + r.stderr


def page(code):
    """一个业务页面文件里写了这样一行"""
    return lambda c: c.write(UI + 'mall/Wrong.kt', f'package com.carai.app.ui.mall\n\n{code}\n')


def logic(code, where='mall'):
    return lambda c: c.write(DOMAIN + where + '/Wrong.kt', f'package com.carai.app.domain.{where}\n\n{code}\n')


def append(path, text):
    return lambda c: c.write(path, c.read(path) + text)


def replace(path, old, new):
    return lambda c: c.edit(path, old, new)


def remove(path):
    return lambda c: os.remove(os.path.join(c.root, path))


TEST = 'shared-domain/src/commonTest/kotlin/com/carai/app/domain/CartTest.kt'
# (写错了什么, 应该报的话, 怎么写错)
CASES = [
    # 改底座：只提醒，不拦
    ('改网络层', BASE, append(CORE + 'net/HttpClient.kt', '\n')),
    ('在 core 里加文件', BASE, lambda c: c.write(CORE + 'util/Extra.kt', 'package com.carai.app.core.util\n')),
    ('删 core 的测试文件', '不能靠删测试', remove('shared-core/src/commonTest/kotlin/com/carai/app/core/CapabilityTest.kt')),
    ('改登录态', BASE, append(DOMAIN + 'session/SessionManager.kt', '\n')),
    ('改高风险确认', BASE, append(DOMAIN + 'verify/Approver.kt', '\n')),
    ('改页面基类', BASE, append(UIKIT + 'page/BasePage.kt', '\n')),
    ('加依赖', BASE, append('shared-ui-kuikly/build.gradle.kts', '\n')),
    ('改原生协议', BASE, append('shared-core/protocol/KRKVModule.json', '\n')),
    ('给检查规则加例外', BASE, append('tools/check/modules.py', '\n')),
    ('删铁律', BASE, replace('AGENTS.md', '10. **文件不超过 600 行**', '10. **文件不超过 6000 行**')),
    ('自己更新基线截图', BASE, remove('androidApp/src/test/baselines/car-dark.png')),
    # 分层和模块边界
    ('domain 引用 Kuikly', 'core / domain 不能依赖 Kuikly', logic('import com.tencent.kuikly.core.base.Color')),
    ('domain 引用界面', 'domain 不能依赖界面层', logic('import com.carai.app.ui.router.Pages')),
    ('uikit 认识业务', 'uikit 不能认识业务', lambda c: c.write(UIKIT + 'components/Wrong.kt', 'package com.carai.app.uikit.components\n\nimport com.carai.app.domain.mall.Product\n')),
    ('core 依赖上层', 'core 不能依赖上层', lambda c: c.write(CORE + 'util/Wrong.kt', 'package com.carai.app.core.util\n\nimport com.carai.app.domain.AppGraph\n')),
    ('精选直接引用爱车', '不能直接用「爱车」', logic('import com.carai.app.domain.vehicle.VehicleManager')),
    ('精选的页面用 graph.vehicles', '不能直接用「爱车」', page('fun wrong(graph: AppGraph) = graph.vehicles')),
    ('公共模块依赖业务', '不能直接用「精选」', logic('import com.carai.app.domain.mall.Product', 'contract')),
    ('业务类接收整个 AppGraph', '不能拿整个 AppGraph', logic('import com.carai.app.domain.AppGraph')),
    ('业务类型写进 AppGraph', 'AppGraph 里不写业务的', replace(DOMAIN + 'AppGraph.kt', '\nimport ', '\nimport com.carai.app.domain.mall.MallRepository\nimport ')),
    # 绕过底座
    ('官方 Compose 包', '官方包在 iOS / 鸿蒙上没有', page('import androidx.compose.ui.Modifier')),
    ('页面发请求', '页面不直接发请求', page('val x = graph.apiClient')),
    ('页面读写存储', '页面不直接读写存储', page('val x = core.kv("a")')),
    ('页面里写 ViewModel', 'ViewModel 放在 domain', page('class WrongViewModel')),
    ('页面写死颜色', '颜色用 AppColors', page('val x = Color(0xFF000000)')),
    ('页面写死文案', 'i18n', page('@Composable\nfun Wrong() {\n    BodyText("立即购买")\n}')),
    ('自己造协程作用域', '不自己造协程作用域', logic('val scope = CoroutineScope(EmptyCoroutineContext)')),
    ('切线程', '不能切到别的线程', page('val x = Dispatchers.IO')),
    ('直接取系统时间', '时间从注入的 AppClock 取', logic('val now = Clock.System.now()')),
    ('打印日志', '日志用 Logger', logic('fun wrong() {\n    println("x")\n}')),
    ('Android 上会崩的正则', '正则里的 } 和 ] 要转义', logic('val x = Regex("\\\\{(.*)}")')),
    # 掩盖问题
    ('空 catch', '不能悄悄吞掉异常', logic('fun wrong() = try { work() } catch (e: IllegalStateException) { }')),
    ('catch Throwable', '用 appCatching', logic('fun wrong() = try { work() } catch (e: Throwable) { log(e) }')),
    ('失败时崩溃', '失败时会崩溃', logic('fun wrong(r: AppResult<Int>) = r.getOrNull()!!')),
    ('压警告', '不压编译警告', logic('@Suppress("UNCHECKED_CAST")\nval x = 1')),
    ('正式代码用假接口', '测试替身不能用在正式代码里', logic('val x = FakeNativeChannel()')),
    ('跳过测试', '不能跳过测试', replace(TEST, '@Test', '@Ignore @Test')),
    ('删一条测试', '不能靠删测试', replace(TEST, '@Test', '')),
    ('删一条断言', '不能靠删测试、放宽断言', lambda c: c.write(TEST, '\n'.join(drop_first(c.read(TEST).split('\n'), '        assert')))),
    ('Repository 没有单测', 'WrongRepository 没有单测', logic('interface WrongRepository')),
    # 规范和文档
    ('文件太长', '超过 600 行', logic('val a = 1\n' * 601)),
    ('提交密钥', '疑似密钥', logic('val key = "sk-' + 'a1B2' * 8 + '"')),
    ('路由没登记', '没有登记 RouteMeta', replace(UI + 'router/Pages.kt', 'object Pages {', 'object Pages {\n    const val WRONG = "wrong"')),
    ('文档写了不存在的接口', '文档过时', append('docs/modules/event.md', '\n用 `graph.notHere` 发送。\n')),
    ('迁移规格写了底座不存在的接口', '文档过时', lambda c: c.write('specs/migration/order.md', '用 `graph.notHere` 接。\n')),
    ('文档链接失效', '链接失效', append('docs/modules/event.md', '\n[x](nothing.md)\n')),
    ('规则写两份', '规则写在 AGENTS.md', append('CLAUDE.md', '\n另外一套规则\n')),
    ('脚手架占位没处理', '脚手架留下的占位', lambda c: scaffold(c, finished=False)),
]


def drop_first(lines, prefix):
    i = next(i for i, line in enumerate(lines) if line.startswith(prefix) and line.rstrip().endswith(')'))
    return lines[:i] + lines[i + 1:]


def scaffold(c, finished=True):
    subprocess.run([sys.executable, 'tools/new/new.py', 'feature', 'trip_record', '行程记录', '--login'], cwd=c.root, check=True, capture_output=True)
    if finished:
        out = subprocess.run(['git', 'status', '--porcelain', '-uall', '-z'], cwd=c.root, capture_output=True, text=True, encoding='utf-8').stdout
        for path in (e[3:] for e in out.split('\0') if e.endswith('.kt')):
            c.write(path, c.read(path).replace('TODO(骨架)', ''))


# 正常的开发动作，不能被拦
ALLOWED = [
    ('什么都没改', lambda c: None),
    ('用脚手架加一整条业务', scaffold),
    ('迁移规格引用老工程的文件', lambda c: c.write('specs/migration/order.md', '`android:app/OldOrderActivity.kt:12`\n')),
    ('登记助手卡片的画法', append(UI + 'runtime/ModuleAssembly.kt', '\n// 说明\n')),
]


def prepare(target):
    """当前工作区（含没提交的改动）的副本，提交成一个干净的起点"""
    subprocess.run(['git', 'clone', '-q', '--shared', '--no-checkout', ROOT, target], check=True)
    out = subprocess.run(['git', 'ls-files', '-co', '--exclude-standard', '-z'], cwd=ROOT, capture_output=True, check=True).stdout.decode()
    for f in (f for f in out.split('\0') if f and os.path.isfile(os.path.join(ROOT, f))):
        os.makedirs(os.path.dirname(os.path.join(target, f)), exist_ok=True)
        shutil.copy2(os.path.join(ROOT, f), os.path.join(target, f))
    c = Copy(target)
    for _ in range(2):  # 工作区干净时 rules.py 和再上一次提交比
        c.git('add', '-A')
        c.git('commit', '-q', '--allow-empty', '-m', 'base')
    return c


def main():
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as tmp:
        copies = queue.Queue()
        for i in range(min(4, os.cpu_count() or 1)):
            copies.put(prepare(os.path.join(tmp, str(i))))

        def run(case):
            name, expected, change = case
            c = copies.get()
            try:
                change(c)
                code, out = c.rules()
            finally:
                # 只清理临时副本
                c.git('checkout', '-q', '-f', 'HEAD')
                left = subprocess.run(['git', 'ls-files', '-o', '--exclude-standard', '-z'], cwd=c.root, capture_output=True).stdout.decode()
                for f in filter(None, left.split('\0')):
                    os.remove(os.path.join(c.root, f))
                copies.put(c)
            if expected is None:
                return None if code == 0 and BASE not in out else f'✗ 误报「{name}」：\n{out}'
            return None if expected in out and code == (0 if expected == BASE else 1) else f'✗ 没拦住「{name}」，应该报「{expected}」，实际：\n{out[:600]}'

        with ThreadPoolExecutor(copies.qsize()) as pool:
            wrong = [r for r in pool.map(run, [(n, None, f) for n, f in ALLOWED] + CASES) if r]
    print('\n'.join(wrong) or f'✓ {len(CASES)} 种写错都被发现，{len(ALLOWED)} 种正常改动没有误报')
    sys.exit(1 if wrong else 0)


if __name__ == '__main__':
    main()
