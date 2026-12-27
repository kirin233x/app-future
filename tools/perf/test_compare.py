#!/usr/bin/env python3
"""性能对比自己的测试：给一份故意变差的数据，确认会提醒。运行 python3 tools/perf/test_compare.py"""
import sys
import unittest

sys.dont_write_bytecode = True
import compare

BASE = compare.load((compare.ROOT / 'baseline.md').read_text(encoding='utf-8'))


class CompareTest(unittest.TestCase):
    def alerts(self, **change):
        """按关键字把指标乘上倍数，返回被提醒的指标"""
        new = {n: v * next((m for word, m in change.items() if word in n), 1) for n, v in BASE.items()}
        return [r[0] for r in compare.compare(BASE, new) if r[-1]]

    def test_reads_the_report(self):
        self.assertEqual(4463, BASE['社区滚动：原生指令总数'])
        self.assertEqual(14.0, BASE['Android release'])
        self.assertEqual(12, len(BASE))

    def test_same_or_better_is_quiet(self):
        self.assertEqual([], self.alerts())
        self.assertEqual([], self.alerts(指令=0.5, 内存=0.5, ms=0.5))

    def test_noise_is_quiet(self):
        self.assertEqual([], self.alerts(指令=1.05, 首帧=1.2, 内存=1.1, Android=1.03))

    def test_regressions_are_reported(self):
        self.assertEqual(3, len(self.alerts(指令=1.2)))
        self.assertEqual(3, len(self.alerts(首帧=1.5)))
        self.assertEqual(2, len(self.alerts(内存=1.3)))
        self.assertEqual(2, len(self.alerts(Android=1.2)))

    def test_missing_metrics_are_named(self):
        self.assertIn('没有比较：新的', compare.report('a', 'b', {}, {'新的': 1.0}))


if __name__ == '__main__':
    unittest.main()
