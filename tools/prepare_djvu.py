#!/usr/bin/env python3
"""Prepare the pinned DjVuLibre source release for the unified app."""
import os
from pathlib import Path
import re
import shutil
import tarfile
import tempfile
import urllib.request
import prepare_azw3 as common

VERSION = '3.5.30'
TOP = 'djvulibre-' + VERSION
URL = 'https://downloads.sourceforge.net/project/djvu/DjVuLibre/' + VERSION + '/' + TOP + '.tar.gz'
DIGEST = 'ee5e457d4cfebe566f94b99e5e3d3cc7f5c79ddb741c2ac2ba2e456f00329644'
LIMIT = 128 * 1024 * 1024
REQUIRED = ('libdjvu/Makefile.am', 'libdjvu/ddjvuapi.h', 'libdjvu/ddjvuapi.cpp', 'config/config.h.in', 'COPYING')


def download(path):
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='djvu-download-', dir=path.parent) as tmp:
        part = Path(tmp) / 'source.tar.gz'
        with urllib.request.urlopen(URL, timeout=45) as src, part.open('wb') as dst:
            if not src.geturl().startswith('https://'):
                raise ValueError('Non-HTTPS download redirect')
            total = 0
            while True:
                block = src.read(65536)
                if not block:
                    break
                total += len(block)
                if total > LIMIT:
                    raise ValueError('Source download exceeds limit')
                dst.write(block)
        if common.sha(part) != DIGEST:
            raise ValueError('Downloaded DjVuLibre SHA256 mismatch')
        part.replace(path)


def safe_part(p):
    return bool(p and p not in ('.', '..') and not p.endswith((' ', '.'))
                and not re.search(r'[\\:<>"|?*\x00-\x1f]', p)
                and not re.fullmatch(r'(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\..*)?', p, re.I))


def extract_source(archive, dest, expected=DIGEST):
    if archive.stat().st_size > LIMIT or common.sha(archive) != expected:
        raise ValueError('DjVuLibre source size or SHA256 mismatch')
    if dest.exists():
        marker = dest / '.shuheng-source-sha256'
        if marker.is_file() and marker.read_text().strip() == expected and all((dest / p).is_file() for p in REQUIRED):
            print('Reusing extracted DjVuLibre source')
            return
        raise ValueError('Existing DjVuLibre source differs; move it aside before retrying')
    dest.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='djvu-source-', dir=dest.parent) as tmp:
        stage = Path(tmp) / 'source'
        stage.mkdir()
        total = 0
        seen = set()
        with tarfile.open(archive, 'r:gz') as tar:
            for idx, entry in enumerate(tar):
                if idx >= 12000:
                    raise ValueError('Too many archive entries')
                parts = entry.name.rstrip('/').split('/')
                # macOS tar may include AppleDouble metadata alongside the root
                # or source files. Never extract these entries. Keep checksum,
                # path, type, duplicate and expansion checks for all entries.
                valid_parts = all(safe_part(p) for p in parts)
                metadata = valid_parts and (
                    parts == ['._' + TOP] or
                    (parts[0] == TOP and len(parts) > 1 and
                     parts[-1].startswith('._')))
                if not valid_parts or (parts[0] != TOP and not metadata):
                    raise ValueError('Unsafe source path: ' + entry.name)
                if not (entry.isdir() or entry.isfile()) or entry.issparse():
                    raise ValueError('Unsupported source archive entry: ' + entry.name)
                if metadata:
                    if not entry.isfile() or not safe_part(parts[-1][2:]):
                        raise ValueError('Invalid AppleDouble entry: ' + entry.name)
                    with tar.extractfile(entry) as src:
                        if src.read(4) != b'\x00\x05\x16\x07':
                            raise ValueError('Invalid AppleDouble header: ' + entry.name)
                    rel = 'metadata:' + '/'.join(parts).casefold()
                    if rel in seen:
                        raise ValueError('Duplicate archive entry')
                    seen.add(rel)
                    total += entry.size
                    if total > LIMIT:
                        raise ValueError('Source expansion limit exceeded')
                    print('Skipping AppleDouble metadata:', entry.name)
                    continue
                if len(parts) == 1 and not entry.isdir():
                    raise ValueError('Invalid source root')
                rel = '/'.join(parts[1:]).casefold()
                if rel in seen:
                    raise ValueError('Duplicate archive entry')
                seen.add(rel)
                total += entry.size
                if total > LIMIT:
                    raise ValueError('Source expansion limit exceeded')
                out = stage.joinpath(*parts[1:])
                if entry.isdir():
                    out.mkdir(parents=True, exist_ok=True)
                else:
                    out.parent.mkdir(parents=True, exist_ok=True)
                    with tar.extractfile(entry) as src, out.open('xb') as dst:
                        shutil.copyfileobj(src, dst, 65536)
        if not all((stage / p).is_file() for p in REQUIRED):
            raise ValueError('Incomplete DjVuLibre source release')
        (stage / '.shuheng-source-sha256').write_text(expected + '\n', encoding='ascii')
        stage.rename(dest)
    print('Verified DjVuLibre source SHA256:', expected)
