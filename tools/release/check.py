#!/usr/bin/env python3
"""正式发布前检查这台电脑上的配置：Mock、占位地址、调试签名、开发入口等。
  python3 tools/release/check.py android|ios|ohos
有一项不对就退出码 1。平时开发、CI 打的包都不是正式包，过不了是正常的。"""
import json
import os
import plistlib
import re
import sys

ROOT = os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../..')
UI = 'shared-ui-kuikly/src/commonMain/kotlin/com/carai/app/ui'
DOMAIN = 'shared-domain/src/commonMain/kotlin/com/carai/app/domain'
CONFIG = {
    'android': 'local.properties',
    'ios': 'iosApp/iosApp/AppConfig.plist',
    'ohos': 'ohosApp/entry/src/main/resources/rawfile/app_config.json',
}


def read(root, path):
    with open(os.path.join(root, path), encoding='utf-8') as h:
        return h.read()


def config(root, platform):
    """三端的本地配置，统一成同一套键；没有文件返回 None"""
    path = os.path.join(root, CONFIG[platform])
    if not os.path.exists(path):
        return None
    if platform == 'ios':
        with open(path, 'rb') as h:
            return plistlib.load(h)
    if platform == 'ohos':
        return json.loads(read(root, CONFIG[platform]))
    pairs = dict(re.findall(r'^[ \t]*([\w.]+)[ \t]*=[ \t]*(.*?)[ \t]*$', read(root, CONFIG[platform]), re.M))
    return {'useMockApi': pairs.get('app.useMockApi', ''), 'apiBaseUrl': pairs.get('app.apiBaseUrl', ''), 'llmApiKey': pairs.get('llm.apiKey', '')}


def versions(root):
    return {
        'Android': re.search(r'versionName = "([^"]+)"', read(root, 'androidApp/build.gradle.kts'))[1],
        'iOS': re.search(r'CFBundleShortVersionString</key>\s*<string>([^<]+)', read(root, 'iosApp/iosApp/Info.plist'))[1],
        '鸿蒙': re.search(r'"versionName":\s*"([^"]+)"', read(root, 'ohosApp/AppScope/app.json5'))[1],
    }


def problems(root, platform):
    out = []
    c = config(root, platform)
    if c is None:
        out.append(f'没有 {CONFIG[platform]}，App 会使用 Mock 数据')
    else:
        # 不写也算 Mock：三端的默认值都是打开
        if str(c.get('useMockApi', '')).lower() != 'false':
            out.append('useMockApi 不是 false，接口会使用 Mock 数据')
        url = c.get('apiBaseUrl', '')
        if not url.startswith('https://') or 'example.com' in url:
            out.append('apiBaseUrl 不是正式的 https 地址')
        if c.get('llmApiKey'):
            out.append('llmApiKey 会打进安装包，任何人都能取出来；正式包要由自己的服务端转发')
    if 'example.com' in read(root, f'{DOMAIN}/env/AppEnvironments.kt'):
        out.append('AppEnvironments.kt 里还是 example.com 占位地址')
    if platform == 'android' and re.search(r'release\s*\{[^}]*signingConfigs\.getByName\("debug"\)', read(root, 'androidApp/build.gradle.kts')):
        out.append('release 用的是 debug 签名')
    if platform == 'ohos' and re.search(r'"signingConfigs":\s*\[\s*\]', read(root, 'ohosApp/build-profile.json5')):
        out.append('没有配置签名')
    # 只查 iOS：它明确写了全部放行。Android 9 起默认不允许
    if platform == 'ios' and re.search(r'NSAllowsArbitraryLoads</key>\s*<true/>', read(root, 'iosApp/iosApp/Info.plist')):
        out.append('Info.plist 允许所有明文 http（NSAllowsArbitraryLoads），只有调试时需要')
    entry = [line for line in read(root, f'{UI}/me/MePage.kt').splitlines() if 'Pages.TOOLBOX' in line]
    if any('config.debug' not in line for line in entry):
        out.append('「我的」里的开发工具箱入口没有限制为调试包（同一行加 if (graph.config.debug)）')
    v = versions(root)
    if len(set(v.values())) > 1:
        out.append('三端版本号不一致：' + '、'.join(f'{k} {x}' for k, x in v.items()))
    return out


if __name__ == '__main__':
    if len(sys.argv) != 2 or sys.argv[1] not in CONFIG:
        sys.exit(__doc__)
    found = problems(ROOT, sys.argv[1])
    for p in found:
        print('✗ ' + p)
    print(f'不能发布：{len(found)} 项' if found else '✓ 配置检查通过。签名是否有效、接口是否能用需要另外验证')
    sys.exit(1 if found else 0)
