# RC3 数据层第一轮：研究资料与会话

## 审查与范围
RC2 的 BookLibrary 用逐书目录和 metadata.properties 记录元数据/文件权限；QuoteStore 用逐条 properties 及 collections.properties 维护引文和覆盖式归类；QuoteTemplateLibrary 用独立 properties 文件；SessionPreferences 使用 SharedPreferences；阅读位置、高亮及批注存在 WebView localStorage 及固定版式 SharedPreferences；索引和缓存是可再生成文件。
本轮先合并相互依赖的研究资料与会话存储。原因是它们已有纯 Java 业务层与稳定备份编解码器，可先建立真实事务边界，而无需同时改变跨书定位、书籍导入、文件权限与 WebView 生命周期。

## Schema 1
数据库名：shuheng-research.db，SQLiteOpenHelper 管理 user_version=1，显式启用外键，未实现未知版本的破坏性迁移。

| 表 | 作用 |
| --- | --- |
| storage_meta | 一次性导入完成标记（研究资料、会话分别标记） |
| quotes | 独立引文标识、不可变书籍内容标识、书目快照、章节路径、UTF-16 起始偏移、正文、前后文、备注、创建时间 |
| quote_groups | 引文集（包括空引文集） |
| quote_memberships | 引文与引文集的多对多关系，保留归属顺序，外键与唯一性约束 |
| templates | 自定义模板及顺序 |
| reading_session | 标签会话与分屏快照，单行共同提交 |

引用书籍允许独立删除，所以 quotes.book 不对现有书库施加外键。书目快照保留用于原书不可用时的回退；显示和导出仍由 QuoteService 按书籍标识读取最新元数据。索引包括书籍/章节/起始位置、创建时间及引文集。现有引文定位语义（章节内 UTF-16 偏移+原文+上下文）不变，本轮尚未建立跨格式的通用定位类型。

## 调用路径
- MainActivity -> QuoteService -> QuoteStore -> ResearchStorage -> ResearchDatabase。
- QuoteExportController -> QuoteTemplateLibrary -> 同一个 ResearchDatabase。
- SessionPersistence -> ResearchDatabase。
- QuoteArchiveService -> 同一 ResearchStorage 的外层事务。内层写入加入该事务，不单独提交。
- QuoteStore 与 QuoteTemplateLibrary 的旧文件适配器用于一次性导入、旧备份兼容及桌面测试，不作为 RC3 Android 的常规写入端。

应用级锁串行化上述读写。引文保存对比原状态，仅更新发生改变的行及关系；模板表按有序目录事务更新（现有限额 100 份）。保留原业务限制。列表仍加载完整快照，保存时仍需比较旧快照，大规模分页及性能留待后续测试优化。

## 导入、恢复及回退
首次访问研究资料时，用原编解码器验证旧数据，在同一事务写入引文、归属、模板和 research_initialized 标记。会话采用独立事务和 session_initialized 标记。标记随事务提交，避免重复导入或已删除的引文复活；原文件不删除。旧文件导入是安全交接措施，不承诺继续兼容所有早期测试版。数据库损坏、旧文件损坏等错误不触发清库。旧文件和数据库并不实时同步，降级前需备份。

引文 ZIP 继续使用可移植的逻辑记录，不直接复制 SQLite 数据库。恢复保留同 ID 引文及同名模板，批次中任一失败则引文及模板都回滚。快照导出从同一应用级锁捕获引文和模板。书库 ZIP 目前仍独立，未覆盖新会话记录或全部设置；下一轮统一备份与元数据/定位存储尚待实现。

## 验收与局限
桌面专项测试使用 Python sqlite3 提供真实 SQL/事务，由 Android API 形状的 Java 桥接运行生产 Java 数据库类；覆盖旧文件导入、重新打开、关系约束、批量异常回滚、跨表恢复回滚、会话读写、数据库完整性。此方式不验证 Android SQLiteOpenHelper 实际行为、CursorWindow、权限、磁盘满、系统杀进程或多进程访问。需要 Android 完整构建和真机覆盖/全新安装测试。

待续：书库元数据/文件原子发布边界、不同阅读格式定位模型、阅读记录与统计、统一备份（含托管文件和引用授权说明）、正式数据版本策略及性能测试。GUI 统一仍在 RC4。保留 223 工程用于构建资源复用。
