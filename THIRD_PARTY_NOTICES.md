# 第三方组件及许可证（来源与分发说明）

本仓库中的 GPL-3.0 授权不改变上游组件的许可。以下信息依据收到的 1.1.1 工程及其中的上游源包和版权声明。完整许可文本位于 `app/src/main/assets/third_party_licenses/` 与 `app/src/main/assets/reader_fonts/`。

| 组件 | 版本 / 来源 | 许可及注意事项 |
|---|---|---|
| Calibre | 8.8.0；https://github.com/kovidgoyal/calibre | GPL v3；逐文件确认移植/改写来源、原版权声明、适用的具体许可版本。 |
| libmobi | 0.12，commit `85dcfe803fc2a21020ddcf15c3eb66b93d388add`；https://github.com/bfabiszewski/libmobi | LGPL-3.0-or-later（以具体文件原始声明为准）；保留上游 COPYING/AUTHORS，核实共享库替换与重新链接要求。 |
| DjVuLibre | 3.5.30；https://djvu.sourceforge.net/ | GPL-2.0-or-later（以具体文件原始声明为准）；保留 COPYING/COPYRIGHT/AUTHORS。书衡的 CMake 构建中会生成修改过的 ddjvuapi.cpp，生成规则是对应源码的一部分。 |
| Source Han Serif | Adobe 思源宋体 CN VF，字体内部版本 2.003；https://github.com/adobe-fonts/source-han-serif/tree/2.003R | SIL OFL 1.1；保留原始版权、保留字体名称和许可。上传工程 OFL 文本年份与字体内部版权年份不同，需要核对 2.003R 对应通知。 |

固定原生源包校验值：

- libmobi ZIP: `4ab599341cfbff6f474fd32daa2e666137ffd1cb48e805b151d6b079bd3b7785`
- DjVuLibre TAR.GZ: `ee5e457d4cfebe566f94b99e5e3d3cc7f5c79ddb741c2ac2ba2e456f00329644`

源包获取地址由 `tools/prepare_azw3.py`、`tools/prepare_djvu.py` 固定。本次对上传的两套解压源码逐文件比对，除 `.shuheng-source-sha256` 的换行不同外，与重新解包的源文件相同。为避免重复提交及不必要的上游测试文献，将下载缓存与解压目录排除在 Git 仓库之外；仍须保存在本地发布档案中。正式发布 APK 时必须提供其精确对应源码、修改及必要构建脚本，并满足 GPL/LGPL 的适用要求。仅链接上游仓库不自动构成合规。

维护者已确认公开源码审查通过。上述来源及通知核对事项作为历史审查记录保留；首次公开 APK 前应保存具体授权与对应源码材料，核实适用的分发条件。此文档为工程核查记录，非法律合规结论。
