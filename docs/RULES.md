# 架构红线：哪些不能改坏，谁来拦

[AGENTS.md](../AGENTS.md) 第 0 节管「怎么做事」，这里管「架构上什么不能破坏」。每条都写明由谁拦：能自动检查的靠脚本，检查不了的靠人看。

检查有三道：改完文件立刻查（Claude Code 自动）、提交时查（`scripts/setup.sh` 打开）、推送后 GitHub 再查。前两道被绕过，第三道仍然会报错。

## 1. 锁住的底座

下面的文件改一个字，检查就不通过，直到负责人确认。范围以 `tools/check/lock.py` 的 `AREAS` 为准，每个文件的指纹记在 `tools/check/base.lock`。

| 锁住的 | 为什么 |
|---|---|
| `AGENTS.md`、本文件、`tools/check/`、`tools/hooks/`、`tools/protocol/`、`tools/release/`、`scripts/verify.sh`、`scripts/baseline.sh`、`.claude/settings.json`、`.github/` | 规则和检查。改了它们，别的都拦不住 |
| 所有 `*.gradle.kts`、`gradle/`、`Podfile`、`oh-package.json5` | 依赖和三端版本 |
| `shared-core` 的代码、测试和协议文件（文案 `shared-core/i18n/` 除外） | 网络、存储、路由、桥接，每个业务都在用 |
| domain 的 `session/` `auth/` `router/` `verify/` | 登录、令牌、前置条件、高风险操作确认 |
| domain 的 `assistant/` | 助手引擎。业务只写自己模块里的 `XxxSkill` |
| uikit 的 `bridge/` `page/` `router/` `theme/`，ui 的 `base/` `runtime/`，`shared-umbrella/` | 页面基类、运行时、打包入口 |
| `androidApp/src/test/baselines/` | 基线截图，只能由人看过图再更新 |

**AI 碰到锁怎么办**：先撤掉改动，回到[能力速查](CAPABILITIES.md)找现成用法，业务需求几乎都不用改底座。确实要改就停下，说明改什么、为什么、影响谁。不能自己执行确认命令，不能手改 `base.lock`。

**负责人怎么确认**：看过 `git diff`，在自己的终端里执行，输入「同意」，把 `base.lock` 和改动一起提交。
```bash
python3 tools/check/lock.py accept "原因"
```
不带参数只列出变了哪些。命令要求真人在终端输入；云端会话没有终端，由助手在用户同意后代为执行，记录里会写明「云端会话」。

锁防的是无意中改坏和「顺手改一下底座」，不防存心绕过的人。所以审查时先看 `base.lock` 有没有变。

## 2. 业务只会动这些地方

加一个业务，正常情况下只改这些：

| 位置 | 改什么 |
|---|---|
| `domain/<业务>/`、`ui/<业务>/` | 自己的代码，随便改 |
| `domain/api/mock/`、`MockApi.kt` | Mock 接口 |
| `AppGraph.kt` | 两行：创建模块、加进 `modules` |
| `ui/router/Pages.kt` | 页面名和 `RouteMeta` |
| `ui/main/`、入口所在的页面 | 加入口 |
| `ui/runtime/ModuleAssembly.kt` | 嵌到别的模块里的界面、助手卡片的画法 |
| `domain/contract/` | 给别的模块用的接口 |
| `Flags.kt`、`AppExperiments.kt`、`AppBadges.kt`、`WebSites`、`ApiHosts.kt`、`AppEnvironments.kt` | 开关、实验、红点、域名的登记 |
| `shared-core/i18n/*.json` | 文案，每种语言都加 |

改到这张表以外的公共文件，先问自己是不是没找到现成的用法。

## 3. 自动拦的

| 红线 | 为什么 |
|---|---|
| core 不依赖任何上层；domain 不碰 Kuikly 和界面；uikit 不认识业务 | 换界面框架、给别的 App 用、在 JVM 上单测，都靠这个 |
| 业务模块之间不直接引用，只走 `domain/contract`、事件、路由、`ModuleViews` | 能单独改、单独删 |
| 公共模块不反过来依赖业务；`AppGraph` 不写业务类型；业务类不接收整个 `AppGraph` | 公共部分不会随业务变长 |
| Gradle 模块依赖方向、两套构建文件一致、Kuikly 三端同版本 | 鸿蒙是另一套工具链，错了要到很晚才发现 |
| 原生 Module 三端都登记、有协议文件和文档 | 少一端就是运行时找不到 |
| 页面不发请求、不读写存储、不定义 ViewModel、不另存车辆 | 逻辑留在 domain，能单测 |
| 网络、日志、弹窗、颜色、字号、时间、协程都走底座的入口 | 绕过一次，深色、脱敏、取消就失效一处 |
| 不吞异常、不包 `catch (Throwable)`、不压编译警告、不自己造协程作用域 | 出错时能看见，离开页面就停 |
| 正式代码不用测试替身和假接口 | 否则没接上也显示成功 |
| 测试和断言的数量不减少、不跳过；新 Repository 和 ViewModel 有单测 | 防止改测试换取通过 |
| 文件不超过 600 行；文案不写在代码里；密钥和本地配置不入库 | |
| 文档里的链接、`graph.xxx`、源文件名都真的存在；每个能力都能在[文档索引](modules/README.md)找到 | 过时的文档会把 AI 带偏 |

检查本身也有测试：`tools/check/test_rules.py` 逐个故意写错，确认会被拦下来。加规则时在那里加一例。

## 4. 只能靠人看的

脚本看不出来，审查时重点看这几条：

| 红线 | 怎么看 |
|---|---|
| 断言被改松：数量没少，但检查的内容变弱 | 看测试文件的改动，尤其是原来就有的用例 |
| 高风险操作先 `order`，用户确认后带 `approval` 执行 | 新的写操作会不会影响人身或财产。会就必须走这一套 |
| 异步结果写回前，还是不是发起时的那次登录、那辆车 | 搜 `events.post` 和全局状态的写入，有没有 `sameLogin` |
| 属于账号的数据放 `core.accounts.current` | 新加的存储，换个账号登录会不会看到 |
| 服务端结果未知时不当成功，不自动重发 | 超时、断网时提示的是什么 |
| 通用的才进公共目录 | 去掉业务名词还说得通吗，有没有两处在用 |
| 新的 `domain/contract` 接口尽量小 | 只有使用方真正需要的字段 |

业务做完后让 AI 按 [architecture-check](../.claude/skills/architecture-check/SKILL.md) 自查一遍，你再看这张表。
