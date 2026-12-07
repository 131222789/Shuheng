package org.calibreport.probe;

/** Approximate monotone chapter/paragraph mapping; no pixel or page ratios. */
final class TextSyncMap {
    final double primary,reference;
    final int primaryCount,referenceCount;
    final TextSyncRange range;
    private final double[] x,y;
    TextSyncMap(TextSyncRange r,double a,double b){
        if(!r.contains(a,false)||!r.contains(b,true))throw new IllegalArgumentException("Anchor outside range");
        range=r;primary=a;reference=b;primaryCount=r.ac;referenceCount=r.bc;
        java.util.ArrayList<Double> aa=new java.util.ArrayList<>(),bb=new java.util.ArrayList<>();
        aa.add(r.a0);bb.add(r.b0);
        // Match chapter boundaries only when the selected spans have the same number
        // of chapters and the anchor lies in corresponding chapters. Otherwise use
        // the normalized structural coordinate across the selected ranges.
        int af=(int)r.a0,bf=(int)r.b0,an=(int)Math.ceil(r.a1)-af,bn=(int)Math.ceil(r.b1)-bf;
        boolean same=an==bn&&(int)a-af==(int)b-bf;
        if(same)for(int i=1;i<an;i++){double u=af+i,v=bf+i;if(u>a||v>b)break;if(u<a&&v<b){aa.add(u);bb.add(v);}}
        // An anchor exactly at one range boundary may not have a strict inverse.
        // It still maps exactly; an unpaired prefix has no inverse and is skipped.
        aa.add(a);bb.add(b);
        if(same)for(int i=1;i<an;i++){double u=af+i,v=bf+i;if(u>a&&v>b){aa.add(u);bb.add(v);}}
        aa.add(r.a1);bb.add(r.b1);
        x=new double[aa.size()];y=new double[bb.size()];for(int i=0;i<x.length;i++){x[i]=aa.get(i);y[i]=bb.get(i);}
    }
    TextSyncMap(double a,int ac,double b,int bc){if(!valid(a,ac)||!valid(b,bc))throw new IllegalArgumentException("Invalid sync anchor");primary=a;reference=b;primaryCount=ac;referenceCount=bc;range=null;x=y=null;}
    /** Preserve the original range; reject stale chapter counts and out-of-range adjustments. */
    TextSyncMap realign(double a,int ac,double b,int bc){
        if(range==null||ac!=primaryCount||bc!=referenceCount)throw new IllegalArgumentException("Sync structure changed");
        return range.align(a,b);
    }
    static boolean valid(double v,int count){return count>0&&Double.isFinite(v)&&v>=0&&v<count;}
    double map(double position,boolean fromReference,int sourceCount){
        if(range!=null){
            if(sourceCount!=(fromReference?referenceCount:primaryCount)||!range.contains(position,fromReference))return Double.NaN;
            if(position==(fromReference?reference:primary))return fromReference?primary:reference;
            double[] src=fromReference?y:x,dst=fromReference?x:y;
            for(int i=1;i<src.length;i++)if(position<=src[i]&&src[i]>src[i-1]){if(dst[i]<=dst[i-1])return Double.NaN;return range.limit(dst[i-1]+(position-src[i-1])/(src[i]-src[i-1])*(dst[i]-dst[i-1]),!fromReference);}
            return Double.NaN;
        }
        double a=fromReference?reference:primary,b=fromReference?primary:reference;int ac=fromReference?referenceCount:primaryCount,bc=fromReference?primaryCount:referenceCount;
        if(ac!=sourceCount||!valid(position,ac))return Double.NaN;
        int ai=(int)a,bi=(int)b,pi=(int)position,ti=bi+pi-ai;double af=a-ai,bf=b-bi,p=position-pi;
        if(ti<0||ti>=bc)return Double.NaN;
        if(pi==ai){if(p==af)p=bf;else if(p<af)p=af>0?p/af*bf:bf;else p=bf+(p-af)/Math.max(1e-9,1-af)*(1-bf);}
        return ti+Math.max(0,Math.min(.999999,p));
    }
}
