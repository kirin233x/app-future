"""语料：解析模板语法、按意图均衡生成训练样本、读取手写测试集。"""
from __future__ import annotations

import random
import re
from dataclasses import dataclass, field
from pathlib import Path

DATA = Path(__file__).resolve().parent.parent / "data"
MAX_LEN = 48
NONE = "none"
PUNCT = set("，。！？、；：,.!?;:~…“”\"'‘’（）()【】[]《》<>-—/\\|@#￥$%&*+=^`_")


def normalize(text: str) -> str:
    """与 App 端 IntentTokenizer.normalize 完全一致：逐字映射、长度不变，槽位下标因此可以直接切原文。"""
    out = []
    for i, c in enumerate(text):
        if c == "." and 0 < i < len(text) - 1 and text[i - 1].isdigit() and text[i + 1].isdigit():
            out.append(".")
        elif c.isspace() or c in PUNCT:
            out.append("，")
        elif "A" <= c <= "Z":
            out.append(chr(ord(c) + 32))
        elif "０" <= c <= "９":
            out.append(chr(ord(c) - 0xFEE0))
        else:
            out.append(c)
    return "".join(out)


def _template_lines() -> list[str]:
    return [x for name in ("templates.txt", "templates_more.txt") for x in (DATA / name).read_text("utf-8").splitlines()]


@dataclass
class Sample:
    intent: str
    text: str
    # (槽位名, 起, 止)，左闭右开
    slots: list[tuple[str, int, int]] = field(default_factory=list)


def _lexicon(name: str) -> dict[str, list[str]]:
    lex: dict[str, list[str]] = {}
    for line in (DATA / name).read_text("utf-8").splitlines():
        if line and not line.startswith("#"):
            key, _, value = line.partition("=")
            lex[key.strip()] = value.split("|")
    return lex


WORDS = _lexicon("lexicon.txt")
SLOT_WORDS = _lexicon("lexicon_slots.txt")
_TOKEN = re.compile(r"[\[(](?P<alt>[^\])]*)[\])]|\{(?P<word>\w+)\}|<(?P<slot>\w+)(?P<kind>[:=])(?P<value>[^>]+)>|(?P<char>.)")


def _expand_words(text: str) -> list[str]:
    """[] 里的选项也可以引用 {词表}"""
    m = re.search(r"\{(\w+)\}", text)
    return [text.replace(m[0], w) for w in WORDS[m[1]]] if m else [text]


def _parse(line: str):
    """[(类型, 值, 可选)]"""
    out, pos = [], 0
    while pos < len(line):
        m = _TOKEN.match(line, pos)
        assert m, line
        pos = m.end()
        optional = pos < len(line) and line[pos] == "?"
        pos += optional
        if m["alt"] is not None:
            out.append(("alt", [w for x in m["alt"].split("|") for w in _expand_words(x)], optional))
        elif m["word"]:
            out.append(("alt", WORDS[m["word"]], optional))
        elif m["slot"]:
            words = [m["value"]] if m["kind"] == "=" else (SLOT_WORDS.get(m["value"]) or WORDS[m["value"]])
            out.append(("slot", (m["slot"], words), optional))
        else:
            out.append(("alt", [m["char"]], optional))
    return out


