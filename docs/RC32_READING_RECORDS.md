# RC3.2 阅读记录与定位模型

## 变更
- schema 2：新增 reading_records，复合主键 (book_key, kind)，四类记录。不存在 schema 1 到 schema 2 迁移；不允许旧数据库自动覆盖。应用 ID 保持 org.shuheng.reader。
- ReaderRecordBridge：WebView 单书租约（书籍哈希 + 随机令牌），当前主、副阅读器独立，重新绑定或关闭时撤销。写入前使用原有结构校验器核验，失败时不替换记录；JS 不再读写阅读记录 localStorage 键。设置及颜色偏好仍在 WebView。
- FixedReadingRecord：页码、视图及页书签同一行提交，拒绝旧版视图编码。标注单独保存；统计读改写在数据库事务内完成。
- TextAnchor：统一 UTF-16 范围、代理对及原文匹配检查；检索仍有独立投影，经原文核验后定位。固定版式采用页码及页内坐标，不伪造字符偏移。
- 书库备份：新格式标识，读取 SQLite 记录与 WebView 排版，按记录类型合并，不覆盖已有记录。跨文件/数据库/浏览器的整体原子性待 RC3.3。
- 精确删除：普通移除保留记录，彻底删除按内容哈希清除阅读记录与每书排版，独立引文不受影响。

## 验证范围与限制
- 实际 SQLite 桌面桥接：92 项初次执行断言、13 项重开断言；SQLite integrity_check、foreign_key_check 和行数检查通过。包含较长的俄文、中文及 emoji 记录，分片读取、隔离、回滚和删除测试。Android API 由桌面桥接模拟。
- Java 独立业务测试及非浏览器回归通过。新增 19 项 UTF-16 范围和固定页码编码断言，22 项实际桥接租约/读写失败测试；后者使用预解析 JSON 夹具和 Android 类型桩，未验证 Android JSON 解析器或 WebView 的真实桥接。
- 五组 Chromium 阅读器测试通过；原生桥接口为测试夹具，且与配置 localStorage 分离；模拟失败写入不改变已保存高亮。现有选词、双书及引文定位行为保持。
- 85 个 Java 文件语法解析通过；不等同于完整 Android 编译。Android SDK、真实 WebView、CursorWindow 与设备性能尚未验证。
- 记录当前以按书、按类型的快照存储，不是逐项数据库行；未解除容量限制。同步持久化的性能需在 RC5 测试。此前数据格式不迁移，用户归档资料后全新安装。书库与研究资料备份统一留待 RC3.3。
