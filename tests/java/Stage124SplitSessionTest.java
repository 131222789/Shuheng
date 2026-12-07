package org.calibreport.probe;

import java.util.*;
public final class Stage124SplitSessionTest {
    static int n;
    static void ok(boolean v,String m){if(!v)throw new AssertionError(m);System.out.println("PASS "+(++n)+" "+m);}
    static void bad(String raw){try{SplitSessionState.decode(raw);throw new AssertionError(raw);}catch(IllegalArgumentException e){ok(true,"reject malformed snapshot");}}
    public static void main(String[] args){
        String a="a".repeat(64),b="b".repeat(64),c="c".repeat(64);
        ReadingSessions tabs=new ReadingSessions();tabs.activate(b,"B",false);tabs.activate(a,"A",false);
        SplitSessionState st=new SplitSessionState(a,b,true,true,.68f,true,true);
        SplitSessionState parsed=SplitSessionState.decode(st.encode());
        ok(st.encode().equals(parsed.encode()),"snapshot round trip");
        ok(parsed.primary.equals(a)&&parsed.reference.equals(b),"correct book identity");
        ok(parsed.sideBySide&&parsed.swapped&&parsed.activeReference&&parsed.sync&&parsed.fraction==.68f,"all layout flags preserved");
        ok(parsed.validFor(tabs),"valid tabs and active primary");
        tabs.move(a,-1);ok(parsed.validFor(tabs),"tab reorder harmless");
        tabs.activate(c,"C",false);ok(!parsed.validFor(tabs),"wrong primary rejected");
        tabs.activate(a,"A",false);tabs.remove(b);ok(!parsed.validFor(tabs),"deleted reference rejected");
        bad("");bad(st.encode().replace(b,a));bad(st.encode().replace("0.68","NaN"));bad(st.encode().replace("0.68","0.9"));bad(st.encode()+"\t");bad(st.encode().replace("SHUHENG_SPLIT_1","SHUHENG_SPLIT_2"));
        // Model the exclusive active-session sampling used by MainActivity, including handoff reset.
        ReadingStats.Session as=new ReadingStats.Session(false,0,0,0),bs=new ReadingStats.Session(false,0,0,0);
        as.sampleText(0,true,1,false,"",-1);as.sampleText(2000,true,1,false,"",-1);as.reset();bs.reset();bs.touch(2000);bs.sampleText(2000,true,1,false,"",-1);bs.sampleText(4000,true,1,false,"",-1);
        ok(as.total.millis==2000&&bs.total.millis==2000,"exclusive sampling across handoff");
        bs.reset();as.reset();as.touch(4000);as.sampleText(4000,true,1,false,"",-1);as.sampleText(6000,true,1,false,"",-1);
        ok(as.total.millis==4000&&bs.total.millis==2000,"return preserves per-book totals, no duplicate time");
        System.out.println("Stage 12.4 assertions: "+n);
    }
}
