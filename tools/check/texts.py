"""文案检查：给用户看的字写在 shared-core/i18n/语言.json，代码里只写 i18n("id")；id 要存在，译文要齐，且不能存进会冻住语言的地方。"""
import json
import re

FOLDER = 'shared-core/i18n/'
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
FROZEN_REMEMBER = re.compile(r'\bremember(?:Saveable)?\s*(?:\((?!.*LocalAppLanguage)[^{]*\))?\s*\{[^}]*\bi18n\(')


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


def load(files, read, fail):
    """读全部语言文件，返回中文那份（格式不对时返回 None）；顺带检查重复的 id、空文案、缺的译文、对不上的参数"""
    tables = {}
    for f in files:
        if not f.startswith(FOLDER) or not f.endswith('.json'):
            continue

        def unique(pairs, f=f):
            seen = {}
            for k, v in pairs:
                if k in seen:
                    fail(f, f'id 重复：{k}')
                if not isinstance(v, str) or not v and f.endswith('zh-Hans.json'):
                    fail(f, f'{k} 的文案是空的')
                seen[k] = str(v)
            return seen
        try:
            tables[f] = json.loads(read(f), object_pairs_hook=unique)
        except ValueError as e:
            fail(f, f'JSON 格式不对：{e}')
            return None  # 先修好格式，其余的查了也不准
    zh, en = tables.get(FOLDER + 'zh-Hans.json', {}), tables.get(FOLDER + 'en.json', {})
    for k in zh.keys() - en.keys():
        fail(FOLDER + 'en.json', f'缺少英文：{k}')
    for f, table in tables.items():
        for k, v in table.items():
            if k not in zh:
                fail(f, f'{k} 在 zh-Hans.json 里没有')
            elif set(re.findall(r'\{(\d)', v)) != set(re.findall(r'\{(\d)', zh[k])):
                fail(f, f'{k} 的参数（{{0}} {{1}}…）和中文对不上')
    return zh


def check(files, read, fail):
    zh, used = load(files, read, fail), set()
    if zh is None:
        return
    for f in files:
        if not re.match(r'shared-(core|domain|uikit|ui-kuikly)/src/commonMain/.*\.kt$', f):
            continue
        s = read(f)
        code = re.sub(r'^\s*(?:\*|//|/\*).*', '', s, flags=re.M)
        for m in re.finditer(r'(?:\bi18n(?:Zh)?\(|\b(?:\w*[tT]ext|name)Id = )"(\w+)"(\s*,)?', code):
            used.add(m[1])
            if m[1] not in zh:
                fail(f, f'文案 id 不存在：{m[1]}，加到 {FOLDER} 的每个语言文件里')
            elif m[0].startswith('i18n') and bool(m[2]) != ('{0' in zh[m[1]]):
                fail(f, f'i18n("{m[1]}") 的参数和文案对不上：{zh[m[1]]}')
        if not f.startswith(('shared-domain/', 'shared-ui-kuikly/')) or any(x in f for x in SKIP_FILES):
            continue
        rows = s.split('\n')
        for a, b in literals(s):
            if not HAN.search(s[a:b]):
                continue
            no = s.count('\n', 0, a)
            # 枚举项里的 listOf(...) 是助手识别用的关键词
            keywords = re.match(r'\s*(@SerialName\(\S+\) )?[A-Z_]+\(', rows[no]) and 'listOf(' in s[s.rfind('\n', 0, a) + 1:a]
            if not keywords and not SKIP_LINE.search(rows[no]):
                fail(f'{f}:{no + 1}', f'文案写死在代码里：{s[a:b][:30]}，加到 {FOLDER} 的每个语言文件里，这里写 i18n("id")')
        in_object = False
        for no, line in enumerate(rows, 1):
            if re.match(r'\S', line):
                in_object = bool(re.match(r'(?:\w+ )*object \w', line))
            holder = re.match(r'(?:(?:private|internal) )?val (?!.*\bget\(\))\w[^={]*= [^{]*\bi18n\(', line.strip())
            if holder and (not line.startswith(' ') or in_object and re.match(r' {4}\S', line)) or FROZEN_REMEMBER.search(line):
                fail(f'{f}:{no}', '文案存在了一直留着的地方，切换语言后不会变：改成 `val x get() = ...`，或在用的时候再取')
    for k in zh.keys() - used:
        fail(FOLDER + 'zh-Hans.json', f'没有代码用到：{k}，每个语言文件里都删掉')
