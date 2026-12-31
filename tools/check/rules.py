#!/usr/bin/env python3
"""工程铁律检查：AGENTS.md 第 0 节和 docs/RULES.md 里能自动判断的部分。几秒跑完，有违规时退出码为 1。

用法：python3 tools/check/rules.py
确实需要例外时加进对应规则的 allow，并写明原因；AI 助手不能自己加例外，要先问。
"""
import os
import re
import subprocess
import sys

sys.dont_write_bytecode = True
sys.path.insert(1, os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../protocol'))
import base
import contract
import modules
import texts

for stream in (sys.stdout, sys.stderr):
    stream.reconfigure(encoding='utf-8')  # Windows 控制台默认不是 UTF-8
ROOT = os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../..')
os.chdir(ROOT)
FILES = [f for f in subprocess.check_output(['git', 'ls-files', '-co', '--exclude-standard', '-z']).decode().split('\0') if f and os.path.isfile(f)]
CODE = {}
errors = []


def read(f):
    if f not in CODE:
        with open(f, encoding='utf-8', errors='replace') as h:
            CODE[f] = h.read()
    return CODE[f]


def fail(where, message):
    errors.append(f'{where}  {message}')


def lines(f):
    """去掉注释后的代码行"""
    text = re.sub(r'/\*.*?\*/', lambda m: '\n' * m[0].count('\n'), read(f), flags=re.S)
    for i, line in enumerate(text.split('\n'), 1):
        yield i, re.sub(r'(^|\s)//.*', '', line)


CORE, DOMAIN, UIKIT, UI = 'shared-core/src/', 'shared-domain/src/', 'shared-uikit/src/', 'shared-ui-kuikly/src/'
SHARED = (CORE, DOMAIN, UIKIT, UI)
# 会进安装包的代码
MAIN = tuple(d + 'commonMain/' for d in SHARED) + ('shared-umbrella/src/', 'androidApp/src/main/')

# (适用目录, 正则, 说明, 例外文件)
PATTERNS = [
    ((CORE, DOMAIN), r'com\.tencent\.kuikly', 'core / domain 不能依赖 Kuikly', ()),
    ((CORE,), r'com\.carai\.app\.(domain|uikit|ui)\.', 'core 不能依赖上层', ()),
    ((DOMAIN,), r'com\.carai\.app\.(uikit|ui)\.', 'domain 不能依赖界面层', ()),
    ((UIKIT,), r'com\.carai\.app\.(domain|ui)\.', 'uikit 不能认识业务', ()),
    (SHARED, r'androidx\.compose\.(ui|foundation|material3?|animation)\b', '用 com.tencent.kuikly.compose.*，官方包在 iOS / 鸿蒙上没有', ()),
    (SHARED, r'\bjavax?\.\w+\.|System\.currentTimeMillis|String\.format\(|"\.format\(', '共享代码不能用 JVM 专有 API', ('androidMain',)),
    (SHARED, r'Clock\.System\.now', '时间从注入的 AppClock 取，否则没法单测', ('core/time/AppClock.kt', 'core/log/Log.kt')),
    (SHARED, r'\bGlobalScope\b|Dispatchers\.(IO|Main)\b', '不能切到别的线程调 Module 或改界面状态', ()),
    (SHARED, r'(^|\s)println\(', '日志用 Logger（自动脱敏）', ('core/log/Log.kt',)),
    # KuiklyThread 是线程标记，没有对应的系统能力，是唯一的例外
    (SHARED, r'^\s*(internal |public )?expect\s', '平台能力走 SPI + KR*Module，不用 expect / actual', ('uikit/bridge/KuiklyThread.kt',)),
    # 插画、GenUI 的样式表、组件演示本来就需要固定颜色
    ((UI,), r'\bColor\(0x', '颜色用 AppColors，否则深色和主题包会失效',
     ('ui/car/CarArt.kt', 'ui/genui/', 'ui/toolbox/', 'ui/demo/')),
    ((UI,), r'\brememberCoroutineScope\b', '用 rememberSafeScope，未捕获异常不会让页面停住', ()),
    ((UI,), r'\bvehicleRepository\b', '车辆数据只从 graph.vehicles 取', ()),
    ((UI,), r'\bapiClient\b|\bHttpClient\(|\bRemote\w+Repository\(', '页面不直接发请求，用 graph.xxxRepository', ('ui/demo/',)),
    ((UI,), r'\bclass \w+ViewModel\b', 'ViewModel 放在 domain 对应的模块里（docs/guide/viewmodel.md）', ()),
    ((UI,), r'\bcore\.kv\(', '页面不直接读写存储，放进 domain 的 Repository / Store', ('ui/demo/',)),
    ((UI,), r'Router\.(push|replace|pushForResult)\("', '页面名用 Pages 里的常量', ('ui/demo/',)),
    ((UI,), r'\bColor\.(White|Black|Red|Green|Blue|Yellow|Gray)\b', '颜色用 AppColors，否则深色和主题包会失效',
     ('ui/car/CarArt.kt', 'ui/web/VideoPage.kt', 'ui/genui/', 'ui/toolbox/')),
    ((UI,), r'ExceptionType\.(EMPTY|ERROR|NO_NETWORK)\b|\bCircularProgressIndicator\(', '加载中、空、错误用 StateView / EmptyView / RetryRow，全 App 一个样（docs/guide/component-guidelines.md）',
     ('ui/genui/', 'ui/toolbox/')),
    ((UI,), r'fontSize = [\d.]+\.sp', '字号用 AppFonts，否则不跟随系统字号', ('ui/genui/', 'ui/toolbox/')),
    ((UI,), r'compose\.material3\.(?!(Text|CircularProgressIndicator)\b)', '用 uikit 的组件（AppButton、AppCard、AppTextField…）', ('ui/genui/',)),
    ((UI, UIKIT), r'^import com\.tencent\.kuikly\.compose\.material3\.Text$', '用 com.carai.app.uikit.components.Text，原版居中 / 右对齐在鸿蒙上会偏', ()),
    ((UI, UIKIT), r'compose\.ui\.window\.|\b(ModalBottomSheet|AlertDialog)\b', '弹层用 LocalOverlay 或 uikit 组件，系统弹窗会盖住提示', ()),
    (SHARED, r'\brunBlocking\b|Thread\.sleep', '会卡住界面线程，用协程', ()),
    (SHARED, r'catch \([^)]*\) *\{ *\}', '不能悄悄吞掉异常：返回 AppResult.Failure 或记日志', ()),
    (SHARED, r'^import .*\.\*$', '不用通配 import，看不出用的是哪一个包', ()),
    # 唯一的入口：CoreGraph.forTest 组装替身；AppGraph 只在 useMockApi 时用假接口，正式包由 tools/release/check.py 拦住
    (MAIN, r'(?<!class )\b(Fake[A-Z]\w*|InMemory\w+)\(|\bCoreGraph\.forTest\b', '测试替身不能用在正式代码里：平台能力没接上时会假装成功', ('core/CoreGraph.kt', 'core/storage/InMemoryKeyValueStore.kt')),
    (MAIN, r'(?<!class )\bMockHttpEngine\(', '假接口只能由 AppGraph 按 useMockApi 打开', ('core/CoreGraph.kt', 'domain/AppGraph.kt')),
    ((DOMAIN, UIKIT, UI), r'getOrNull\(\)!!', '失败时会崩溃，用 onSuccess { } 或 ?: return', ('commonTest', 'jvmTest')),
    ((DOMAIN + 'commonMain/', UI), r'catch \(\w+: (Throwable|Exception)\)', '会把协程取消也吞掉，用 appCatching { }', ('domain/assistant/AssistantSession.kt', 'domain/genui/dsl/DslParser.kt')),
    ((DOMAIN + 'commonMain/', UI), r'@(file:)?Suppress\(', '不压编译警告，按警告改代码', ()),
    ((DOMAIN + 'commonMain/', UI), r'\bCoroutineScope\(|\bSupervisorJob\(', '不自己造协程作用域，离开页面后没人取消：页面用 rememberSafeScope，业务用传进来的 scope', ('ui/runtime/AppRuntime.kt',)),
    (SHARED + ('androidApp/src/',), r'@(Ignore|Disabled)\b', '不能跳过测试', ()),
]

# 没有自己的演示条目：别的组件的一部分，或在业务页面里已经用到。新组件不能加进来
NO_OWN_DEMO = {'ErrorView', 'PagingStaggeredGrid', 'TrendText', 'PageIndicator', 'OverlayHost', 'NavRail', 'SectionHeader',
               'OfflineBanner', 'SkeletonBlock', 'GlassBackground', 'SoftGlow', 'ActionButton', 'BottomActionBar', 'AppRadio', 'PlainTextField',
               'PickerSheet', 'WheelRow'}
# 由 AuthTest（登录流程）和 CarAppTest（VehicleManager）间接覆盖
INDIRECTLY_TESTED = {'UserRepository', 'VehicleRepository'}

def check_patterns():
    for f in FILES:
        if not f.endswith('.kt'):
            continue
        rules = [(re.compile(p), msg) for dirs, p, msg, allow in PATTERNS if f.startswith(dirs) and not any(a in f for a in allow)]
        for i, line in lines(f) if rules else ():
            for p, msg in rules:
                if p.search(line):
                    fail(f'{f}:{i}', msg)


def check_regex_escape():
    """Android 的正则引擎要求 } 必须转义，桌面单测发现不了"""
    for f in FILES:
        if not (f.endswith('.kt') and f.startswith(SHARED)):
            continue
        for i, line in lines(f):
            for m in re.finditer(r'Regex\((?:"""(.*?)"""|"((?:[^"\\]|\\.)*)")', line):
                p = m[1] if m[1] is not None else m[2].replace('\\\\', '\\')
                p = re.sub(r'\\.', '', p)
                p = re.sub(r'\[[^\]]*\]', '', p)
                p = re.sub(r'\{\d+(,\d*)?\}', '', p)
                if '}' in p or ']' in p:
                    fail(f'{f}:{i}', '正则里的 } 和 ] 要转义，否则 Android 运行时崩溃')


def check_keyboard():
    for f in FILES:
        if f.startswith((UI, UIKIT)) and f.endswith('.kt') and re.search(r'\bBasicTextField\(', read(f)) and 'reportKeyboard()' not in read(f):
            fail(f, 'BasicTextField 要挂 Modifier.reportKeyboard()，否则键盘会盖住它；一般直接用 AppTextField')


def check_size():
    for f in FILES:
        if f.endswith(('.kt', '.m', '.swift', '.ets')):
            n = read(f).count('\n')
            if n > 600:
                fail(f, f'{n} 行，超过 600 行，按职责拆开')


# Kuikly 2.32.0 渲染库自带的类。iOS 按类名找模块，重名时链接失败；升级 Kuikly 后对照 core-render-ios 的 Extension/Modules 更新
KUIKLY_MODULES = {f'KR{n}Module' for n in ('BackPress Base Calendar Codec File Font Log MemoryCache Network Notify Performance '
                                          'Reflection Router SharedPreferences Snapshot TurboDisplay Vsync').split()}


def check_native_modules():
    src = read(CORE + 'commonMain/kotlin/com/carai/app/core/bridge/NativeChannel.kt')
    block = src[src.index('object NativeModuleNames'):]
    names = dict(re.findall(r'const val (\w+) = "(KR\w+Module)"', block))
    listed = re.search(r'val all = listOf\((.*?)\)', block, re.S)[1]
    android = 'androidApp/src/main/java/com/carai/app/android/'
    places = [
        (android + 'KuiklyRenderActivity.kt', r'moduleExport\({}\.'),
        (android + 'host/HostRuntime.kt', r'{}\.MODULE_NAME to'),
        ('ohosApp/entry/src/main/ets/kuikly/KuiklyViewDelegate.ets', r'new {}\('),
        ('docs/modules/bridge.md', r'## {}'),
    ]
    for key, name in names.items():
        if not re.search(rf'\b{key}\b', listed):
            fail('NativeModuleNames.all', f'缺少 {key}')
        for f, pattern in places:
            if not re.search(pattern.format(name), read(f)):
                fail(f, f'没有登记 {name}，三端和协议文档要一起改')
        if not os.path.isfile(f'{contract.DIR}/{name}.json'):
            fail(f'{contract.DIR}/{name}.json', '没有协议文件，写法见 docs/guide/add-native-capability.md 第 3 节')
        if name in KUIKLY_MODULES:
            fail('NativeModuleNames', f'{name} 和 Kuikly 自带的模块重名，换一个名字')
        ios = f'iosApp/iosApp/Modules/{name}.m'
        if ios not in FILES:
            fail(ios, '缺少 iOS 实现')
        elif f'{name}.m' not in read('iosApp/iosApp.xcodeproj/project.pbxproj'):
            fail(ios, '没有加进 Xcode 工程，运行 iosApp/scripts/gen_xcodeproj.rb')


def check_pages():
    src = read(UI + 'commonMain/kotlin/com/carai/app/ui/router/Pages.kt')
    declared = set(re.findall(r'const val (\w+) = "', src[src.index('object Pages'):src.index('object AppRoutes')]))
    routed = set(re.findall(r'RouteMeta\(Pages\.(\w+)', src))
    for p in sorted(declared - routed):
        fail('Pages.kt', f'Pages.{p} 没有登记 RouteMeta')
    for f in FILES:
        if f.startswith(UI) and f.endswith('.kt'):
            for m in re.finditer(r'^@Page\((?!Pages\.\w+)([^)]*)\)', read(f), re.M):
                fail(f, f'@Page({m[1]}) 要用 Pages 里的常量')


# 工程模块只能依赖下层。新的业务模块（AGENTS.md 第 8 节）按 shared-ui-kuikly 的规则，不能依赖另一个业务模块
PROJECT_DEPS = {
    'shared-core': set(),
    'shared-domain': {'shared-core'},
    'shared-uikit': {'shared-core'},
    'shared-umbrella': None,  # 负责打包，可以依赖全部
    'androidApp': {'shared-umbrella'},
}


def check_project_deps():
    for f in FILES:
        m = re.match(r'^([\w-]+)/build(\.ohos)?\.gradle\.kts$', f)
        allowed = PROJECT_DEPS.get(m[1], {'shared-core', 'shared-domain', 'shared-uikit'}) if m else None
        if allowed is None:
            continue
        for i, line in lines(f):
            for dep in re.findall(r'project\("?:?([\w-]+)', line):
                if dep not in allowed:
                    fail(f'{f}:{i}', f'{m[1]} 不能依赖 {dep}，依赖方向见 AGENTS.md 第 1 节')


def check_versions():
    def version(f, pattern):
        m = re.search(pattern, read(f))
        return m[1] if m else '未找到'
    found = {
        'gradle/libs.versions.toml': version('gradle/libs.versions.toml', r'\nkuikly = "([\d.]+)-'),
        'gradle/libs.ohos.versions.toml': version('gradle/libs.ohos.versions.toml', r'\nkuikly = "([\d.]+)-'),
        'iosApp/Podfile': version('iosApp/Podfile', r"OpenKuiklyIOSRender', '([\d.]+)'"),
        'ohosApp/entry/oh-package.json5': version('ohosApp/entry/oh-package.json5', r'@kuikly-open/render": "([\d.]+)"'),
    }
    if len(set(found.values())) > 1:
        fail('Kuikly 版本不一致', str(found))

    def libraries(f):
        return dict(re.findall(r'^([\w-]+) = \{ module = "([^"]+)"', read(f), re.M))
    main, ohos = libraries('gradle/libs.versions.toml'), libraries('gradle/libs.ohos.versions.toml')
    for alias, module in ohos.items():
        if main.get(alias) != module:
            fail('gradle/libs.ohos.versions.toml', f'{alias} 在 libs.versions.toml 里没有同名同库的条目')
    for m in ('shared-core', 'shared-domain', 'shared-uikit', 'shared-ui-kuikly', 'shared-umbrella'):
        def deps(f):
            block = re.search(r'commonMain\.dependencies \{(.*?)\n\s*\}', read(f), re.S)[1]
            return set(re.findall(r'(?:api|implementation)\((.*)\)', block))
        diff = deps(f'{m}/build.gradle.kts') ^ deps(f'{m}/build.ohos.gradle.kts')
        if diff:
            fail(m, f'两份构建文件的 commonMain 依赖不一致：{sorted(diff)}')


def check_secrets():
    local = re.compile(r'(^|/)(local\.properties|AppConfig\.plist|app_config\.json)$|\.(jks|keystore|p12|p7b|cer|mobileprovision)$')
    secret = re.compile(r'\bsk-[A-Za-z0-9_-]{20,}|-----BEGIN [A-Z ]*PRIVATE KEY-----|\bAKIA[0-9A-Z]{16}\b')
    for f in FILES:
        if local.search(f):
            fail(f, '本地配置 / 签名文件不能入库')
        elif not f.endswith(('.png', '.jar', '.webp', '.jpg')) and secret.search(read(f)):
            fail(f, '疑似密钥')


def check_docs():
    index = read('docs/modules/README.md')
    for f in FILES:
        if not f.endswith('.md') or f.startswith('.claude/'):
            continue
        for link in re.findall(r'\]\(([^)#\s]+)(?:#[^)]*)?\)', read(f)):
            if '://' not in link and not link.startswith('mailto:') and not os.path.exists(os.path.join(os.path.dirname(f), link)):
                fail(f, f'链接失效：{link}')
        name = os.path.basename(f)
        if f.startswith('docs/modules/') and name != 'README.md' and name not in index:
            fail(f, '没有加进 docs/modules/README.md')


# 文档里为了讲步骤编的名字，代码里没有
DOC_EXAMPLES = {'xxx', 'xxxApi', 'mallApi', 'vehicle'}
DOC_EXAMPLE_FILES = re.compile(r'Xxx|TripRecord|VehicleGraph|VehicleListPage|MallApiImpl|^Scan\.kt$|MockHttpEngine')


def check_doc_references():
    """文档里提到的 graph.xxx、core.xxx、源文件必须真的存在：代码改名或删除后，过时的说明会误导人和 AI"""
    def members(f):
        return set(re.findall(r'^    (?:override )?(?:suspend )?(?:val|fun) (?:<[^>]*> )?(\w+)', read(f), re.M))
    graph = modules.DOMAIN + 'AppGraph.kt'
    app = members(graph) | {'core', 'config'}
    owners = {name: members(next(f for f in FILES if f.endswith(f'/{cls}.kt'))) for name, cls in re.findall(r'^    val (\w+) by lazy \{ (\w+Graph)\(', read(graph), re.M)}
    core = members(CORE + 'commonMain/kotlin/com/carai/app/core/CoreGraph.kt')
    core |= {f.split('/app/core/')[1].split('/')[0] for f in FILES if f.startswith(CORE) and '/app/core/' in f}
    core |= {m for f in FILES if f.startswith(UIKIT) and f.endswith('.kt') for m in re.findall(r'\bfun CoreGraph\.(\w+)', read(f))}
    names = {os.path.basename(f) for f in FILES}
    for f in FILES:
        if not f.endswith('.md') or f.startswith(('.claude/skills/kuikly', 'intent-model/', 'tools/', 'docs/milestones/')):  # 历史记录不随代码更新
            continue
        for i, line in enumerate(read(f).split('\n'), 1):
            wrong = [f'graph.{a}' for a in re.findall(r'\bgraph\.([a-z]\w*)', line) if a not in app | DOC_EXAMPLES]
            wrong += [f'graph.{a}.{b}' for a, b in re.findall(r'\bgraph\.(\w+)\.(\w+)', line) if a in owners and b not in owners[a] and not b.startswith('xxx')]
            wrong += [f'core.{a}' for a in re.findall(r'(?<![\w./])core\.([a-z]\w*)', line) if a not in core and not a.startswith('xxx')]
            # 迁移规格里写的是老工程的文件，由 tools/migrate/legacy.py check 核对
            if not f.startswith('specs/migration/'):
                wrong += [n for n in re.findall(r'(?<![\w*])(\w+\.(?:kt|ets|m|swift|py|sh))\b', line) if n not in names and not DOC_EXAMPLE_FILES.search(n)]
            for w in wrong:
                fail(f'{f}:{i}', f'文档过时：代码里没有 {w}')


def check_skeleton():
    for f in FILES:
        if f.startswith(SHARED) and f.endswith('.kt'):
            for i, line in enumerate(read(f).split('\n'), 1):
                if 'TODO(骨架)' in line:
                    fail(f'{f}:{i}', '脚手架留下的占位还没处理，按注释改完后删掉标记')


def check_components():
    demos = ''.join(read(f) for f in FILES if f.startswith(UI) and '/ui/toolbox/' in f)
    for f in FILES:
        if re.search(r'/uikit/(components|motion)/.*\.kt$', f):
            for m in re.finditer(r'@Composable\n(?:@\w+[^\n]*\n)*fun (?:<[^>]*> )?(?:\w+\.)?([A-Z]\w+)\(', read(f)):
                if m[1] not in NO_OWN_DEMO and not re.search(rf'\b{m[1]}\b', demos):
                    fail(f, f'组件 {m[1]} 没有在工具箱登记演示（ui/toolbox/catalog/）')
    if subprocess.run([sys.executable, 'tools/docs/gen_components.py', '--check'], stdout=subprocess.DEVNULL).returncode:
        fail('docs/modules/components.md', '组件目录过期，运行 python3 tools/docs/gen_components.py')


def previous_commit():
    """和谁比：有没提交的改动时是上一次提交；工作区干净时（CI）是再上一次"""
    return 'HEAD' if subprocess.run(['git', 'status', '--porcelain'], capture_output=True).stdout else 'HEAD~1'


def check_tests():
    tests = ''.join(read(f) for f in FILES if f.startswith(DOMAIN + 'commonTest'))
    for f in FILES:
        if f.startswith(DOMAIN + 'commonMain'):
            for name in re.findall(r'\b(?:interface (\w+Repository)|class (\w+ViewModel))\b', read(f)):
                name = name[0] or name[1]
                if name not in INDIRECTLY_TESTED and name[0].lower() + name[1:] not in tests:
                    fail(f, f'{name} 没有单测')
    # 和上一次提交比，测试和断言的数量不能变少
    test_file = re.compile(r'^(shared-\w+(-\w+)*/src/commonTest|androidApp/src/test)/.*\.kt$')
    r = subprocess.run(['git', 'grep', '-hE', '@Test|assert|fail', previous_commit(), '--', 'shared-*/src/commonTest/*.kt', 'androidApp/src/test/*.kt'], capture_output=True)
    old = r.stdout.decode(errors='replace').splitlines()
    for what, pattern in (('测试', r'^\s*@Test\b'), ('断言', r'\b(assert\w*|fail)[ (<{]')):
        now = sum(1 for f in FILES if test_file.match(f) for line in read(f).split('\n') if re.search(pattern, line))
        before = sum(1 for line in old if re.search(pattern, line))
        if now < before:
            fail('测试', f'{what}从 {before} 条变成 {now} 条。不能靠删测试、放宽断言换取通过；确实要删，先得到用户同意')


def check_modules():
    modules.check(FILES, lines, read, fail)


def check_texts():
    texts.check(FILES, read, fail)


def check_protocol():
    def previous(path):
        r = subprocess.run(['git', 'show', f'HEAD:{path}'], capture_output=True)
        return r.stdout.decode() if r.returncode == 0 else None
    contract.check(read, previous, fail)


def base_changes():
    """改了哪些底座文件，按类别分组"""
    out = subprocess.run(['git', 'diff', '--name-only', '--no-renames', '-z', previous_commit()], capture_output=True).stdout
    out += subprocess.run(['git', 'ls-files', '-o', '--exclude-standard', '-z'], capture_output=True).stdout
    found = {}
    for f in sorted(set(out.decode().split('\0'))):
        if base.area(f):
            found.setdefault(base.area(f), []).append(f)
    return found


# 工具只读得到有限的长度（Codex 是 32 KB），太长后面的规则会被悄悄截掉；弱模型也记不住
AGENTS_LIMIT = 28 * 1024


def check_guides():
    if read('CLAUDE.md').strip() != '@AGENTS.md':
        fail('CLAUDE.md', '只能有一行 @AGENTS.md，规则写在 AGENTS.md，不要写两份')
    size = len(read('AGENTS.md').encode())
    if size > AGENTS_LIMIT:
        fail('AGENTS.md', f'{size} 字节，超过 {AGENTS_LIMIT}：细节移到 docs/，这里只留链接')
    index = read('docs/modules/README.md')
    for package in sorted({f.split('/app/core/')[1].split('/')[0] for f in FILES if f.startswith(CORE + 'commonMain/') and f.split('/app/core/')[-1].count('/')}):
        if not re.search(rf'`core\.{package}\b', index):
            fail('docs/modules/README.md', f'没有写 core.{package} 的文档在哪')


for check in (check_patterns, check_regex_escape, check_keyboard, check_size, check_native_modules, check_pages, check_versions, check_secrets, check_docs, check_doc_references,
              check_skeleton, check_components, check_tests, check_modules, check_texts, check_project_deps, check_protocol, check_guides):
    check()
if not os.environ.get('CI') and subprocess.run(['git', 'config', 'core.hooksPath'], capture_output=True, text=True).stdout.strip() != 'tools/hooks':
    print('⚠ 这台电脑没有打开提交前检查，运行一次 scripts/setup.sh')
changed = base_changes()
if changed:
    print('⚠ 改动了底座文件，会影响整个 App。确认是任务必须的，并在汇报里写明改了什么、为什么（docs/RULES.md 第 1 节）：')
    for area, files in changed.items():
        print(f'  {area}：' + '、'.join(files[:5]) + (f' 等 {len(files)} 个' if len(files) > 5 else ''))
if errors:
    print('\n'.join(errors))
    print(f'\n✗ {len(errors)} 处违反工程铁律，见 AGENTS.md 第 0 节和 docs/RULES.md')
    sys.exit(1)
print('✓ 工程铁律检查通过')
