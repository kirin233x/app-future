# AI 助手入口（Cursor / Cline / Aider / Codex 等工具读这个文件；Claude Code 读 CLAUDE.md）

CarAI：Kuikly（Kotlin Multiplatform）跨端 App，一份 Kotlin 代码跑在 Android / iOS / 鸿蒙。用中文回复。

**开始任何任务前，按顺序读完，不能跳过：**
1. [CLAUDE.md](CLAUDE.md) 第 0 节（铁律，必须遵守）和第 4 节（现成能力清单）
2. [docs/guide/ai-cookbook.md](docs/guide/ai-cookbook.md)：找到你这类任务的步骤，照着做；写代码前看「错误写法对照」

**每个任务固定这样做：**
1. 用两三句话复述目标，列出打算改的文件和参考的现有文件。超过 5 个文件、或要碰「敏感文件」（手册第 4 节）时，等用户确认再动手。
2. 新业务、新页面用 `python3 tools/new/new.py` 生成骨架，不要手写。
3. 改一点，跑一次 `python3 tools/check/rules.py`（约 1 秒）。
4. 完成后跑 `scripts/verify.sh`；改了界面再用 `scripts/preview.sh` 截图。命令失败就修到通过，不能说「应该没问题」。
5. 做完一个业务功能、动过底座或模块边界后，按 [架构检查](.claude/skills/architecture-check/SKILL.md) 查一遍，结论写进汇报。
6. 按手册第 6 节的格式汇报，没验证的要写明。

**最容易犯的错：**
- 凭印象写 API。这里是 `com.tencent.kuikly.compose.*`，不是官方 Compose，很多 API 没有或参数不同。先在仓库里搜现有用法。
- 自己写一个已经有的组件或工具。先查 [93 个组件](docs/modules/components.md)。
- 为了让检查通过去改检查脚本、删测试、加例外。检查报错说明代码有问题，改代码。
- 顺手重构无关代码。只改任务需要的。
- 同一个错误反复试。改两次还不行就停下来告诉用户。
