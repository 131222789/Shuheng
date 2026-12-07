package org.calibreport.probe;
public final class TextSyncHistoryTest {
    static int n;
    static void ok(boolean v){if(!v)throw new AssertionError("assertion "+n);n++;}
    static TextSyncHistory.Position<String> p(String chapter,String layout,int page,int offset,double y,String id){return new TextSyncHistory.Position<>(chapter,layout,page,offset,y,id);}
    public static void main(String[] args){
        TextSyncHistory<String> h=new TextSyncHistory<>();
        var a=p("a","scrollA",-1,42,187,"start A");var b=p("b","scrollB",-1,27,95,"start B");h.reset(a,b);
        var a2=p("a","scrollA",-1,90,387,"A2");var b2=p("b","scrollB",-1,65,203,"B2");h.remember(a2,b2);
        for(int i=0;i<8;i++){
            ok(h.match(a,false)==b);ok(h.match(b,true)==a);
            ok(h.match(a2,false)==b2);ok(h.match(b2,true)==a2);
        }
        ok(h.match(p("a","scrollA",-1,42,190,"same line"),false)==b);
        ok(!a.settled(p("a","scrollA",-1,42,190,"moving")));
        ok(h.match(p("a","newLayout",-1,42,300,"resized"),false)==b);
        ok(h.match(p("different","scrollA",-1,42,187,"other chapter"),false)==null);
        // Two source positions can render to the same target page. The manual
        // anchor is immutable; other collisions prefer most recent pair.
        var x=p("c","pageA",4,500,0,"page A");var y=p("d","pageB",2,240,0,"page B");h.reset(x,y);
        var x2=p("c","pageA",5,600,0,"next page A");h.remember(x2,y);ok(h.match(y,true)==x);ok(h.match(x2,false)==y);
        var y2=p("d","pageB",3,360,0,"page B3");h.remember(x2,y2);ok(h.match(x2,false)==y2);ok(h.match(y2,true)==x2);
        for(int i=0;i<180;i++)h.remember(p("a","scrollA",-1,i*100,1000+i*100,"a"+i),p("b","scrollB",-1,i*100,2000+i*100,"b"+i));
        ok(h.match(x,false)==y);ok(h.match(p("a","scrollA",-1,0,1000,"evicted"),false)==null);
        h.reset(null,null);ok(h.match(x,false)==null);ok(h.match(y2,true)==null);
        System.out.println("Text sync history assertions: "+n);
    }
}
