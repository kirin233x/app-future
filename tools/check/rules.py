#!/usr/bin/env python3
"""工程铁律检查：CLAUDE.md 第 0 节里能自动判断的部分。几秒跑完，有违规时退出码为 1。

用法：python3 tools/check/rules.py
确实需要例外时加进对应规则的 allow，并写明原因；AI 助手不能自己加例外，要先问。
"""
import os
import re
import subprocess
import sys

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
     ('ui/car/CarArt.kt', 'ui/car/VehicleControlPage.kt', 'ui/genui/', 'ui/toolbox/', 'ui/demo/')),
    ((UI,), r'\brememberCoroutineScope\b', '用 rememberSafeScope，未捕获异常不会让页面停住', ()),
    ((UI,), r'\bvehicleRepository\b', '车辆数据只从 graph.vehicles 取', ()),
    (SHARED + ('androidApp/src/',), r'@(Ignore|Disabled)\b', '不能跳过测试', ()),
]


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


def check_size():
    for f in FILES:
        if f.endswith(('.kt', '.m', '.swift', '.ets')):
            n = read(f).count('\n')
            if n > 600:
                fail(f, f'{n} 行，超过 600 行，按职责拆开')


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


for check in (check_patterns, check_regex_escape, check_size, check_native_modules, check_pages, check_versions, check_secrets, check_docs):
    check()
if errors:
    print('\n'.join(errors))
    print(f'\n✗ {len(errors)} 处违反工程铁律，见 CLAUDE.md 第 0 节')
    sys.exit(1)
print('✓ 工程铁律检查通过')
