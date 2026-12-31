---
name: migrate-feature
description: "把老原生工程里的一个业务迁移到这个底座：扫描写规格 → 用户确认 → 接口和逻辑 → 页面 → 对照验收。用户说「迁移」「把老 App 的 xx 搬过来」「老工程是怎么做的」「盘点老业务」时用。"
---

# 迁移一个老业务

原则：**老代码只用来弄清楚要做什么，不翻译它的写法**。先有规格，用户确认了再写代码。

开始前看 `legacy.local.json` 在不在。没有就请用户运行（路径换成自己的）：
```bash
python3 tools/migrate/legacy.py setup android=/老工程路径 ios=/老工程路径 ohos=/老工程路径
```

## A. 盘点（整个老工程只做一次）
1. 每端跑 `python3 tools/migrate/legacy.py scan <端> --out specs/migration/inventory-<端>.md`。
2. 按业务归类，写进 `specs/migration/README.md` 的表：老代码目录、页面数、接口数、依赖的 SDK、底座现状、建议做法、顺序。
3. 排序：公共部分（网络约定、登录、车库）→ 简单而且底座已有页面的 → 复杂的 → 依赖地图、支付等 SDK 的。
4. 给用户看表，由用户定顺序。

## B. 迁移一个业务
### 1. 写规格
用 `native-scanner`。三端都有老代码时每端一个，**各写各的** `specs/migration/<业务>.<端>.md`，再由你合并成 `<业务>.md`：相同的合成一条、保留各端出处，不同的写进「三端差异」和「需要你决定」，合并完删掉分端的文件。

合并后跑 `python3 tools/migrate/legacy.py check specs/migration/<业务>.md`。然后自己抽查两三条最复杂的规则，打开老代码看对不对。

### 2. 用户确认
给用户看的不是全文，而是：要做的功能清单、不做的、等他决定的（每件给两个选择和建议）、做法、要改的文件。定了就写回规格，直到这条通过：
```bash
python3 tools/migrate/legacy.py check specs/migration/<业务>.md --ready
```
**没通过不开始写代码。**

### 3. 选做法
| 情况 | 做法 |
|---|---|
| 底座已有这个页面 | 改现有页面补齐差异，不新建一个 |
| 普通页面 | Kuikly 重写，`new.py` 生成骨架 |
| 地图、相机、播放器、复杂手势 | 保留原生页面，逻辑搬进 `shared-domain`，见 `docs/guide/native-page.md`。其他端没有原生页面的要另做 |
| 少一项系统能力 | 先按 `docs/guide/add-native-capability.md` 补，再做业务 |

### 4. 写代码
顺序不变：模型和接口（按 skill `connect-backend`）→ 规则和单测 → 页面 → 入口、埋点。规格的每条业务规则都要有单测。工作量大时按 skill `feature-team` 分工。

老用户覆盖安装要保留的数据（登录、草稿、设置），单独写一个搬迁步骤，放进启动任务，有单测：搬成功、搬失败、重复执行、没有老数据。

### 5. 验收
1. `reviewer` 拿规格逐条核对。
2. `scripts/verify.sh`，截图浅色、深色、大屏。
3. skill `device-verify` 走「验收清单」，和老 App 并排对比。
4. 更新规格状态、`specs/migration/README.md`、`specs/feature-list.md`，提交。

做到一半要停时，把做到哪、下一步写在规格开头，新会话能接着做。
