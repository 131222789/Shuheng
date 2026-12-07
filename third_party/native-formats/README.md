# Native format dependencies

`tools/build_native.py --prepare-only` obtains pinned libmobi 0.12 and DjVuLibre 3.5.30 source archives, verifies SHA-256 and extracts them into `src/`. The `downloads/` and `src/` directories are local caches and are ignored by Git. See ../../THIRD_PARTY_NOTICES.md for exact revisions, hashes and licensing. Android CMake adapter and patch-generation scripts are in `app/src/main/cpp/`.

Do not delete the original exact dependency archives from release records. The maintainers must provide complete corresponding source for publicly distributed builds where required.
