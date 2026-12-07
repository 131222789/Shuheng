"""Static integration contract checks. Not a replacement for Android compilation or device testing."""
from pathlib import Path
root=Path(__file__).resolve().parents[2]; java=root/'app/src/main/java/org/calibreport/probe';main=(java/'MainActivity.java').read_text();pdf=(java/'PdfReaderView.java').read_text();js=(root/'tools/continuous_reader.js').read_text()
checks={
 'distinct keys required before loading': 'SplitLayout.distinct(readingSessions.active(),key)' in main and 'SplitLayout.distinct(readingSessions.active(),entry.key)' in main,
 'primary and secondary route to explicit resource leases': 'return readerResponse(r,imported);' in main and 'return readerResponse(r,book);' in main and 'readerResponse(WebResourceRequest r,EpubImporter.Result current)' in main,
 'secondary fixed-page view has its own decoder': 'referencePdf=new PdfReaderView(this,pages,entry.key,entry.title,count,worker)' in main,
 'secondary reflow validates book identity and compatibility': 'entry.key.equals(reflow.key)' in main and 'requireFlowBook(reflow)' in main[main.index('private void loadReferenceBook'):main.index('private void attachReferencePane')],
 'secondary fixed-page identity verified': 'entry.key.equals(fixed.bookKey())' in main,
 'secondary resource loads without mutating active tab': 'activateReadingSession' not in main[main.index('private void loadReferenceBook'):main.index('private void showTabActions')],
 'single and split panes use existing native layout parents': 'primaryPane.addView(pdfView' in main and 'referencePane.addView(referencePdf' in main,
 'side-by-side and stacked geometry uses equal or weighted panes': 'new LinearLayout.LayoutParams(0,-1,weight)' in main and 'new LinearLayout.LayoutParams(-1,0,weight)' in main,
 'save gate protects both renderers before tab switching': 'final Runnable next=referenceKey==null?action:()->closeSplitThen(action)' in main and 'referencePdf.prepareTabSwitch()' in main,
 'secondary native actions never accidentally route to primary book': 'copyPaneText(pane,book,true)' in main and 'paneCurrent(pane,book)' in main,
 'close preserves tab list': 'readingSessions.remove' not in main[main.index('private void disposeReferencePane'):main.index('private void showTabActions')],
 'secondary release closes renderer and resource lease': 'referenceWeb.destroy()' in main and 'referenceBook.close()' in main and 'referencePdf.close()' in main,
 'pause and save instance state flush secondary': main.count('flushReferencePosition();')>=4,
 'tab bar and long press expose split': '双书分屏' in main and '与当前书分屏' in main,
 'fixed-layout menu back scoped to pane': 'activity.isReferenceReader(this)' in pdf and 'activity.exitFixedReader(this)' in pdf,
 'reading statistics sample exactly one active pane': 'final boolean ref=referenceKey!=null&&splitLastReference;' in main and 'final WebView statsPane=ref?referenceWeb:web;' in main,
 'book-specific appearance default in split': "window.portSplitReading&&BOOK_APPEAR" in js,
 'unsupported secondary format is explicit': '该格式暂不支持分屏副书' in main,
}
for desc,ok in checks.items():
    assert ok,desc
    print('PASS',desc)
print('Stage123 static integration checks:',len(checks))
