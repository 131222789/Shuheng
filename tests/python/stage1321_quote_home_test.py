"""Static integration checks, not Android UI instrumentation."""
from pathlib import Path
r=Path(__file__).resolve().parents[2]
s=(r/'app/src/main/java/org/calibreport/probe/MainActivity.java').read_text(encoding='utf-8')
checks={
 'visible home tabs': 'shelfBooksTab=homeButton("书库",true)' in s and 'shelfQuotesTab=homeButton("引文",false)' in s and 'libraryView.addView(homeTabs)' in s,
 'shared top navigation': 'shelfQuotesTab.setOnClickListener(v->showQuotes())' in s and 'showBooksHome();});' in s,
 'book page controls nested': all(f'shelfBookContent.addView({x}' in s for x in ('libraryToolbar','statusRow','books')),
 'quote page embedded, not modal': 'shelfQuoteContent=panel;libraryView.addView(panel,new LinearLayout.LayoutParams(-1,0,1));selectShelfTab(ShelfTab.QUOTES)' in s and 'android.app.Dialog dialog=' not in s.split('private void renderQuotes(',1)[1].split('private void showQuoteDetail(',1)[0],
 'selected styles reuse compact home button': 'styleHomeButton(shelfBooksTab,books);styleHomeButton(shelfQuotesTab,quotes);styleHomeButton(shelfCorpusTab,corpus)' in s,
 'book-only controls hidden': 'shelfBookContent.setVisibility(books?View.VISIBLE:View.GONE)' in s and all(f'{x}.setVisibility(books?View.VISIBLE:View.INVISIBLE)' in s for x in ('libraryImport','libraryMore')),
 'busy guard': 'if(importing||reading||!alive()||shelfQuoteContent!=null)return;' in s and all(f'{x}.setEnabled(!value)' in s for x in ('shelfBooksTab','shelfQuotesTab')),
 'new snapshot per entry': 'busy(true);quoteTask(()->quoteSnapshot(),snapshot->{busy(false);if(!reading)renderQuotes(snapshot);}' in s,
 'discard stale reload': s.count('quoteHomeCurrent(panel)')==3 and 'shelfQuoteContent==panel&&libraryView.getVisibility()==View.VISIBLE' in s,
 'exit clears quote view': 'libraryView.removeView(shelfQuoteContent);shelfQuoteContent=null;' in s,
 'root back returns to desktop': 'if(shelfQuoteContent!=null&&quoteHomeBack!=null&&quoteHomeBack.getAsBoolean())return;moveTaskToBack(true);return;' in s,
 'quote source opens existing anchor': 'put("kind","quotation")' in s and 'openStored(book,null,null,false,anchor);' in s,
 'reader exit returns to shelf': 'libraryView.setVisibility(View.VISIBLE);if(forceBooks)showBooksHome();' in s,
 'no duplicate management entry': 'case 7:showQuotes()' not in s,
}
for name,ok in checks.items():
 assert ok,name
print(f'PASS {len(checks)} quote home static integration checks (not device UI testing)')
