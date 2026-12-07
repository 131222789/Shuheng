"""Check Android wiring, request routing, and the revised search-scope policy."""
from pathlib import Path
import re
r=Path(__file__).resolve().parents[2];s=(r/'app/src/main/java/org/calibreport/probe/MainActivity.java').read_text()
j=r/'app/src/main/java/org/calibreport/probe';export=(j/'QuoteExportController.java').read_text();detail=(j/'QuoteDetailController.java').read_text();service=(j/'QuoteService.java').read_text();staging=(j/'QuoteExportService.java').read_text()
def method(a,b):return s[s.index(a):s.index(b,s.index(a))]
live=method('private void selectLiveBookScope(','private void activateLiveBookScope(')
assert 'eligibleTextBooks(library.list())' in live and '!e.key.equals(source.key)' not in live
assert 'preferPartner&&partner!=null' in live
cross=method('private void showLibraryTextSearch(','private void openStored(BookLibrary.Entry entry)')
assert 'all=library.list()' in cross and 'freshFilteredBooks(all,entries)' in cross
assert 'resolveCrossScope(all,filtered,selectedKeys,scopeMode[0])' in cross
assert 'WebView target=referenceBook!=null' in cross and 'if(target!=null){if(referenceKey!=null)setSplitActive' in cross
assert 'else openStored(current,r.hit,origin,false,null)' in cross
jump=method('private void jumpLiveBookHit(','private void openLookup(String raw)')
assert 'if(target!=null)' in jump and 'if(target==pane||pane==null){closeLookup();}' in jump
assert 'window.portCrossJump(' in jump
assert '(opened?"，当前阅读":"")' in s
assert 'showExtractedQuoteMenu(prepared,summary,names,ui,back)' in s
assert 'showQuoteExportMenu(prepared.quotes,ui,()->showExtractedQuoteMenu' in s
assert 'showQuoteExportMenu(chosenQuotes,ui,null)' in s
assert 'if(!selecting[0]||selected.contains(quote.id))chosenQuotes.add(quote)' in s
assert 'export.showQuoteExportMenu(Collections.singletonList(q),ui' in detail
assert 'QuoteExportFormats.write(out,options' in staging and 'library.get(key)' in service[service.index('QuoteStore.SourceMetadata resolveQuoteSource('):]
request_codes=re.findall(r'\b([A-Z_]+)=(3\d\d)\b',s)
assert len({v for k,v in request_codes})==len(request_codes),request_codes
assert 'if(request==QUOTES_SAVE){quoteExport.onResult(result,data);return;}' in s and 'StagedQuoteExport export=pendingQuoteExport;pendingQuoteExport=null;' in export
assert 'result==Activity.RESULT_OK&&data!=null&&data.getData()!=null)finishQuoteExport' in export
print('PASS source selection, active-reader routing, export submenu and independent result request wiring (static)')
