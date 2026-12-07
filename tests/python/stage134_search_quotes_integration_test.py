"""Static checks for Android wiring and allowlist parity (not a device UI test)."""
from pathlib import Path
import re
root=Path(__file__).resolve().parents[2];j=root/'app/src/main/java/org/calibreport/probe'
m=(j/'MainActivity.java').read_text();r=(j/'BookLookupResults.java').read_text();p=(j/'LookupPanel.java').read_text();e=(j/'SearchQuoteExtractor.java').read_text();js=(root/'tools/continuous_reader.js').read_text();q=(j/'QuoteStore.java').read_text()
service=(j/'QuoteService.java').read_text()
assert set(re.search(r'ALLOWED=tags\("([^"]+)"\)',e)[1].split())==set(re.search(r"const tags=new Set\('([^']+)'\.split",js)[1].split())
assert set(re.search(r'MATH_ALLOWED=tags\("([^"]+)"\)',e)[1].split())==set(re.search(r"const mathTags=new Set\('([^']+)'\.split",js)[1].split())
assert 'chapter.flat.equals(LibraryTextIndex.flatten(data))' in service
assert 'row.hit.path.equals(spine.getString(row.hit.section))' in service
assert 'entry.key.equals(book.key)' in service
assert 'chapter.extract(row.hit.offset,row.hit.text,row.hit.before,row.hit.after)' in service
assert 'collectResults.setOnClickListener' in m and 'list.setOnItemLongClickListener' in m
assert 'collectGroup.accept(((Group)item).key)' in r and '((Hit)item).collect.run()' in r
assert 'bookResults.showHits(text,hits,collect,group,export)' in p
assert 'gate.current(token)&&livePaneCurrent(pane,source)' in m
assert 'final List<CrossRow> captured=new ArrayList<>(rows)' in m
assert 'SearchQuoteExtractor.identity(entry.key,path,a)' in service
assert 'quoteStore().addBatch(batch)' in m and 's.quotes.containsKey(q.id)' in q and 'backend.writeQuotes(s)' in q
assert 'progress.setOnCancelListener(d->{cancelled.set(true);if(back!=null)back.run();})' in m
section=service
assert 'openStored(' not in section and 'evaluateJavascript(' not in section
print('PASS 14 static wiring checks: allowlist parity, verified source/section, two collection paths, frozen result set, cancellation, no reader navigation, batch storage')
