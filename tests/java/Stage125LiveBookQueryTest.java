package org.calibreport.probe;
import java.util.concurrent.atomic.AtomicBoolean;
public class Stage125LiveBookQueryTest {
    static int n;static void check(boolean value){if(!value)throw new AssertionError("assertion "+(n+1));n++;}
    public static void main(String[] args)throws Exception{
        LiveBookQuery g=new LiveBookQuery();long first=g.next();check(g.current(first));long second=g.next();check(!g.current(first));check(g.current(second));check(g.isOpen());
        // Worker can finish building a shared index across term changes; stale results cannot publish.
        AtomicBoolean stale=new AtomicBoolean(false);Thread worker=new Thread(()->stale.set(!g.current(first)&&g.isOpen()));worker.start();worker.join();check(stale.get());
        g.invalidate();check(!g.current(second));long third=g.next();check(g.current(third));g.close();check(!g.isOpen());check(!g.current(third));check(!g.current(g.next()));
        LiveBookQuery next=new LiveBookQuery();check(next.current(next.next()));check(!g.isOpen());
        check(LiveBookQuery.term("  свобода  ").equals("свобода"));check(LiveBookQuery.term("词\u00ad语").equals("词语"));check(LiveBookQuery.term(null).isEmpty());check(LiveBookQuery.term("   ").isEmpty());check(LiveBookQuery.term("a".repeat(500)).length()==500);check(LiveBookQuery.term("a".repeat(501)).isEmpty());
        System.out.println(n+" live search request-gate assertions passed");
    }
}
