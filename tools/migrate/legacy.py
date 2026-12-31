#!/usr/bin/env python3
"""迁移老的原生工程用：登记位置、扫描线索、核对规格。只读老工程，不会改它。流程见 docs/guide/migration.md

  python3 tools/migrate/legacy.py setup android=/路径 ios=/路径 ohos=/路径
      登记老工程在这台电脑上的位置，并让 Claude Code 能读、不能改（重启 Claude Code 生效）
  python3 tools/migrate/legacy.py scan [android|ios|ohos] [--under 子目录] [--out 文件.md]
      列出接口、页面、本地存储、外部链接、权限、三方库、埋点，每条带出处。--under 只扫一个业务的目录
  python3 tools/migrate/legacy.py check specs/migration/xxx.md [--ready]
      核对规格：每一节都写了、出处真的存在、引用到的文件里的接口和存储键没有漏、没有抄进密钥
      --ready 再要求没有「待你决定」的事项，动手写代码前用

扫描靠正则，会漏掉拼接出来的地址，也会有误报：是线索，不是结论。
"""
import argparse
import json
import os
import re
import sys

for stream in (sys.stdout, sys.stderr):
    stream.reconfigure(encoding='utf-8')  # Windows 控制台默认不是 UTF-8
ROOT = os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../..')
PLATFORMS = {
    'android': ('.kt', '.java', '.xml', '.gradle', '.kts', '.toml'),
    'ios': ('.m', '.mm', '.h', '.swift', '.plist', 'Podfile'),
    'ohos': ('.ets', '.ts', '.json5'),
}
SKIP = {'build', '.git', '.gradle', '.idea', 'node_modules', 'oh_modules', 'Pods', 'Carthage', 'DerivedData', '.hvigor', 'test', 'androidTest', 'ohosTest'}
TEMPLATE = 'specs/migration/_template.md'

