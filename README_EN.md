# Shuheng · 书衡

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="Shuheng icon">

[中文](README.md) | [Build guide (Chinese)](BUILD.md) | [Roadmap](ROADMAP.md)

Shuheng is a lightweight Android ebook reader and textual research tool. It began as an experimental Android port of the Calibre 8.8.0 reader and has grown into an independent library, dual-book reading, quotation and personal corpus application. It is an unofficial project and is not affiliated with Calibre.

## Features

- Local library, metadata, managed or referenced books, reading records and backups.
- EPUB, TXT, FB2, PDF, AZW3, MOBI and DjVu reading, with format-specific limitations.
- Pagination, scrolling, typography, bookmarks, highlights, notes and footnote popups.
- Split-screen reading with approximate range-based synchronization and manual calibration.
- Cross-book full-text search, quotation management and export.
- Personal corpora with whole books, chapters, text ranges, PDF page ranges, exclusions and standalone texts.

Data is stored locally; optional web lookup sends requests to the selected lookup service. No large language models are required. The Android application currently targets ARM64 and requires Android 8.0 or later. PDF text features require Android 15 or later and an accessible text layer. OCR and semantic sentence alignment are not implemented.

## Build and status

Source version 1.1.2 (165), package `org.shuheng.reader`, database schema 3. Install JDK 17, Python 3, Gradle 8.9, SDK 35, Build Tools 35.0.0, NDK 27.2.12479018 and CMake 3.22.1. See [BUILD.md](BUILD.md). Version 1.1.1 passed the maintainer’s 40 device acceptance checks, GitHub Linux CI and a Windows build with cached dependencies. Version 1.1.2 revises home navigation and release preparation; its own device acceptance remains pending. Signed APKs, once published, are available from [GitHub Releases](https://github.com/131222789/Shuheng/releases). CI debug artifacts are for testing only. See [release guide](docs/RELEASING.md).

Application license: GNU GPL v3. Exact corresponding source and applicable third-party redistribution conditions must accompany distributed APKs. Third-party components retain their respective licenses. See [LICENSE](LICENSE), [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [release review](docs/OPEN_SOURCE_REVIEW.md).
