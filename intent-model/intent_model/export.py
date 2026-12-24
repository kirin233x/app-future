"""把训练好的小模型导出成 App 用的 Kotlin 文件，并生成对齐测试数据。

权重按输出通道对称量化成 int8；布局见 App 端 IntentWeights 的说明。
"""
from __future__ import annotations

import argparse
import base64
from pathlib import Path

import torch

from .corpus import intent_slots, intents, load_samples, slot_labels
from .evaluate import load_tiny
from .metrics import decode, report
from .train import predict

ROOT = Path(__file__).resolve().parents[2]
TARGET = ROOT / "shared-domain/src/commonMain/kotlin/com/carai/app/domain/assistant/understand/IntentModelData.kt"
GOLDEN = ROOT / "shared-domain/src/commonTest/kotlin/com/carai/app/domain/assistant/IntentModelGolden.kt"
CHUNK = 30_000  # JVM 单个字符串常量上限 65535 字节


def quantize(weight: torch.Tensor) -> tuple[bytes, torch.Tensor]:
    """每行一个缩放系数；返回（字节，还原后的浮点权重）"""
    scale = weight.abs().amax(1).clamp_min(1e-8) / 127
    q = (weight / scale[:, None]).round().clamp(-127, 127)
    return scale.numpy().astype("<f4").tobytes() + q.to(torch.int8).numpy().tobytes(), q * scale[:, None]


@torch.no_grad()
def pack(model) -> bytes:
    """写出二进制，同时把模型权重换成量化后的值，便于评测量化损失"""
    out = b""

    def add(param: torch.Tensor):
        nonlocal out
        data, restored = quantize(param)
        out += data
        param.copy_(restored)

    def bias(param: torch.Tensor):
        nonlocal out
        out += param.numpy().astype("<f4").tobytes()

    add(model.embed.weight)
    add(model.proj.weight)
    bias(model.proj.bias)
    for conv in model.convs:
        for k in range(3):
            add(conv.weight[:, :, k])
        bias(conv.bias)
    for layer in (model.intent, model.slot):
        add(layer.weight)
        bias(layer.bias)
    return out


def quoted(items) -> str:
    return ", ".join(f'"{x}"' for x in items)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--model", default="tiny_plain.pt")
    args = p.parse_args()
    model, vocab = load_tiny(args.model)
    test = load_samples("test.txt")
    print("量化前", report(test, *predict(model, test, vocab, False), 0.8))
    blob = pack(model)
    print("量化后", report(test, *predict(model, test, vocab, False), 0.8))
    text = base64.b64encode(blob).decode()
    chunks = [text[i : i + CHUNK] for i in range(0, len(text), CHUNK)]
    slots = intent_slots()
    chars = "".join(vocab)[len("[PAD][UNK]") :]
    body = "\n".join(f'    private const val B{i} = "{c}"' for i, c in enumerate(chunks))
    TARGET.write_text(f"""package com.carai.app.domain.assistant.understand

/** 自动生成，不要手改：在 intent-model/ 目录运行 `python -m intent_model.export`。{len(blob) // 1024} KB */
internal object IntentModelData {{
    const val DIM = {model.embed.embedding_dim}
    const val HIDDEN = {model.proj.out_features}
    val intents = listOf({quoted(intents())})
    val slots = listOf({quoted(slot_labels())})
    /** 每个意图用得到的槽位，与 [intents] 一一对应，逗号分隔 */
    val intentSlots = listOf({quoted(",".join(slots[n]) for n in intents())})
    const val chars = "{chars}"
{body}
    val blob = listOf({", ".join(f"B{i}" for i in range(len(chunks)))})
}}
""", "utf-8")

    # 对齐数据：App 端算出来的结果必须和这里一致
    names, rows = intents(), []
    picked = load_samples("dev.txt")[::9]
    probs, tags = predict(model, picked, vocab, False)
    for i, s in enumerate(picked):
        c, k = probs[i].max(-1)
        intent = names[k]
        got = decode(tags[i].tolist(), len(s.text), intent)
        found = ", ".join(f'"{n}" to "{s.text[a:b]}"' for n, a, b in dict((g[0], g) for g in reversed(got)).values())
        rows.append(f'        Golden("{s.text}", {"null" if k == 0 else chr(34) + intent + chr(34)}, {c:.4f}f, mapOf({found})),')
    GOLDEN.parent.mkdir(parents=True, exist_ok=True)
    GOLDEN.write_text("""package com.carai.app.domain.assistant

/** 自动生成，不要手改：训练端对同一批句子的计算结果，用来保证 Kotlin 推理与训练端一致 */
internal class Golden(val text: String, val intent: String?, val confidence: Float, val slots: Map<String, String>)

internal object IntentModelGolden {
    val rows = listOf(
""" + "\n".join(rows) + "\n    )\n}\n", "utf-8")
    print(f"已写入 {TARGET.relative_to(ROOT)}（{len(blob) / 1024:.0f} KB）")


if __name__ == "__main__":
    main()
