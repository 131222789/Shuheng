# RC4.1 设置入口与运行时连接审查

版本 1.0.0-rc4.1（142），以 RC4 交付 ZIP 为基线。数据库 schema 与 applicationId 不变。不是全界面视觉验收完成的声明。

## 修复
- 当前引擎 `continuous_reader.js` 使用 PortAdvancedSettings.mount 的自定义 groups，覆盖 advanced_settings.js 的旧默认菜单。旧文字选择页面要求 sd 等接口，而当前调用未提供这些接口；直接调用旧页面不安全。新增使用实际运行时配置的 `mountSelectionFields`，接入阅读与交互。
- 独立全局键 `shuheng.reader.selectionStyle`，默认 bar=86、handle=56、size=22；范围 40–100%、30–100%、18–28 CSS px，滑块整数步进。保存后对两种工具栏生效，取消/返回不提交，恢复默认先更新草稿。背景采用当前阅读主题的 RGBA，整体 opacity 不再降低，图标及边框保持清晰，按钮触摸区域保持原样。拖动中的选择柄仍有原有不透明度反馈。
- 实时预览使用实际选词图标、选择柄 SVG 和主题配色。保存失败时保留原设置。分屏共用同源全局配置；通过 storage 事件更新已经显示的工具栏，后续显示时重新读取配置。实际 Android 多 WebView 的事件分发仍需真机验证。
- 完整备份增加该键的导出白名单与范围、类型、字段数校验；沿用 RC3.3 合并恢复策略，已有设置不覆盖。

## 正式设置入口核对
| 入口 | 连接情况 |
|---|---|
| 高级字体设置 | format-panel/fonts，字体类别和分文种字体 |
| 段落与页面布局 | format-panel/layout，字号、字体、行段距、四边距 |
| 配色方案 | format-panel/colors，四种内置主题和原书颜色策略 |
| 自定义 CSS | format-panel/css，受限 CSS 语法校验 |
| 滚动行为 | auto-panel，跨章模式、速度和章间停顿 |
| 文字选择 | 本轮恢复 |
| 屏幕方向 | nativeRoute，Android 方向选择入口 |
| 查询源管理 | nativeRoute，Android 查询源管理入口 |
| 恢复默认排版 | format-panel/reset，当前排版作用域的恢复默认 |

七个内部设置页已在实际打包 JS 的 Chromium 中逐一进入并返回；两个原生入口验证了路由调用，未验证 Android 实际窗口。各页每个字段未逐一做保存回读专项测试。

## 旧模块中仍存在的入口（未恢复）
- `advanced_settings.js` 的页眉页脚、分页/分栏、最大正文宽高、封面宽高比、阅读配置方案、自定义配色编辑/删除及使用说明。当前引擎有不同的外观和阅读模式模型，缺少这些字段的完整运行时执行链路。旧帮助内容也不完全适用于当前选词逻辑。不能通过恢复旧菜单即宣称功能已实现。
- 当前内置主题与 CSS 支持保留；自定义 CSS 不等同自定义主题。是否恢复上述原功能，须单独评估。仍存在 readGlobalAppearance 的旧键回退与未使用的旧设置实现；本轮不贸然删除或重引入它们。

## 仍需统一的原生界面
- MainActivity.progress 与 PdfReaderView.textTask 使用 ProgressDialog。
- LookupSourceEditor、MainActivity、PdfReaderView、QuotePages 等输入校验仍有 setError 调用。
- QuoteDetailController 的正文和备注、QuoteExportController 的预览等使用原生 selectable TextView；非正文选词工具栏需统一。
- 原生 Dialog 容器及布局、图标/文字对齐、横竖屏实际效果仍需真机审查。系统文件选择器、键盘、授权页面不由应用主题控制。

## 实际测试
- rc41_settings_test.py：九个设置入口（含两个原生路由），实时预览、保存/取消/返回/恢复默认、保存失败保护、夜间背景、两种工具栏及实际尺寸。
- rc311_selection_toolbar_test.py：六种宽度、拖柄、长按提示、高亮/改色/批注/删除。
- stage123_split_browser_test.py：双阅读器记录隔离、共享样式 storage 事件、重排、恢复。
- stage116_ui_style_test.py：主题、公共控件与自定义选择器。
- rc32_reader_record_bridge_test.py：40 项生产 Java 接口与备份校验断言（JSON/API 夹具）。
- rc4_navigation_test.py、stage126_cleanup_test.py、构建版本及阅读资源/本地字体哈希校验。
- 未执行完整 Android 构建、实际设备视觉测试；未重新运行完整业务回归套件。源码包不包含字体二进制、第三方下载源码包或缓存，Windows 构建仍复用 223。
