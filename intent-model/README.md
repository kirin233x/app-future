# 助手的本地意图模型

听懂「车给我解开」「空调调到二十六度」这类话，输出 App 功能名和参数。在手机上运行，不联网。
独立的 Python 工程，不参与 App 编译；训练结果导出成一个 Kotlin 文件给 App 用。

## 现状

- 27 个意图（功能名）+ 1 个「都不是」，4 种参数：温度、页面、消息类型、正文。
- 手机上的模型：28 万参数，int8 约 290 KB，纯 Kotlin 推理，三端同一份代码，不需要推理框架。
- **语料是我们自己写的模板，没有真实用户数据。** 下面的分数只能用来比较模型，不代表上线后的准确率。

盲测集 122 句（`data/test.txt`，语料冻结后才写）：

（训练中，待补）

「误触发」是把不该执行的话当成了指令。**怎么看这些数字：**
- 大模型没有比小模型好：两个模型学的是同一批模板，更大的模型只会把模板记得更牢。提高准确率要靠真实语料，不是换更大的模型。
- 阈值 0.8 时约一半的说法不会直接执行，而是交给云端大模型，或反问「你是想…吗」。这是有意的：控车误执行比多问一句严重得多。

## 训练

需要 `bert-base-chinese` 的 `pytorch_model.bin` 和 `vocab.txt`（不入库，约 400 MB，从 Hugging Face 下载）。CPU 就能训练。

```bash
pip install -r requirements.txt
```
```bash
python -m intent_model.train --bert 路径/pytorch_model.bin --vocab 路径/vocab.txt --tiny-only
```
```bash
python -m intent_model.evaluate --data dev.txt --errors
```
```bash
python -m intent_model.export --model tiny_plain.pt
```
```bash
cd .. && ./gradlew :shared-domain:jvmTest
```

`--tiny-only` 只训练小模型，4 核 CPU 约 20 分钟。去掉它会先训练教师再蒸馏，约 1 小时，产物是 `tiny.pt`。
导出会覆盖 `IntentModelData.kt` 和测试用的 `IntentModelGolden.kt`，两个文件一起提交，不要手改。

## 加一个意图

1. `data/templates.txt` 加 `@ 功能名`（和 App 里 `AssistantFunction.name` 一致）和 5 条以上句式。`[a|b|]` 随机选一个，`{词表}` 引用 `lexicon.txt`，`<参数:词表>` 引用 `lexicon_slots.txt` 并自动标注。
2. `data/negatives.txt` 加容易混淆但**不该**执行的话：「怎么锁车」「不要开窗」。这一步决定误触发率，不能省。
3. `data/dev.txt` 加 5 句以上不照着模板写的说法。
4. 训练，用 `evaluate --data dev.txt --errors` 看错例，改语料再训练。**不要看 test.txt 的错例去改语料**，否则分数就失去意义。
5. 导出，跑 App 单测。

## 接真实数据

上线后最值得做的事：在用户同意、脱敏的前提下，收集「本地没把握」和「用户点了取消」的原话，人工标注后加进训练集，再另留一份做测试集。几千条真实语料的作用会远大于任何模型上的改动。

## 模型

| | 教师 `Rbt3` | 手机 `TinyIntentNet` |
|---|---|---|
| 结构 | bert-base-chinese 的前 3 层 + 意图头 + 参数头 | 字向量 48 → 96 → 3 层空洞卷积 → 意图头 + 参数头 |
| 初始化 | BERT 权重 | 字向量取自 BERT 字向量的主成分，其余随机 |
| 大小 | 约 145 MB | 约 290 KB |

- 结构与哈工大的 RBT3 相同，但不是官方 RBT3 权重：训练时的网络访问不到它的发布站点，用的是 bert-base-chinese 前 3 层。换成官方权重只需要改 `--bert`。
- 参数用 BIO 标注逐字识别。反馈和帖子内容是自由文本，取第一个到最后一个标注之间的整段。
- 量化是逐输出通道的对称 int8，量化前后预测一致。
- 单独加入的输入归一（全角、口语数字）在训练端和 App 端各有一份实现，由 `IntentModelTest` 逐句比对。

## 文件

| 文件 | 作用 |
|---|---|
| `intent_model/corpus.py` | 模板 → 句子和标注；读取测试集 |
| `intent_model/models.py` | 两个模型 |
| `intent_model/train.py` | 训练与蒸馏 |
| `intent_model/evaluate.py` `metrics.py` | 指标、阈值表、错例 |
| `intent_model/export.py` | 量化并导出 Kotlin |
| `out/` | 训练产物，不入库 |
