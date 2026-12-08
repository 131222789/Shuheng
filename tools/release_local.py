#!/usr/bin/env python3
"""Interactive local signing; does not store credentials or publish files."""
from pathlib import Path
import getpass
import os
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]


def fingerprint(value):
    value = re.sub(r'[\s:]', '', value).lower()
    if not re.fullmatch(r'[0-9a-f]{64}', value):
        raise ValueError('Expected 64 hexadecimal SHA-256 digits (colons allowed).')
    return value


def main():
    print('Local release build. Keep the keystore and passwords private. No upload.')
    path = Path(input('Keystore path (outside project): ').strip().strip('"')).expanduser().resolve()
    if not path.is_file() or ROOT in path.parents:
        raise ValueError('Use an existing keystore outside the project directory.')
    alias = input('Key alias: ').strip()
    if not alias:
        raise ValueError('Key alias is required.')
    cert = fingerprint(input('Expected certificate SHA-256 (from keytool -list -v): '))
    store = getpass.getpass('Keystore password: ')
    key = getpass.getpass('Key password (Enter = same as keystore): ') or store
    if not store or not key:
        raise ValueError('Signing passwords must not be empty.')
    env = os.environ.copy()
    env.update(SHUHENG_KEYSTORE=str(path), SHUHENG_KEY_ALIAS=alias,
               SHUHENG_STORE_PASSWORD=store, SHUHENG_KEY_PASSWORD=key)
    try:
        subprocess.run([sys.executable, str(ROOT/'tools/build_native.py'), '--release', '--expected-cert', cert], cwd=ROOT, env=env, check=True)
    finally:
        for name in ('SHUHENG_KEYSTORE','SHUHENG_KEY_ALIAS','SHUHENG_STORE_PASSWORD','SHUHENG_KEY_PASSWORD'):
            env.pop(name, None)
    print('Verified release APK produced locally. Verify installation and corresponding source before publication.')


if __name__ == '__main__':
    try:
        main()
    except (ValueError, OSError, subprocess.CalledProcessError, KeyboardInterrupt, EOFError) as exc:
        print('Release build did not complete:', exc, file=sys.stderr)
        sys.exit(1)