S = r'@?["\']([^"\'\n]+)["\']'  # 字符串，含 ObjC 的 @""
KEY = r'(?:@?["\']([^"\'\n]+)["\']|(k?[A-Z][\w.]*))'  # 字符串或常量名
CODE = ('.kt', '.java', '.m', '.mm', '.h', '.swift', '.ets', '.ts')
# (类别, 哪些文件, 正则)。取第一个匹配到的分组
PATTERNS = [
    ('页面', ('.kt', '.java'), r'\bclass\s+(\w+(?:Activity|Fragment|Dialog|BottomSheet))\b'),
    ('页面', ('.kt',), r'\bfun\s+([A-Z]\w*(?:Screen|Page))\s*\('),
    ('页面', ('.kt', '.java'), r'@Route\([^)]*path\s*=\s*"([^"]+)"'),
    ('页面', ('.h', '.m', '.mm'), r'@interface\s+(\w+)\s*:\s*\w*(?:ViewController|Controller)\b'),
    ('页面', ('.swift',), r'\bclass\s+(\w+)\s*:\s*[\w.]*(?:ViewController|Controller)\b'),
    ('页面', ('.swift',), r'\bstruct\s+(\w+(?:Page|Screen|View))\s*:\s*View\b'),
    ('页面', ('.ets',), r'\bstruct\s+(\w*(?:Page|Index|Screen|Dialog|Sheet))\b'),
    ('本地存储', ('.kt', '.java'), r'getSharedPreferences\(\s*' + KEY),
    ('本地存储', CODE, r'\.(?:get|put|set|encode|decode|remove)(?:String|Int|Long|Bool|Boolean|Float|Double|Object|Parcelable|Sync|Bytes)*\(\s*' + KEY),
    ('本地存储', ('.m', '.mm', '.swift'), r'(?:forKey|mmapID|suiteName):\s*' + KEY),
    ('本地存储', ('.kt', '.java'), r'@Entity\([^)]*tableName\s*=\s*"([^"]+)"'),
    ('本地存储', CODE, r'(?i)create\s+table\s+(?:if\s+not\s+exists\s+)?[`"\']?(\w+)'),
    ('外部链接', ('.xml',), r'android:scheme="([^"]+)"'),
    ('外部链接', ('.xml',), r'android:host="([^"]+)"'),
    ('权限', ('.xml',), r'uses-permission[^>]*android:name="([^"]+)"'),
    ('权限', ('.plist',), r'<key>(NS\w+UsageDescription)</key>'),
    ('权限', ('.json5',), r'"(ohos\.permission\.\w+)"'),
    ('三方库', ('.gradle', '.kts'), r'\b(?:implementation|api|kapt|ksp)\s*\(?\s*["\']([^"\':]+:[^"\']+)["\']'),
    ('三方库', ('.toml',), r'module\s*=\s*"([^"]+)"'),
    ('三方库', ('Podfile',), r'^\s*pod\s+["\']([^"\']+)["\']'),
    ('三方库', ('oh-package.json5',), r'"(@[\w-]+/[\w.-]+)"\s*:'),
    ('埋点', CODE, r'\b(?:track|trackEvent|logEvent|onEvent|reportEvent|event)(?:WithName)?(?:\(|:)\s*' + S),
]
ORDER = ('接口', '页面', '本地存储', '外部链接', '权限', '三方库', '埋点')
PATTERNS = [(kind, files, re.compile(p)) for kind, files, p in PATTERNS]
# 存储的读写方法名和 Map、JSON 重名，同一行里要有存储的字样才算
STORE = re.compile(r'(?i)prefer|prefs|editor|\bedit\b|create table|@entity|\bsp\b|mmkv|\bkv\b|userdefaults|keychain|storage|cache')
RETROFIT = re.compile(r'@(GET|POST|PUT|DELETE|PATCH|HEAD|HTTP)\(\s*(?:[^")]*?path\s*=\s*)?"([^"]*)"')
STRING = re.compile(S)
ENDPOINT = re.compile(r'^(?:https?://[\w.-]+(?::\d+)?)?/?[A-Za-z][\w.-]*(?:/[\w.{}$():\\-]+)+/?$|^/[A-Za-z][\w.-]*$')
REQUEST_LINE = re.compile(r'(?i)path|url|api|request|fetch|http|\bget\b|\bpost\b|return|=>|->')
NOT_ENDPOINT = re.compile(r'(?i)^(application|image|text|video|audio|multipart|font)/|^(yyyy|yy|mm|dd|hh)\b|\.(png|jpe?g|webp|svg|json|html?|js|css|gif|mp4|ttf|kt|java|ets|xml|plist)$|^(res|assets|drawable|pages|mipmap)/|schemas\.android|\.\./|^/(sdcard|data|system|tmp|storage|proc|dev)\b')
SECRET = re.compile(r'\bsk-[A-Za-z0-9_-]{20,}|-----BEGIN [A-Z ]*PRIVATE KEY-----|\bAKIA[0-9A-Z]{16}\b|\beyJ[\w-]{10,}\.[\w-]{10,}'
                    r'|(?i:secret|token|password|app_?key|access_?key|密钥|令牌)[`"\' ]*[:=：]\s*[`"\']?[A-Za-z0-9+/_-]{16,}')
REF = re.compile(r'\b(android|ios|ohos):([^\s`|，、；)）]+?):(\d+)(?:-(\d+))?')


def sources(root):
    path = os.path.join(root, 'legacy.local.json')
    if not os.path.exists(path):
        sys.exit('还没登记老工程的位置，先运行 python3 tools/migrate/legacy.py setup android=/路径 …')
    with open(path, encoding='utf-8') as h:
        return json.load(h)


def permission_path(path):
    """权限规则里的绝对路径：以 // 开头，Windows 的 C:\\x 写成 //c/x"""
    path = path.replace('\\', '/')
    drive = re.match(r'^([A-Za-z]):/', path)
    return f'//{drive[1].lower()}/{path[3:]}' if drive else '/' + path


