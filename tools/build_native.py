#!/usr/bin/env python3
"""Prepare both native decoders and build the unified ARM64 Shuheng app.
Python 3.8+. No device installation.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import sys
import tarfile
import tempfile
import zipfile
import urllib.request

import prepare_azw3 as azw
import prepare_djvu as djvu
from prepare_assets import prepare as prepare_reader_assets, prune as prune_reader_assets

PACKAGE = 'org.shuheng.reader'
VERSION = '1.1.2'
CODE = 165
MOBI_DIGEST = '4ab599341cfbff6f474fd32daa2e666137ffd1cb48e805b151d6b079bd3b7785'
BUILD_TOOLS = '35.0.0'
GRADLE_VERSION = '8.9'
FONT_URL = 'https://raw.githubusercontent.com/adobe-fonts/source-han-serif/2.003R/Variable/WOFF2/TTF/Subset/SourceHanSerifCN-VF.ttf.woff2'
EXPECTED = {'libmobi.so', 'libshuheng_azw3.so', 'libdjvulibre.so', 'libshuheng_djvu.so'}
SYSTEM = {'libc.so', 'libm.so', 'libdl.so', 'liblog.so', 'libz.so', 'libandroid.so', 'libjnigraphics.so', 'libatomic.so'}
REQUIRED_LINKS = {'libshuheng_azw3.so': 'libmobi.so', 'libshuheng_djvu.so': 'libdjvulibre.so'}
OUTPUT = 'shuheng-1.1.2-debug-arm64.apk'
RELEASE_OUTPUT = 'shuheng-1.1.2-release-arm64.apk'

# Original Adobe distributed webfonts and their unmodified OFL notices.
BUNDLED_FONT_DIGESTS = {
    'SourceHanSerifCN-VF.ttf.woff2': '556749ba783b148fa1f48644e8883e5b9351f01abd0d1faad0ba24a21185e76a',
    'OFL-SourceHanSerif.txt': '9ff5bb567e1b92c801fc1069e5fbf992ff8efccacb9db94e5959a5b3ba9bb903',
}


def capture(args):
    return subprocess.check_output([str(a) for a in args], text=True, encoding='utf-8', errors='replace', stderr=subprocess.STDOUT)


def validate_project(root):
    gradle = (root / 'app/build.gradle').read_text(encoding='utf-8')
    for key, value in [('applicationId', PACKAGE), ('versionName', VERSION)]:
        if not re.search(r"(?m)^\s*" + key + r"\s+['\"]" + re.escape(value) + r"['\"]\s*$", gradle):
            raise ValueError('Wrong unified project or version: ' + key + '; use the matching complete source project.')
    if not re.search(r'(?m)^\s*versionCode\s+' + str(CODE) + r'\s*$', gradle):
        raise ValueError('Wrong unified versionCode')


def build_locations(root, previous=None):
    """Reuse toolchain files read-only; Gradle project cwd remains root."""
    previous = previous.resolve() if previous else None
    if previous == root.resolve():
        raise ValueError('Reuse project must be separate from the current project')
    binary = 'gradle.bat' if os.name == 'nt' else 'gradle'
    candidates = []
    if os.environ.get('SHUHENG_GRADLE_HOME'):
        candidates.append(Path(os.environ['SHUHENG_GRADLE_HOME']) / 'bin' / binary)
    candidates.append(root / '.build-tools' / ('gradle-' + GRADLE_VERSION) / 'bin' / binary)
    if previous:
        candidates.append(previous / '.build-tools' / ('gradle-' + GRADLE_VERSION) / 'bin' / binary)
    on_path = shutil.which(binary)
    if on_path:
        candidates.append(Path(on_path))
    gradle = next((p.resolve() for p in candidates if p.is_file()), None)
    if gradle is None:
        raise ValueError('Gradle 8.9 not found. Install Gradle 8.9 and add it to PATH, or set SHUHENG_GRADLE_HOME (see BUILD.md).')
    info = capture([gradle, '--version'])
    if not re.search(r'(?m)^Gradle ' + re.escape(GRADLE_VERSION) + r'\s*$', info):
        raise ValueError('Expected Gradle ' + GRADLE_VERSION + ': ' + str(gradle))
    sdk_root = root
    if not (root / 'local.properties').is_file() and previous and (previous / 'local.properties').is_file():
        sdk_root = previous
    return gradle, azw.sdk_path(sdk_root).resolve()


def hydrate_fonts(root, previous=None):
    """Reuse exact local font or fetch the pinned upstream release; never replace a mismatching local file."""
    if previous is not None and previous.resolve() == root.resolve():
        raise ValueError('Reuse project must be separate from the current project')
    rel = Path('app/src/main/assets/reader_fonts')
    for name, digest in BUNDLED_FONT_DIGESTS.items():
        dest = root / rel / name
        if dest.is_file():
            if azw.sha(dest) != digest:
                raise ValueError('Existing font resource SHA256 mismatch: ' + str(dest))
            continue
        source = previous / rel / name if previous else None
        if source is not None and source.is_file():
            reuse_archive(source, dest, digest)
            continue
        if name != 'SourceHanSerifCN-VF.ttf.woff2':
            raise ValueError('Missing tracked OFL notice: ' + str(dest))
        dest.parent.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(prefix='font-download-', dir=dest.parent) as tmp:
            pending = Path(tmp) / name
            print('Downloading pinned Source Han Serif 2.003R...', flush=True)
            with urllib.request.urlopen(FONT_URL, timeout=60) as src, pending.open('wb') as out:
                if not src.geturl().startswith('https://'):
                    raise ValueError('Non-HTTPS font download redirect')
                total = 0
                while True:
                    chunk = src.read(65536)
                    if not chunk:
                        break
                    total += len(chunk)
                    if total > 32 * 1024 * 1024:
                        raise ValueError('Font download exceeds size limit')
                    out.write(chunk)
            if azw.sha(pending) != digest:
                raise ValueError('Downloaded font SHA256 mismatch. See BUILD.md for local asset recovery.')
            pending.replace(dest)


def reader_assets(root):
    """Validate the bundled routes, payload hashes and editable reader source parity."""
    base = root / 'app/src/main/assets/reader'
    raw = (base / 'routes.json').read_bytes()
    routes = json.loads(raw)
    required = {'/continuous-reader', '/continuous-reader.js', '/reader-menu.js'}
    if not isinstance(routes, dict) or set(routes) != required:
        raise ValueError('Wrong unified reader route set; run prepare_assets.cmd')
    files = {'routes.json': raw}
    for key, route in routes.items():
        name = route.get('file') if isinstance(route, dict) else None
        if not isinstance(name, str) or not re.fullmatch(r'[0-9a-f]{64}\.bin', name):
            raise ValueError('Invalid reader resource name: ' + str(key))
        if name not in files:
            data = (base / name).read_bytes()
            if hashlib.sha256(data).hexdigest() != name[:-4]:
                raise ValueError('Reader resource SHA256 mismatch: ' + name)
            files[name] = data
    for key, source in [('/continuous-reader', 'continuous_reader.html'), ('/continuous-reader.js', 'continuous_reader.js')]:
        if files[routes[key]['file']] != (root / 'tools' / source).read_bytes():
            raise ValueError('Reader source and packaged asset differ: ' + key)
    menu_modules = ('mobile_menu.js', 'reader_palette.js', 'advanced_settings.js', 'secondary_menu.js', 'highlight_palette.js')
    menu_source = b'\n'.join((root / 'tools' / name).read_bytes() for name in menu_modules)
    if files[routes['/reader-menu.js']['file']] != menu_source:
        raise ValueError('Reader source and packaged asset differ: /reader-menu.js')
    print('Verified reader assets: ' + str(len(routes)) + ' routes.', flush=True)
    return files


def remove_retired_fonts(root):
    # Cumulative overlays cannot delete files by themselves. Only these exact
    # former bundled assets are removed, never user-imported fonts.
    assets = root / 'app/src/main/assets/reader_fonts'
    for name in ('SourceHanSansCN-VF.ttf.woff2', 'OFL-SourceHanSans.txt'):
        (assets / name).unlink(missing_ok=True)


def verify_bundled_fonts(root):
    assets = root / 'app/src/main/assets/reader_fonts'
    for name, digest in BUNDLED_FONT_DIGESTS.items():
        file = assets / name
        if not file.is_file() or azw.sha(file) != digest:
            raise ValueError('Bundled font asset missing or SHA256 mismatch: ' + name)


def verify_packaged_reader(apk, root):
    files = reader_assets(root)
    with zipfile.ZipFile(apk) as z:
        if any(n in z.namelist() for n in ('assets/reader_fonts/SourceHanSansCN-VF.ttf.woff2', 'assets/reader_fonts/OFL-SourceHanSans.txt')):
            raise ValueError('Retired bundled sans font still present in APK')
        packed = {n[len('assets/reader/'):] for n in z.namelist() if re.fullmatch(r'assets/reader/[0-9a-f]{64}\.bin', n)}
        if packed != set(files) - {'routes.json'}:
            raise ValueError('Unexpected or missing reader payloads in APK')
        for name, expected in files.items():
            entry = 'assets/reader/' + name
            if z.namelist().count(entry) != 1 or z.read(entry) != expected:
                raise ValueError('APK reader resource missing or differs: ' + entry)
        for name, digest in BUNDLED_FONT_DIGESTS.items():
            entry = 'assets/reader_fonts/' + name
            if z.namelist().count(entry) != 1 or hashlib.sha256(z.read(entry)).hexdigest() != digest:
                raise ValueError('APK bundled font asset missing or differs: ' + entry)
    print('APK reader resources and bundled fonts verified.', flush=True)


def reuse_archive(source, dest, digest):
    """Reuse the previously verified archive, not arbitrary extracted files or build caches."""
    if dest.is_file():
        if azw.sha(dest) != digest:
            raise ValueError('Cached source SHA256 mismatch: ' + str(dest))
        return
    if not source.is_file():
        raise ValueError('Previous source archive missing: ' + str(source))
    if source.stat().st_size > azw.LIMIT or azw.sha(source) != digest:
        raise ValueError('Reuse source SHA256 mismatch or oversized: ' + str(source))
    dest.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='reuse-', dir=dest.parent) as tmp:
        pending = Path(tmp) / dest.name
        shutil.copyfile(source, pending)
        if azw.sha(pending) != digest:
            raise ValueError('Copied archive SHA256 mismatch')
        pending.replace(dest)
    print('Reused source archive:', dest, flush=True)


def prepare_sources(args, deps):
    for explicit in (args.azw3_archive, args.djvu_archive):
        if explicit is not None and not explicit.is_file():
            raise ValueError('Local archive not found: ' + str(explicit))
    mobi_archive = args.azw3_archive or deps / 'downloads' / ('libmobi-' + azw.COMMIT + '.zip')
    djvu_archive = args.djvu_archive or deps / 'downloads' / (djvu.TOP + '.tar.gz')
    if args.reuse_from:
        previous = args.reuse_from.resolve() / 'third_party/native-formats/downloads'
        if args.azw3_archive is None and not mobi_archive.is_file() and (previous / mobi_archive.name).is_file():
            reuse_archive(previous / mobi_archive.name, mobi_archive, MOBI_DIGEST)
        if args.djvu_archive is None and not djvu_archive.is_file() and (previous / djvu_archive.name).is_file():
            reuse_archive(previous / djvu_archive.name, djvu_archive, djvu.DIGEST)
    if not mobi_archive.is_file():
        azw.download(mobi_archive)
    mobi_sha = azw.extract_source(mobi_archive, deps / 'src/libmobi-0.12', MOBI_DIGEST)
    if not djvu_archive.is_file():
        djvu.download(djvu_archive)
    djvu.extract_source(djvu_archive, deps / 'src' / djvu.TOP)
    print('Source archives prepared: libmobi=' + mobi_sha + ' DjVuLibre=' + djvu.DIGEST, flush=True)


def install_notices(root, deps):
    """Package upstream license and copyright notices from the pinned source trees."""
    target = root / 'app/src/main/assets/third_party_licenses'
    target.mkdir(parents=True, exist_ok=True)
    for label, source in [('libmobi', deps / 'src/libmobi-0.12'), ('DjVuLibre', deps / 'src' / djvu.TOP)]:
        matches = []
        for p in sorted(source.iterdir()):
            if p.is_file() and p.name.upper().startswith(('COPYING', 'COPYRIGHT', 'LICENSE', 'LICENCE', 'NOTICE', 'AUTHORS')) and p.stat().st_size <= 2*1024*1024:
                matches.append(p)
        if not any(p.name.upper().startswith(('COPYING','LICENSE','LICENCE')) for p in matches):
            raise ValueError('Upstream license missing: ' + label)
        for p in matches:
            (target / (label + '-' + p.name)).write_bytes(p.read_bytes().replace(b'\r\n', b'\n'))
    print('Packaged upstream native license notices.', flush=True)


def find_tools(sdk):
    exe = '.exe' if os.name == 'nt' else ''
    bt = sdk / 'build-tools' / BUILD_TOOLS
    readelfs = sorted((sdk / 'ndk' / azw.NDK / 'toolchains/llvm/prebuilt').glob('*/bin/llvm-readelf' + exe))
    readelf = next((p for p in readelfs if p.is_file()), None)
    aapt, zipalign = bt / ('aapt' + exe), bt / ('zipalign' + exe)
    missing = azw.missing_tools(sdk)
    if not aapt.is_file() or not zipalign.is_file():
        missing.append('build-tools;' + BUILD_TOOLS)
    if readelf is None and 'ndk;' + azw.NDK not in missing:
        missing.append('ndk;' + azw.NDK)
    return missing, readelf, aapt, zipalign


def verify_elf(path, readelf):
    with path.open('rb') as f:
        h = f.read(64)
    if len(h) < 64 or h[:6] != b'\x7fELF\x02\x01' or struct.unpack_from('<HH', h, 16) != (3, 183):
        raise ValueError('Not an AArch64 shared ELF: ' + path.name)
    # readelf is from the pinned NDK; wide output avoids line-wrapped segments.
    output = capture([readelf, '-W', '-l', '-d', path])
    sonames = re.findall(r'\(SONAME\).*?\[([^\]]+)\]', output)
    if sonames != [path.name]:
        raise ValueError('Unexpected DT_SONAME for ' + path.name + ': ' + str(sonames))
    loads = [line.strip().split() for line in output.splitlines() if line.strip().startswith('LOAD ')]
    if not loads:
        raise ValueError('Missing LOAD segments: ' + path.name)
    for fields in loads:
        try:
            offset, virtual, align = int(fields[1], 0), int(fields[2], 0), int(fields[-1], 0)
        except (ValueError, IndexError):
            raise ValueError('Unrecognized LOAD segment in ' + path.name)
        if align < 16384 or align & (align-1) or (offset - virtual) % 16384:
            raise ValueError('ELF LOAD segment not 16 KiB compatible: ' + path.name)
    return set(re.findall(r'\(NEEDED\).*?\[([^\]]+)\]', output))


def verify_signature(apk, signer, aapt, expected=None, release=False):
    info = capture([signer, 'verify', '--verbose', '--print-certs', apk])
    certs = re.findall(r'Signer #\d+ certificate SHA-256 digest:\s*([0-9a-fA-F]{64})', info)
    if len(certs) != 1:
        raise ValueError('Expected exactly one APK signing certificate')
    if expected and certs[0].lower() != expected.lower():
        raise ValueError('APK signer does not match expected certificate; refusing publication')
    if release and 'application-debuggable' in capture([aapt, 'dump', 'badging', apk]):
        raise ValueError('Release APK is debuggable')
    print('Verified APK signer SHA-256: ' + certs[0], flush=True)


def verify_apk(apk, readelf, aapt, zipalign):
    badging = capture([aapt, 'dump', 'badging', apk])
    package_line = next((line for line in badging.splitlines() if line.startswith('package: ')), '')
    attrs = dict(re.findall(r"(\w+)='([^']*)'", package_line))
    if (attrs.get('name'), attrs.get('versionCode'), attrs.get('versionName')) != (PACKAGE, str(CODE), VERSION):
        raise ValueError('Wrong APK identity/version: ' + package_line)
    with zipfile.ZipFile(apk) as z, tempfile.TemporaryDirectory(prefix='shuheng-apk-') as tmp:
        for label in ('libmobi', 'DjVuLibre'):
            if not any(n.startswith('assets/third_party_licenses/' + label + '-') and n.split('/')[-1][len(label)+1:].upper().startswith(('COPYING','LICENSE','LICENCE')) for n in z.namelist()):
                raise ValueError('APK missing upstream license: ' + label)
        libs = {}
        for entry in z.infolist():
            if not entry.filename.startswith('lib/') or entry.is_dir():
                continue
            parts = entry.filename.split('/')
            if len(parts) != 3 or parts[1] != 'arm64-v8a' or not re.fullmatch(r'lib[A-Za-z0-9_+.-]+\.so', parts[2]):
                raise ValueError('Unexpected APK native entry: ' + entry.filename)
            name = parts[2]
            if entry.compress_type != zipfile.ZIP_STORED:
                raise ValueError('Native library is not stored uncompressed: ' + name)
            if name in libs or entry.file_size > 128 * 1024 * 1024:
                raise ValueError('Duplicate or oversized native library: ' + name)
            libs[name] = entry
        if not EXPECTED.issubset(libs):
            raise ValueError('APK missing: ' + ', '.join(sorted(EXPECTED - libs.keys())))
        for name, entry in sorted(libs.items()):
            path = Path(tmp) / name
            with z.open(entry) as src, path.open('xb') as out:
                shutil.copyfileobj(src, out, 65536)
            needed = verify_elf(path, readelf)
            if name in REQUIRED_LINKS and REQUIRED_LINKS[name] not in needed:
                raise ValueError('Bridge not linked to decoder: ' + name)
            missing = needed - libs.keys() - SYSTEM
            if missing:
                raise ValueError(name + ' unresolved DT_NEEDED: ' + ', '.join(sorted(missing)))
            if needed & SYSTEM & libs.keys():
                raise ValueError('APK shadows Android system library')
            print(name + ': NEEDED=' + ', '.join(sorted(needed)), flush=True)
        if libs.keys() & SYSTEM:
            raise ValueError('APK packages Android system library')
    print(capture([zipalign, '-c', '-P', '16', '4', apk]), end='', flush=True)
    print('APK metadata, ELF, SONAME, DT_NEEDED and ZIP alignment checks passed.', flush=True)


def clear_native_build_cache(root):
    """Force a new CMake configuration for this unified build."""
    validate_project(root)
    root = root.resolve()
    for rel in ('app/.cxx', 'app/build/intermediates/cxx'):
        path = root / rel
        if path.resolve() != path or path.is_symlink():
            raise ValueError('Refusing to clear redirected native cache: ' + str(path))
        if path.exists():
            if not path.is_dir():
                raise ValueError('Native cache is not a directory: ' + str(path))
            shutil.rmtree(path)
            print('Cleared native build cache: ' + str(path), flush=True)


def gradle_build(gradle, root, log, sdk=None, release=False):
    args = [str(gradle), '--no-daemon', '--console=plain', '--stacktrace', 'assembleRelease' if release else 'assembleDebug', '--rerun-tasks']
    print('> ' + subprocess.list2cmdline(args), flush=True)
    env = os.environ.copy()
    if sdk is not None:
        env['ANDROID_HOME'] = env['ANDROID_SDK_ROOT'] = str(sdk)
    with log.open('w', encoding='utf-8') as f, subprocess.Popen(args, cwd=root, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding='utf-8', errors='replace') as proc:
        for line in proc.stdout:
            f.write(line); f.flush()
            print(line, end='', flush=True)
        if proc.wait():
            raise subprocess.CalledProcessError(proc.returncode, args)


def main():
    p = argparse.ArgumentParser(description=__doc__)
    mode = p.add_mutually_exclusive_group()
    mode.add_argument('--prepare-only', action='store_true')
    mode.add_argument('--check-only', action='store_true', help='Check project version and bundled reader resources without Gradle or SDK')
    mode.add_argument('--verify-only', type=Path, metavar='APK')
    p.add_argument('--reuse-from', type=Path, metavar='PREVIOUS_PROJECT', help='Reuse verified source archives and available Gradle/SDK paths from a separate working project')
    p.add_argument('--release', action='store_true', help='Build non-debuggable release APK with explicitly configured signing credentials')
    p.add_argument('--expected-cert', help='Expected APK signer SHA-256 (required for release build)')
    p.add_argument('--azw3-archive', type=Path)
    p.add_argument('--djvu-archive', type=Path)
    args = p.parse_args()
    if args.expected_cert and not re.fullmatch(r'[0-9a-fA-F]{64}', args.expected_cert):
        raise ValueError('Expected signer must be a 64-digit SHA-256 without separators')
    if args.release and not args.expected_cert:
        raise ValueError('Release build or verification requires --expected-cert')
    if args.release and not args.verify_only:
        if not all(os.environ.get(k) for k in ('SHUHENG_KEYSTORE','SHUHENG_STORE_PASSWORD','SHUHENG_KEY_ALIAS','SHUHENG_KEY_PASSWORD')):
            raise ValueError('Release requires all four signing environment variables and --expected-cert')
        if not Path(os.environ['SHUHENG_KEYSTORE']).is_absolute() or not Path(os.environ['SHUHENG_KEYSTORE']).is_file():
            raise ValueError('SHUHENG_KEYSTORE must be an existing absolute file path')
    root = azw.ROOT
    if args.reuse_from is not None:
        args.reuse_from = args.reuse_from.resolve()
        if args.reuse_from == root.resolve():
            raise ValueError('Reuse project must be separate from the current project')
    print('Shuheng ' + VERSION + ' (versionCode ' + str(CODE) + ')', flush=True)
    print('Project: ' + str(root), flush=True)
    print('[1] Checking project version...', flush=True)
    validate_project(root)
    hydrate_fonts(root, args.reuse_from)
    remove_retired_fonts(root)
    if not args.verify_only:
        prepare_reader_assets(root)
    if args.check_only:
        print('[2] Checking reader resources and bundled fonts...', flush=True)
        reader_assets(root)
        verify_bundled_fonts(root)
        print('Project and bundled resources OK. APK not built.', flush=True)
        return
    if args.prepare_only:
        prepare_sources(args, azw.DEPS)
        install_notices(root, azw.DEPS)
        reader_assets(root)
        verify_bundled_fonts(root)
        return
    print('[2] Locating Android SDK and Gradle...', flush=True)
    if args.verify_only:
        sdk = azw.sdk_path(root) if not args.reuse_from or (root / 'local.properties').is_file() else azw.sdk_path(args.reuse_from.resolve())
    else:
        gradle, sdk = build_locations(root, args.reuse_from)
    print('[3] Checking reader resources and bundled fonts...', flush=True)
    reader_assets(root)
    verify_bundled_fonts(root)
    if not sdk.is_dir():
        raise ValueError('SDK directory not found: ' + str(sdk))
    missing, readelf, aapt, zipalign = find_tools(sdk)
    if missing:
        raise ValueError('Missing SDK packages: ' + ', '.join(missing) + '. Install the listed exact versions in Android Studio SDK Manager.')
    signer = sdk / 'build-tools' / BUILD_TOOLS / ('apksigner.bat' if os.name == 'nt' else 'apksigner')
    if not signer.is_file():
        raise ValueError('apksigner missing from SDK build-tools')
    if args.verify_only:
        verify_signature(args.verify_only, signer, aapt, args.expected_cert, args.release)
        verify_apk(args.verify_only, readelf, aapt, zipalign)
        verify_packaged_reader(args.verify_only, root)
        return
    for path in (gradle, root / 'app/src/main/assets/reader/routes.json', root / 'app/src/main/AndroidManifest.xml'):
        if not path.is_file():
            raise ValueError('Required project file missing: ' + str(path))
    removed = prune_reader_assets(root / 'app/src/main/assets/reader', set(reader_assets(root)) - {'routes.json'})
    print('Removed ' + str(removed) + ' unreferenced reader payloads.', flush=True)
    output = root / 'native-output'
    output.mkdir(exist_ok=True)
    # Remove ONLY the previous named verified output, never user data.
    output_name = RELEASE_OUTPUT if args.release else OUTPUT
    published = output / output_name
    digest_file = output / (output_name + '.sha256')
    published.unlink(missing_ok=True)
    digest_file.unlink(missing_ok=True)
    (output / 'gradle-native.log').unlink(missing_ok=True)
    print('[4] Preparing native decoder sources...', flush=True)
    prepare_sources(args, azw.DEPS)
    install_notices(root, azw.DEPS)
    apk = root / ('app/build/outputs/apk/release/app-release.apk' if args.release else 'app/build/outputs/apk/debug/app-debug.apk')
    apk.unlink(missing_ok=True)  # force a fresh artifact, only inside validated unified project
    clear_native_build_cache(root)
    print('[5] Building APK with Gradle...', flush=True)
    gradle_build(gradle, root, output / 'gradle-native.log', sdk, args.release)
    print('[6] Verifying APK...', flush=True)
    verify_signature(apk, signer, aapt, args.expected_cert, args.release)
    verify_apk(apk, readelf, aapt, zipalign)
    verify_packaged_reader(apk, root)
    with tempfile.TemporaryDirectory(prefix='publish-', dir=output) as tmp:
        pending = Path(tmp) / output_name
        shutil.copyfile(apk, pending)
        digest = azw.sha(pending)
        (Path(tmp) / digest_file.name).write_text(digest + '  ' + output_name + '\n', encoding='ascii')
        pending.replace(published)
        (Path(tmp) / digest_file.name).replace(digest_file)
    print('Verified unified APK: ' + str(published), flush=True)
    print('SHA256: ' + digest + '\nNo device installation. Upgrade only with the same signing key; never uninstall the existing app to force an upgrade.', flush=True)


if __name__ == '__main__':
    try:
        main()
    except (OSError, ValueError, subprocess.CalledProcessError, tarfile.TarError, zipfile.BadZipFile) as exc:
        print('ERROR:', exc, file=sys.stderr)
        if isinstance(exc, subprocess.CalledProcessError) and exc.output:
            print(exc.output, file=sys.stderr)
        sys.exit(1)
