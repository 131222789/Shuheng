package org.calibreport.probe;
public final class PdfStripLayoutTest {
 static int n;
 static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);n++;System.out.println("PASS "+name);}
 static boolean near(double x,double y){return Math.abs(x-y)<.02;}
 static void oldBottom(){PdfViewState s=new PdfViewState();s.stripFraction=-2;check(PdfViewState.decode(s.encode()).stripFraction==-2,"bottom sentinel round trip");}
 public static void main(String[] args){
  PdfStripLayout l=new PdfStripLayout(new int[]{600,600,1200},new int[]{1200,1200,600});l.build(400,800,1,true,0,6);
  check(near(l.hs[0],800)&&near(l.tops[1],806),"adjacent pages with 6px gap");
  check(l.at(500)==0&&l.at(900)==1,"two pages in one viewport");
  check(l.at(806)==1&&l.at(805)==0,"page boundary lookup");
  check(l.hit(400,200,399,0)==0&&l.hit(400,200,403,0)==-1&&l.hit(400,200,410,0)==1,"ink targets actual page; gap rejected");
  check(l.hit(400,-1,410,0)==-1,"outside page rejected");
  check(near(l.maxScroll(),l.total-800)&&near(l.clamp(1e20),l.maxScroll())&&near(l.clamp(-100),0),"document scroll bounds");
  double y=500;int p=l.focus(y,400);float f=l.fraction(p,y+400);check(p==1,"center-page progress");
  l.build(400,800,2,true,0,6);double z=l.anchor(p,f,400);check(near(l.fraction(p,z+400),f),"zoom anchor preserved");
  check(near(l.ws[0],800)&&near(l.ws[1],800),"zoom shared by pages");
  check(near(l.centerX(0,999),400)&&near(l.centerX(0,-999),0),"horizontal pan bounded");
  l.build(400,800,2,true,1,6);check(near(l.unrotatedH(0),800)&&near(l.unrotatedW(0),400),"rotated page dimensions");
  double scroll=l.jump(1);float xx=l.centerX(1,0),yy=l.centerY(1,scroll);float[] pt=PdfInk.inverse(xx-l.centerX(1,0),yy-l.centerY(1,scroll),l.unrotatedW(1),l.unrotatedH(1),1);
  check(near(pt[0],.5)&&near(pt[1],.5),"annotation coordinates after rotation");
  l.build(400,800,1,false,0,6);check(near(l.hs[0],800)&&near(l.hs[2],200),"mixed page aspect ratios");
  check(l.jump(2)<=l.maxScroll()&&l.tops[2]<l.jump(2)+800,"last page jump visible");
  check(l.current(l.maxScroll())==2&&l.current(0)==0,"first and last page progress");
  check(near(l.restore(2,l.savedFraction(2,l.maxScroll())),l.maxScroll()),"restore bottom with short final page");
  oldBottom();
  PdfStripLayout one=new PdfStripLayout(new int[]{800},new int[]{400});one.build(400,800,1,false,0,6);check(near(one.maxScroll(),0)&&near(one.total,200),"one page no phantom gap");
  int[] w=new int[200000],h=new int[200000];java.util.Arrays.fill(w,10);java.util.Arrays.fill(h,100);PdfStripLayout big=new PdfStripLayout(w,h);big.build(2000,3000,4,true,0,6);check(big.total>Integer.MAX_VALUE&&big.at(big.tops[199999])==199999,"large virtual coordinate range");
  PdfViewState old=PdfViewState.decode("1;1;3;2.5;1;0,4");check(old.continuous&&old.stripFraction==-1&&old.zoom==2.5f&&old.turns==3&&old.bookmarks.contains(4),"migrate old preferences");
  old.continuous=false;old.stripFraction=.42f;PdfViewState modern=PdfViewState.decode(old.encode());check(!modern.continuous&&modern.stripFraction==.42f&&modern.bookmarks.equals(old.bookmarks),"new mode and anchor round trip");
  for(String invalid:new String[]{"2;0;0;1;0;;2;0","2;0;0;1;0;;1;NaN","2;0;0;1;0;;1;1.1"}){boolean bad=false;try{PdfViewState.decode(invalid);}catch(IllegalArgumentException e){bad=true;}check(bad,"reject malformed new record");}
  System.out.println("PdfStripLayout: "+n+" checks passed");
 }
}