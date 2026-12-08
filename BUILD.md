# 构建指南 / Build guide

当前源码版本：1.1.2 / 165，包名 `org.shuheng.reader`，仅 arm64-v8a。Git 工作树不需要以前的累计补丁或名为 `223` 的相邻项目。

## 1. 环境

- JDK 17，设置 `JAVA_HOME`；Python 3.9+（建议 3.12）。
- Gradle 8.9（[官方下载](https://gradle.org/releases/)，核对官方 [SHA-256](https://gradle.org/release-checksums/)）。将其 `bin` 加入 PATH，或将环境变量 `SHUHENG_GRADLE_HOME` 指向 Gradle 解压根目录。也支持工程内 `.build-tools/gradle-8.9`。不提交 Gradle 分发包。
- Android Studio 的 SDK Manager 安装 Android SDK Platform 35、Build Tools 35.0.0、NDK (Side by side) 27.2.12479018、CMake 3.22.1。AGP 固定 8.7.3。
- 设置 `ANDROID_HOME`（或 `ANDROID_SDK_ROOT`）指向本机 SDK；也可在根目录新建被忽略的 `local.properties`，如 `sdk.dir=C:/Android/Sdk`（按实际路径）。Windows 可自动发现 `%LOCALAPPDATA%/Android/Sdk`。
- 首次构建需要网络访问 Maven 仓库、Adobe GitHub、GitHub codeload 和 SourceForge。不要跳过哈希检查或使用来源不明的镜像。

使用已安装的 Android 命令行工具也可以安装 SDK 组件：

```sh
sdkmanager 'platforms;android-35' 'build-tools;35.0.0' 'ndk;27.2.12479018' 'cmake;3.22.1'
```

按实际 SDK 环境接受适用许可证。Windows 命令行请使用双引号。

## 2. 构建与资源校验

在仓库根目录运行（Windows 可将 `python3` 替换为 `py -3` 或 `python`）：

```sh
python3 tools/build_native.py --prepare-only
python3 tools/build_native.py --check-only
python3 tools/build_native.py
```

也可以双击 `build_apk.cmd` 直接执行 Windows 构建。构建器负责生成阅读器资源，校验字体及上游源包，编译四个必需原生共享库，并验证 APK 包名、版本、签名、ELF、16 KiB 对齐及资源。预期调试产物为 `native-output/shuheng-1.1.2-debug-arm64.apk`，另有 SHA-256 文件和日志。

`--prepare-only` 不需要 SDK/Gradle，但会准备完整资源；`--check-only` 检查项目和阅读器资源，字体缺失时也会尝试下载。1.1.1 已通过 Linux CI 和 Windows 本地构建；本版本仍需复验。直接执行 Gradle 前必须准备依赖。

## 3. 已有开发环境的离线复用

如果有旧的完整工作工程，可显式传入路径：

```powershell
py -3 tools/build_native.py --prepare-only --reuse-from "D:\path\5.1"
py -3 tools/build_native.py --reuse-from "D:\path\5.1"
```

旧工程如果没有 Gradle/SDK 配置，仍需按第 1 节配置；无需把工具链复制到仓库。可手工复制已经校验的缓存资源：

- `app/src/main/assets/reader_fonts/SourceHanSerifCN-VF.ttf.woff2`，固定 SHA-256 `556749ba783b148fa1f48644e8883e5b9351f01abd0d1faad0ba24a21185e76a`。
- `third_party/native-formats/downloads/libmobi-85dcfe803fc2a21020ddcf15c3eb66b93d388add.zip`
- `third_party/native-formats/downloads/djvulibre-3.5.30.tar.gz`

这三项被 Git 忽略，构建器会检查本地文件内容并重新提取原生源包。字体官方下载路径是 Adobe 的 `2.003R` tag 中 `Variable/WOFF2/TTF/Subset/SourceHanSerifCN-VF.ttf.woff2`；已有字体哈希及 1.1.1 CI 资源准备均已验证。若哈希不符，使用已有精确匹配的资源，并先核实上游版本，不能随意修改哈希。OFL 文本随仓库保留。

## 4. 测试

JDK 17、Python、Node.js 22；安装 `python -m pip install -r tests/requirements.txt`，Linux 需要 `/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf`（或用 `SHUHENG_TEST_TTF` 指定本机测试 TTF）。

```sh
python3 tests/run_regression.py --skip-browser
```

全量桌面回归另需 `python -m pip install playwright` 和 `python -m playwright install chromium`（部分旧测试可能有特定 Chromium 路径，见对应脚本）；然后运行 `python3 tests/run_regression.py`。桌面测试不能替代 Android 编译和真机验收。

## 5. 发布签名

调试签名不用于正式分发。只有通过本地正式密钥签名及合规检查才可公开 APK。设置 `SHUHENG_KEYSTORE`（绝对路径）、`SHUHENG_STORE_PASSWORD`、`SHUHENG_KEY_ALIAS`、`SHUHENG_KEY_PASSWORD`，再执行 `python3 tools/build_native.py --release --expected-cert <证书SHA256>`（将占位符替换成64位十六进制证书指纹）。绝对不要提交这些值、密钥文件或含有它们的配置。GitHub Actions 在全部检查成功后上传调试 APK 及 SHA-256 为测试产物，保留 14 天，不创建正式 Release。正式发布签名可使用交互脚本 `python3 tools/release_local.py`（Windows：`py -3 tools/release_local.py`），密码仅从本次终端交互读取。完整步骤见 [发布指南](docs/RELEASING.md)。

与原安装签名不同的 APK 无法直接覆盖升级，先确认完整备份与恢复流程。详见 `docs/RELEASE_1_0_0.md`。

## 6. Windows HTTPS 证书异常

若 Python 报 `CERTIFICATE_VERIFY_FAILED`，检查系统时间、根证书与代理拦截设置。不要关闭 TLS 校验。已验证的三个缓存文件可按第 3 节放入当前工程，无须保留 223 或 5.1。Gradle、JDK、SDK 应位于独立工具目录，环境变量不得依赖已删除的旧工程。
