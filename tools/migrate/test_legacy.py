#!/usr/bin/env python3
"""legacy.py 自己的测试：造三个很小的老工程，确认该扫到的扫到、该拦的拦住。不到 1 秒。"""
import json
import os
import sys
import tempfile
import unittest

for stream in (sys.stdout, sys.stderr):
    stream.reconfigure(encoding='utf-8')  # Windows 控制台默认不是 UTF-8
sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import legacy

FILES = {
    'android/app/src/main/java/OrderApi.java': '''
interface OrderApi {
  @GET("order/list") Call<Orders> list(@Query("page") int page);
  @FormUrlEncoded
  @POST("/order/{id}/cancel") Call<Void> cancel(@Path("id") String id);
  // @GET("order/old") Call<Void> old();
}''',
    'android/app/src/main/java/OrderActivity.kt': '''
import android.app.Activity
class OrderActivity : Activity() {
  val mime = "application/json"; val day = "yyyy/MM/dd"
  val last = prefs.getString("last_order", null)
  val name = json.getString("nickname")
  fun open() { track("order_open") }
}''',
    'android/app/src/main/AndroidManifest.xml': '<uses-permission android:name="android.permission.CAMERA"/><data android:scheme="oldapp"/>',
    'android/app/build/Generated.java': 'class GeneratedActivity { String u = "/generated/api"; }',
    'ios/Order/OrderViewController.m': '''
@interface OrderViewController : BaseViewController
@end
[self.client POST:@"/order/create?token=abc" parameters:p];
[[NSUserDefaults standardUserDefaults] setObject:x forKey:@"orderDraft"];''',
    'ios/Order/OrderAPI.swift': 'class OrderListViewController: UIViewController {}\ncase .detail: return "order/detail"\n',
    'ohos/entry/OrderPage.ets': "import x from '@ohos/y'\n@Entry\nstruct OrderPage {}\nhttp.get('/order/refund')\n",
}


class LegacyTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.top = tmp.name
        self.root = os.path.join(tmp.name, 'new')
        for path, text in FILES.items():
            self.write(path, text)
        with open(os.path.join(HERE, '../..', legacy.TEMPLATE), encoding='utf-8') as h:
            self.template = h.read()
        self.write('new/' + legacy.TEMPLATE, self.template)
        self.where = {p: os.path.join(self.top, p) for p in legacy.PLATFORMS}

    def write(self, path, text):
        full = os.path.join(self.top, path)
        os.makedirs(os.path.dirname(full), exist_ok=True)
        with open(full, 'w', encoding='utf-8') as h:
            h.write(text)
        return full

    def found(self, platform, kind, under=''):
        return set(legacy.scan(self.where[platform], platform, under)[0][kind])

    def test_android(self):
        # 注释掉的、编译产物里的、MIME 和日期格式都不算接口；JSON 取值不算存储
        self.assertEqual({'GET order/list', 'POST /order/{id}/cancel'}, self.found('android', '接口'))
        self.assertEqual({'OrderActivity'}, self.found('android', '页面'))
        self.assertEqual({'last_order'}, self.found('android', '本地存储'))
        self.assertEqual({'oldapp'}, self.found('android', '外部链接'))
        self.assertEqual({'android.permission.CAMERA'}, self.found('android', '权限'))
        self.assertEqual({'order_open'}, self.found('android', '埋点'))

    def test_ios_and_ohos(self):
        # 地址里的参数不输出，可能有令牌
        self.assertEqual({'/order/create', 'order/detail'}, self.found('ios', '接口'))
        self.assertEqual({'OrderViewController', 'OrderListViewController'}, self.found('ios', '页面'))
        self.assertEqual({'orderDraft'}, self.found('ios', '本地存储'))
        self.assertEqual({'/order/refund'}, self.found('ohos', '接口'))
        self.assertEqual({'OrderPage'}, self.found('ohos', '页面'))

    def test_report_has_location(self):
        text = legacy.report('ios', *legacy.scan(self.where['ios'], 'ios', 'Order'), 'Order')
        self.assertIn('| `/order/create` | `ios:Order/OrderViewController.m:4` |', text)

    def spec(self, interfaces, decision='- [x] 用新样式'):
        body = ''.join(f'## {name}\n\n{interfaces if name == "接口" else decision if name == "需要你决定" else "没有"}\n\n' for name in legacy.sections(self.template))
        return self.write('new/specs/migration/order.md', '# 订单：迁移规格\n\n' + body)

    def check(self, spec, ready=False):
        return legacy.check(self.root, spec, self.where, ready)[0]

    def test_complete_spec_passes(self):
        api = 'android:app/src/main/java/OrderApi.java'
        self.assertEqual([], self.check(self.spec(f'order/list `{api}:3`，不迁 /order/{{id}}/cancel `{api}:5`'), ready=True))

    def test_missing_endpoint_and_storage(self):
        problems = '\n'.join(self.check(self.spec('order/list `android:app/src/main/java/OrderApi.java:3` `android:app/src/main/java/OrderActivity.kt:5`')))
        self.assertIn('漏了接口 `POST /order/{id}/cancel`', problems)
        self.assertIn('漏了本地存储 `last_order`', problems)

    def test_wrong_reference(self):
        problems = '\n'.join(self.check(self.spec('`ohos:entry/OrderPage.ets:99` /order/refund `ios:Nothing.m:1`')))
        self.assertIn('行号不对', problems)
        self.assertIn('出处不存在：ios:Nothing.m', problems)
        self.assertIn('没有一条出处', '\n'.join(self.check(self.spec('有几个接口'))))

    def test_template_and_secret(self):
        problems = '\n'.join(self.check(self.write('new/specs/migration/a.md', self.template)))
        self.assertIn('还是模板原文', problems)
        self.assertIn('疑似密钥', '\n'.join(self.check(self.spec('appKey: "a1b2c3d4e5f6a7b8c9d0"'))))

    def test_ready_needs_decisions(self):
        spec = self.spec('/order/refund `ohos:entry/OrderPage.ets:4`', '- [ ] 退款按哪一端')
        self.assertEqual([], self.check(spec))
        self.assertEqual(['还没定：退款按哪一端'], self.check(spec, ready=True))

    def test_setup_keeps_user_settings(self):
        path = self.write('new/.claude/settings.local.json', '{"model": "x", "permissions": {"deny": ["Bash(rm *)"]}}')
        for _ in range(2):  # 重复执行不会加两遍
            legacy.setup(self.root, ['ios=' + self.where['ios']])
        with open(path, encoding='utf-8') as h:
            s = json.load(h)
        self.assertEqual('x', s['model'])
        self.assertEqual([self.where['ios']], s['permissions']['additionalDirectories'])
        self.assertEqual(1, s['permissions']['deny'].count(f'Edit(/{self.where["ios"]}/**)') if os.sep == '/' else 1)
        self.assertIn('Bash(rm *)', s['permissions']['deny'])
        self.assertEqual(self.where['ios'], legacy.sources(self.root)['ios'])

    def test_setup_rejects_inside_project(self):
        with self.assertRaises(SystemExit):
            legacy.setup(self.root, ['ios=' + os.path.join(self.root, 'specs')])
        with self.assertRaises(SystemExit):
            legacy.setup(self.root, ['ios=' + self.top + '/nothing'])

    def test_windows_permission_path(self):
        self.assertEqual('//c/old/app', legacy.permission_path('C:\\old\\app'))
        self.assertEqual('//Users/a/old', legacy.permission_path('/Users/a/old'))


if __name__ == '__main__':
    unittest.main(verbosity=0)
