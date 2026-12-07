package org.calibreport.probe;

/** Resume uses the same selected ranges and a new actual viewport anchor. */
public final class TextSyncPauseTest {
    static int n;
    static void ok(boolean b){if(!b)throw new AssertionError("assertion "+n);n++;}
    static void eq(double a,double b){ok(Double.isFinite(a)&&Math.abs(a-b)<1e-8);}
    static void reject(Runnable r){try{r.run();throw new AssertionError("invalid resume accepted");}catch(IllegalArgumentException e){n++;}}
    public static void main(String[] args){
        TextSyncRange range=new TextSyncRange(1,8,10,3,10,13);
        TextSyncMap initial=range.align(2.1,4.2);
        double a=5.2,b=7.6;
        TextSyncMap corrected=initial.realign(a,10,b,13);
        ok(corrected.range==range);eq(initial.primary,2.1);eq(initial.reference,4.2);
        eq(corrected.map(a,false,10),b);eq(corrected.map(b,true,13),a);
        for(boolean ref:new boolean[]{false,true})for(int i=0;i<150;i++){
            double l=ref?range.b0:range.a0,h=ref?range.b1:range.a1;
            double p=l+(h-l)*(i+.5)/150;double q=corrected.map(p,ref,ref?13:10);
            ok(range.contains(q,!ref));eq(corrected.map(q,!ref,ref?10:13),p);
        }
        reject(()->corrected.realign(.5,10,b,13));reject(()->corrected.realign(a,10,10,13));
        reject(()->corrected.realign(a,11,b,13));reject(()->corrected.realign(a,10,b,14));
        eq(corrected.primary,a);eq(corrected.reference,b);
        String x="a".repeat(64),y="b".repeat(64);
        SplitSessionState old=new SplitSessionState(x,y,true,false,.5f,false,true);
        ok(SplitSessionState.decode(old.encode()).sync&&!SplitSessionState.decode(old.encode()).syncPaused);
        SplitSessionState paused=new SplitSessionState(x,y,true,false,.5f,true,true,true);
        SplitSessionState restored=SplitSessionState.decode(paused.encode());
        ok(restored.sync&&restored.syncPaused&&restored.activeReference&&restored.primary.equals(x)&&restored.reference.equals(y));
        ok(restored.encode().equals(paused.encode()));
        reject(()->new SplitSessionState(x,y,true,false,.5f,false,false,true));
        reject(()->SplitSessionState.decode(paused.encode().substring(0,paused.encode().length()-3)+"0\t1"));
        TextSyncHistory<String> history=new TextSyncHistory<>();
        TextSyncHistory.Position<String> pa=new TextSyncHistory.Position<>("a","scroll",-1,100,100,"oldA"),pb=new TextSyncHistory.Position<>("b","scroll",-1,200,200,"oldB");
        history.reset(pa,pb);ok(history.match(pa,false)==pb);
        TextSyncHistory.Position<String> na=new TextSyncHistory.Position<>("a","scroll",-1,800,800,"newA"),nb=new TextSyncHistory.Position<>("b","scroll",-1,1300,1300,"newB");
        history.reset(na,nb);ok(history.match(na,false)==nb&&history.match(nb,true)==na);ok(history.match(pa,false)==null);
        System.out.println("Sync pause/re-anchor assertions: "+n);
    }
}
