package org.calibreport.probe;
/** Bounded monotone mapping of chapter + paragraph coordinates. End is exclusive. */
final class TextSyncRange {
    final double a0,a1,b0,b1; final int ac,bc;
    TextSyncRange(double a0,double a1,int ac,double b0,double b1,int bc){
        if(!valid(a0,a1,ac)||!valid(b0,b1,bc))throw new IllegalArgumentException("Invalid range");
        this.a0=a0;this.a1=a1;this.ac=ac;this.b0=b0;this.b1=b1;this.bc=bc;
    }
    static boolean valid(double l,double h,int count){return count>0&&Double.isFinite(l)&&Double.isFinite(h)&&l>=0&&h<=count&&h-l>1e-7;}
    boolean contains(double p,boolean ref){return Double.isFinite(p)&&p>=(ref?b0:a0)&&p<(ref?b1:a1);}
    double limit(double p,boolean ref){return Math.max(ref?b0:a0,Math.min(Math.nextDown(ref?b1:a1),p));}
    TextSyncMap align(double a,double b){return new TextSyncMap(this,a,b);}
}
