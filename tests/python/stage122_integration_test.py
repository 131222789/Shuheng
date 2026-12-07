from pathlib import Path

root = Path(__file__).resolve().parents[2]
main = (root / 'app/src/main/java/org/calibreport/probe/MainActivity.java').read_text(encoding='utf-8')
pdf = (root / 'app/src/main/java/org/calibreport/probe/PdfReaderView.java').read_text(encoding='utf-8')
store = (root / 'app/src/main/java/org/calibreport/probe/ReadingSessionStore.java').read_text(encoding='utf-8')

persistence=(root/'app/src/main/java/org/calibreport/probe/SessionPersistence.java').read_text()

def check(condition, message):
    if not condition:
        raise AssertionError(message)
    print('PASS', message)

checks = [
    ('session state uses a dedicated SharedPreferences namespace', 'getSharedPreferences("reading-sessions-v1"' in main),
    ('startup restores the snapshot after the initial shelf is created', main.index('showLibrary();', main.index('record("Routes:')) < main.index('sessionPersistenceReady=true') < main.index('restoreReadingSessions()')),
    ('saved active book is reopened on launch when requested', 'if(resumeSession){String active=readingSessions.active();if(active!=null)openReadingTab(active);}' in main),
    ('startup directly restores the multi-book session', 'restoreStartupSession();' in main and 'migrateLastBook(' not in main),
    ('active book activation commits the ordered tab snapshot', 'persistReadingSessions(true);' in main[main.index('private void activateReadingSession'):main.index('private void showShelfSessions')]),
    ('manual return to shelf preserves the open reading session for the next launch', 'persistReadingSessions(sessionResumeEnabled);' in main[main.index('private void showLibrary'):main.index('private void displayBook')]),
    ('Android pause flushes continuous-reader position and persists sessions', 'window.portFlowFlushPosition && window.portFlowFlushPosition()' in main[main.index('@Override protected void onPause'):main.index('@Override protected void onSaveInstanceState')]),
    ('Android pause saves fixed-layout page and viewport state', 'if(pdfView!=null)pdfView.saveState();' in main[main.index('@Override protected void onPause'):main.index('@Override protected void onSaveInstanceState')]),
    ('instance-state save repeats best-effort position and session persistence', 'persistReadingSessions(sessionResumeEnabled);' in main[main.index('@Override protected void onSaveInstanceState'):main.index('@Override public boolean dispatchTouchEvent')]),
    ('tab reorder, close-other and close-one paths persist mutations', all(x in main for x in ['readingSessions.move(key,-1);persistReadingSessions(sessionResumeEnabled);','readingSessions.move(key,1);persistReadingSessions(sessionResumeEnabled);','persistReadingSessions(sessionResumeEnabled);renderSessionBar();return;'])),
    ('failed book reopen disables automatic retry while retaining its tab', 'private void sessionOpenFailed(){pendingSplit=null;sessionResumeEnabled=false;persistReadingSessions(false);}' in main),
    ('EPUB and fixed-layout open failures clear automatic resume', main.count('sessionOpenFailed();') >= 4),
    ('opening a saved shelf session requests automatic resume', 'if(!reading){sessionResumeEnabled=true;persistReadingSessions(true);}' in main),
    ('restore validates every tab against the current library', 'key->library.get(key).title' in main and 'valid.add(new ReadingSessions.Tab(tab.key,lookup.title(tab.key),false))' in persistence),
    ('expired or removed library entries are filtered without deleting source records', 'Discard missing session book:' in persistence),
    ('deleting the last session book clears the stale tab-bar state', 'if(readingSessions.size()==0)sessionBarOpen=false;' in main),
    ('snapshot is bounded and versioned', 'MAX_TABS = 256' in store and 'MAX_SNAPSHOT_CHARS = 1024 * 1024' in store and 'SHUHENG_SESSIONS_1' in store),
    ('snapshot preserves engine mode and validates stable book keys', 'tab.legacy' in store and 'matches(KEY)' in store),
]
for ok, message in checks:
    check(ok, message)
print('Stage122 integration checks:', len(checks))
