"""Pinned libmobi source preparation and Android SDK discovery."""
import hashlib
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import stat
import tempfile
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]
COMMIT = '85dcfe803fc2a21020ddcf15c3eb66b93d388add'
URL = 'https://codeload.github.com/bfabiszewski/libmobi/zip/' + COMMIT
NDK = '27.2.12479018'
CMAKE = '3.22.1'
LIMIT = 128 * 1024 * 1024
DEPS = ROOT / 'third_party' / 'native-formats'


def sha(path):
    h = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()


def download(path):
    path.parent.mkdir(parents=True, exist_ok=True)
    partial = path.with_suffix('.download')
    try:
        with urllib.request.urlopen(URL, timeout=45) as src, partial.open('wb') as dst:
            total = 0
            while True:
                block = src.read(1024 * 1024)
                if not block:
                    break
                total += len(block)
                if total > LIMIT:
                    raise ValueError('Source download exceeds safety limit')
                dst.write(block)
        partial.replace(path)
    finally:
        partial.unlink(missing_ok=True)


def extract_source(archive, dest, expected_sha=None):
    if archive.stat().st_size > LIMIT:
        raise ValueError('Source archive too large')
    digest = sha(archive)
    if expected_sha and digest.lower() != expected_sha.lower():
        raise ValueError('Source SHA256 mismatch')
    if dest.exists():
        marker = dest / '.shuheng-source-sha256'
        if marker.is_file() and marker.read_text().strip() == digest and (dest / 'src/mobi.h').is_file() and (dest / 'CMakeLists.txt').is_file():
            print('Reusing extracted source:', digest, flush=True)
            return digest
        raise ValueError('Existing source differs; move it aside before retrying: ' + str(dest))
    dest.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='libmobi-', dir=dest.parent) as tmp:
        stage = Path(tmp) / 'source'
        stage.mkdir()
        with zipfile.ZipFile(archive) as z:
            infos = z.infolist()
            if len(infos) > 12000 or sum(i.file_size for i in infos) > LIMIT:
                raise ValueError('Source ZIP expansion limit exceeded')
            seen = set()
            top = 'libmobi-' + COMMIT
            for i in infos:
                parts = i.filename.rstrip('/').split('/')
                if not parts or parts[0] != top or any(not p or p in ('.', '..') or '\\' in p or ':' in p for p in parts):
                    raise ValueError('Unexpected or unsafe source ZIP path: ' + i.filename)
                if stat.S_ISLNK(i.external_attr >> 16):
                    raise ValueError('Symlink in source archive')
                if len(parts) == 1:
                    if not i.is_dir():
                        raise ValueError('Invalid source root')
                    continue
                rel = PurePosixPath(*parts[1:])
                key = str(rel).casefold()
                if key in seen:
                    raise ValueError('Duplicate source ZIP path')
                seen.add(key)
                out = stage.joinpath(*rel.parts)
                if i.is_dir():
                    out.mkdir(parents=True, exist_ok=True)
                else:
                    out.parent.mkdir(parents=True, exist_ok=True)
                    with z.open(i) as src, out.open('xb') as dst:
                        shutil.copyfileobj(src, dst, 65536)
        for name in ('CMakeLists.txt', 'src/CMakeLists.txt', 'src/mobi.h', 'configure.ac'):
            if not (stage / name).is_file():
                raise ValueError('Source archive missing ' + name)
        if 'AC_INIT([libmobi], [0.12])' not in (stage / 'configure.ac').read_text(encoding='utf-8'):
            raise ValueError('Unexpected libmobi version')
        (stage / '.shuheng-source-sha256').write_text(digest + '\n', encoding='ascii')
        stage.rename(dest)
    print('Source SHA256:', digest, flush=True)
    return digest


def sdk_path(root=ROOT):
    props = root / 'local.properties'
    if props.is_file():
        for line in props.read_text(encoding='utf-8-sig').splitlines():
            m = re.match(r'^\s*sdk\.dir\s*[=:]\s*(.+?)\s*$', line)
            if m:
                # Java property escaping from Android Studio, plus forward slash paths.
                p = Path(m.group(1).replace('\\:', ':').replace('\\\\', '\\').replace('\\ ', ' ')).expanduser()
                return p if p.is_absolute() else root / p
    for key in ('ANDROID_HOME', 'ANDROID_SDK_ROOT'):
        if os.environ.get(key):
            return Path(os.environ[key]).expanduser()
    if os.environ.get('LOCALAPPDATA'):
        return Path(os.environ['LOCALAPPDATA']) / 'Android' / 'Sdk'
    raise ValueError('Android SDK not found; set sdk.dir in local.properties')


def missing_tools(sdk):
    exe = '.exe' if os.name == 'nt' else ''
    return [name for name, path in (
        ('platforms;android-35', sdk / 'platforms/android-35/android.jar'),
        ('ndk;' + NDK, sdk / 'ndk' / NDK / 'build/cmake/android.toolchain.cmake'),
        ('cmake;' + CMAKE, sdk / 'cmake' / CMAKE / 'bin' / ('cmake' + exe)),
    ) if not path.is_file()]
