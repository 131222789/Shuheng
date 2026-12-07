package org.calibreport.probe;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** Density-independent line icons; no dependency on device symbol fonts. */
final class LookupIcon extends Drawable {
    private final String kind;
    private final int size;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    LookupIcon(String kind,int size,int color){
        this.kind=kind;this.size=size;pen.setColor(color);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(1.7f);pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
    }
    private void line(Canvas c,float... xy){Path p=new Path();p.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)p.lineTo(xy[i],xy[i+1]);c.drawPath(p,pen);}
    @Override public void draw(Canvas c){
        c.save();c.translate(getBounds().left,getBounds().top);c.scale(getBounds().width()/24f,getBounds().height()/24f);
        switch(kind){
            case "copy":c.drawRoundRect(8,8,21,21,2,2,pen);line(c,5,16,3,16,3,3,16,3,16,5);break;
            case "highlight":line(c,4,15,14,4,20,10,9,20,4,15);line(c,3,22,15,22);break;
            case "quote":line(c,4,7,10,7,10,13,6,17);line(c,14,7,20,7,20,13,16,17);break;
            case "prev":line(c,15,5,8,12,15,19);break;
            case "next":line(c,9,5,16,12,9,19);break;
            case "page":c.drawRoundRect(6,3,18,21,1,1,pen);break;
            case "width":c.drawRoundRect(3,5,21,19,1,1,pen);line(c,7,9,4,12,7,15);line(c,17,9,20,12,17,15);break;
            case "bookmark":case "unbookmark":line(c,6,3,18,3,18,21,12,17,6,21,6,3);if(kind.equals("unbookmark"))line(c,9,10,15,10);else{line(c,9,10,15,10);line(c,12,7,12,13);}break;
            case "list":for(int y:new int[]{6,12,18}){line(c,8,y,21,y);line(c,3,y,4,y);}break;
            case "theme":c.drawCircle(12,12,8,pen);c.drawArc(7,4,17,20,-90,180,false,pen);break;
            case "pen":line(c,4,20,5,15,16,4,20,8,9,19,4,20);line(c,13,7,17,11);break;
            case "scroll":line(c,7,4,12,0,17,4);line(c,7,20,12,24,17,20);c.drawRoundRect(4,6,20,18,1,1,pen);break;
            case "spread":c.drawRoundRect(3,4,21,20,1,1,pen);line(c,12,4,12,20);break;
            case "settings":for(int y:new int[]{6,12,18})line(c,4,y,20,y);line(c,8,3,8,9);line(c,15,9,15,15);line(c,10,15,10,21);break;
            case "orientation":c.drawRoundRect(3,3,13,18,1,1,pen);c.drawRoundRect(10,12,21,21,1,1,pen);break;
            case "text":line(c,4,5,20,5);line(c,12,5,12,19);line(c,8,19,16,19);break;
            case "export":line(c,12,3,12,16,7,11);line(c,12,16,17,11);line(c,3,15,3,21,21,21,21,15);break;
            case "search":c.drawCircle(10,10,6,pen);line(c,14.5f,14.5f,21,21);break;
            case "plus":line(c,12,4,12,20);line(c,4,12,20,12);break;
            case "source":
                c.drawCircle(12,12,9,pen);c.drawOval(8,3,16,21,pen);line(c,3,12,21,12);break;
            case "follow_on": case "follow_off": case "follow_pause":
                c.drawArc(3,3,21,21,205,130,false,pen);line(c,17,3,21,6,17,8);c.drawArc(3,3,21,21,25,130,false,pen);line(c,7,21,3,18,7,16);
                if("follow_off".equals(kind))line(c,3,3,21,21);else if("follow_pause".equals(kind)){line(c,10,8,10,16);line(c,14,8,14,16);}else line(c,9,12,11,14,15,10);break;
            case "expand":
                line(c,3,9,3,3,9,3);line(c,15,3,21,3,21,9);line(c,21,15,21,21,15,21);line(c,9,21,3,21,3,15);break;
            case "collapse":
                line(c,3,9,9,9,9,3);line(c,15,3,15,9,21,9);line(c,21,15,15,15,15,21);line(c,9,21,9,15,3,15);break;
            case "close":line(c,5,5,19,19);line(c,19,5,5,19);break;
            case "back":line(c,12,5,5,12,12,19);line(c,5,12,21,12);break;
            case "forward":line(c,12,5,19,12,12,19);line(c,3,12,19,12);break;
            case "refresh":c.drawArc(4,4,20,20,40,300,false,pen);line(c,20,3,20,9,14,9);break;
            case "external":line(c,13,3,21,3,21,11);line(c,21,3,10,14);line(c,10,4,4,4,4,20,20,20,20,14);break;
        }
        c.restore();
    }
    @Override public int getIntrinsicWidth(){return size;}
    @Override public int getIntrinsicHeight(){return size;}
    @Override public void setAlpha(int alpha){pen.setAlpha(alpha);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){pen.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
