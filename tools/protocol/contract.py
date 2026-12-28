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
OHOS = {'string': 'string', 'int': 'number', 'long': 'number', 'double': 'number', 'bool': 'boolean', 'array': 'array', 'object': 'Record|Object'}
SWIFT = {'string': 'String', 'int': 'NSNumber', 'long': 'NSNumber', 'double': 'NSNumber', 'bool': 'NSNumber', 'array': '[', 'object': '['}
CALLS = {'sync': '同步', 'once': '异步单次', 'post': '只发不收', 'stream': '异步多次'}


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


def nested(fields):
    """对象、对象数组里面的字段也一起列出来"""
    return [g for f in fields or [] for g in [f] + nested(f.get('fields'))]


def replies(m):
    """原生返回的字段：单次回调的结果，或者每种事件的字段"""
    return (m.get('result') or []) + [f for e in m.get('events') or [] for f in e['fields']]


# ---------------------------------------------------------------- 生成

def param_type(m, p):
    if 'fields' not in p:
        return KOTLIN[p['type']]
    name = cap(m['name']) + p['item']
    return f'List<{name}>' if p['type'] == 'array' else name


def param_value(p):
    if 'fields' not in p:
        return p['name']
    q = '?' if p.get('optional') else ''
    return f'{p["name"]}{q}.map {{ it.toMap() }}' if p['type'] == 'array' else f'{p["name"]}{q}.toMap()'


def param_classes(m):
    """参数里的对象，值为 null 的键不发给原生"""
    out = []
    for p in m['params']:
        if 'fields' in p:
            args = ', '.join(f'val {f["name"]}: {KOTLIN[f["type"]]}' + ('? = null' if f.get('optional') else '') for f in p['fields'])
            keys = ', '.join(f'"{f["name"]}" to {f["name"]}' for f in p['fields'])
            out += ['', f'    class {cap(m["name"])}{p["item"]}({args}) {{', f'        fun toMap() = nativeMap({keys})', '    }']
    return out


def result_field(m, f, indent):
    name, t = f['name'], f['type']
    note = f'  // {f["doc"]}' if f.get('doc') else ''
    if 'fields' in f:
        item = cap(m['name']) + f['item']
        return f'{indent}val {name}: List<{item}> = r.listField("{name}", ::{item}){note}'
    if f.get('optional') and 'default' not in f:
        return f'{indent}val {name}: {RESULT[t]}? = r.optional("{name}") {{ {t}Field(it) }}{note}'
    default = '' if not f.get('optional') else ', ' + {'string': text, 'long': lambda v: f'{v}L', 'double': lambda v: str(float(v))}.get(t, lambda v: str(v).lower())(f['default'])
    return f'{indent}val {name}: {RESULT[t]} = r.{t}Field("{name}"{default}){note}'


def item_classes(m):
    out = []
    for f in replies(m):
        if 'fields' in f:
            out += ['', f'    class {cap(m["name"])}{f["item"]}(r: NativeResult) {{'] + [result_field(m, g, ' ' * 8) for g in f['fields']] + ['    }']
    return out


def stream_method(m, args, params):
    """多次回调：每种事件一个类。不认识、不符合协议的事件变成 Broken，不会让请求一直等下去"""
    kind = cap(m['name']) + 'Event'
    ends = any(e.get('final') for e in m['events'])
    out = [f'    fun {m["name"]}({args}, onEvent: ({kind}) -> Unit): () -> Unit =',
           f'        native.call(MODULE, "{m["name"]}", {params}) {{ raw ->',
           f'            val event = {m["name"]}Event(NativeResult(parseNativeObject(raw)))', '            onEvent(event)', '            event.last', '        }', '',
           f'    private fun {m["name"]}Event(r: NativeResult): {kind} = try {{', '        when {']
    for e in m['events']:
        when = ' && '.join(f'r.str("{k}") == "{v}"' for k, v in e['match'].items())
        out.append(f'            {when} -> {kind}.{cap(e["name"])}' + ('(r)' if e['fields'] else ''))
    out += [f'            else -> {kind}.Broken("不认识的事件 ${{r.str("event")}}")', '        }', '    } catch (e: NativeException) {',
            f'        {kind}.Broken(e.message.orEmpty())', '    }', '',
            '    /** [last]：之后不会再有回调 */', f'    sealed class {kind}(val last: Boolean) {{']
    for e in m['events']:
        last = str(bool(e.get('final'))).lower()
        note = f'  // {e["doc"]}' if e.get('doc') else ''
        if e['fields']:
            out += [f'        class {cap(e["name"])}(r: NativeResult) : {kind}({last}) {{{note}'] + [result_field(m, f, ' ' * 12) for f in e['fields']] + ['        }']
        else:
            out.append(f'        data object {cap(e["name"])} : {kind}({last}){note}')
    return out + [f'        class Broken(val reason: String) : {kind}({str(ends).lower()})  // 原生没有按协议返回', '    }']


