package org.calibreport.probe;
import java.util.Base64;
public final class PdfInkTest {
    private static int n;
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);n++;}
    static void near(float a,float b){if(Math.abs(a-b)>.0001)throw new AssertionError(a+" != "+b);}
    static PdfInk.Stroke stroke(int page,boolean highlight){PdfInk.Stroke s=new PdfInk.Stroke(page,highlight,PdfInk.COLORS[highlight?0:4],highlight?1704:249);s.add(.2f,.3f);s.add(.8f,.3f);return s;}
    static void reject(String raw){try{PdfInk.decode(raw);throw new AssertionError("invalid accepted");}catch(IllegalArgumentException expected){n++;}}
    public static void main(String[] args){
        for(int r=0;r<4;r++)for(float w:new float[]{200,2000}){float h=w*1.5f,x=(.2f-.5f)*w,y=(.7f-.5f)*h;float sx=x,sy=y;switch(r){case 1:sx=-y;sy=x;break;case 2:sx=-x;sy=-y;break;case 3:sx=y;sy=-x;break;}float[] xy=PdfInk.inverse(sx,sy,w,h,r);near(xy[0],.2f);near(xy[1],.7f);n++;}
        PdfInk a=new PdfInk();check(a.add(stroke(0,true)),"highlight");check(a.add(stroke(1,false)),"pen");check(a.points==4,"point count");String raw=a.encode();PdfInk b=PdfInk.decode(raw);check(raw.equals(b.encode()),"roundtrip");check(b.strokes.get(0).highlight&&!b.strokes.get(1).highlight,"tool types");near(b.strokes.get(0).x(1),.8f);check(b.strokes.get(1).page==1,"page isolation");
        check(!b.erase(1,.5f,.8f,500,700,9),"outside erase");check(b.erase(0,.5f,.3f,500,700,9),"segment erase");check(b.points==2&&b.strokes.get(0).page==1,"erase page isolation");check(!b.undo(0),"no undo other page");check(b.undo(1)&&b.points==0,"undo");check(PdfInk.decode(b.encode()).strokes.isEmpty(),"empty roundtrip");
        a.restrict(1);check(a.strokes.size()==1&&a.points==2,"restrict pages");PdfInk.Stroke single=new PdfInk.Stroke(0,false,PdfInk.COLORS[4],200);single.add(.3f,.4f);single.add(.3f,.4f);check(single.size()==1,"dedup");a.add(single);check(a.erase(0,.3f,.4f,1000,1000,5),"dot erase");
        check(!a.add(new PdfInk.Stroke(0,false,PdfInk.COLORS[4],200)),"empty invalid");check(!a.add(stroke(-1,true)),"negative page");check(PdfInk.quantize(-1)==0&&PdfInk.quantize(2)==65535,"clamp");check(!PdfInk.inside(-.1f,.5f)&&PdfInk.inside(0,1),"page bounds");
        reject("!");byte[] bytes=Base64.getDecoder().decode(raw);reject(Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(bytes,bytes.length-1)));byte[] extra=java.util.Arrays.copyOf(bytes,bytes.length+1);reject(Base64.getEncoder().encodeToString(extra));bytes[0]=2;reject(Base64.getEncoder().encodeToString(bytes));reject("x".repeat(PdfInk.MAX_ENCODED+1));
        PdfInk big=new PdfInk();for(int i=0;i<PdfInk.MAX_STROKES;i++){PdfInk.Stroke s=stroke(i,false);if(!big.add(s))throw new AssertionError("max strokes");}check(!big.add(stroke(1,false)),"stroke limit");check(PdfInk.decode(big.encode()).strokes.size()==PdfInk.MAX_STROKES,"large roundtrip");
        PdfInk points=new PdfInk();for(int i=0;i<15;i++){PdfInk.Stroke s=new PdfInk.Stroke(i,false,PdfInk.COLORS[4],100);for(int j=0;j<5000;j++)s.add(j/5000f,.5f);check(s.size()==4096,"stroke points capped");if(i<14){if(!points.add(s))throw new AssertionError("point capacity");}else check(!points.add(s),"total points capped");}check(PdfInk.decode(points.encode()).points==points.points,"large points roundtrip");
        System.out.println("PdfInk: "+n+" checks passed");
    }
}
