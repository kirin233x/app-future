"""评测指标：意图准确率、槽位完全匹配率、误触发率。"""
from __future__ import annotations

from .corpus import NONE, Sample, intent_slots, intents, slot_labels


def decode(tags: list[int], n: int, intent: str) -> list[tuple[str, int, int]]:
    """BIO → 区间，规则与 App 端 TinyIntentModel.slotsOf 一致：
    只保留这个意图用得到的槽位；content 是自由文本，取第一个到最后一个标注之间的整段。"""
    labels, wanted, out = slot_labels(), intent_slots()[intent], []
    for i, t in enumerate(tags[:n]):
        label = labels[t]
        if label == "O" or label[2:] not in wanted:
            continue
        kind, name = label.split("-")
        if name == "content" and out:
            out[0] = (name, out[0][1], i + 1)
            continue
        if out and out[-1][0] == name and out[-1][2] == i and kind == "I":
            out[-1] = (name, out[-1][1], i + 1)
        else:
            out.append((name, i, i + 1))
    return out


def summary(samples: list[Sample], probs, tags, threshold: float = 0.0) -> dict[str, float]:
    names = intents()
    conf, idx = probs.max(-1)
    pred = [names[i] if c >= threshold else NONE for i, c in zip(idx.tolist(), conf.tolist())]
    pos = [i for i, s in enumerate(samples) if s.intent != NONE]
    neg = [i for i, s in enumerate(samples) if s.intent == NONE]
    slotted = [i for i in pos if samples[i].slots]
    slot_ok = sum(sorted(decode(tags[i].tolist(), len(samples[i].text), samples[i].intent)) == sorted(samples[i].slots) for i in slotted)
    acted = [i for i in range(len(samples)) if pred[i] != NONE]
    return {
        "意图准确率": sum(p == s.intent for p, s in zip(pred, samples)) / len(samples),
        "功能召回": sum(pred[i] == samples[i].intent for i in pos) / len(pos),
        "误触发": sum(pred[i] != NONE for i in neg) / max(1, len(neg)),
        "执行正确率": sum(pred[i] == samples[i].intent for i in acted) / max(1, len(acted)),
        "槽位全对": slot_ok / max(1, len(slotted)),
    }


def report(samples, probs, tags, threshold: float = 0.0) -> str:
    return " ".join(f"{k} {v:.1%}" for k, v in summary(samples, probs, tags, threshold).items())
