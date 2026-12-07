package org.calibreport.probe;

import java.util.*;

/** PDF text selection in normalized, unrotated page coordinates. Android-free. */
final class PdfTextSelection {
    static final int MAX_RECTS=4096, MAX_TEXT=40000;
    static final class Box {
        final float l,t,r,b;
        Box(float l,float t,float r,float b){if(!valid(l)||!valid(t)||!valid(r)||!valid(b)||l>=r||t>=b)throw new IllegalArgumentException("无效文字矩形");this.l=l;this.t=t;this.r=r;this.b=b;}
        boolean contains(float x,float y){return x>=l&&x<=r&&y>=t&&y<=b;}
    }
    final int page,start,stop; final String text; final float sx,sy,ex,ey; final List<Box> boxes;
    PdfTextSelection(int page,int start,int stop,String text,float sx,float sy,float ex,float ey,List<Box> boxes){
        if(page<0||!validRange(start,stop)||text==null||text.trim().isEmpty()||text.length()>MAX_TEXT||!TextAnchor.wellFormed(text)||!valid(sx)||!valid(sy)||!valid(ex)||!valid(ey)||boxes.isEmpty()||boxes.size()>MAX_RECTS)throw new IllegalArgumentException("无效文字选区");
        this.page=page;this.start=start;this.stop=stop;this.text=text;this.sx=sx;this.sy=sy;this.ex=ex;this.ey=ey;this.boxes=Collections.unmodifiableList(new ArrayList<>(boxes));
    }
    static boolean validRange(int start,int stop){return (start==-1&&stop==-1)||(start>=0&&stop>start&&stop<=FixedTextSearch.MAX_PAGE_CHARS);}
    static boolean sameLocation(int a,int b,String text,List<Box> boxes,int c,int d,String other,List<Box> otherBoxes){
        if(a>=0&&c>=0)return a==c&&b==d;
        if(!text.equals(other))return false;
        if(boxes.size()!=otherBoxes.size())return false;
        for(int i=0;i<boxes.size();i++){Box x=boxes.get(i),y=otherBoxes.get(i);if(Float.compare(x.l,y.l)!=0||Float.compare(x.t,y.t)!=0||Float.compare(x.r,y.r)!=0||Float.compare(x.b,y.b)!=0)return false;}
        return true;
    }
    static boolean valid(float v){return Float.isFinite(v)&&v>=0&&v<=1;}
    static float clamp(float v){return Math.max(0,Math.min(1,v));}
    static float[] screen(float x,float y,float w,float h,int turns,float cx,float cy){float a=(x-.5f)*w,b=(y-.5f)*h;switch(turns&3){case 1:return new float[]{cx-b,cy+a};case 2:return new float[]{cx-a,cy-b};case 3:return new float[]{cx+b,cy-a};default:return new float[]{cx+a,cy+b};}}
    static String chapter(int p){if(p<0)throw new IllegalArgumentException("页码无效");return "pdf-page:"+p;}
    static String chapter(int p,boolean verified){return chapter(p)+(verified?"":":unverified");}
    static int page(String s){if(s==null||!s.matches("pdf-page:[0-9]{1,9}(:unverified)?"))throw new IllegalArgumentException("PDF 引文页码无效");int end=s.indexOf(':',9);return Integer.parseInt(s.substring(9,end<0?s.length():end));}
    static boolean verifiedChapter(String s){page(s);return !s.endsWith(":unverified");}
    /** Canonical page-text offset when verified; never claim an ambiguous recovered offset. */
    static int exactOffset(String raw,String text,int hint){if(raw==null||text==null||text.isEmpty())return -1;// Platform indices may count separators differently. Require unique exact text.
        int at=raw.indexOf(text);return at>=0&&raw.indexOf(text,at+1)<0?at:-1;}
}
