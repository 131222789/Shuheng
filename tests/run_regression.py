#!/usr/bin/env python3
"""RC6 desktop regression suite. Does not replace Android build/device testing."""
import argparse
from pathlib import Path
import os
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app/src/main/java'
PACKAGE = 'org.calibreport.probe.'
BROWSER = {"v102_sync_browser_test.py", "v101_fb2_footnotes_test.py", "rc613_special_layout_browser_test.py", "rc611_pagination_browser_test.py", "rc612_reader_auxiliary_browser_test.py", "rc6_virtual_search_browser_test.py", "rc53_reader_index_marks_test.py", "rc51_search_toc_browser_test.py", "rc5_large_reader_browser_test.py", "rc43_presets_browser_test.py", "rc311_selection_toolbar_test.py", "rc41_settings_test.py", "stage116_ui_style_test.py", "stage123_split_browser_test.py", "stage130_quote_browser_test.py", "stage133_ranges_test.py"}

def run(args):
    subprocess.run([str(x) for x in args], cwd=ROOT, check=True)

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--skip-browser', action='store_true', help='Skip tests that require Playwright and Chromium')
    a = p.parse_args()
    with tempfile.TemporaryDirectory(prefix='shuheng-regression-') as tmp:
        tmp = Path(tmp)
        (tmp / 'samples').mkdir()
        java_tests = sorted((ROOT / 'tests/java').glob('*.java'))
        run(['javac', '-encoding', 'UTF-8', '-sourcepath', JAVA, '-d', tmp, *java_tests])
        for f in java_tests:
            if f.name == "TestResearchStorage.java": continue
            print('TEST', f.name, flush=True)
            run(['java', '-cp', tmp, PACKAGE + f.stem, tmp / 'samples'])
    for f in sorted((ROOT / 'tests/python').glob('*.py')):
        if a.skip_browser and f.name in BROWSER:
            print('SKIP browser:', f.name, flush=True)
            continue
        print('TEST', f.name, flush=True)
        run([sys.executable, f])
    print('Desktop regression suite passed' + (' (browser skipped)' if a.skip_browser else ''), flush=True)

if __name__ == '__main__': main()