def kotlin(c):
    """协议的 Kotlin 类型。缺必填字段或类型不对时抛 ProtocolException，不拿默认值顶替"""
    out = [f'// 由 tools/protocol/gen.py 根据 {DIR}/{c["module"]}.json 生成，不要手改', 'package com.carai.app.core.bridge.protocol', '',
           'import com.carai.app.core.bridge.NativeChannel']
    calls = {m['call'] for m in c['methods']}
    if calls & {'once', 'stream'}:
        out.append('import com.carai.app.core.bridge.NativeResult')
    if 'once' in calls:
        out.append('import com.carai.app.core.bridge.await')
    if any(m['params'] for m in c['methods']):
        out.append('import com.carai.app.core.bridge.nativeArgs')
    if any('fields' in p for m in c['methods'] for p in m['params']):
        out.append('import com.carai.app.core.bridge.nativeMap')
    if 'stream' in calls:
        out.append('import com.carai.app.core.bridge.parseNativeObject')
    results = {f['type'] for m in c['methods'] for f in nested(replies(m)) if 'fields' not in f}
    out += [f'import kotlinx.serialization.json.{RESULT[t]}' for t in ('array', 'object') if t in results]
    out += ['', f'internal object {c["kotlin"]} {{',
            f'    const val MODULE = "{c["module"]}"', f'    const val VERSION = {c["version"]}']
    for m in c['methods']:
        args = ', '.join(['native: NativeChannel'] + [f'{p["name"]}: {param_type(m, p)}' + ('? = null' if p.get('optional') else '') for p in m['params']])
        params = 'nativeArgs(' + ', '.join(f'"{p["name"]}" to {param_value(p)}' for p in m['params']) + ')'
        out.append('')
        if m.get('doc'):
            out.append(f'    /** {m["doc"]} */')
        if not m['params']:
            params = '"{}"'
        if m['call'] == 'sync':
            out += [f'    fun {m["name"]}({args}): String =', f'        native.callSync(MODULE, "{m["name"]}", {params})']
        elif m['call'] == 'post':
            out += [f'    fun {m["name"]}({args}) =', f'        native.post(MODULE, "{m["name"]}", {params})']
        elif m['call'] == 'stream':
            out += stream_method(m, args, params)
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
                out += [result_field(m, f, ' ' * 8) for f in result] + ['    }']
        out += param_classes(m) + item_classes(m)
        if m.get('errors') and m['call'] in ('once', 'stream'):
            out += ['', f'    object {cap(m["name"])}Errors {{'] + [f'        const val {upper(k)} = "{k}"  // {v}' for k, v in m['errors'].items()] + ['    }']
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
        elif m['call'] == 'stream':
            for e in m['events']:
                out.append(f'    const val {key}_{upper(e["name"])} = """{text({**e["match"], **{f["name"]: f["sample"] for f in e["fields"]}})}"""')
            # 正常流程：每种事件各来一次，最后是第一个终态
            order = [e for e in m['events'] if not e.get('final')] + [e for e in m['events'] if e.get('final')][:1]
            fakes.append(f'        .onAsync({call}) {{ _, emit -> ' + '; '.join(f'emit({key}_{upper(e["name"])})' for e in order) + ' }')
    return '\n'.join(out + ['', '    fun channel() = FakeNativeChannel()'] + fakes + ['}', ''])


def shape(fields):
    def one(f):
        kind = '|'.join(f['enum']) if 'enum' in f else f['type']
        if 'fields' in f:
            kind = '{' + ', '.join(map(one, f['fields'])) + '}'
            kind = f'[{kind}]' if f['type'] == 'array' else kind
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
        elif m['call'] == 'stream':
            result = '；'.join(shape([{'name': k, 'type': v} for k, v in e['match'].items()] + e['fields']) + (' ' + e['doc'] if e.get('doc') else '') + ('（终态）' if e.get('final') else '')
                              for e in m['events'])
            if m.get('errors'):
                result += '。code：' + '、'.join(f'`{k}` {v}' for k, v in m['errors'].items())
        else:
            result = m['returns']['doc'] if m['call'] == 'sync' else '不回调'
        out.append(f'| {m["name"]} | {shape(m["params"])} | {result} |')
        for f in nested(m['params'] + replies(m)):
            if f.get('doc') and (f['name'], f['doc']) not in notes:
                notes.append((f['name'], f['doc']))
        if m.get('doc'):
            out[-1] = out[-1].replace(f'| {m["name"]} |', f'| {m["name"]}：{m["doc"]} |', 1)
    unused = [f'`{m["name"]}.{p["name"]}` {host} 不使用（{why}）' for m in c['methods'] for p in nested(m['params'] + replies(m)) for host, why in p.get('unused', {}).items()]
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
    """模块文件，加上协议里登记的其他实现文件（相对模块所在目录，可以写 ../host/X）"""
    def files(base, key, ext):
        return [os.path.normpath(f'{base}/{f if f.endswith(".swift") else f + ext}') for f in [c['module']] + c.get(key, [])]
    return {
        'Android': files('androidApp/src/main/java/com/carai/app/android/module', 'android', '.kt'),
        'iOS': files('iosApp/iosApp/Modules', 'ios', '.m'),
        '鸿蒙': files('ohosApp/entry/src/main/ets/kuikly/modules', 'ohos', '.ets'),
    }


