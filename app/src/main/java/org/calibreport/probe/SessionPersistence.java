package org.calibreport.probe;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Session snapshot policy; storage and book lookup are supplied by the platform. */
final class SessionPersistence {
    interface Storage {
        String read(String key);
        // Commit both values together. A null split removes the saved split.
        boolean commit(String snapshot,String split);
    }
    @FunctionalInterface interface TitleLookup {String title(String key)throws IOException;}
    static final class Restored {
        final boolean barOpen,resume,needsRewrite;
        final SplitSessionState split;
        Restored(boolean barOpen,boolean resume,boolean needsRewrite,SplitSessionState split){
            this.barOpen=barOpen;this.resume=resume;this.needsRewrite=needsRewrite;this.split=split;
        }
    }
    private final Storage storage;
    SessionPersistence(Storage storage){this.storage=storage;}
    boolean save(ReadingSessions sessions,boolean resume,boolean barOpen,SplitSessionState split){
        String snapshot=ReadingSessionStore.encode(sessions.list(),sessions.active(),resume,barOpen);
        return storage.commit(snapshot,resume&&split!=null&&split.validFor(sessions)?split.encode():null);
    }
    Restored restore(ReadingSessions sessions,TitleLookup lookup,Consumer<String> log){
        String raw=storage.read("snapshot");
        if(raw==null||raw.isEmpty())return null;
        ReadingSessionStore.Snapshot snapshot=ReadingSessionStore.decode(raw);
        List<ReadingSessions.Tab> valid=new ArrayList<>();
        for(ReadingSessions.Tab tab:snapshot.tabs){
            try{valid.add(new ReadingSessions.Tab(tab.key,lookup.title(tab.key),false));}
            catch(IOException missing){log.accept("Discard missing session book: "+tab.key);}
        }
        boolean activeAvailable=snapshot.activeKey!=null&&valid.stream().anyMatch(t->t.key.equals(snapshot.activeKey));
        sessions.restore(valid,snapshot.activeKey);
        boolean barOpen=snapshot.tabBarOpen&&sessions.size()>0;
        boolean resume=snapshot.resumeOnLaunch&&activeAvailable&&sessions.active()!=null;
        SplitSessionState split=null;
        if(resume){try{SplitSessionState candidate=SplitSessionState.decode(storage.read("split"));if(candidate.validFor(sessions))split=candidate;}catch(RuntimeException ignored){}}
        boolean rewrite=snapshot.tabs.stream().anyMatch(t->t.legacy)||valid.size()!=snapshot.tabs.size()||!activeAvailable&&snapshot.activeKey!=null;
        return new Restored(barOpen,resume,rewrite,split);
    }
}
