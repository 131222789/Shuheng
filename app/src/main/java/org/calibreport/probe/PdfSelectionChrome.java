package org.calibreport.probe;

/** Screen-space geometry shared by PDF selection chrome; independent of Android rendering. */
final class PdfSelectionChrome {
    private PdfSelectionChrome(){}
    static float hitDistance(float x,float y,boolean first,float touchX,float touchY,float density){
        float dx=(touchX-x)/density,dy=(touchY-y)/density;
        float localX=dx+(first?32:12),localY=dy+7;
        if(localX<0||localX>44||localY<0||localY>40)return Float.MAX_VALUE;
        return (float)Math.hypot(dx-(first?-12:12),dy-13);
    }
    static int perPage(int count,int slots){return count<=slots?count:Math.max(1,slots-1);}
    static int position(float value,int min,int max){return Math.max(0,Math.max(Math.min(min,max),Math.min(max,Math.round(value))));}
    static int toolbarY(float top,float bottom,int height,int viewport,float density){
        int edge=Math.round(6*density);float above=top-height-8*density,below=bottom+38*density;
        return position(above>=edge?above:below+height<=viewport-edge?below:above,edge,viewport-height-edge);
    }
}