def setup(root, pairs):
    found = {}
    for pair in pairs:
        name, _, path = pair.partition('=')
        path = os.path.abspath(os.path.expanduser(path))
        if name not in PLATFORMS or not os.path.isdir(path):
            sys.exit(f'✗ {pair}：要写成 android=/存在的目录，前面只能是 {"、".join(PLATFORMS)}')
        if os.path.commonpath([os.path.realpath(path), os.path.realpath(root)]) == os.path.realpath(root):
            sys.exit(f'✗ {path} 在本工程里面。老工程放在外面，免得混进来被提交')
        found[name] = path
    if not found:
        sys.exit(__doc__)
    settings_path = os.path.join(root, '.claude/settings.local.json')
    settings = {}
    if os.path.exists(settings_path):
        with open(settings_path, encoding='utf-8') as h:
            settings = json.load(h)  # 读不懂就报错停下，不覆盖用户自己的设置
    permissions = settings.setdefault('permissions', {})
    dirs, deny = permissions.setdefault('additionalDirectories', []), permissions.setdefault('deny', [])
    for path in found.values():
        rules = [f'Edit({permission_path(path)}/**)'] + [f'Read({permission_path(path)}/**/{f})' for f in ('local.properties', '*.jks', '*.keystore', '*.p12', '*.mobileprovision')]
        dirs += [path] if path not in dirs else []
        deny += [r for r in rules if r not in deny]
    for path, data in ((os.path.join(root, 'legacy.local.json'), found), (settings_path, settings)):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, 'w', encoding='utf-8', newline='\n') as h:
            h.write(json.dumps(data, indent=2, ensure_ascii=False) + '\n')
    print('✓ 已登记：' + '、'.join(f'{k} {v}' for k, v in found.items()) + '\n  重启 Claude Code 后生效：能读，编辑会被拒绝')


def files_of(platform, base, under=''):
    top = os.path.join(base, under)
    if not os.path.isdir(top):
        sys.exit(f'✗ 没有这个目录：{top}')
    for d, subs, names in os.walk(top):
        subs[:] = sorted(s for s in subs if s not in SKIP)
        for n in sorted(names):
            if n.endswith(PLATFORMS[platform]):
                yield os.path.relpath(os.path.join(d, n), base).replace(os.sep, '/')


def code_lines(base, f):
    with open(os.path.join(base, f), encoding='utf-8', errors='replace') as h:
        for i, line in enumerate(h, 1):
            if len(line) < 2000 and not line.lstrip().startswith(('//', '*', '/*')):
                yield i, line


def endpoints(f, line):
    if not f.endswith(CODE) or line.lstrip().startswith(('import ', '#import', '#include', 'package ', '@Route')):
        return
    retrofit = RETROFIT.search(line)
    if retrofit:
        yield f'{retrofit[1]} {retrofit[2].split("?")[0]}'
        return
    for value in STRING.findall(line):
        value = value.split('?')[0]  # 参数里可能有令牌
        if ENDPOINT.match(value) and not NOT_ENDPOINT.search(value) and (value.startswith(('/', 'http')) or REQUEST_LINE.search(line)):
            yield value


def scan_file(base, f):
    """这个文件里的线索：(类别, 内容, 行号)"""
    for i, line in code_lines(base, f):
        for value in endpoints(f, line):
            yield '接口', value, i
        for kind, suffixes, pattern in PATTERNS:
            if not f.endswith(suffixes):
                continue
            for m in pattern.finditer(line):
                value = next((g for g in m.groups() if g), None)
                if kind == '本地存储' and not STORE.search(line):
                    continue
                if value:
                    yield kind, value, i


def scan(base, platform, under=''):
    found, count = {kind: {} for kind in ORDER}, 0
    for f in files_of(platform, base, under):
        count += 1
        for kind, value, line in scan_file(base, f):
            refs = found[kind].setdefault(value, [])
            ref = f'{platform}:{f}:{line}'
            if ref not in refs:
                refs.append(ref)
    return found, count


def report(platform, found, count, under):
    out = [f'# 扫描线索：{platform}' + (f' {under}' if under else ''), '',
           f'`tools/migrate/legacy.py scan` 生成，扫了 {count} 个文件。**是线索，不是结论**：拼接出来的地址会漏，也有误报。', '']
    for kind in ORDER:
        out += [f'## {kind}（{len(found[kind])}）', '']
        if found[kind]:
            out += ['| 内容 | 出处 |', '|---|---|']
            for value, refs in sorted(found[kind].items(), key=lambda x: x[0].split(' ')[-1].lower()):
                more = f' 等 {len(refs)} 处' if len(refs) > 3 else ''
                out.append(f'| `{value.replace("|", chr(92) + "|")}` | ' + '<br>'.join(f'`{r}`' for r in refs[:3]) + more + ' |')
        else:
            out.append('没扫到')
        out.append('')
    return '\n'.join(out)


