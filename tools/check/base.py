"""底座清单：哪些文件一改就影响整个 App。改了不拦，只提醒：改文件时、提交时、GitHub 检查时各列一次。
范围和理由见 docs/RULES.md 第 1 节。
"""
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
# 在上面的目录里，但加业务时本来就要改的登记处
OPEN = (UI + 'runtime/ModuleAssembly.kt',)


def area(f):
    if f in OPEN:
        return None
    if f.endswith('.gradle.kts'):
        return '构建与版本'
    return next((name for name, prefixes in AREAS if f.startswith(prefixes)), None)
