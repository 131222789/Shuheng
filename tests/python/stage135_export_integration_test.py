"""Check Android entry points and streaming export wiring; not an Android UI test."""
from pathlib import Path
root=Path(__file__).resolve().parents[2]
j=root/'app/src/main/java/org/calibreport/probe'
m=(j/'MainActivity.java').read_text();b=(j/'BookLookupResults.java').read_text();l=(j/'LookupPanel.java').read_text();e=(j/'FullQuoteExtraction.java').read_text()
def method(a,z):return m[m.index(a):m.index(z,m.index(a))]
service=(j/'QuoteService.java').read_text();full=service[service.index('void streamFullSearchQuotes('):service.index('QuoteStore.SourceMetadata resolveQuoteSource(')];export=(j/'QuoteExportController.java').read_text();staging=(j/'QuoteExportService.java').read_text()
assert 'for(String key:request.keys)' in full and 'for(int section=0;section<spine.length();section++)' in full
assert 'Pattern.quote(request.term)' in full and 'request.exact?' in full
assert 'if(!key.equals(book.key))' in full and 'quoteChapter(book,path)' in full
assert 'FullQuoteExtraction.scan(chapter,pattern,range,cancelled' in full and 'sink.accept(new QuoteStore.Quote' in full
assert all(x not in full+e for x in ('MAX_PER_BOOK','MAX_RESULTS','MAX_ITEMS','addBatch('))
assert 'while(matches.find())' in e and 'InterruptedIOException' in e
assert 'chapter.extractRange(' in e and 'ranges!=null&&!ranges.add(identity)' in e
cross=method('private void showLibraryTextSearch(', 'private void openStored(BookLibrary.Entry entry)')
assert 'completedSearch[0]=cancelled.get()?null:new FullQuoteSearch(eligibleTextBooks(selected),term,caseSensitive)' in cross
assert 'showFullQuoteRange(completedSearch[0],quoteUi,0)' in cross
assert 'completedSearch[0]=null;fullExport.setEnabled(false)' in cross
assert 'new FullQuoteSearch(selected,term,false)' in m
assert 'bookResults.showHits(text,hits,collect,group,export)' in l and 'exportAction=null' in b
assert 'pages.quotePage(ui,"导出完整检索结果",pages.quoteScroll(body),footer,null)' in export
assert 'pages.quotePage(ui,"导出引文",pages.quoteScroll(body),footer,back)' in export
stage=export[export.index('private void stageQuoteExport('):export.index('private void finishQuoteExport(')]
assert stage.index('QuoteExportService.stage(')<stage.index('startActivityForResult(') and 'QuoteExportFormats.write(' in staging
assert 'if(count==0)throw new IOException' in staging and 'if(temp!=null)temp.delete()' in staging and 'if(ready!=null)ready.file.delete()' in stage
assert 'generated.format.mime' in stage and 'generated.format.ext' in stage
assert 'else export.file.delete()' in export and 'if(quoteExportCancellation!=null)quoteExportCancellation.set(true)' in export and 'quoteExport.close();' in m
print('PASS 16 static full-export integration checks')
