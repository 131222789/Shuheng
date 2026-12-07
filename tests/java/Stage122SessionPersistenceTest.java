package org.calibreport.probe;

import java.util.*;

public final class Stage122SessionPersistenceTest {
    static int assertions;
    static void ok(boolean value,String message){if(!value)throw new AssertionError(message);System.out.println("PASS "+(++assertions)+" "+message);}
    static void bad(Runnable action,String message){boolean failed=false;try{action.run();}catch(IllegalArgumentException expected){failed=true;}ok(failed,message);}
    static String key(char c){char[] chars=new char[64];Arrays.fill(chars,c);return new String(chars);}
    public static void main(String[] args){
        String a=key('a'),b=key('b'),c=key('c');
        List<ReadingSessions.Tab> tabs=List.of(new ReadingSessions.Tab(a,"罪与罚",false),new ReadingSessions.Tab(b,"地下室手记\n第一部",true),new ReadingSessions.Tab(c,"A\tB / C",false));
        String raw=ReadingSessionStore.encode(tabs,b,true,true);
        ReadingSessionStore.Snapshot snapshot=ReadingSessionStore.decode(raw);
        ok(snapshot.tabs.size()==3,"restores all open tabs");
        ok(snapshot.tabs.get(0).key.equals(a)&&snapshot.tabs.get(1).key.equals(b)&&snapshot.tabs.get(2).key.equals(c),"preserves tab order");
        ok(snapshot.activeKey.equals(b)&&snapshot.resumeOnLaunch,"restores active tab and launch-resume flag");
        ok(snapshot.tabBarOpen,"restores tab-bar visibility");
        ok(snapshot.tabs.get(1).legacy,"preserves legacy reader routing");
        ok(snapshot.tabs.get(1).title.equals("地下室手记\n第一部")&&snapshot.tabs.get(2).title.equals("A\tB / C"),"round-trips Unicode and delimiter characters in titles");
        ok(ReadingSessionStore.encode(snapshot.tabs,snapshot.activeKey,snapshot.resumeOnLaunch,snapshot.tabBarOpen).equals(raw),"snapshot encoding is deterministic");

        ReadingSessions sessions=new ReadingSessions();sessions.restore(snapshot.tabs,snapshot.activeKey);
        ok(sessions.active().equals(b)&&sessions.list().get(1).key.equals(b),"restores active identity independently of tab order");
        ok(sessions.move(c,-1)&&sessions.list().get(1).key.equals(c)&&sessions.active().equals(b),"reordering after restore preserves active book");
        sessions.remove(b);
        ok(sessions.active().equals(c)&&sessions.size()==2,"closing active restored tab selects adjacent tab");
        String noResume=ReadingSessionStore.encode(sessions.list(),sessions.active(),false,false);
        ReadingSessionStore.Snapshot libraryOnly=ReadingSessionStore.decode(noResume);
        ok(!libraryOnly.resumeOnLaunch&&libraryOnly.activeKey.equals(c),"preserves open tabs without auto-resume when resume preference is disabled");
        ok(!libraryOnly.tabBarOpen,"preserves hidden tab-bar state");
        ok(ReadingSessionStore.decode(raw.substring(0,raw.length()-1)).tabs.size()==3,"accepts complete snapshot without optional final newline");

        String empty=ReadingSessionStore.encode(Collections.emptyList(),null,true,true);
        ReadingSessionStore.Snapshot blank=ReadingSessionStore.decode(empty);
        ok(blank.tabs.isEmpty()&&blank.activeKey==null&&!blank.resumeOnLaunch&&!blank.tabBarOpen,"normalizes empty session snapshot");
        bad(()->ReadingSessionStore.encode(tabs,key('d'),true,false),"rejects active key absent from tab list");
        bad(()->ReadingSessionStore.decode("broken\n"),"rejects unknown snapshot version");
        bad(()->ReadingSessionStore.decode(raw.replaceFirst("SHUHENG_SESSIONS_1","SHUHENG_SESSIONS_9")),"rejects unsupported snapshot schema");
        bad(()->ReadingSessionStore.decode(raw.replaceFirst(a,"not-a-book-key")),"rejects malformed book identifiers");
        bad(()->ReadingSessionStore.decode(raw.replaceFirst("(?m)^"+b+"$","-")),"rejects non-empty snapshots without an active tab");
        bad(()->ReadingSessionStore.decode(raw.replaceFirst("(?m)^"+b+"\\t",a+"\\t")),"rejects duplicate tab identifiers");
        bad(()->ReadingSessionStore.decode(raw.replaceFirst("(?m)^"+a+"\\t0\\t[^\\n]*$",a+"\\t2\\teA")),"rejects invalid engine-mode flags");
        bad(()->ReadingSessionStore.decode(raw+"extra\n"),"rejects trailing untrusted data");
        bad(()->ReadingSessionStore.decode(raw+"extra"),"rejects trailing untrusted data without final newline");
        List<ReadingSessions.Tab> punctuation=List.of(new ReadingSessions.Tab(a,"甲·乙",false));
        ok(ReadingSessionStore.decode(ReadingSessionStore.encode(punctuation,a,true,true)).tabs.get(0).title.equals("甲·乙"),"preserves original title punctuation");
        bad(()->ReadingSessionStore.decode(raw+"x".repeat(ReadingSessionStore.MAX_SNAPSHOT_CHARS)),"rejects oversized snapshots");
        List<ReadingSessions.Tab> tooMany=new ArrayList<>();for(int i=0;i<ReadingSessionStore.MAX_TABS+1;i++)tooMany.add(new ReadingSessions.Tab(key(String.format("%x",i%16).charAt(0)),"T"+i,false));
        bad(()->ReadingSessionStore.encode(tooMany,null,false,false),"enforces bounded tab count");
        bad(()->ReadingSessionStore.encode(List.of(new ReadingSessions.Tab(a,"x".repeat(ReadingSessionStore.MAX_TITLE_CHARS+1),false)),a,true,false),"rejects oversized book titles");
        ReadingSessions fallback=new ReadingSessions();fallback.restore(tabs,"missing");
        ok(fallback.active().equals(c),"falls back to last available tab when active key is missing");
        System.out.println("Stage122 assertions: "+assertions);
    }
}
