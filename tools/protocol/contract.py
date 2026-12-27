"""原生协议契约：shared-core/protocol/*.json 是唯一来源。生成 Kotlin 类型、测试样例和 bridge.md 的表格，并检查三端实现。

由 gen.py（写文件）和 tools/check/rules.py（检查）共用。只用标准库。
"""
import glob
import json
import os
import re

DIR = 'shared-core/protocol'
CORE = 'shared-core/src/'
BRIDGE = 'com/carai/app/core/bridge/protocol/'
DOC = 'docs/modules/bridge.md'
KOTLIN = {'string': 'String', 'int': 'Int', 'long': 'Long', 'double': 'Double', 'bool': 'Boolean', 'array': 'List<Any?>', 'object': 'Map<String, Any?>'}
RESULT = {**KOTLIN, 'array': 'JsonArray', 'object': 'JsonObject'}
ANDROID = {'string': 'String', 'int': 'Int', 'long': 'Long|Int', 'double': 'Double', 'bool': 'Boolean', 'array': 'JSONArray', 'object': 'JSONObject'}
OHOS = {'string': 'string', 'int': 'number', 'long': 'number', 'double': 'number', 'bool': 'boolean', 'array': 'array', 'object': 'Record'}
CALLS = {'sync': '同步', 'once': '异步单次', 'post': '只发不收'}


def load():
    out = []
    for f in sorted(glob.glob(DIR + '/*.json')):
        with open(f, encoding='utf-8') as h:
            out.append(json.load(h))
    return out


def text(v):
    return json.dumps(v, ensure_ascii=False)


def upper(name):
    return re.sub(r'([a-z])([A-Z])', r'\1_\2', name).upper()


def cap(name):
    return name[0].upper() + name[1:]


# ---------------------------------------------------------------- 生成

def kotlin(c):
    """协议的 Kotlin 类型。缺必填字段或类型不对时抛 ProtocolException，不拿默认值顶替"""
    out = [f'// 由 tools/protocol/gen.py 根据 {DIR}/{c["module"]}.json 生成，不要手改', 'package com.carai.app.core.bridge.protocol', '',
           'import com.carai.app.core.bridge.NativeChannel']
    once = [m for m in c['methods'] if m['call'] == 'once']
    if once:
        out += ['import com.carai.app.core.bridge.NativeResult', 'import com.carai.app.core.bridge.await']
    if any(m['params'] for m in c['methods']):
        out.append('import com.carai.app.core.bridge.nativeArgs')
    results = {f['type'] for m in c['methods'] for f in m.get('result') or []}
    out += [f'import kotlinx.serialization.json.{RESULT[t]}' for t in ('array', 'object') if t in results]
    out += ['', f'internal object {c["kotlin"]} {{',
            f'    const val MODULE = "{c["module"]}"', f'    const val VERSION = {c["version"]}']
    for m in c['methods']:
        args = ', '.join(['native: NativeChannel'] + [f'{p["name"]}: {KOTLIN[p["type"]]}' + ('? = null' if p.get('optional') else '') for p in m['params']])
        params = 'nativeArgs(' + ', '.join(f'"{p["name"]}" to {p["name"]}' for p in m['params']) + ')'
        out.append('')
        if m.get('doc'):
            out.append(f'    /** {m["doc"]} */')
        if not m['params']:
            params = '"{}"'
        if m['call'] == 'sync':
            out += [f'    fun {m["name"]}({args}): String =', f'        native.callSync(MODULE, "{m["name"]}", {params})']
        elif m['call'] == 'post':
            out += [f'    fun {m["name"]}({args}) =', f'        native.post(MODULE, "{m["name"]}", {params})']
        else:
            kind = cap(m['name'])
            result = m.get('result') or []
            out += [f'    suspend fun {m["name"]}({args}): {kind if result else "Unit"} {{',
                    f'        val r = native.await(MODULE, "{m["name"]}", {params})',
                    f'        if (!r.ok) throw NativeException(r.code, r.message)']
            if result:
                out.append(f'        return {kind}(r)')
            out.append('    }')
            if result:
                out += ['', f'    class {kind}(r: NativeResult) {{']
                for f in result:
                    default = '' if not f.get('optional') else ', ' + {'string': text, 'long': lambda v: f'{v}L', 'double': lambda v: str(float(v))}.get(f['type'], lambda v: str(v).lower())(f['default'])
                    out.append(f'        val {f["name"]}: {RESULT[f["type"]]} = r.{f["type"]}Field("{f["name"]}"{default})' + (f'  // {f["doc"]}' if f.get('doc') else ''))
                out.append('    }')
            if m.get('errors'):
                out += ['', f'    object {kind}Errors {{']
                out += [f'        const val {upper(k)} = "{k}"  // {v}' for k, v in m['errors'].items()]
                out.append('    }')
    return '\n'.join(out + ['}', ''])