class Generator:
    def __init__(self, seed: int):
        self.rng = random.Random(seed)
        self.templates: dict[str, list] = {}
        intent = None
        for line in _template_lines():
            if line.startswith("@ "):
                intent = line[2:].strip()
                self.templates.setdefault(intent, [])
            elif line and not line.startswith("#"):
                self.templates[intent].append(_parse(line))
        self.templates[NONE] = [_parse(x) for x in (DATA / "negatives.txt").read_text("utf-8").splitlines() if x and not x.startswith("#")]
        self.extra_none = [x for x in (DATA / "none_extra.txt").read_text("utf-8").splitlines() if x]
        self.word_pool = [[w for w in v if w] for k, v in {**WORDS, **SLOT_WORDS}.items() if k not in ("polite", "tail")]
        # 自由文本槽位再混入闲聊句子，避免模型只认得词表里那几十句
        self.chatter = [s.text for s in (self._expand(NONE, t) for t in self.templates[NONE] for _ in range(6))]

    def _expand(self, intent: str, template) -> Sample:
        r, text, slots = self.rng, "", []
        for kind, value, optional in template:
            if optional and r.random() < 0.5:
                continue
            if kind == "alt":
                text += r.choice(value)
            else:
                name, words = value
                word = self._content(words) if name == "content" else r.choice(words)
                slots.append((name, len(text), len(text) + len(word)))
                text += word
        return Sample(intent, text, slots)

    def _content(self, words: list[str]) -> str:
        r = self.rng
        x = r.random()
        if x < 0.4:
            return r.choice(words)
        if x < 0.55:
            # 随机词拼的句子：逼模型靠上下文判断边界，而不是背内容
            return "".join(r.choice(r.choice(self.word_pool)) for _ in range(r.randint(2, 5)))[:24] or r.choice(words)
        if x < 0.75:
            return r.choice(words) + r.choice(["，", "，而且", "，", "还"]) + r.choice(words)
        if x < 0.9:
            return r.choice(self.chatter).strip("，。！")
        s = r.choice(words)
        return s[: r.randint(max(2, len(s) // 2), len(s))]

    def _noise(self, s: Sample) -> Sample:
        """模拟打字和语音识别的噪声：同音错字、去标点、掉字。只动槽位以外的字。"""
        r = self.rng
        chars = list(s.text)
        keep = [True] * len(chars)
        inside = {i for _, a, b in s.slots for i in range(a, b)}
        for i, c in enumerate(chars):
            if i in inside:
                continue
            if c in PUNCT and r.random() < 0.4:
                keep[i] = False
            elif c in HOMOPHONES and r.random() < 0.03:
                chars[i] = r.choice(HOMOPHONES[c])
            elif len(chars) > 6 and r.random() < 0.01:
                keep[i] = False
        new_index, n = [], 0
        for k in keep:
            new_index.append(n)
            n += k
        new_index.append(n)
        return Sample(s.intent, "".join(c for c, k in zip(chars, keep) if k), [(n_, new_index[a], new_index[b]) for n_, a, b in s.slots])

    def _junk(self) -> Sample:
        s = self.rng.choice(self.chatter)
        return Sample(NONE, "".join(self.rng.sample(s, len(s))))

    def generate(self, per_intent: int) -> list[Sample]:
        out: list[Sample] = []
        for intent, templates in self.templates.items():
            count = per_intent * 5 if intent == NONE else per_intent
            for i in range(count):
                out.append(self._noise(self._expand(intent, templates[i % len(templates)])))
        out += [Sample(NONE, x) for x in self.extra_none for _ in range(6)]
        out += [self._junk() for _ in range(per_intent // 4)]
        # 测试集里的原句不能出现在训练集里，否则分数虚高
        held_out = {normalize(s.text).strip("，") for name in ("dev.txt", "test.txt") for s in load_samples(name)}
        out = [s for s in out if 0 < len(s.text) <= MAX_LEN and normalize(s.text).strip("，") not in held_out]
        self.rng.shuffle(out)
        return out


# 语音识别常见的同音 / 近音错字
HOMOPHONES = {
    "锁": "所索", "解": "姐接", "调": "条跳", "窗": "床创", "箱": "想像", "备": "被背", "充": "冲", "电": "店点", "驾": "架家",
    "保": "报宝", "养": "样", "预": "与玉", "约": "月", "帖": "贴铁", "馈": "愧", "扰": "绕", "尾": "委", "门": "们", "扫": "嫂",
    "关": "官", "桩": "装", "站": "占战", "屏": "平", "蔽": "闭", "客": "刻", "服": "福", "找": "照", "控": "空", "空": "控",
}


def intents() -> list[str]:
    return [NONE] + list(dict.fromkeys(x[2:].strip() for x in _template_lines() if x.startswith("@ ")))


def slot_labels() -> list[str]:
    lines = [x for x in _template_lines() if not x.startswith("#")]
    names = sorted(set(re.findall(r"<(\w+)[:=]", "\n".join(lines))))
    return ["O"] + [f"{p}-{n}" for n in names for p in "BI"]


def intent_slots() -> dict[str, list[str]]:
    """每个意图会出现哪些槽位"""
    out: dict[str, list[str]] = {n: [] for n in intents()}
    current = NONE
    for line in _template_lines():
        if line.startswith("@ "):
            current = line[2:].strip()
        for name in re.findall(r"<(\w+)[:=]", "" if line.startswith("#") else line):
            if name not in out[current]:
                out[current].append(name)
    return out


def load_samples(name: str) -> list[Sample]:
    out = []
    for line in (DATA / name).read_text("utf-8").splitlines():
        if not line or line.startswith("#"):
            continue
        intent, _, marked = line.partition(" ")
        text, slots, pos = "", [], 0
        for m in re.finditer(r"<(\w+)=([^>]+)>", marked):
            text += marked[pos : m.start()]
            slots.append((m[1], len(text), len(text) + len(m[2])))
            text += m[2]
            pos = m.end()
        out.append(Sample(intent, text + marked[pos:], slots))
    return out


def bio(s: Sample, labels: list[str]) -> list[int]:
    tags = [0] * len(s.text)
    for name, a, b in s.slots:
        for i in range(a, b):
            tags[i] = labels.index(("B-" if i == a else "I-") + name)
    return tags
