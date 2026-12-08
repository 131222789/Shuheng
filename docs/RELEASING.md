# 正式版本发布指南

目标版本 1.1.2 / 165。先完成本版本 CI、Windows 构建和真机验收，再发布。正式签名密钥不得进入 Git、ZIP 增量包、聊天附件、截图或 CI 日志。CI 调试 APK 仅供验证，GitHub 每次独立构建可能使用不同的调试签名。

## 1. 创建并备份长期签名密钥（仅首次）

使用 JDK 17 的 `keytool`，在仓库之外创建一个私密目录。以下为 Windows CMD 示例；将路径改成实际的私密目录，先创建该目录。命令会交互询问密码，不要在命令中填密码。

```cmd
keytool -genkeypair -v -keystore "D:\PrivateKeys\shuheng-release.p12" -storetype PKCS12 -alias shuheng -keyalg RSA -keysize 3072 -validity 10000
keytool -list -v -keystore "D:\PrivateKeys\shuheng-release.p12" -alias shuheng
```

如果已经有正式密钥，沿用它；不要重新生成。妥善备份密钥和密码，分别保存；丢失密钥将影响覆盖升级。记录证书 SHA-256 指纹（证书指纹不是私钥）。

## 2. 本地构建

先通过 GitHub Desktop 提交并推送本轮修改，确认 Actions 成功。正式构建应从同一干净提交进行，使用已校验的原生源码包和字体；确保忽略的原生解包缓存未被手工改动，如有改动先备份并移除生成的解包目录再让构建器重建。不要移动签名密钥到工程中。

```cmd
py -3 tools\release_local.py
```

交互输入密钥路径、别名、预期证书指纹及密码。脚本在本次进程内传递凭据，不写入配置文件；构建器会核对 APK 签名和版本。输出：`native-output/shuheng-1.1.2-release-arm64.apk` 及 `.sha256`。确认签名验证通过且 APK 不可调试。

## 3. 真机迁移

现有 Debug 安装与新的 Release 签名通常不一致，无法覆盖安装。先从旧 App 导出完整备份，另存原始文献和备份，检查能否读取；优先在备用设备或 Android 独立用户环境验证正式 APK 和恢复功能。不要为了强制覆盖安装而直接卸载唯一的数据副本。正式版后续升级应保持同一包名、签名和兼容数据结构。

## 4. 对应源码

在产生 APK 的同一 Git 提交上运行（需 Git 命令行可用；GitHub Desktop 也可打开已安装的 Git Shell）：

```cmd
py -3 tools\package_release_source.py
```

工具仅打包干净 Git HEAD 跟踪的文件及三个哈希匹配的本地依赖资源；不打包工具链、私有配置、密钥或个人文献。输出 `native-output/shuheng-1.1.2-corresponding-source.zip` 与 SHA-256，包含确切上游源包及构建脚本。`RELEASE_SOURCE.json` 记录源码提交。发布前核对该提交与实际签名 APK 一致、源码能够重新构建，以及 GPL/LGPL/OFL 分发义务（含 libmobi 的重新链接条件）已落实。源码包是一项工程准备成果，不自动等于法律合规结论。保留公开发行对应的源包及必要材料。

## 5. GitHub Releases

在网页仓库的 Releases 中创建草稿，标签 `v1.1.2` 指向已验收的确切提交。上传正式签名 APK、APK SHA-256、对应源码 ZIP 和源码 SHA-256；附更新记录、Android 8.0+ / ARM64 要求、PDF 文字功能限制和升级说明。使用 Release 草稿预览后再手动发布。不要上传 Debug APK 作为正式版。功能截图应来自真实设备，先遮盖私人书籍及研究数据。
