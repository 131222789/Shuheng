# 1.0.0 源码交付验证记录

- 依据实际交付的 RC5.1 完整源码及 RC5.2、RC5.3、RC6、RC6.1.1—3、RC6.2—RC6.2.3 十个增量包重建 RC6.2.3，283 个清单条目逐项 SHA-256 匹配。
- 1.0.0 版本号、构建脚本、关于页和发布文档已同步。仅改变发布相关代码、诊断文字、说明及测试断言；业务逻辑、schema、定位、备份和打包阅读资源不变。
- 30 个可执行 Java 业务测试重新编译并运行通过；98 个生产 Java 文件由 JDK 语法解析通过（不等同 Android API 类型检查）。
- `rc6_release_guard_test.py`：版本、3 条阅读资源、模拟签名错误/缺失/多签名/可调试拒绝检查通过；`stage136_template_detail_integration_test.py`、`stage1161_home_grid_test.py`：静态 UI 与菜单布局夹具通过。后两项及发布守卫的旧版本文字断言已更新。
- `rc3_database_test.py`：实际桌面 SQLite 104 项及重开 13 项通过；`rc32_reader_record_bridge_test.py`：45 项断言、API 形状编译通过；`rc33_backup_ui_compile_test.py`：备份入口、验证顺序和不覆盖守卫通过。未模拟或声称完成真实 Android 备份恢复。
- 实际命令行在正式构建或验证缺少预期证书时拒绝执行；`--check-only` 已验证阅读资源，但因缺失既有两份 Source Han WOFF2 字体而按预期失败。不能因此声称完整构建资源检查通过。
- 未重新运行全部浏览器与 Python 回归，未完整编译 Android，未生成、签名、安装 APK；未完成公开分发的许可证/对应源码审计。RC6.2.3 用户反馈功能基本正常，不等同完整真机验收。
