#!/usr/bin/env python3
"""Build the unified reader resource map from editable, local source files."""
import hashlib
import json
import os
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEST = ROOT / 'app/src/main/assets/reader'
MENU_MODULES = ('mobile_menu.js', 'reader_palette.js', 'advanced_settings.js', 'secondary_menu.js', 'highlight_palette.js')


def prune(dest, keep):
    """Remove only generated, unreferenced content-addressed resource payloads."""
    count = 0
    for path in dest.iterdir():
        if path.is_file() and re.fullmatch(r'[0-9a-f]{64}\.bin', path.name) and path.name not in keep:
            path.unlink()
            count += 1
    return count


def prepare(root=ROOT):
    tools = root / 'tools'
    dest = root / 'app/src/main/assets/reader'
    dest.mkdir(parents=True, exist_ok=True)
    entries = {
        '/continuous-reader': ('text/html', (tools / 'continuous_reader.html').read_bytes()),
        '/continuous-reader.js': ('text/javascript', (tools / 'continuous_reader.js').read_bytes()),
        '/reader-menu.js': ('text/javascript', b'\n'.join((tools / name).read_bytes() for name in MENU_MODULES)),
    }
    routes = {}
    for path, (mime, data) in entries.items():
        name = hashlib.sha256(data).hexdigest() + '.bin'
        temp = dest / (name + '.tmp')
        temp.write_bytes(data)
        os.replace(temp, dest / name)
        routes[path] = {'mime': mime, 'file': name}
    temp = dest / 'routes.json.tmp'
    temp.write_bytes((json.dumps(routes, ensure_ascii=False, indent=2) + '\n').encode('utf-8'))
    os.replace(temp, dest / 'routes.json')
    removed = prune(dest, {r['file'] for r in routes.values()})
    print(f'Prepared {len(routes)} unified reader routes; removed {removed} unreferenced payloads.')


if __name__ == '__main__':
    prepare()