def android_types(name, src):
    found = re.findall(rf'\b(?:opt|get)(\w+)\("{name}"', src)
    return found + (['JSONArray'] if re.search(rf'\blist\("{name}"\)', src) else [])


def ios_types(name, src):
    """ObjC 只分得出是不是字符串；Swift 能看到具体类型"""
    objc = re.findall(rf'(Str\()?(?:KRArgs\(args\)|\b\w+)\[@"{name}"\]', src)
    swift = [t for pair in re.findall(rf'\["{name}"\](?:\)? as\? | is )(\[|\w+)|\bb64\(\w+, ("){name}"\)', src) for t in pair if t]
    fields = re.findall(rf'\bvar {name} = ("|-?\d)', src)
    return ['String' if s else '' for s in objc] + ['String' if t == '"' else t for t in swift] + ['String' if v == '"' else 'NSNumber' for v in fields]


def same_type(host, t, got):
    if host == 'Android':
        return bool(got) and all(g in ANDROID[t].split('|') for g in got)
    if host == '鸿蒙':
        return any(g in OHOS[t].split('|') for g in got)
    # 空串：ObjC 里没有当成字符串读取。字符串字段另外判断一下有没有值也算对
    return 'String' in got if t == 'string' else bool(got) and all(g in ('', SWIFT[t]) for g in got)


def ohos_types(name, src, param):
    """参数写成 `name?: 类型`，结果写成 `name: 类型`；同名时分开看"""
    found = [(q, 'array' if a else t) for q, t, a in re.findall(rf'\b{name}(\??): ([\w.]+)(\[\])?', src)]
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
        # 做不到的端也要接住这个方法，明确返回 unsupported
        if host in m.get('unsupported', {}):
            if not re.search(r"""\bfail\(['"]unsupported['"]|KRFail\(@"unsupported\"""", src):
                found.append(f'{host} 不支持 {n}，但没有返回 unsupported')
            continue
        for p in nested(m['params']):
            f, t = p['name'], p['type']
            if host in p.get('unused', {}):
                continue
            got = {'Android': android_types, 'iOS': ios_types}.get(host, lambda n, s: ohos_types(n, s, True))(f, src)
            # 鸿蒙里有固定字段的对象写成单独的 interface
            declared = host == '鸿蒙' and 'fields' in p and t == 'object' and any(g[0].isupper() for g in got)
            if not declared and not same_type(host, t, got):
                found.append(f'{host} {n} 的参数 {f} 应该按 {t} 读取，现在：{got or "没有读取"}')
        for e in m.get('events') or []:
            missing = [v for v in e['match'].values() if not re.search(rf'''["']{v}["']''', src)]
            if missing:
                found.append(f'{host} {n} 没有发事件 {"、".join(missing)}')
        for r in nested(replies(m)):
            f = r['name']
            if host in r.get('unused', {}):
                continue
            if host == '鸿蒙':
                # 几种事件共用一个 interface，字段都写成 `name?: 类型`
                ok = same_type(host, r['type'], ohos_types(f, src, 'events' in m))
            else:
                ok = re.search(rf'"{f}" to|\bput\("{f}"' if host == 'Android' else rf'"{f}":|\[@?"{f}"\] =', src)
            if not ok:
                found.append(f'{host} {n} 的结果缺少 {f}: {r["type"]}')
    returned = {'Android': r'\bfail\("(\w+)"|"code" to "(\w+)"', 'iOS': r'KRFail\(@"(\w+)"|\bcode = "(\w+)"|"code": "(\w+)"', '鸿蒙': r"\bfail\('(\w+)'|\bcode(?:: | = )'(\w+)'"}[host]
    for code in sorted({m[m.lastindex] for m in re.finditer(returned, src)} - codes):
        found.append(f'{host} 返回了没登记的错误码 {code}')
    return found


def by_path(fields, prefix=''):
    """{'images.width': 字段}"""
    out = {}
    for f in fields:
        out[prefix + f['name']] = f
        out.update(by_path(f.get('fields') or [], f'{prefix}{f["name"]}.'))
    return out


def breaking(old, new):
    """不兼容的改动必须升版本：删方法、删字段、改类型、参数由可选变必填、结果由必填变可选、删枚举值。对象里面的字段也算"""
    found = []
    methods = {m['name']: m for m in new['methods']}
    for m in old['methods']:
        n = methods.get(m['name'])
        if not n or n['call'] != m['call']:
            found.append(m['name'])
            continue
        for key, fields in (('params', lambda x: x['params']), ('result', replies)):
            before, after = by_path(fields(m)), by_path(fields(n))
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
