#!/usr/bin/env python3
"""协议检查自己的测试：故意写错，确认会被发现。运行 python3 tools/protocol/test_contract.py"""
import copy
import os
import sys
import unittest

sys.dont_write_bytecode = True
import contract

os.chdir(os.path.abspath(os.path.dirname(os.path.abspath(__file__)) + '/../..'))


def read(path):
    with open(path, encoding='utf-8') as h:
        return h.read()


class ContractTest(unittest.TestCase):
    def setUp(self):
        self.contracts = {c['module']: c for c in contract.load()}
        self.location = self.contracts['KRLocationModule']

    def host(self, name, *edits, module='KRLocationModule'):
        c = self.contracts[module]
        src = '\n'.join(read(f) for f in contract.host_files(c)[name])
        for old, new in edits:
            self.assertIn(old, src)
            src = src.replace(old, new)
        return contract.check_host(c, name, src)

    def test_repeated_generation_is_identical(self):
        first = contract.outputs(contract.load(), read(contract.DOC))
        self.assertEqual(first, contract.outputs(contract.load(), first[contract.DOC]))
        for path, body in first.items():
            self.assertEqual(read(path), body, path)

    def test_hosts_match_now(self):
        for name in self.contracts:
            for host in ('Android', 'iOS', '鸿蒙'):
                self.assertEqual([], self.host(host, module=name), f'{name} {host}')

    def test_missing_method(self):
        self.assertTrue(self.host('Android', ('"current"', '"locate"')))
        self.assertTrue(self.host('iOS', ('- (id)current:', '- (id)locate:')))
        self.assertTrue(self.host('鸿蒙', ("'current'", "'locate'")))

    def test_changed_type(self):
        self.assertTrue(self.host('Android', ('optLong("timeoutMs"', 'optString("timeoutMs"')))
        self.assertTrue(self.host('iOS', ('KRStr(p[@"accuracy"])', '[p[@"accuracy"] intValue]')))
        self.assertTrue(self.host('鸿蒙', ('timeoutMs?: number', 'timeoutMs?: string')))

    def test_arrays_objects_and_declared_differences(self):
        self.assertTrue(self.host('鸿蒙', ('dirs?: string[]', 'dirs?: string'), module='KRStorageModule'))
        self.assertTrue(self.host('Android', ('optJSONObject("context")', 'optString("context")'), module='KRTrackerModule'))
        push = next(m for m in self.contracts['KRPushModule']['methods'] if m['name'] == 'show')
        del next(p for p in push['params'] if p['name'] == 'progress')['unused']
        self.assertTrue(self.host('iOS', module='KRPushModule'), '没有登记的差异要报出来')

    def test_renamed_result_and_unknown_code(self):
        self.assertTrue(self.host('Android', ('"latitude" to', '"lat" to')))
        self.assertTrue(self.host('iOS', ('@"latitude":', '@"lat":')))
        self.assertTrue(self.host('鸿蒙', ("fail('disabled'", "fail('off'")))

    def test_unsupported_method_must_say_so(self):
        self.assertTrue(self.host('鸿蒙', ("fail('unsupported'", "fail('io'"), module='KRMediaModule'))
        self.assertTrue(self.host('鸿蒙', ("'exportItem'", "'export'"), module='KRMediaModule'))

    def test_events_nested_fields_and_swift(self):
        def broken(host, module, *edits):
            self.assertTrue(self.host(host, *edits, module=module), f'{module} {host} {edits}')
        broken('Android', 'KRHttpModule', ('"chunk"', '"part"'))
        broken('iOS', 'KRHttpModule', ('params["timeout"] as? NSNumber', 'params["timeout"] as? String'))
        broken('iOS', 'KRHttpModule', ('code = "tls"', 'code = "cert"'))
        broken('鸿蒙', 'KRHttpModule', ('appendFrom?: number', 'appendFrom?: string'))
        broken('iOS', 'KRCryptoModule', ('b64(p, "iv")', 'b64(p, "nonce")'))
        broken('Android', 'KRMediaModule', ('put("durationMs"', 'put("duration"'))
        broken('Android', 'KRSystemModule', ('optString("target")', 'optInt("target")'))
        broken('鸿蒙', 'KRSystemModule', ("event = 'progress'", "event = 'changed'"), ("event: 'progress'", "event: 'changed'"))
        broken('iOS', 'KRWidgetModule', ('var progressText = ""', 'var progressText = 0'))

    def test_breaking_change_needs_a_new_version(self):
        new = copy.deepcopy(self.location)
        params, result = new['methods'][0]['params'], new['methods'][0]['result']
        self.assertEqual([], contract.breaking(self.location, new))
        params.append({'name': 'extra', 'type': 'bool', 'optional': True})
        result.append({'name': 'heading', 'type': 'double', 'optional': True, 'default': 0})
        self.assertEqual([], contract.breaking(self.location, new), '加可选字段是兼容的')
        result[0]['type'] = 'string'
        del params[1]
        self.assertEqual(['current.timeoutMs', 'current.latitude'], contract.breaking(self.location, new))
        media = self.contracts['KRMediaModule']
        new_media = copy.deepcopy(media)
        del new_media['methods'][0]['result'][0]['fields'][0]
        self.assertEqual(['pickImages.images.path'], contract.breaking(media, new_media))
        new['version'] = 2
        self.assertEqual([], contract.breaking(self.location, new))


if __name__ == '__main__':
    unittest.main()
