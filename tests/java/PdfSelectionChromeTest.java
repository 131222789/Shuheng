package org.calibreport.probe;
public final class PdfSelectionChromeTest {
    private static int n;
    private static void check(boolean ok){if(!ok)throw new AssertionError("check "+n);n++;}
    public static void main(String[] args){
        for(float density:new float[]{1,1.5f,2,3,4}){
            float x=100*density,y=80*density;
            check(PdfSelectionChrome.hitDistance(x,y,true,x-12*density,y+13*density,density)<.01f);
            check(PdfSelectionChrome.hitDistance(x,y,false,x+12*density,y+13*density,density)<.01f);
            check(PdfSelectionChrome.hitDistance(x,y,true,x-33*density,y,density)==Float.MAX_VALUE);
            check(PdfSelectionChrome.hitDistance(x,y,false,x+33*density,y,density)==Float.MAX_VALUE);
            check(PdfSelectionChrome.hitDistance(x,y,true,x,y-8*density,density)==Float.MAX_VALUE);
            int h=Math.round(52*density),view=Math.round(500*density);
            check(PdfSelectionChrome.toolbarY(200*density,250*density,h,view,density)==Math.round(140*density));
            check(PdfSelectionChrome.toolbarY(4*density,26*density,h,view,density)==Math.round(64*density));
            int top=PdfSelectionChrome.toolbarY(-100,view+200,h,view,density);check(top>=0&&top+h<=view);
        }
        for(int count=1;count<=7;count++)for(int slots=2;slots<=10;slots++){
            int per=PdfSelectionChrome.perPage(count,slots),pages=(count+per-1)/per,seen=0;
            for(int i=0;i<pages;i++){int shown=Math.min(per,count-i*per);check(shown>0&&shown+(pages>1?1:0)<=slots);seen+=shown;}check(seen==count);
        }
        check(PdfSelectionChrome.position(-100,6,200)==6);check(PdfSelectionChrome.position(500,6,200)==200);check(PdfSelectionChrome.position(50,6,200)==50);
        System.out.println("PASS PDF selection chrome geometry and overflow: "+n+" checks");
    }
}
