package org.calibreport.probe;

/** Pure gesture math: measure only movement beyond the available panning range. */
final class PdfPageGestures {
    enum Axis { NONE, HORIZONTAL, VERTICAL }
    private Axis axis=Axis.NONE;
    private float excess=0;
    void reset(){axis=Axis.NONE;excess=0;}
    void drag(float totalX,float totalY,float moveX,float moveY,float consumedX,float consumedY){
        if(axis==Axis.NONE){
            if(Math.abs(totalX)<1 && Math.abs(totalY)<1)return;
            axis=Math.abs(totalY)>=Math.abs(totalX)?Axis.VERTICAL:Axis.HORIZONTAL;
        }
        float move=axis==Axis.VERTICAL?moveY:moveX;
        float consumed=axis==Axis.VERTICAL?consumedY:consumedX;
        if(Math.abs(move)<0.01f)return;
        float residual=move-consumed;
        // A reversal, or movement that pans within the page, cancels the edge swipe.
        if(excess*move<0 || Math.abs(residual)<0.01f)excess=0;
        if(residual*move>0)excess+=residual;
    }
    int direction(float threshold){return Math.abs(excess)>=threshold?(excess<0?1:-1):0;}
    Axis axis(){return axis;}
    static float limit(float content,float viewport){return Math.max(0,(content-viewport)/2);}
    static float bound(float offset,float limit){return Math.max(-limit,Math.min(limit,offset));}
    static float fraction(float offset,float limit){return limit>0?bound(offset,limit)/limit:0;}
    static float enter(int direction){return direction>0?1f:-1f;}
}
