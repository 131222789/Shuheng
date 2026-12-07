package org.calibreport.probe;

public final class PdfPageGesturesTest {
    private static int passed;
    static void check(boolean b,String name){if(!b)throw new AssertionError(name);passed++;System.out.println("PASS "+name);}
    public static void main(String[] args){
        PdfPageGestures g=new PdfPageGestures();
        check(g.direction(48)==0,"tap does not turn");
        g.drag(0,-100,0,-100,0,-100);check(g.direction(48)==0,"pan inside enlarged page");
        g.drag(0,-130,0,-30,0,-10);check(g.direction(48)==0,"short drag beyond edge");
        g.drag(0,-165,0,-35,0,0);check(g.direction(48)==1&&g.axis()==PdfPageGestures.Axis.VERTICAL,"continue past bottom to next page");
        g.drag(0,-155,0,10,0,10);check(g.direction(48)==0,"reverse cancels page turn");
        g.reset();g.drag(0,60,0,60,0,0);check(g.direction(48)==-1,"top edge previous page");
        g.reset();g.drag(-80,8,-80,8,0,8);check(g.direction(48)==1&&g.axis()==PdfPageGestures.Axis.HORIZONTAL,"horizontal edge next page");
        g.reset();g.drag(80,0,80,0,0,0);check(g.direction(48)==-1,"horizontal edge previous page");
        g.reset();g.drag(5,-80,5,-80,0,-80);g.drag(100,-81,95,-1,0,-1);check(g.direction(48)==0,"secondary axis does not cause turn");
        g.reset();g.drag(0,-60,0,-60,0,0);g.reset();check(g.direction(48)==0,"pinch or cancelled gesture clears pending turn");
        check(PdfPageGestures.limit(200,100)==50&&PdfPageGestures.limit(80,100)==0,"pan limits");
        check(PdfPageGestures.fraction(25,50)==0.5f&&PdfPageGestures.fraction(25,0)==0,"normalized cross-axis position");
        check(PdfPageGestures.enter(1)*100==100&&PdfPageGestures.enter(-1)*100==-100,"new page entry edge");
        check(PdfPageGestures.bound(60,50)==50&&PdfPageGestures.bound(-60,50)==-50,"clamp after page geometry change");
        System.out.println(passed+" checks passed");
    }
}