def samples(c):
    name = c['kotlin'].replace('Protocol', 'Samples')
    out = [f'// 由 tools/protocol/gen.py 根据 {DIR}/{c["module"]}.json 生成，不要手改', 'package com.carai.app.core.bridge.protocol', '',
           'import com.carai.app.core.bridge.FakeNativeChannel', '', '/** 协议里每个方法的样例，和按样例回答的假原生 */', f'internal object {name} {{']
    fakes = []
    for m in c['methods']:
        key = upper(m['name'])
        out.append(f'    const val {key}_PARAMS = """{text({p["name"]: p["sample"] for p in m["params"]})}"""')
        call = f'"{c["module"]}.{m["name"]}"'
        if m['call'] == 'sync':
            out.append(f'    const val {key} = """{m["returns"]["sample"]}"""')
            fakes.append(f'        .onSync({call}) {{ {key} }}')
        elif m['call'] == 'once':
            ok = {'ok': True, **{f['name']: f['sample'] for f in m.get('result') or []}}
            out.append(f'    const val {key} = """{text(ok)}"""')
            fakes.append(f'        .onAsync({call}) {{ _, emit -> emit({key}) }}')
    return '\n'.join(out + ['', '    fun channel() = FakeNativeChannel()'] + fakes + ['}', ''])


def shape(fields):
    def one(f):
        kind = '|'.join(f['enum']) if 'enum' in f else f['type']
        return f'{f["name"]}{"?" if f.get("optional") else ""}: {kind}'
    return '`{' + ', '.join(one(f) for f in fields).replace('|', '\\|') + '}`'


def doc(c):
    begin, end = f'<!-- 生成 {c["module"]} -->', f'<!-- 结束 {c["module"]} -->'
    kinds = '、'.join(dict.fromkeys(CALLS[m['call']] for m in c['methods']))
    out = [begin, f'## {c["module"]}（{kinds}）', f'{c.get("doc", "")}协议版本 {c["version"]}，来源 [{c["module"]}.json](../../{DIR}/{c["module"]}.json)，由 `tools/protocol/gen.py` 生成。', '',
           '| 方法 | 参数 | 返回 |', '|---|---|---|']
    notes = []
    for m in c['methods']:
        if m['call'] == 'once':
            result = shape([{'name': 'ok', 'type': 'true'}] + (m.get('result') or []))
            if m.get('errors'):
                result += ' 或 `{ok: false, code, message}`，code：' + '、'.join(f'`{k}` {v}' for k, v in m['errors'].items())
        else:
            result = m['returns']['doc'] if m['call'] == 'sync' else '不回调'
        out.append(f'| {m["name"]} | {shape(m["params"])} | {result} |')
        for f in m['params'] + (m.get('result') or []):
            if f.get('doc') and (f['name'], f['doc']) not in notes:
                notes.append((f['name'], f['doc']))
        if m.get('doc'):
            out[-1] = out[-1].replace(f'| {m["name"]} |', f'| {m["name"]}：{m["doc"]} |', 1)
    unused = [f'`{m["name"]}.{p["name"]}` {host} 不使用（{why}）' for m in c['methods'] for p in m['params'] for host, why in p.get('unused', {}).items()]
    if unused:
        out += ['', '差异：' + '；'.join(unused) + '。']
    if notes:
        out += ['', '字段：' + '；'.join(f'`{n}` {d}' for n, d in notes) + '。']
    return begin, end, '\n'.join(out + [end])


def outputs(contracts, bridge_md):
    """{路径: 内容}。bridge.md 里只替换两个标记之间的部分"""
    files = {}
    for c in contracts:
        files[f'{CORE}commonMain/kotlin/{BRIDGE}{c["kotlin"]}.kt'] = kotlin(c)
        files[f'{CORE}commonTest/kotlin/{BRIDGE}{c["kotlin"].replace("Protocol", "Samples")}.kt'] = samples(c)
        begin, end, body = doc(c)
        if begin not in bridge_md or end not in bridge_md:
            raise SystemExit(f'{DOC} 里缺少标记 {begin} 和 {end}')
        bridge_md = bridge_md[:bridge_md.index(begin)] + body + bridge_md[bridge_md.index(end) + len(end):]
    files[DOC] = bridge_md
    return files


# ---------------------------------------------------------------- 检查

