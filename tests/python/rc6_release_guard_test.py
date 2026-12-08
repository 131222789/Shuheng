"""Verify release guards with mocked SDK output; no actual APK or signing keys."""
from pathlib import Path
import sys, re
from unittest.mock import patch
root=Path(__file__).resolve().parents[2];sys.path.insert(0,str(root/'tools'))
import build_native as b
b.validate_project(root);b.reader_assets(root)
assert b.CODE==165 and b.VERSION=='1.1.2'
assert b.OUTPUT=='shuheng-1.1.2-debug-arm64.apk' and b.RELEASE_OUTPUT=='shuheng-1.1.2-release-arm64.apk'
a='a'*64
cert=f'Signer #1 certificate SHA-256 digest: {a}\n'
def check_fail(outputs,expected=None,release=False):
    with patch.object(b,'capture',side_effect=outputs):
        try:b.verify_signature('apk','signer','aapt',expected,release)
        except ValueError:return
    raise AssertionError('unsafe publication accepted')
with patch.object(b,'capture',side_effect=[cert,'package: name=org.shuheng.reader']):b.verify_signature('apk','signer','aapt',a.upper(),True)
check_fail([cert],'b'*64)
check_fail([''])
check_fail([cert+'Signer #2 certificate SHA-256 digest: '+'b'*64])
check_fail([cert,'application-debuggable'],a,True)
java=root/'app/src/main/java/org/calibreport/probe';pdf=(java/'PdfReaderView.java').read_text();fixed=(java/'FixedTextSearch.java').read_text();js=(root/'tools/continuous_reader.js').read_text();epub=(java/'EpubImporter.java').read_text()
assert 'MAX_HITS' not in pdf+fixed and 'activity.searchFixedBook(key,term,exact' in pdf and 'setAdapter(results' in pdf
assert 'FLOW_CHAPTER_BYTES=BookLimits.REFLOW_CHAPTER' in epub and 'REFLOW_CHAPTER = 12 * 1024 * 1024' in (java/'BookLimits.java').read_text() and 'MAX_CHAPTER=12*1024*1024, MAX_BATCH=12*1024*1024' in js
assert 'MAX_TEXT=128*1024*1024' in (java/'MobiImporter.java').read_text()
assert 'mobi_get_text_maxsize(m)>128u*1024u*1024u' in (root/'app/src/main/cpp/azw3_bridge.c').read_text()
print('PASS release identity, asset parity, signature mismatch/missing/multiple/debug guards, PDF and chapter limits (mocked/static)')
