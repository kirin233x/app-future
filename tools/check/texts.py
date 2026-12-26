"""文案检查：给用户看的字集中定义在各模块的 XxxTexts.kt，页面只引用名字，且不能存进会冻住语言的地方。"""
import re

HAN = re.compile('[\u4e00-\u9fff、，。；：！？（）「」《》]')  # 汉字和中文标点
# 不给最终用户看，或者只有中文的内容
SKIP_FILES = (
    'ui/toolbox/', 'ui/demo/', 'ui/debug/', 'ui/genui/', 'domain/genui/',  # 演示和调试
    'domain/api/mock/',  # 模拟的服务端数据
    'domain/assistant/', 'Skill.kt', 'AssistantSkills.kt', 'StatusTopic.kt', 'StationFilter.kt',  # 助手目前只支持中文
    'Agreements.kt',  # 协议正文由法务提供
    'AppWebModules.kt', 'VehicleWebModule.kt', 'AppWeb.kt', 'AppEnvironments.kt', 'ui/router/Pages.kt',  # 给开发者看的说明
    'LoginTexts.kt', 'domain/auth/AuthUseCases.kt',  # 登录：沿用 StringTable
)
# 关键词、正则、开发期错误、日志；拿来比较的词
SKIP_LINE = re.compile(r'\bRegex\(|\bkeywords\b|(?<!\w)(error|require|check)\(|\blog\.|const val|TOPICS =|val city: String|" in text|" == text|@Preview')
FROZEN_REMEMBER = re.compile(r'\bremember(?:Saveable)?\s*(?:\((?!.*LocalAppLanguage)[^{]*\))?\s*\{[^}]*\b[A-Z]\w*(?:Texts|Strings)\.')


def literals(s):
    """源码里最外层的字符串：(起点, 终点)。跳过注释和字符，模板里的字符串算在外层里"""
    i, n, out = 0, len(s), []
    while i < n:
        if s.startswith('//', i):
            i = s.find('\n', i) if s.find('\n', i) > 0 else n
        elif s.startswith('/*', i):
            i = s.index('*/', i) + 2
        elif s.startswith('"""', i):
            j = s.index('"""', i + 3) + 3
            out.append((i, j))
            i = j
        elif s[i] == '"':
            j, depth = i + 1, 0
            while depth or s[j] != '"':
                if s[j] == '\\':
                    j += 1
                elif not depth and s.startswith('${', j):
                    depth, j = 1, j + 1
                elif depth and s[j] == '"':
                    j += 1
                    while s[j] != '"':
                        j += 2 if s[j] == '\\' else 1
                elif depth:
                    depth += (s[j] == '{') - (s[j] == '}')
                j += 1
            out.append((i, j + 1))
            i = j + 1
        elif s[i] == "'":
            i = s.index("'", i + 2) + 1
        else:
            i += 1
    return out


def check(files, read, fail):
    for f in files:
        if not re.match(r'shared-(domain|ui-kuikly)/src/commonMain/.*\.kt$', f) or any(x in f for x in SKIP_FILES):
            continue
        s = read(f)
        rows = s.split('\n')
        found = literals(s)
        for k, (a, b) in enumerate(found):
            if not HAN.search(s[a:b]):
                continue
            no = s.count('\n', 0, a)
            # 枚举项里的 listOf(...) 是助手识别用的关键词
            keywords = re.match(r'\s*(@SerialName\(\S+\) )?[A-Z_]+\(', rows[no]) and 'listOf(' in s[s.rfind('\n', 0, a) + 1:a]
            if re.search(r'\bzh = $', s[:a]) or keywords or SKIP_LINE.search(rows[no]):
                continue
            fail(f'{f}:{no + 1}', f'文案写死在代码里：{s[a:b][:30]}，在本模块的 XxxTexts.kt 里加 val 名字 by text(zh = "中文", en = "English")，这里引用名字')
        if f.startswith('shared-ui-kuikly/') and not f.endswith('Texts.kt'):
            for no, line in enumerate(rows, 1):
                if re.search(r'(?<![\w.])text\((zh = )?"', line) or 'import com.carai.app.core.i18n.text' == line:
                    fail(f'{f}:{no}', '页面里不直接定义文案，写进本模块的 XxxTexts.kt')
        if f.endswith('Texts.kt'):
            continue
        in_object = False
        for no, line in enumerate(rows, 1):
            if re.match(r'\S', line):
                in_object = bool(re.match(r'(?:\w+ )*object \w', line))
            holder = re.match(r'(?:(?:private|internal) )?val (?!.*\bget\(\))\w[^={]*= [^{]*\b[A-Z]\w*(?:Texts|Strings)\.', line.strip())
            if holder and (not line.startswith(' ') or in_object and re.match(r' {4}\S', line)) or FROZEN_REMEMBER.search(line):
                fail(f'{f}:{no}', '文案存在了一直留着的地方，切换语言后不会变：改成 `val x get() = ...`，或在用的时候再取')
