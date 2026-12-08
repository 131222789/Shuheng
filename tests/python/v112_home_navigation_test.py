"""Static home integration checks; physical rendering requires Android."""
from pathlib import Path
root=Path(__file__).resolve().parents[2]
s=(root/'app/src/main/java/org/calibreport/probe/MainActivity.java').read_text(encoding='utf-8')
def between(start,end):
    return s.split(start,1)[1].split(end,1)[0]
for a,b in [('private void showQuotes()', 'private void showCorpusHome()'),('private void showCorpusHome()', 'private void loadCorpusPage('),('private void renderCorpusPage(', 'private interface CorpusJob'),('private void renderQuotes(', 'private void showQuoteDetail('),('private void detachResearchHome()', 'private void showBooksHome()')]:
    assert 'showBooksHome();' not in between(a,b),a
for page in ['BOOKS','QUOTES','CORPUS']:
    assert 'selectShelfTab(ShelfTab.'+page+')' in s
assert 'title.setGravity(android.view.Gravity.CENTER)' in between('private void renderCorpusPage(', 'private interface CorpusJob')
assert between('private void renderCorpusPage(', 'private interface CorpusJob').count('new LinearLayout.LayoutParams(side,dp(44))')==2
assert 'quoteHomeQuery=query.getText().toString()' in s and 'query.setText(quoteHomeQuery)' in s
assert 'rememberCorpusScroll();' in s and 'list.setSelectionFromTop' in s
assert 'if(!forceBooks&&refreshResearch){if(shelfCorpusContent!=null)loadCorpusPage(activeCorpusId)' in s
assert 'showBooksHome();' not in between('private void openQuoteSource(', 'private void beginHighlightExport(')
print('PASS direct peer navigation, centered title slots, source return and in-memory scroll/query state (static)')
