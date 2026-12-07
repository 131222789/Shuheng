# RC2 模块化重构记录

基线：已通过用户完整 Android 构建、初步真机回归的 1.0.0-rc1（133）。本版 1.0.0-rc2（134）。不改变应用标识、数据格式、阅读器 JS/HTML、原生解码器或视觉规范。

| 模块 | 职责与边界 |
|---|---|
| BookAccess / BookDocumentLoader | Android 文档访问与解析适配，显式文档加载接口 |
| BookMetadata | 作者解析、书目补全与封面缩略图 |
| CrossSearchScope / BookSearchService | 检索范围、分组、共享索引生成和查询；任务取消策略仍由调用端决定 |
| QuoteService | 引文存储、当前书目信息、章节核验、批量/完整提取、长上下文 |
| QuoteExportService / QuoteExportController | 临时文件生成、取消与清理、模板/保存位置 UI |
| QuoteDetailController / QuotePages | 引文详情界面、上下文操作及共用页面控件 |
| QuoteArchiveService | 引文备份校验、合并及恢复 |
| SessionPersistence / SessionPreferences | 会话快照策略、Android 偏好存储适配 |
| ReadingStateBackup | 既有阅读状态备份协议与恢复 |
| ReaderFonts / ReaderResources | 字体资源、WebView 安全配置与资源路由 |

核心服务通过显式构造参数、加载接口及回调连接，未引入 Activity 继承链。Android 依赖仍存在于平台适配和控制器，不能直接认定为跨平台完成。MainActivity 仍承担书库 UI、阅读器生命周期/分屏/标签页协调、检索调度和部分引文收集/编辑界面。数据层及公共 GUI 留至 RC3/RC4。数据结构及测试版残余存储键不在本轮删除范围内。

MainActivity：279919 -> 221714 字节（约 -20.8%）；Java 文件：63 -> 79。代码体积变化仅用于观察，不作为模块化唯一目标。

## 验证记录
- 23 个 Java 测试（新增 RC2ModuleServicesTest 的 44 项实际会话、导出、引文备份服务断言）；16 个非浏览器 Python 检查（含 API 类型桩专项 javac）；4 个 Chromium/Playwright 阅读器测试通过。
- 79 个 Java 文件语法解析通过；构建版本、3 条阅读器资源路径及复用字体哈希预检查通过。
- 未执行 Android 完整编译、APK 安装及真机测试。本轮桌面检查不能证明所有 Android 调用类型正确。请使用 Windows 构建器执行完整编译，保留日志。

建议重点验收：书库导入/编辑元数据、跨书及联动检索/取消、引文原文定位与长上下文、模板导出/保存取消、引文备份恢复、标签页和分屏会话重启恢复、字体及各格式阅读。测试备份恢复时使用单独测试数据。未验证前保留 RC1 及 223 工程。后续 RC3 再确定正式存储格式。

## RC2 构建热修复
Windows 完整构建日志报告 MainActivity.bookSearch() 未声明 LibraryTextIndex 构造器的 IOException（唯一 javac 错误）。补充 throws IOException，两个检索调用点已由现有异常处理覆盖。版本号仍为 1.0.0-rc2/134。新增 rc2_search_factory_compile_test.py，使用实际工厂方法、索引构造器及 BookSearchService 复现旧编译错误并验证修复及目录初始化失败路径；23 个 Java、17 个非浏览器 Python 回归通过。仍需重新执行完整 Android 构建。
