package org.calibreport.probe;
import java.util.*;
public final class Stage112SpreadTest {
 static int n;
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS "+label);n++;}
 static boolean near(double a,double b){return Math.abs(a-b)<.02;}
 static boolean reject(String raw){try{PdfViewState.decode(raw);return false;}catch(IllegalArgumentException e){return true;}}
 public static void main(String[] args){
  PdfViewState s=new PdfViewState();check(s.layout==2&&s.cover&&!s.rtl,"new books auto with standalone cover");
  check(!s.spread(390,800)&&s.spread(800,390)&&!s.spread(500,300)&&!s.spread(800,1200),"auto by available dp and aspect ratio");
  s.layout=1;check(s.spread(390,800),"manual double overrides width");s.layout=0;check(!s.spread(1200,700),"manual single overrides width");
  PdfViewState old=PdfViewState.decode("2;1;3;2.5;1;0,4;0;0.42");check(old.layout==0&&old.cover&&!old.continuous&&old.zoom==2.5f&&old.bookmarks.contains(4),"v2 migration preserves mode, bookmarks, zoom");
  old.layout=1;old.cover=false;old.rtl=true;PdfViewState v3=PdfViewState.decode(old.encode());check(v3.layout==1&&!v3.cover&&v3.rtl&&!v3.continuous&&v3.bookmarks.equals(old.bookmarks)&&v3.stripFraction==old.stripFraction,"v3 backup record roundtrip");
  check(reject("3;0;0;1;0;;1;-1;3;1;0")&&reject("3;0;0;1;0;;1;-1;2;2;0")&&reject("3;0;0;1;0;;1;-1;2;1;2"),"reject invalid spread config");
  PdfStripLayout l=new PdfStripLayout(new int[]{600,600,900,600,600,600},new int[]{900,900,600,900,900,900});
  l.build(1200,800,1,false,0,6,true,true,false);
  check(l.first(0)==0&&l.last(0)==0&&l.first(2)==1&&l.last(1)==2&&l.first(5)==5&&l.last(5)==5,"cover, pairs, trailing single");
  check(l.tops[1]==l.tops[2]&&l.tops[3]>l.tops[2]&&l.adjacent(2,1)==3&&l.adjacent(2,-1)==0,"spread row and navigation");
  check(l.rowWidths[1]<=1200.02&&l.rowHeights[1]<=800.02&&near(l.ws[2]/l.ws[1],1.5),"mixed dimensions share scale and fit");
  double y=l.pagedTop(2);float x1=l.centerX(1,0),x2=l.centerX(2,0);check(x1<x2&&l.hit(y,x1,l.centerY(1,y),0)==1&&l.hit(y,x2,l.centerY(2,y),0)==2,"separate page hit targets");
  check(l.hit(y,x1+l.ws[1]/2+3,l.centerY(2,y),0)==-1,"gutter does not hit page");
  check(l.current(l.jump(2),2)==2,"keep explicitly selected right page in continuous row");
  check(near(l.pagedTop(1),l.pagedBottom(1))&&near(l.centerY(1,y),400),"paged fit centers tallest page");
  check(l.pagedClamp(1,-1e8)==l.pagedTop(1)&&l.pagedClamp(1,1e8)==l.pagedBottom(1),"paged clamps without revealing adjacent rows");
  l.build(1200,800,2,false,0,6,true,true,true);y=l.pagedTop(2);
  check(l.centerX(1,0)>l.centerX(2,0),"RTL mirrors mixed widths without changing page ids");
  check(l.limitX(1)>0&&near(l.limitX(1),l.limitX(2))&&l.pagedBottom(1)>l.pagedTop(1),"zoom pan bounds shared across row");
  double z=l.pagedAnchor(1,.6f,400);check(near(l.fraction(1,z+400),.6),"paged zoom anchor");
  check(near(l.pagedRestore(1,l.fraction(1,z+400)),z),"paged saved fraction restores");
  float pan=PdfPageGestures.bound(-l.offsets[2],l.limitX(2));float xx=l.centerX(2,pan),yy=l.centerY(2,y);check(l.hit(y,xx,yy,pan)==2,"zoomed second-page coordinate hit");
  l.build(700,1000,1,false,1,6,true,false,false);check(l.first(0)==0&&l.last(0)==1&&l.first(5)==4&&l.last(4)==5,"no cover groups from page one");
  check(near(l.unrotatedW(2)/l.unrotatedH(2),1.5),"90-degree content rotation preserves page aspect");
  double pos=l.pagedTop(2);float[] xy=PdfInk.inverse(0,0,l.unrotatedW(2),l.unrotatedH(2),1);check(near(xy[0],.5)&&near(xy[1],.5)&&l.hit(pos,l.centerX(2,0),l.centerY(2,pos),0)==2,"rotated ink targets actual page");
  l.build(700,1000,1,false,0,6,false,true,false);check(l.first(2)==2&&l.last(2)==2&&l.tops[2]>l.tops[1],"resize to single keeps page identity");
  PdfStripLayout one=new PdfStripLayout(new int[]{600},new int[]{900});one.build(1000,600,1,false,0,6,true,true,false);check(one.first(0)==0&&one.last(0)==0&&one.adjacent(0,1)==1,"one-page document");
  int[] w=new int[200000],h=new int[200000];Arrays.fill(w,600);Arrays.fill(h,900);PdfStripLayout large=new PdfStripLayout(w,h);large.build(1200,800,1,false,0,6,true,true,false);check(large.last(199999)==199999&&large.at(large.tops[199997])==199997,"200k-page virtual spread geometry");
  check(FixedTextSearch.find(4,"测试 Язык и мышление","язык").page==4,"multilingual case-insensitive search");
  check(FixedTextSearch.find(0,"abc","missing")==null&&FixedTextSearch.find(0,"abc","")==null,"empty and missing terms");
  check(FixedTextSearch.find(0,"x".repeat(FixedTextSearch.MAX_PAGE_CHARS+1),"x")==null,"text bounds enforced");
  String unicode="a".repeat(20)+"😀"+"b".repeat(46)+"needle"+"z".repeat(100);String snippet=FixedTextSearch.find(0,unicode,"needle").snippet;check(snippet.contains("😀")&&snippet.contains("needle"),"search snippet preserves surrogate pairs");
  List<FixedTextSearch.Hit> matches=new ArrayList<>();for(int i=0;i<2500;i++){FixedTextSearch.Hit hit=FixedTextSearch.find(i,"匹配词","匹配词");if(hit!=null)matches.add(hit);}check(matches.size()==2500&&matches.get(2499).page==2499,"2500 matching pages without a match limit");
  System.out.println("Stage112Spread: "+n+" checks passed");
 }
}
