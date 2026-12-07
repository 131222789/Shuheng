package org.calibreport.probe;
public final class TextSyncRangeTest {
 static int n;static void ok(boolean v){if(!v)throw new AssertionError("assertion "+n);n++;}static void eq(double a,double b){ok(Double.isFinite(a)&&Math.abs(a-b)<1e-8);}
 static void reversible(TextSyncMap m,TextSyncRange r){for(boolean ref:new boolean[]{false,true})for(int i=0;i<300;i++){double lo=ref?r.b0:r.a0,hi=ref?r.b1:r.a1,p=lo+(hi-lo)*(i+.5)/300;double q=m.map(p,ref,ref?r.bc:r.ac);ok(r.contains(q,!ref));eq(m.map(q,!ref,ref?r.ac:r.bc),p);}}
 public static void main(String[] args){
  // Translation has 2 long introductions, plus afterword; primary has 4 chapters.
  TextSyncRange r=new TextSyncRange(0,4,4,2,6,7);TextSyncMap m=r.align(.25,2.4);
  eq(m.map(.25,false,4),2.4);eq(m.map(2.4,true,7),.25);eq(m.map(1.3,false,4),3.3);eq(m.map(3.8,false,4),5.8);
  ok(Double.isNaN(m.map(1.9,true,7)));ok(Double.isNaN(m.map(6,true,7)));ok(Double.isNaN(m.map(4,false,4)));ok(Double.isNaN(m.map(.5,false,5)));reversible(m,r);
  // Both selected ranges are parts of larger collections and differ in chapter count.
  r=new TextSyncRange(2.15,7.75,15,4.3,12.5,30);m=r.align(3.2,7.1);eq(m.map(3.2,false,15),7.1);reversible(m,r);
  // Partial chapter bounds with equal group counts.
  r=new TextSyncRange(.2,3.6,5,3.1,6.8,9);m=r.align(1.3,4.6);eq(m.map(2,false,5),5);reversible(m,r);
  // One side begins at the anchor: unmatched prefix pauses rather than collapses.
  r=new TextSyncRange(0,3,4,2,5,6);m=r.align(0,2.3);ok(Double.isNaN(m.map(2.1,true,6)));eq(m.map(0,false,4),2.3);eq(m.map(2.3,true,6),0);eq(m.map(m.map(.8,false,4),true,6),.8);
  for(double[] v:new double[][]{{2,1,0,1},{0,5,0,1},{0,1,1,1}}){try{new TextSyncRange(v[0],v[1],4,v[2],v[3],4);throw new AssertionError("invalid accepted");}catch(IllegalArgumentException expected){n++;}}
  try{r.align(3,2.5);throw new AssertionError("outside accepted");}catch(IllegalArgumentException expected){n++;}
  System.out.println("Text sync range assertions: "+n);
 }
}
