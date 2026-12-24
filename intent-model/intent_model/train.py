"""训练教师（RBT3 结构）→ 蒸馏出手机用的小模型。用法见 ../README.md"""
from __future__ import annotations

import argparse
import random
import time
from pathlib import Path

import torch
import torch.nn.functional as F

from .corpus import Generator, Sample, bio, intents, load_samples, normalize, slot_labels
from .metrics import report
from .models import Rbt3, TinyIntentNet

OUT = Path(__file__).resolve().parent.parent / "out"
PAD, UNK, CLS = "[PAD]", "[UNK]", "[CLS]"


def bert_vocab(path: str) -> dict[str, int]:
    return {w: i for i, w in enumerate(Path(path).read_text("utf-8").splitlines())}


def tiny_vocab(bert: dict[str, int]) -> list[str]:
    """小模型的字表：单个汉字、数字、字母。跳过繁体之外的生僻符号，控制体积"""
    chars = [w for w in bert if len(w) == 1 and ("\u4e00" <= w <= "\u9fff" or w.isascii() and (w.isalnum() or w == ".") or w == "，")]
    # 只留 GB2312 一级常用字和语料里出现过的字
    used = {c for s in Generator(0).generate(2000) for c in normalize(s.text)}

    def common(c: str) -> bool:
        if c in used or c.isascii():
            return True
        try:
            return c.encode("gb2312")[0] < 0xD8
        except UnicodeEncodeError:
            return False

    return [PAD, UNK] + sorted(c for c in chars if common(c))


def encode(samples: list[Sample], vocab: dict[str, int], cls: bool):
    n = max(len(s.text) for s in samples)
    head = [vocab[CLS]] if cls else []
    ids = torch.zeros(len(samples), n + len(head), dtype=torch.long)
    for i, s in enumerate(samples):
        row = head + [vocab.get(c, vocab[UNK]) for c in normalize(s.text)]
        ids[i, : len(row)] = torch.tensor(row)
    mask = torch.arange(ids.shape[1])[None] < torch.tensor([len(s.text) + len(head) for s in samples])[:, None]
    return ids, mask


def targets(samples: list[Sample]):
    names, labels = intents(), slot_labels()
    n = max(len(s.text) for s in samples)
    y = torch.tensor([names.index(s.intent) for s in samples])
    tags = torch.full((len(samples), n), -100)
    for i, s in enumerate(samples):
        tags[i, : len(s.text)] = torch.tensor(bio(s, labels))
    return y, tags


def batches(data: list[Sample], size: int, seed: int):
    """按长度分桶，减少补位"""
    r = random.Random(seed)
    data = sorted(data, key=lambda s: len(s.text) + r.random() * 4)
    groups = [data[i : i + size] for i in range(0, len(data), size)]
    r.shuffle(groups)
    return groups


def loss_of(intent, slot, y, tags):
    return F.cross_entropy(intent, y, label_smoothing=0.05) + F.cross_entropy(slot.transpose(1, 2), tags, ignore_index=-100)


@torch.no_grad()
def predict(model, samples, vocab, cls):
    model.eval()
    ids, mask = encode(samples, vocab, cls)
    a, b = model(ids, mask)
    return a.softmax(-1), b.argmax(-1)


