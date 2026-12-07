"""Static checks of Android integration; not a device UI test."""
from pathlib import Path
root=Path(__file__).resolve().parents[2];j=root/'app/src/main/java/org/calibreport/probe';m=(j/'MainActivity.java').read_text();icons=(j/'LookupIcon.java').read_text()
pause=m[m.index('private void toggleSyncPause()'):m.index('private String syncRangeLabel(')]
assert 'cancelSplitGesture();' in pause
assert 'if(!splitSyncPaused){splitSyncPaused=true;renderSplitHeader();persistReadingSessions(sessionResumeEnabled);return;}' in pause
assert 'splitSyncPaused||textSync==null' in m and 'splitSync&&!splitSyncPaused&&textSync!=null' in m
assert 'resumeSyncCurrent(serial,main,ref,pair)' in pause and 'serial==splitGestureSerial&&splitSync&&splitSyncPaused' in pause
assert 'sameSyncPosition(prevA,a)&&sameSyncPosition(prevB,b)' in pause
assert 'textSync.realign(syncCoordinate(a),a.getInt("count"),syncCoordinate(b),b.getInt("count"))' in pause
assert 'syncHistory.reset(syncPosition(a),syncPosition(b));splitSyncPaused=false' in pause
assert 'portSplitSyncApply' not in pause and 'portSplitSyncTo' not in pause
assert 'pair+":range"' in pause and 'putString(pair,saved.toString())' in pause
assert 'splitLastReference,splitSync,splitSyncPaused)' in m and 'splitSyncPaused=restored.syncPaused' in m
menu=m[m.index('private void toggleTextSync()'):m.index('private void openSyncRanges()')]
header=m[m.index('private void renderSplitHeader()'):m.index('private void flushReferencePosition()')]
assert header.count('this::toggleTextSync')==1 and 'this::toggleSyncPause' not in header
assert 'splitSyncPaused?"follow_pause":splitSync?"follow_on":"follow_off"' in header
assert 'paused?"恢复同步":"暂停同步","划定范围","取消同步"' in menu
assert 'if(!splitSync){openSyncRanges();return;}' in menu
assert 'if(which==0)toggleSyncPause();' in menu and 'else if(which==1)openSyncRanges();' in menu and 'else if(which==2)cancelTextSync();' in menu
assert 'if(!hasWindowFocus())' in menu and 'serial!=splitGestureSerial' in menu and 'splitSyncPaused!=paused' in menu
assert 'splitSync=false;splitSyncPaused=false;textSync=null;syncHistory.reset(null,null);' in menu and '.remove(syncPair()).apply()' in menu
assert 'case "follow_pause"' in icons
print('PASS pause state, stable sampling, preserved bounds, new anchor, no resume navigation, persistence, single three-state control and three menu actions (static)')
