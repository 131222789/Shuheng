"""Guard app-generated text without touching book contents or tokenizer punctuation."""
from pathlib import Path
import hashlib,json,re
root=Path(__file__).resolve().parents[2]; main=root/'app/src/main'; java=main/'java/org/calibreport/probe'; assets=main/'assets/reader'; routes=json.loads((assets/'routes.json').read_text())
pattern=re.compile(r'\u00b7|&middot;|&#0*183;|&#x0*b7;|\\u00b7|\\x[bB]7', re.I)
files=list((main/'java').rglob('*.java'))+list((main/'res').rglob('*.xml'))+[main/'AndroidManifest.xml']+[p for p in (root/'tools').iterdir() if p.suffix in ('.js','.html','.py')]
for p in files:
    assert not pattern.search(p.read_text(encoding='utf-8')),str(p)
print('PASS no generated middle-dot separators in',len(files),'editable source files')
for path,route in routes.items():
    raw=(assets/route['file']).read_bytes();assert hashlib.sha256(raw).hexdigest()+'.bin'==route['file']
    if path.startswith('/book/') and path not in ('/book/__index__','/book/__popup__'):continue
    if route['mime'] not in ('text/javascript','text/html','text/css','application/json'):continue
    text=raw.decode('utf-8');text=re.sub(r'(?i)(?<=\\u00B6)\\u00B7(?=\\u00BB)','',text)
    assert not pattern.search(text),path
print('PASS all',len(routes),'active resource routes verified; tokenizer excluded')
m=(java/'MainActivity.java').read_text(); p=(java/'LookupPanel.java').read_text(); js=(root/'tools/continuous_reader.js').read_text();
assert 'if(eligible.isEmpty()){cancelLiveBookQuery();liveBookKeys.clear();panel.useBooks' in m
assert 'useBooks("选择检索书籍",term->bookMessage("请先选择检索书籍"));if(chooseBooks!=null)chooseBooks.run();' in p
assert 'group.title+\'（\'+(index-group.start+1)+\'）\'' in js
print('PASS empty-range gate invalidation, cancel-safe initial panel and directory format (static integration)')
