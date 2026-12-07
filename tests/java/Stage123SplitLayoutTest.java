package org.calibreport.probe;
final class Stage123SplitLayoutTest {
    static int n;
    static void check(boolean ok){n++;if(!ok)throw new AssertionError("assertion "+n);}
    static void equal(float a,float b){check(Math.abs(a-b)<.0001);}
    public static void main(String[] args){
        check(SplitLayout.sideBySide(1024,600));check(!SplitLayout.sideBySide(600,1024));check(!SplitLayout.sideBySide(600,600));
        equal(SplitLayout.clamp(.5f,1000,100),.5f);equal(SplitLayout.clamp(.1f,1000,100),.25f);equal(SplitLayout.clamp(.99f,1000,100),.75f);
        equal(SplitLayout.clamp(.1f,300,100),1f/3);equal(SplitLayout.clamp(.9f,300,100),2f/3);equal(SplitLayout.clamp(.75f,150,100),.5f);
        equal(SplitLayout.clamp(Float.NaN,500,100),.5f);equal(SplitLayout.clamp(.6f,0,100),.5f);equal(SplitLayout.clamp(Float.POSITIVE_INFINITY,500,100),.5f);
        equal(SplitLayout.drag(.5f,120,600,100),.7f);equal(SplitLayout.drag(.5f,-200,600,100),.25f);equal(SplitLayout.drag(.5f,300,600,100),.75f);
        equal(SplitLayout.drag(.5f,-50,300,100),1f/3);equal(SplitLayout.drag(.5f,50,300,100),2f/3);
        check(SplitLayout.distinct("a","b"));check(!SplitLayout.distinct("a","a"));check(!SplitLayout.distinct(null,"b"));check(!SplitLayout.distinct("a",null));
        System.out.println("PASS "+n+" split layout and identity assertions");
    }
}
