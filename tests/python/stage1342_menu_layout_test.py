"""Static layout/wiring regression guard, not an Android layout measurement."""
from pathlib import Path
s=(Path(__file__).resolve().parents[2]/'app/src/main/java/org/calibreport/probe/MainActivity.java').read_text()
def method(a,b):return s[s.index(a):s.index(b,s.index(a))]
select=method('private void chooseSearchQuoteResults(', 'private void showSearchQuoteRange(')
assert 'setMultiChoiceItems' not in select and 'AlertDialog' not in select
assert 'body.addView(list,new LinearLayout.LayoutParams(-1,0,1))' in select
assert 'excerpt.setMaxLines(3)' in select and 'title.setMaxLines(1)' in select
assert 'checked.set(0,captured.size())' in select and 'checked.clear()' in select and 'checked.flip(position)' in select
assert 'next.setEnabled(!checked.isEmpty())' in select and 'if(checked.isEmpty())return' in select
assert 'checked.nextSetBit' in select and 'chosen.add(captured.get(i))' in select
assert 'showSearchQuoteSelection(captured,checked,ui,first)' in select
assert 'quotePage(ui,"选择检索结果",body,footer,null)' in select
pages=(Path(__file__).resolve().parents[2]/'app/src/main/java/org/calibreport/probe/QuotePages.java').read_text();page=pages[pages.index('android.app.Dialog quotePage('):pages.index('Button quoteMenuButton(')]
export=(Path(__file__).resolve().parents[2]/'app/src/main/java/org/calibreport/probe/QuoteExportController.java').read_text().replace('pages.','')
assert 'panel.addView(body,new LinearLayout.LayoutParams(-1,0,1))' in page
assert page.index('panel.addView(body')<page.index('panel.addView(footer')
assert 'setLayout(-1,-1)' in page
assert 'setOnCancelListener(d->{if(back!=null)back.run();})' in page
for title in ['批量提取范围','批量提取结果','导出引文']:
 assert f'quotePage(ui,"{title}",quoteScroll(body),footer,back)' in s+export
assert 'prepareSearchQuoteDialog(chosen,SearchQuoteExtractor.LABELS[index],ui,()->showSearchQuoteRange(chosen,ui,back,index))' in s
print('PASS full-page weighted body, fixed footer, bounded previews, nonempty selection, back-state wiring (static)')