def host_files(c):
    name = c['module']
    return {
        'Android': [f'androidApp/src/main/java/com/carai/app/android/module/{f}.kt' for f in [name] + c.get('android', [])],
        'iOS': [f'iosApp/iosApp/Modules/{f}.m' for f in [name] + c.get('ios', [])],
        '鸿蒙': [f'ohosApp/entry/src/main/ets/kuikly/modules/{f}.ets' for f in [name] + c.get('ohos', [])],
    }


def ohos_types(name, src, param):
    """参数写成 `name?: 类型`，结果写成 `name: 类型`；同名时分开看"""
    found = [(q, 'array' if a else t) for q, t, a in re.findall(rf'\b{name}(\??): (\w+)(\[\])?', src)]
    return [t for q, t in found if q == ('?' if param else '')] or [t for _, t in found]


def check_host(c, host, src):
    """三端源码里有没有这个方法、字段，类型对不对，返回的错误码是不是都登记过"""
    found = []
    codes = set()
    for m in c['methods']:
        n = m['name']
        codes |= set(m.get('errors') or {})
        method = {'Android': rf'"{n}"', 'iOS': rf'- \(id\){n}:\(NSDictionary \*\)', '鸿蒙': rf"'{n}'"}[host]
        if not re.search(method, src):
            found.append(f'{host} 没有实现 {n}')
            continue
        for p in m['params']:
            f, t = p['name'], p['type']
            if host in p.get('unused', {}):
                continue
            if host == 'Android':
                got = re.findall(rf'\bopt(\w+)\("{f}"', src)
                bad = not got or any(g not in ANDROID[t].split('|') for g in got)
            elif host == '鸿蒙':
                got = ohos_types(f, src, True)
                bad = OHOS[t] not in got
            else:
                got = re.findall(rf'(Str\()?(?:KRArgs\(args\)|\b\w+)\[@"{f}"\](?: (\w+)Value)?', src)
                bad = not got or (t == 'string') != any(g[0] for g in got)
            if bad:
                found.append(f'{host} {n} 的参数 {f} 应该按 {t} 读取，现在：{got or "没有读取"}')
        for r in m.get('result') or []:
            f = r['name']
            if host == '鸿蒙':
                ok = OHOS[r['type']] in ohos_types(f, src, False)
            else:
                ok = re.search(rf'"{f}" to' if host == 'Android' else rf'@"{f}":|\[@"{f}"\] =', src)
            if not ok:
                found.append(f'{host} {n} 的结果缺少 {f}: {r["type"]}')
    for code in set(re.findall({'Android': r'\bfail\("(\w+)"', 'iOS': r'KRFail\(@"(\w+)"', '鸿蒙': r"\bfail\('(\w+)'"}[host], src)) - codes:
        found.append(f'{host} 返回了没登记的错误码 {code}')
    return found


def breaking(old, new):
    """不兼容的改动必须升版本：删方法、删字段、改类型、参数由可选变必填、结果由必填变可选、删枚举值"""
    found = []
    methods = {m['name']: m for m in new['methods']}
    for m in old['methods']:
        n = methods.get(m['name'])
        if not n or n['call'] != m['call']:
            found.append(m['name'])
            continue
        for key in ('params', 'result'):
            before, after = {f['name']: f for f in m.get(key) or []}, {f['name']: f for f in n.get(key) or []}
            for name, f in before.items():
                g = after.get(name)
                if not g or g['type'] != f['type'] or (key == 'params' and set(f.get('enum', [])) - set(g.get('enum', []))) \
                        or (key == 'params' and f.get('optional') and not g.get('optional')) or (key == 'result' and not f.get('optional') and g.get('optional')):
                    found.append(f'{m["name"]}.{name}')
            if key == 'params':
                found += [f'{m["name"]}.{name}（新增必填）' for name, g in after.items() if name not in before and not g.get('optional')]
    return found if new['version'] <= old['version'] else []


def check(read, previous, fail):
    """read(path) → 内容；previous(path) → 上次提交的内容，没有返回 None"""
    contracts = load()
    for path, want in outputs(contracts, read(DOC)).items():
        if not os.path.isfile(path) or read(path) != want:
            fail(path, '和协议文件不一致，运行 python3 tools/protocol/gen.py')
    for c in contracts:
        for host, files in host_files(c).items():
            for problem in check_host(c, host, '\n'.join(read(f) for f in files)):
                fail(files[0], f'{problem}，协议见 {DIR}/{c["module"]}.json')
        path = f'{DIR}/{c["module"]}.json'
        old = previous(path)
        for name in breaking(json.loads(old), c) if old else []:
            fail(path, f'{name} 的改动不兼容，要升 version 并同时改三端')
