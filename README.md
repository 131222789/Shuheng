# 书衡 · Shuheng

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="书衡图标">

[English](README_EN.md) | [构建指南](BUILD.md) | [路线图](ROADMAP.md) | [更新记录](CHANGELOG.md)

书衡是一款面向 Android 的轻量级电子书阅读器与文本研究工具。项目始于 Calibre 8.8.0 阅读器的 Android 移植实验，逐步发展为独立书库、双书阅读、引文管理与个人语料库应用。书衡为非官方项目，与 Calibre 上游没有隶属关系。

## 功能

- 本地书库、书籍元数据、引用及托管导入、阅读记录与备份。
- EPUB、TXT、FB2、PDF、AZW3、MOBI、DjVu 等格式；其他格式的支持程度见历史技术文档。
- 分页及连续滚动、字体与排版自定义、书签、高亮、批注、脚注弹窗。
- 双书分屏、按正文范围近似同步阅读、暂停同步与手动校准。
- 跨书检索、引文管理与导出。
- 个人语料库：整书、章节、正文片段、PDF 页面及独立文本，支持排除区间。

书籍及研究数据保存在本机；可选的网络查询功能会向所选查询服务发出请求。应用无需大型语言模型。当前 Android 版本使用 ARM64（arm64-v8a），最低 Android 8.0；PDF 文字功能需要 Android 15+ 及有效文本层。不支持 OCR，近似同步不保证逐句对齐。

## 当前源码

应用源码版本 1.1.2（versionCode 165），应用 ID `org.shuheng.reader`，数据库 schema 3。1.1.1 已通过维护者的 40 项真机验收；1.1.2 修订首页导航和构建发布流程，待本版本验收。

## 安装

正式签名安装包发布后，可在 [GitHub Releases](https://github.com/131222789/Shuheng/releases) 下载。未发布前请按构建指南自行构建。Actions 的调试 APK 仅用于测试，不保证跨构建签名一致。

## 构建

安装 JDK 17、Python 3、Gradle 8.9、Android SDK 35、Build Tools 35.0.0、NDK 27.2.12479018、CMake 3.22.1，按[构建指南](BUILD.md)设置路径。Windows 可运行 `build_apk.cmd`，Linux 可运行 `python3 tools/build_native.py`。构建器准备并校验固定版本的原生依赖、思源宋体资源和阅读器内容。1.1.1 已通过 GitHub Linux 构建及维护者 Windows 本地构建（使用已有缓存）。正式发行操作见 [发布指南](docs/RELEASING.md)。

## 许可

采用 GNU GPL v3（见 [LICENSE](LICENSE)）；第三方组件仍保有其各自的许可和版权声明，见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。公开 APK 应提供确切对应源码并满足各组件的分发条件。
