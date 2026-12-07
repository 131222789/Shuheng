# 书衡 · Shuheng

[English](README_EN.md) | [构建指南](BUILD.md) | [路线图](ROADMAP.md) | [更新记录](CHANGELOG.md)

书衡是一款面向 Android 的轻量级电子书阅读器与文本研究工具。项目始于 Calibre 8.8.0 阅读器的 Android 移植实验，逐步发展为独立书库、双书阅读、引文管理与个人语料库应用。书衡为非官方项目，与 Calibre 上游没有隶属关系。

## 功能

- 本地书库、书籍元数据、引用及托管导入、阅读记录与备份。
- EPUB、TXT、FB2、PDF、AZW3、MOBI、DjVu 等格式；其他格式的支持程度见历史技术文档。
- 分页及连续滚动、字体与排版自定义、书签、高亮、批注、脚注弹窗。
- 双书分屏、按正文范围近似同步阅读、暂停同步与手动校准。
- 跨书检索、引文管理与导出。
- 个人语料库：整书、章节、正文片段、PDF 页面及独立文本，支持排除区间（1.1.1 待完整真机验收）。

书籍及研究数据保存在本机；可选的网络查询功能会向所选查询服务发出请求。应用无需大型语言模型。当前 Android 版本使用 ARM64（arm64-v8a），最低 Android 8.0；PDF 文字功能需要 Android 15+ 及有效文本层。不支持 OCR，近似同步不保证逐句对齐。

## 当前源码

应用版本 1.1.1（versionCode 164），应用 ID `org.shuheng.reader`，数据库 schema 3。此提交是开源化准备基线；不代表已经通过公开发布审核，也没有正式签名的公开 APK。维护者应先完成[公开发布检查](docs/OPEN_SOURCE_REVIEW.md)。

## 构建

安装 JDK 17、Python 3、Gradle 8.9、Android SDK 35、Build Tools 35.0.0、NDK 27.2.12479018、CMake 3.22.1，按[构建指南](BUILD.md)设置路径。Windows 可运行 `build_apk.cmd`，Linux 可运行 `python3 tools/build_native.py`。构建器准备并校验固定版本的原生依赖、思源宋体资源和阅读器内容。尚需在干净环境验证完整 Android 构建。

## 许可

拟采用 GNU GPL v3（见 [LICENSE](LICENSE)）；第三方组件仍保有其各自的许可和版权声明，见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。在转为公开仓库之前，维护者需确认自有代码授权及第三方素材的来源与分发条件。
