"""两个模型：RBT3 结构的教师（3 层 BERT）和给手机用的小模型（字向量 + 膨胀卷积）。

两者都是「意图分类 + 槽位逐字标注」的联合模型。
"""
from __future__ import annotations

import math

import torch
import torch.nn.functional as F
from torch import nn


class Rbt3(nn.Module):
    """与哈工大 RBT3 相同的结构：12 层 BERT 取前 3 层再微调。权重来自 bert-base-chinese。"""

    def __init__(self, vocab: int, intents: int, slots: int, layers: int = 3, hidden: int = 768, heads: int = 12):
        super().__init__()
        self.heads = heads
        self.word = nn.Embedding(vocab, hidden)
        self.pos = nn.Embedding(512, hidden)
        self.segment = nn.Embedding(2, hidden)
        self.norm = nn.LayerNorm(hidden, eps=1e-12)
        self.layers = nn.ModuleList(
            nn.ModuleDict({
                "q": nn.Linear(hidden, hidden), "k": nn.Linear(hidden, hidden), "v": nn.Linear(hidden, hidden),
                "o": nn.Linear(hidden, hidden), "n1": nn.LayerNorm(hidden, eps=1e-12),
                "up": nn.Linear(hidden, hidden * 4), "down": nn.Linear(hidden * 4, hidden), "n2": nn.LayerNorm(hidden, eps=1e-12),
            })
            for _ in range(layers)
        )
        self.drop = nn.Dropout(0.1)
        self.intent = nn.Linear(hidden, intents)
        self.slot = nn.Linear(hidden, slots)

    def load_bert(self, path: str):
        w = torch.load(path, map_location="cpu", weights_only=True)
        w = {k.replace("gamma", "weight").replace("beta", "bias"): v for k, v in w.items()}
        e = "bert.embeddings."
        state = {
            "word.weight": w[e + "word_embeddings.weight"], "pos.weight": w[e + "position_embeddings.weight"],
            "segment.weight": w[e + "token_type_embeddings.weight"], "norm.weight": w[e + "LayerNorm.weight"], "norm.bias": w[e + "LayerNorm.bias"],
        }
        names = {
            "q": "attention.self.query", "k": "attention.self.key", "v": "attention.self.value", "o": "attention.output.dense",
            "n1": "attention.output.LayerNorm", "up": "intermediate.dense", "down": "output.dense", "n2": "output.LayerNorm",
        }
        for i in range(len(self.layers)):
            for ours, theirs in names.items():
                for p in ("weight", "bias"):
                    state[f"layers.{i}.{ours}.{p}"] = w[f"bert.encoder.layer.{i}.{theirs}.{p}"]
        missing, unexpected = self.load_state_dict(state, strict=False)
        assert not unexpected and all(k.startswith(("intent", "slot")) for k in missing), missing

    def forward(self, ids, mask):
        """ids 含开头的 [CLS]；返回 (意图 logits, 每个字的槽位 logits)"""
        b, n = ids.shape
        x = self.drop(self.norm(self.word(ids) + self.pos(torch.arange(n)) + self.segment.weight[0]))
        bias = (~mask)[:, None, None, :] * -1e4
        for m in self.layers:
            q, k, v = (m[c](x).view(b, n, self.heads, -1).transpose(1, 2) for c in "qkv")
            att = F.scaled_dot_product_attention(q, k, v, attn_mask=bias.expand(b, 1, n, n).to(q.dtype))
            x = m["n1"](x + self.drop(m["o"](att.transpose(1, 2).reshape(b, n, -1))))
            x = m["n2"](x + self.drop(m["down"](F.gelu(m["up"](x)))))
        return self.intent(self.drop(x[:, 0])), self.slot(x[:, 1:])


class TinyIntentNet(nn.Module):
    """手机端模型。只用嵌入、一维卷积、ReLU 和线性层，便于用纯 Kotlin 推理。

    字向量由 BERT 字向量降维得到：训练语料没出现过的字也有合理的初始表示。
    """

    DILATIONS = (1, 2, 4)

    def __init__(self, vocab: int, intents: int, slots: int, embed: int = 48, hidden: int = 96):
        super().__init__()
        self.embed = nn.Embedding(vocab, embed, padding_idx=0)
        self.proj = nn.Linear(embed, hidden)
        self.convs = nn.ModuleList(nn.Conv1d(hidden, hidden, 3, padding=d, dilation=d) for d in self.DILATIONS)
        self.intent = nn.Linear(hidden * 2, intents)
        self.slot = nn.Linear(hidden * 2, slots)
        self.drop = nn.Dropout(0.15)

    def forward(self, ids, mask):
        m = mask.unsqueeze(-1).float()
        x = torch.relu(self.proj(self.drop(self.embed(ids)))) * m
        for conv in self.convs:
            # 每层先清掉补位，保证批量训练和单句推理结果一致
            x = (x + torch.relu(conv(x.transpose(1, 2)).transpose(1, 2))) * m
        top = x.masked_fill(~mask.unsqueeze(-1), -math.inf).amax(1)
        mean = x.sum(1) / m.sum(1)
        pooled = torch.cat([top, mean], -1)
        # 槽位同时看这个字的上下文和整句的意思
        seq = torch.cat([x, top.unsqueeze(1).expand_as(x)], -1)
        return self.intent(self.drop(pooled)), self.slot(self.drop(seq))