def fit(model, step, data_of_epoch, epochs: int, batch: int, lr, name: str, evaluate):
    opt = torch.optim.AdamW(lr if isinstance(lr, list) else [{"params": model.parameters(), "lr": lr}], weight_decay=0.01)
    first = data_of_epoch(0)
    total = epochs * (len(first) // batch + 1)
    sched = torch.optim.lr_scheduler.LambdaLR(opt, lambda i: min((i + 1) / (0.1 * total), max(0.0, (total - i) / (0.9 * total)) + 0.02))
    for e in range(epochs):
        model.train()
        t, seen, acc = time.time(), 0, 0.0
        for g in batches(first if e == 0 else data_of_epoch(e), batch, e):
            loss = step(g)
            opt.zero_grad()
            loss.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            opt.step()
            sched.step()
            seen += 1
            acc += loss.item()
        print(f"{name} 第 {e + 1}/{epochs} 轮 loss={acc / seen:.3f} 用时 {time.time() - t:.0f}s | {evaluate()}", flush=True)


def train_teacher(args, vocab):
    model = Rbt3(len(vocab), len(intents()), len(slot_labels()))
    model.load_bert(args.bert)
    dev = load_samples("dev.txt")

    def step(g):
        ids, mask = encode(g, vocab, True)
        return loss_of(*model(ids, mask), *targets(g))

    heads = [p for n, p in model.named_parameters() if n.startswith(("intent", "slot"))]
    body = [p for n, p in model.named_parameters() if not n.startswith(("intent", "slot"))]
    fit(model, step, lambda e: Generator(100 + e).generate(args.teacher_size), args.teacher_epochs, 64,
        [{"params": body, "lr": 4e-5}, {"params": heads, "lr": 1e-3}], "教师", lambda: report(dev, *predict(model, dev, vocab, True)))
    torch.save(model.state_dict(), OUT / "teacher.pt")
    return model


def train_tiny(args, teacher, bvocab, distill: bool):
    chars = tiny_vocab(bvocab)
    vocab = {c: i for i, c in enumerate(chars)}
    model = TinyIntentNet(len(chars), len(intents()), len(slot_labels()))
    # 字向量：BERT 字向量的主成分
    with torch.no_grad():
        src = teacher.word.weight[torch.tensor([bvocab[c] for c in chars])]
        src = src - src.mean(0)
        _, _, v = torch.linalg.svd(src[2:], full_matrices=False)
        e = src @ v[: model.embed.embedding_dim].T
        model.embed.weight.copy_(e / e[2:].std())
        model.embed.weight[0] = 0
        model.embed.weight[1] = 0
    dev = load_samples("dev.txt")
    teacher.eval()

    def step(g):
        # 随机把一部分字换成未知字，训练对生僻字的容忍度
        ids, mask = encode(g, vocab, False)
        ids = torch.where((torch.rand(ids.shape) < 0.03) & mask, torch.tensor(1), ids)
        intent, slot = model(ids, mask)
        y, tags = targets(g)
        hard = loss_of(intent, slot, y, tags)
        if not distill:
            return hard
        with torch.no_grad():
            ti, ts = teacher(*encode(g, bvocab, True))
        t = 2.0
        soft = F.kl_div((intent / t).log_softmax(-1), (ti / t).softmax(-1), reduction="batchmean") * t * t
        m = mask.unsqueeze(-1).float()
        soft_slot = (F.kl_div(slot.log_softmax(-1), ts.softmax(-1), reduction="none") * m).sum() / m.sum()
        return 0.3 * hard + 0.7 * (soft + soft_slot)

    fit(model, step, lambda e: Generator(500 + e).generate(args.tiny_size), args.tiny_epochs, 64, 2e-3,
        "小模型（蒸馏）" if distill else "小模型（不蒸馏）", lambda: report(dev, *predict(model, dev, vocab, False)))
    torch.save({"state": model.state_dict(), "chars": chars}, OUT / ("tiny.pt" if distill else "tiny_plain.pt"))
    return model


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--bert", required=True, help="bert-base-chinese 的 pytorch_model.bin")
    p.add_argument("--vocab", required=True, help="对应的 vocab.txt")
    p.add_argument("--teacher-size", type=int, default=400, help="教师每轮每个意图的样本数")
    p.add_argument("--teacher-epochs", type=int, default=4)
    p.add_argument("--tiny-size", type=int, default=800)
    p.add_argument("--tiny-epochs", type=int, default=30)
    p.add_argument("--tiny-only", action="store_true", help="只训练不蒸馏的小模型（几分钟）")
    p.add_argument("--reuse-teacher", action="store_true")
    p.add_argument("--compare-plain", action="store_true", help="另外训练一个不蒸馏的小模型作对照")
    args = p.parse_args()
    torch.manual_seed(7)
    OUT.mkdir(exist_ok=True)
    bvocab = bert_vocab(args.vocab)
    if args.tiny_only:
        # 只借用 BERT 的字向量做初始化
        teacher = Rbt3(len(bvocab), len(intents()), len(slot_labels()))
        teacher.load_bert(args.bert)
        train_tiny(args, teacher, bvocab, distill=False)
        return
    if args.reuse_teacher:
        teacher = Rbt3(len(bvocab), len(intents()), len(slot_labels()))
        teacher.load_state_dict(torch.load(OUT / "teacher.pt", weights_only=True))
    else:
        teacher = train_teacher(args, bvocab)
    if args.compare_plain:
        train_tiny(args, teacher, bvocab, distill=False)
    train_tiny(args, teacher, bvocab, distill=True)


if __name__ == "__main__":
    main()
