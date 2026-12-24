"""评测：对比各模型、列出错例、给出阈值表。"""
from __future__ import annotations

import argparse
import time

import torch

from .corpus import intents, load_samples, slot_labels
from .metrics import decode, report, summary
from .models import Rbt3, TinyIntentNet
from .train import OUT, bert_vocab, predict


def load_tiny(name: str):
    saved = torch.load(OUT / name, weights_only=True)
    model = TinyIntentNet(len(saved["chars"]), len(intents()), len(slot_labels()))
    model.load_state_dict(saved["state"])
    return model.eval(), {c: i for i, c in enumerate(saved["chars"])}


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--data", default="test.txt")
    p.add_argument("--vocab", help="给了并且训练过教师，就一起评测教师")
    p.add_argument("--errors", action="store_true", help="列出错例，只应该用在 dev.txt 上")
    args = p.parse_args()
    samples, names = load_samples(args.data), intents()
    runs = [(n, *load_tiny(n), False) for n in ("tiny_plain.pt", "tiny.pt") if (OUT / n).exists()]
    if args.vocab and (OUT / "teacher.pt").exists():
        bvocab = bert_vocab(args.vocab)
        teacher = Rbt3(len(bvocab), len(names), len(slot_labels()))
        teacher.load_state_dict(torch.load(OUT / "teacher.pt", weights_only=True))
        runs.insert(0, ("teacher.pt", teacher.eval(), bvocab, True))
    for name, model, vocab, cls in runs:
        size = sum(x.numel() for x in model.parameters())
        one = samples[0]
        predict(model, [one], vocab, cls)
        t = time.perf_counter()
        for _ in range(20):
            predict(model, [one], vocab, cls)
        print(f"\n{name}：参数 {size / 1e6:.2f}M，单句 {(time.perf_counter() - t) / 20 * 1000:.1f}ms（本机 CPU）")
        probs, tags = predict(model, samples, vocab, cls)
        print("  ", report(samples, probs, tags))
        for th in (0.5, 0.6, 0.7, 0.8, 0.9):
            s = summary(samples, probs, tags, th)
            print(f"   阈值 {th}：直接执行时正确 {s['执行正确率']:.1%}，功能召回 {s['功能召回']:.1%}，误触发 {s['误触发']:.1%}")
        if args.errors:
            conf, idx = probs.max(-1)
            for i, s in enumerate(samples):
                got = decode(tags[i].tolist(), len(s.text), names[idx[i]])
                if names[idx[i]] != s.intent or (s.intent != "none" and sorted(got) != sorted(s.slots)):
                    print(f"   {s.intent} → {names[idx[i]]} {conf[i]:.2f} | {s.text} | {[(n, s.text[a:b]) for n, a, b in got]}")


if __name__ == "__main__":
    main()
