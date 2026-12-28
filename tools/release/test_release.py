#!/usr/bin/env python3
"""发布检查和构建记录自己的测试：故意写错，确认会被发现。运行 python3 tools/release/test_release.py"""
import json
import os
import plistlib
import shutil
import sys
import tempfile
import unittest

sys.dont_write_bytecode = True
import check
import summary

GOOD = {'useMockApi': 'false', 'apiBaseUrl': 'https://api.car.com/v1', 'llmApiKey': ''}


class ReleaseTest(unittest.TestCase):
    """每个用例都在临时目录里做，不碰仓库里的文件"""

    def setUp(self):
        self.root = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.root)
        for p in ('androidApp/build.gradle.kts', 'iosApp/iosApp/Info.plist', 'ohosApp/AppScope/app.json5', 'ohosApp/build-profile.json5',
                  f'{check.UI}/me/MePage.kt', f'{check.DOMAIN}/env/AppEnvironments.kt'):
            self.write(p, check.read(check.ROOT, p))
        # 先改成可以发布的样子
        self.edit('androidApp/build.gradle.kts', 'signingConfigs.getByName("debug")', 'signingConfigs.getByName("store")')
        self.edit('ohosApp/build-profile.json5', '"signingConfigs": []', '"signingConfigs": [{"name": "store"}]')
        self.edit(f'{check.DOMAIN}/env/AppEnvironments.kt', 'example.com', 'car.com')
        self.write(f'{check.UI}/me/MePage.kt', 'if (graph.config.debug) ListItem { Router.push(Pages.TOOLBOX) }')
        self.edit('iosApp/iosApp/Info.plist', '<key>NSAllowsArbitraryLoads</key>\n\t\t<true/>', '<key>NSAllowsArbitraryLoads</key>\n\t\t<false/>')
        v = check.versions(self.root)
        self.edit('iosApp/iosApp/Info.plist', f"<string>{v['iOS']}</string>", f"<string>{v['Android']}</string>")
        self.edit('ohosApp/AppScope/app.json5', v['鸿蒙'], v['Android'])
        self.local(GOOD)

    def write(self, path, text):
        full = os.path.join(self.root, path)
        os.makedirs(os.path.dirname(full), exist_ok=True)
        with open(full, 'w', encoding='utf-8') as h:
            h.write(text)

    def edit(self, path, old, new):
        text = check.read(self.root, path)
        self.assertIn(old, text)
        self.write(path, text.replace(old, new))

    def local(self, c):
        self.write('local.properties', f"sdk.dir=/sdk\napp.useMockApi={c['useMockApi']}\napp.apiBaseUrl={c['apiBaseUrl']}\nllm.apiKey={c['llmApiKey']}\n")
        self.write('iosApp/iosApp/AppConfig.plist', plistlib.dumps(c).decode())
        self.write(check.CONFIG['ohos'], json.dumps(c))

    def found(self):
        return {p: check.problems(self.root, p) for p in check.CONFIG}

    def test_complete_config_passes(self):
        self.assertEqual({p: [] for p in check.CONFIG}, self.found())

    def test_bad_config_is_found_on_every_platform(self):
        for key, value in (('useMockApi', 'true'), ('useMockApi', ''), ('apiBaseUrl', 'http://api.car.com'), ('apiBaseUrl', 'https://api.example.com/v1'), ('llmApiKey', 'sk-1')):
            self.local({**GOOD, key: value})
            for p, found in self.found().items():
                self.assertEqual(1, len(found), f'{p} {key}={value} {found}')
                self.assertIn(key, found[0])

    def test_missing_config_is_not_a_pass(self):
        for p, path in check.CONFIG.items():
            os.remove(os.path.join(self.root, path))
            self.assertEqual(1, len(check.problems(self.root, p)))

    def test_shared_settings(self):
        self.write(f'{check.UI}/me/MePage.kt', 'ListItem { Router.push(Pages.TOOLBOX) }')
        self.edit('iosApp/iosApp/Info.plist', check.versions(self.root)['iOS'], '9.9')
        for found in self.found().values():
            self.assertEqual(2, len(found), found)

    def test_signing(self):
        self.edit('androidApp/build.gradle.kts', 'signingConfigs.getByName("store")', 'signingConfigs.getByName("debug")')
        self.edit('ohosApp/build-profile.json5', '[{"name": "store"}]', '[]')
        self.assertEqual({'android': 1, 'ios': 0, 'ohos': 1}, {p: len(f) for p, f in self.found().items()})

    def test_plain_http(self):
        self.edit('iosApp/iosApp/Info.plist', '<key>NSAllowsArbitraryLoads</key>\n\t\t<false/>', '<key>NSAllowsArbitraryLoads</key>\n\t\t<true/>')
        self.assertEqual({'android': 0, 'ios': 1, 'ohos': 0}, {p: len(f) for p, f in self.found().items()})

    def test_size_growth_is_reported(self):
        self.write('a.apk', 'x' * 1_000_000)
        apk = os.path.join(self.root, 'a.apk')
        self.assertIn('⚠', summary.row('App', apk, '| App | 0.90 |'))
        self.assertNotIn('⚠', summary.row('App', apk, '| App | 0.98 |'))
        self.assertIn('没有基线', summary.row('App', apk, ''))
        with self.assertRaises(SystemExit):
            summary.row('App', os.path.join(self.root, 'none.apk'), '')


if __name__ == '__main__':
    unittest.main()
