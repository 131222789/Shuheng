# RC1 工程审查记录

## 基线
2026-12-03 的 0.13.7 本地扫描报告：2,166 个文件、479 个目录。此次重新核对全部 63 个 Java 文件、11 个核心构建/阅读器工具的哈希，与恢复的 0.13.7 源码一致。用户原工程 223 不做任何改动。

## 保留、重建和排除
- 保留全部 63 个 Java 文件及 Android 清单、C/C++ 桥接、UI 资源。Java 只有 MainActivity.java（版本、路径、早期迁移删除）与 SearchQuoteExtractor.java（源文件名注释）改变。未重构主要业务代码。
- 旧 `tools/continuous_preview.html/.js` 更名为 `continuous_reader.html/.js`，对应内部路由 `/continuous-reader`、`/continuous-reader.js`；原有五个公共菜单模块保留并合并生成 `/reader-menu.js`。生成资产仅保留 3 个有效负载与 routes.json。
- 移除旧单书 `last-book.epub` 启动迁移、旧 CFI 历史阅读记录展示/导出/迁移及旧阅读器入口。没有执行任何旧数据删除操作。Android 8–旧版系统 API 的兼容仍需保留；备份格式、会话 legacy 字段、模板迁移、WebView localStorage 键等数据相关兼容暂留 RC3，避免跨模块改动。
- 旧工具目录中的 viewer、bridge、历史 patch、预览构建入口等不再纳入；原生依赖准备脚本仅保留实际构建器调用的提取、校验和 SDK 查找逻辑。仅保留一条联合构建入口。
- 旧 app/build、app/.cxx、.gradle、.build-tools、native-output、历史 README、旧样本、旧测试结果及扫描器不进入新源码包。原工程继续承担历史归档职责。
- 22 个 Java 测试和 20 个 Python 回归脚本按测试技术分目录，配统一运行入口；过期静态断言按现有 3 路资源、书库/引文双标签及现行分屏策略更新。未审查测试与测试夹具留在旧工程，其中 BookRecordDeletionTest、Stage121WarmTabsTest 独立桌面编译需要额外 org.json/解析依赖，本轮未通过该环境的编译，不列入已验证套件。
- 原始字体文件从本地旧工程哈希验证后复制，不随本包分发；OFL 许可保留。libmobi 固定 commit 85dcfe803fc2a21020ddcf15c3eb66b93d388add、DjVuLibre 3.5.30。用户扫描中的两个源压缩包哈希与构建器固定值匹配；容器没有原生源码压缩包及 SDK，尚未真正编译原生库，也未核对上游解压目录完整性。

## 验证
22 个 Java 测试、16 个非浏览器 Python 脚本在新的测试目录结构下由统一入口通过；另 4 个 Chromium 测试在相同源码/资源上通过（主题、分屏、引文原文定位、选区范围）。63 个 Java 文件语法解析通过，菜单方法 API 类型桩专项编译通过，资源和字体哈希校验通过。无 Android SDK/Gradle/NDK 完整编译和真机验证；不声称已生成 APK。

## 本地扫描中工具文件的处理
- `tools/advanced_settings.js`：保留/整理为 `tools/advanced_settings.js`
- `tools/advanced_settings_patch.py`：不进入新工程，原目录归档
- `tools/bridge.js`：不进入新工程，原目录归档
- `tools/browser_probe.py`：不进入新工程，原目录归档
- `tools/build_apk.ps1`：不进入新工程，原目录归档
- `tools/build_native.py`：保留/整理为 `tools/build_native.py`
- `tools/build_native_preview.py`：不进入新工程，原目录归档
- `tools/chapter_end.js`：不进入新工程，原目录归档
- `tools/chapter_end_patch.py`：不进入新工程，原目录归档
- `tools/chapter_flow.js`：不进入新工程，原目录归档
- `tools/chapter_flow_patch.py`：不进入新工程，原目录归档
- `tools/compact_selection_patch.py`：不进入新工程，原目录归档
- `tools/continuous_document.js`：不进入新工程，原目录归档
- `tools/continuous_document_patch.py`：不进入新工程，原目录归档
- `tools/continuous_preview.html`：保留/整理为 `tools/continuous_reader.html`
- `tools/continuous_preview.js`：保留/整理为 `tools/continuous_reader.js`
- `tools/cross_search.js`：不进入新工程，原目录归档
- `tools/cross_search_patch.py`：不进入新工程，原目录归档
- `tools/diagnostics.js`：不进入新工程，原目录归档
- `tools/highlight_palette.js`：保留/整理为 `tools/highlight_palette.js`
- `tools/highlight_palette_patch.py`：不进入新工程，原目录归档
- `tools/image_fit_patch.py`：不进入新工程，原目录归档
- `tools/image_viewer.js`：不进入新工程，原目录归档
- `tools/image_viewer_patch.py`：不进入新工程，原目录归档
- `tools/input_focus.js`：不进入新工程，原目录归档
- `tools/input_focus_patch.py`：不进入新工程，原目录归档
- `tools/localization_zh.py`：不进入新工程，原目录归档
- `tools/mobile_menu.js`：保留/整理为 `tools/mobile_menu.js`
- `tools/mobile_menu_patch.py`：不进入新工程，原目录归档
- `tools/prepare_assets.py`：保留/整理为 `tools/prepare_assets.py`
- `tools/prepare_azw3.py`：保留/整理为 `tools/prepare_azw3.py`
- `tools/prepare_djvu.py`：保留/整理为 `tools/prepare_djvu.py`
- `tools/reader_palette.js`：保留/整理为 `tools/reader_palette.js`
- `tools/reflow_ink.js`：不进入新工程，原目录归档
- `tools/reflow_ink_patch.py`：不进入新工程，原目录归档
- `tools/research_tools.js`：不进入新工程，原目录归档
- `tools/research_tools_patch.py`：不进入新工程，原目录归档
- `tools/secondary_menu.js`：保留/整理为 `tools/secondary_menu.js`
- `tools/secondary_menu_patch.py`：不进入新工程，原目录归档
- `tools/selection_fix_patch.py`：不进入新工程，原目录归档
- `tools/stage1_1_log.txt`：不进入新工程，原目录归档