def sections(text):
    parts = re.split(r'^## (.+)$', text, flags=re.M)
    return {parts[i].strip(): parts[i + 1].strip() for i in range(1, len(parts), 2)}


def check(root, spec, where, ready=False):
    """返回 (问题, 还没定的事)"""
    with open(spec, encoding='utf-8') as h:
        text = h.read()
    with open(os.path.join(root, TEMPLATE), encoding='utf-8') as h:
        wanted = sections(h.read())
    problems, have = [], sections(text)
    for name in wanted:
        if not have.get(name):
            problems.append(f'「{name}」没写。确实没有就写「没有」，并说明查了哪里')
        elif have[name] == wanted[name]:
            problems.append(f'「{name}」还是模板原文')
    problems += [f'第 {i} 行还有占位没填：{line.strip()[:60]}' for i, line in enumerate(text.split('\n'), 1) if 'TODO(规格)' in line]
    problems += [f'第 {i} 行疑似密钥，只写在哪里，不抄内容' for i, line in enumerate(text.split('\n'), 1) if SECRET.search(line)]
    cited = {}
    for platform, f, start, end in REF.findall(text):
        base = where.get(platform)
        if not base:
            problems.append(f'{platform}:{f} 核对不了：没有登记 {platform} 老工程')
            continue
        full = os.path.join(base, f)
        if not os.path.isfile(full):
            problems.append(f'出处不存在：{platform}:{f}')
            continue
        with open(full, encoding='utf-8', errors='replace') as h:
            total = sum(1 for _ in h)
        if not 1 <= int(start) <= int(end or start) <= total:
            problems.append(f'出处行号不对：{platform}:{f}:{start}，文件只有 {total} 行')
        cited[(platform, f)] = base
    if not cited:
        problems.append('没有一条出处。结论要写成 `android:路径:行号`')
    for (platform, f), base in sorted(cited.items()):
        for kind, value, line in scan_file(base, f):
            if kind in ('接口', '本地存储') and value.split(' ')[-1] not in text:
                problems.append(f'漏了{kind} `{value}`（{platform}:{f}:{line}）。不迁移也要写上，并说明原因')
    waiting = re.findall(r'^\s*- \[ \] (.+)$', text, re.M)
    if ready:
        problems += [f'还没定：{w}' for w in waiting]
    return list(dict.fromkeys(problems)), waiting


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest='command', required=True)
    sub.add_parser('setup').add_argument('pairs', nargs='+')
    p = sub.add_parser('scan')
    p.add_argument('platform', nargs='?', choices=list(PLATFORMS))
    p.add_argument('--under', default='')
    p.add_argument('--out')
    p = sub.add_parser('check')
    p.add_argument('spec')
    p.add_argument('--ready', action='store_true')
    a = ap.parse_args()
    if a.command == 'setup':
        return setup(ROOT, a.pairs)
    where = sources(ROOT)
    if a.command == 'scan':
        if a.platform and a.platform not in where:
            sys.exit(f'✗ 没有登记 {a.platform} 老工程')
        text = '\n'.join(report(p, *scan(where[p], p, a.under), a.under) for p in ([a.platform] if a.platform else where))
        if not a.out:
            return print(text)
        os.makedirs(os.path.dirname(os.path.abspath(a.out)), exist_ok=True)
        with open(a.out, 'w', encoding='utf-8', newline='\n') as h:
            h.write(text)
        return print(f'✓ 已写到 {a.out}')
    problems, waiting = check(ROOT, a.spec, where, a.ready)
    print('\n'.join('✗ ' + p for p in problems) or '✓ 规格核对通过')
    if waiting and not a.ready:
        print(f'还有 {len(waiting)} 件事等你决定：\n' + '\n'.join('  - ' + w for w in waiting))
    sys.exit(1 if problems else 0)


if __name__ == '__main__':
    main()
