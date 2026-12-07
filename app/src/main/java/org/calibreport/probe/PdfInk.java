package org.calibreport.probe;

import java.io.*;
import java.util.*;

/** Bounded, versioned, page-relative freehand annotation storage. No Android dependency. */
final class PdfInk {
    static final int MAX_STROKES=2000, MAX_POINTS=60000, MAX_PER_STROKE=4096, MAX_ENCODED=400000;
    static final int[] COLORS={0xffffd600,0xff69d26f,0xff42a5f5,0xffee6a9c,0xffcc3030,0xff252525};
    static final class Stroke {
        final int page,color; final boolean highlight; final int width;
        final ArrayList<Integer> points=new ArrayList<>();
        Stroke(int page,boolean highlight,int color,int width){this.page=page;this.highlight=highlight;this.color=color;this.width=width;}
        int size(){return points.size()/2;}
        float x(int i){return points.get(i*2)/65535f;}
        float y(int i){return points.get(i*2+1)/65535f;}
        void add(float x,float y){if(size()>=MAX_PER_STROKE||!Float.isFinite(x)||!Float.isFinite(y))return;int a=quantize(x),b=quantize(y);if(size()>0&&a==points.get(points.size()-2)&&b==points.get(points.size()-1))return;points.add(a);points.add(b);}
    }
    static final int MAX_MARKS=1000;
    static final class Mark {
        final int page,start,stop,color;final String text,note;final List<PdfTextSelection.Box> boxes;
        Mark(int page,int start,int stop,int color,String text,String note,List<PdfTextSelection.Box> boxes){
            if(page<0||!PdfTextSelection.validRange(start,stop)||!validColor(color)||text==null||text.trim().isEmpty()||text.length()>4000||note==null||note.length()>4000||!TextAnchor.wellFormed(text)||!TextAnchor.wellFormed(note)||boxes==null||boxes.isEmpty()||boxes.size()>PdfTextSelection.MAX_RECTS)throw new IllegalArgumentException("无效文字批注");
            this.page=page;this.start=start;this.stop=stop;this.color=color;this.text=text;this.note=note;this.boxes=Collections.unmodifiableList(new ArrayList<>(boxes));
        }
        Mark edited(int color,String note){return new Mark(page,start,stop,color,text,note,boxes);}
        boolean matches(int page,int start,int stop,String text,List<PdfTextSelection.Box> boxes){return this.page==page&&PdfTextSelection.sameLocation(this.start,this.stop,this.text,this.boxes,start,stop,text,boxes);}
        boolean contains(float x,float y){for(PdfTextSelection.Box b:boxes)if(b.contains(x,y))return true;return false;}
    }
    final ArrayList<Mark> marks=new ArrayList<>();
    boolean putMark(Mark mark){int index=-1;for(int i=0;i<marks.size();i++){Mark m=marks.get(i);if(m.matches(mark.page,mark.start,mark.stop,mark.text,mark.boxes)){index=i;break;}}if(index<0&&marks.size()>=MAX_MARKS)return false;Mark old=index<0?null:marks.get(index);if(index<0)marks.add(mark);else marks.set(index,mark);if(encode().length()>MAX_ENCODED){if(index<0)marks.remove(marks.size()-1);else marks.set(index,old);return false;}return true;}
    Mark findMark(int p,float x,float y){for(int i=marks.size()-1;i>=0;i--){Mark m=marks.get(i);if(m.page==p&&m.contains(x,y))return m;}return null;}
    final ArrayList<Stroke> strokes=new ArrayList<>();
    int points;
    static int quantize(float n){return Math.round(Math.max(0,Math.min(1,n))*65535f);}
    static boolean inside(float x,float y){return x>=0&&x<=1&&y>=0&&y<=1;}
    // Screen-aligned centered coordinates -> unrotated page coordinates.
    static float[] inverse(float x,float y,float w,float h,int turns){
        float a=x,b=y;switch(turns&3){case 1:a=y;b=-x;break;case 2:a=-x;b=-y;break;case 3:a=-y;b=x;break;}
        return new float[]{a/w+.5f,b/h+.5f};
    }
    boolean add(Stroke s){if(s.page<0||s.size()==0||s.size()>MAX_PER_STROKE||s.width<1||s.width>6553||strokes.size()>=MAX_STROKES||points+s.size()>MAX_POINTS||!validColor(s.color))return false;strokes.add(s);points+=s.size();if(!marks.isEmpty()&&encode().length()>MAX_ENCODED){remove(strokes.size()-1);return false;}return true;}
    private static boolean validColor(int c){for(int v:COLORS)if(v==c)return true;return false;}
    private boolean remove(int i){points-=strokes.remove(i).size();return true;}
    boolean undo(int page){for(int i=strokes.size()-1;i>=0;i--)if(strokes.get(i).page==page)return remove(i);return false;}
    boolean erase(int page,float x,float y,float w,float h,float tolerance){
        float px=x*w,py=y*h;for(int i=strokes.size()-1;i>=0;i--){Stroke s=strokes.get(i);if(s.page!=page)continue;float radius=tolerance+s.width/65535f*Math.min(w,h)/2;
            for(int j=0;j<s.size();j++){int k=Math.max(0,j-1);if(distance(px,py,s.x(k)*w,s.y(k)*h,s.x(j)*w,s.y(j)*h)<=radius)return remove(i);}
        }return false;
    }
    static float distance(float x,float y,float ax,float ay,float bx,float by){float dx=bx-ax,dy=by-ay,d=dx*dx+dy*dy;float t=d==0?0:Math.max(0,Math.min(1,((x-ax)*dx+(y-ay)*dy)/d));return (float)Math.hypot(x-ax-t*dx,y-ay-t*dy);}
    void restrict(int count){for(int i=strokes.size()-1;i>=0;i--)if(strokes.get(i).page>=count)remove(i);marks.removeIf(m->m.page>=count);}
    String encode(){try{ByteArrayOutputStream b=new ByteArrayOutputStream();DataOutputStream d=new DataOutputStream(b);d.writeByte(marks.isEmpty()?1:2);d.writeShort(strokes.size());for(Stroke s:strokes){d.writeInt(s.page);d.writeBoolean(s.highlight);d.writeInt(s.color);d.writeShort(s.width);d.writeShort(s.size());for(int v:s.points)d.writeShort(v);}if(!marks.isEmpty()){d.writeShort(marks.size());for(Mark m:marks){d.writeInt(m.page);d.writeInt(m.start);d.writeInt(m.stop);d.writeInt(m.color);d.writeUTF(m.text);d.writeUTF(m.note);d.writeShort(m.boxes.size());for(PdfTextSelection.Box r:m.boxes){d.writeFloat(r.l);d.writeFloat(r.t);d.writeFloat(r.r);d.writeFloat(r.b);}}}d.flush();return Base64.getEncoder().encodeToString(b.toByteArray());}catch(IOException e){throw new IllegalStateException(e);}}
    static PdfInk decode(String raw){if(raw==null||raw.length()>MAX_ENCODED)throw new IllegalArgumentException("PDF 标注过大");PdfInk ink=new PdfInk();if(raw.isEmpty())return ink;try{DataInputStream d=new DataInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(raw)));int version=d.readUnsignedByte();if(version!=1&&version!=2)throw new IOException("version");int n=d.readUnsignedShort();if(n>MAX_STROKES)throw new IOException("strokes");for(int i=0;i<n;i++){int p=d.readInt();int type=d.readUnsignedByte();int c=d.readInt(),w=d.readUnsignedShort(),sz=d.readUnsignedShort();if(type>1||sz<1||sz>MAX_PER_STROKE||ink.points+sz>MAX_POINTS)throw new IOException("points");Stroke s=new Stroke(p,type==1,c,w);for(int j=0;j<sz*2;j++)s.points.add(d.readUnsignedShort());if(!ink.add(s))throw new IOException("stroke");}if(version==2){int nm=d.readUnsignedShort();if(nm<1||nm>MAX_MARKS)throw new IOException("marks");for(int i=0;i<nm;i++){int p=d.readInt(),a=d.readInt(),b=d.readInt(),c=d.readInt();String text=d.readUTF(),note=d.readUTF();int nr=d.readUnsignedShort();if(nr<1||nr>PdfTextSelection.MAX_RECTS)throw new IOException("rects");List<PdfTextSelection.Box> boxes=new ArrayList<>();for(int j=0;j<nr;j++)boxes.add(new PdfTextSelection.Box(d.readFloat(),d.readFloat(),d.readFloat(),d.readFloat()));Mark m=new Mark(p,a,b,c,text,note,boxes);for(Mark prior:ink.marks)if(prior.matches(p,a,b,text,boxes))throw new IOException("duplicate mark");ink.marks.add(m);}}if(d.read()!=-1)throw new IOException("trailing");return ink;}catch(IOException|IllegalArgumentException e){throw new IllegalArgumentException("PDF 标注记录无效",e);}}
}
