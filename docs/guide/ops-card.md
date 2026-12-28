# 运营楼层：后台配置一块界面

后台下发一段 JSON，App 用现成组件画出来，换活动不用发版。目前只在**服务页**试用一个楼层，由实验 `service_floor` 控制，默认不显示。

适合：标题、说明、几条列表、一个按钮这类简单内容。要动画、要输入、要登录后的个人数据，照常写页面。

## 格式
`/service/home` 的 `floor` 字段：
```json
{
  "version": 1,
  "id": "winter_check",
  "ui": {"type": "Column", "children": [
    {"type": "Text", "props": {"text": "冬季用车准备", "style": "title"}},
    {"type": "Text", "props": {"text": "免费检测 {{items}} 项"}},
    {"type": "Button", "props": {"label": "预约到店"}, "action": {"tool": "open_link", "args": {"link": "carai://booking?type=maintenance"}}}
  ]},
  "data": {"items": 18}
}
```
- 组件和属性见 `domain/genui/registry/ComponentRegistry.kt`，和助手卡片是同一套，除了车控面板和业务模块自己的组件（如胎压图）。版本 1 有 `Column`、`Row`、`Text`、`Gauge`、`StatusBadge`、`List`、`Chart`、`Button`；版本 2 加了 `Metric`、`Table`、`Timeline`、`ActionGroup`，用到它们时 `version` 写 2。写之前可以在「调试面板 → 卡片联调」里试 `ui` 部分。
- 引用数据：文本里写 `{{路径}}`，整个属性写 `"$ref:路径"`；列表模板里用 `item.xxx`。
- 动作只有 `open_link`，只接受 `carai://` 和 `https://`。登录、绑车等条件由目标页面自己检查。

## 出错时：整块不显示
助手的卡片写错一部分就丢掉那一部分；运营内容少一块可能误导用户，所以**有任何问题就整块不显示**，页面其他内容照常，并上报埋点 `ops_card_rejected`（`place`、`reason`）。

包括：版本比 App 新、不认识的组件或属性、缺必填、缺数据、列表为空或超过 20 条、超过 6 层或 60 个组件、内容超过 16000 字、动作不是 `open_link`、链接不能打开。

- **关掉**：下发 `"exp.service_floor": "off"`，或不下发 `floor`。
- **加组件或属性**：按[手册](ai-cookbook.md)的「给助手的卡片加组件」做，同时把 `OpsCard.VERSION` 加 1，后台只对新版本下发，否则旧版本整块不显示。

## 和助手的关系
解析、检查、数据绑定、绘制用同一套代码（`DslParser`、`Binder`、`RenderNode`），**权限表各用各的**：运营只能打开链接，不能控车、下单、调用原生能力；大模型只能用助手登记的功能，没有打开任意链接的能力。

## 放到别的页面
先确认服务页的试用有效果。写法参考 `ui/service/ServiceTab.kt` 的 `ServiceFloor`：接口加 `JsonElement?` 字段（写错不影响其他内容）→ `OpsCard.parse` → `RenderNode`；加一个自己的实验、曝光和点击埋点。

代码：`domain/genui/OpsCard.kt`；测试：`OpsCardTest`。
