from pathlib import Path
root=Path(__file__).resolve().parents[2];j=root/'app/src/main/java/org/calibreport/probe';m=(j/'MainActivity.java').read_text();js=(root/'tools/continuous_reader.js').read_text();pdf=(j/'PdfReaderView.java').read_text()
persistence=(j/'SessionPersistence.java').read_text();prefs=(j/'ResearchDatabase.java').read_text()
checks={
 'active pane samples exactly one renderer': all(x in m for x in ['final PdfReaderView statsFixed=ref?referencePdf:pdfView;','final WebView statsPane=ref?referenceWeb:web;','session!=statsSession||generation!=statsGeneration']),
 'source identity required for callbacks': '((web==pane&&imported==book)||(referenceWeb==pane&&referenceBook==book))' in m,
 'lookup polls origin pane': 'lookupReader.evaluateJavascript("JSON.stringify([window.portLookupSelection' in m and 'panel.setManageSources(()->manageLookupSources(pane,book))' in m,
 'reference search, export, and images route to own pane': all(x in m for x in ['requestReaderCrossSearch(pane,book);return true;','beginHighlightExport(pane,book);return true;','imageAction(u.getQueryParameter("action"),u.getQueryParameter("path"),pane,book);return true;']),
 'exports verify original book for each chunk': 'if(!paneCurrent(pane,book)){exportReading=false;return;}' in m and 'readHighlightChunks(pane,book,total,end' in m,
 'split hit goes to displayed book': 'target.evaluateJavascript("window.portCrossJump' in m,
 'split and tab snapshots commit atomically': 'storage.commit(snapshot,resume&&split!=null&&split.validFor(sessions)?split.encode():null)' in persistence and 'v.put("split",split)' in prefs and 'v.putNull("split")' in prefs and 'v.put("snapshot",snapshot)' in prefs and 'atomic(db,()->{putSession(db,snapshot,split);return null;})' in prefs,
 'startup restore waits for renderer ready': 'resumeSplitWhenReady(book.key,0)' in m and 'resumeSplitWhenReady(entry.key,0)' in m and 'restoreSplitBook(saved)' in m,
 'explicit close removes saved split': 'splitLastReference=false;splitSync=false;splitSyncPaused=false;textSync=null;pendingSplit=null;' in m,
 'teardown does not overwrite saved split': 'sessionPersistenceReady=false;pendingSplit=null;statsHandler.removeCallbacks(statsTick)' in m,
 'sync only between reflowable readers': 'referenceKey!=null&&referenceWeb!=null&&imported!=null&&web!=null' in m,
 'sync uses structural coordinates and excludes viewport change': all(x in m for x in ['textSync.map(pos','end.getInt("width")!=syncStart.getInt("width")','end.getInt("height")!=syncStart.getInt("height")']),
 'sync only starts on touched pane and rejects multitouch': 'beginSplitGesture(e,ref)' in m and 'ACTION_POINTER_DOWN||action==android.view.MotionEvent.ACTION_CANCEL)cancelSplitGesture()' in m,
 'reflow and modal states guarded': 'window.portSplitSyncTo=async (coordinate' in js and '!viewportChanging()&&!document.hidden&&chrome.hidden&&!modalOpen()' in js,
 'fixed ink and text dialogs excluded from stats': 'inkMode==0&&selection==null&&!selectionPending&&textProgress==null&&popup==null' in pdf,
}
for title,ok in checks.items():
    assert ok,title
    print('PASS',title)
print('Stage124 static integration checks:',len(checks))
