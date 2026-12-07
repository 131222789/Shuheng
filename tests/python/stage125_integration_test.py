from pathlib import Path
root=Path(__file__).resolve().parents[2];j=root/'app/src/main/java/org/calibreport/probe';m=(j/'MainActivity.java').read_text();p=(j/'LookupPanel.java').read_text();r=(j/'BookLookupResults.java').read_text();js=(root/'tools/continuous_reader.js').read_text()
scope=(j/'CrossSearchScope.java').read_text();search=(j/'BookSearchService.java').read_text()
checks={
 'explicit source selection includes source book and includes PDF, excludes other fixed layouts': 'eligible=eligibleTextBooks(library.list())' in m and '!e.key.equals(source.key)' not in m and 'if(searchableFormat(entry.format))books.add(entry)' in scope,
 'empty scope never falls back to all books': 'resolveCrossScope(eligible,eligible,keys,2)' in m and 'if(selected.isEmpty()){panel.bookMessage' in m,
 'split shortcut prefers other displayed book': 'preferPartner&&partner!=null' in m and 'this::openSplitBookLookup' in m,
 'query follows exact origin webview': 'lookupReader.evaluateJavascript("JSON.stringify([window.portLookupSelection' in m and 'paneCurrent(pane,source)' in m,
 'immediate seed uses current quote': 'window.portLookupSeed=()=>lookupTerm(currentQuote())' in js and 'window.portLookupSeed ? window.portLookupSeed()' in m,
 'debounce and latest request gate': 'statsHandler.postDelayed(liveBookPending,180)' in m and 'gate.current(token)' in m,
 'build can complete despite new term but stops on scope close': 'search.queryAll(e,false,term,false,()->!gate.isOpen(),()->!gate.current(token))' in m and 'index.build(book,cancelled)' in search,
 'reuse existing index only on chosen books': 'for(BookLibrary.Entry e:selected)' in m and 'if(force||!index.file(entry.key).isFile())' in search,
 'results require current panel, gate, pane and book mode': '||!gate.current(token)||!livePaneCurrent(pane,source)||!panel.isBookMode()' in m,
 'result grouping uses distinct book key': 'byBook.get(h.key)' in r and 'g.hits.add(h)' in r,
 'jump only from item click': 'else ((Hit)item).jump.run()' in r and 'jumpLiveBookHit(panel,pane,source,gate,token,row)' in m,
 'target jump uses correct renderer': 'entry.key.equals(referenceBook.key)?referenceWeb:imported!=null&&entry.key.equals(imported.key)?web:null' in m,
 'closing or switching query source invalidates jobs': 'private void closeLookup(){\n        cancelLiveBookQuery();' in m and 'if(leaveBooks!=null)leaveBooks.run()' in p,
 'book source integrated into original source picker': '书籍：指定书籍联动检索' in p and 'bookSearch.accept(term)' in p,
 'dock reserves reader area and falls back on small screen': 'onInsets.accept(docked?w:0' in p and 'getWidth()<dp(600)||!bookMode' in p and 'readerView.setPadding(0,0,width,height)' in m,
 'native content, no HTML execution': 'SpannableString span=new SpannableString(h.before+h.match+h.after)' in r,
}
for title,ok in checks.items():
 assert ok,title
 print('PASS',title)
print(len(checks),'static integration checks passed')
