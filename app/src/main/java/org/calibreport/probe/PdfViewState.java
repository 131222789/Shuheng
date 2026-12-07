package org.calibreport.probe;

import java.util.TreeSet;

/** Per-book viewport preferences and page bookmarks, independent of Android. */
final class PdfViewState {
    static final int MAX_BOOKMARKS=1000;
    boolean widthFit=false, dark=false, continuous=true;
    // Layout 0 = single, 1 = double, 2 = responsive auto. Old records keep single.
    int layout=2;
    boolean cover=true, rtl=false;
    float stripFraction=-1f;
    boolean spread(float widthDp,float heightDp){return layout==1||(layout==2&&widthDp>=600&&widthDp>=heightDp*1.1f);}

    int turns=0;
    float zoom=1f;
    final TreeSet<Integer> bookmarks=new TreeSet<>();
    static float fit(float width,float height,float imageW,float imageH,boolean widthFit,int turns){
        if(width<=0||height<=0||imageW<=0||imageH<=0)return 1f;
        if((turns&1)!=0){float swap=imageW;imageW=imageH;imageH=swap;}
        return widthFit?width/imageW:Math.min(width/imageW,height/imageH);
    }
    static float zoom(float value){return Float.isFinite(value)?Math.max(1f,Math.min(4f,value)):1f;}
    boolean toggle(int page){if(bookmarks.remove(page))return true;if(page<0||bookmarks.size()>=MAX_BOOKMARKS)return false;bookmarks.add(page);return true;}
    void restrict(int count){bookmarks.removeIf(p->p>=count);}
    String encode(){StringBuilder s=new StringBuilder("3;").append(widthFit?1:0).append(';').append(turns).append(';').append(zoom).append(';').append(dark?1:0).append(';');for(int p:bookmarks){if(s.charAt(s.length()-1)!=';')s.append(',');s.append(p);}return s.append(';').append(continuous?1:0).append(';').append(stripFraction).append(';').append(layout).append(';').append(cover?1:0).append(';').append(rtl?1:0).toString();}
    static PdfViewState decode(String raw){
        if(raw==null||raw.length()>12000)throw new IllegalArgumentException("PDF 设置无效");
        String[] fields=raw.split(";",-1);boolean old=fields.length==6&&fields[0].equals("1"), modern=fields.length==8&&fields[0].equals("2");boolean latest=fields.length==11&&fields[0].equals("3");if((!old&&!modern&&!latest)||!fields[1].matches("[01]")||!fields[2].matches("[0-3]")||!fields[4].matches("[01]"))throw new IllegalArgumentException("PDF 设置无效");
        PdfViewState s=new PdfViewState();s.widthFit=fields[1].equals("1");s.turns=Integer.parseInt(fields[2]);s.zoom=Float.parseFloat(fields[3]);s.dark=fields[4].equals("1");if(!Float.isFinite(s.zoom)||s.zoom<1||s.zoom>4)throw new IllegalArgumentException("PDF 缩放无效");
        if(!fields[5].isEmpty()){String[] list=fields[5].split(",",-1);if(list.length>MAX_BOOKMARKS)throw new IllegalArgumentException("PDF 书签过多");for(String item:list){int p=Integer.parseInt(item);if(p<0||!s.bookmarks.add(p))throw new IllegalArgumentException("PDF 书签无效");}}
        if(modern||latest){if(!fields[6].matches("[01]"))throw new IllegalArgumentException("PDF 阅读模式无效");s.continuous=fields[6].equals("1");s.stripFraction=Float.parseFloat(fields[7]);if(!Float.isFinite(s.stripFraction)||(s.stripFraction!=-1f&&s.stripFraction!=-2f&&(s.stripFraction<0||s.stripFraction>1)))throw new IllegalArgumentException("PDF 滚动位置无效");}
        if(latest){if(!fields[8].matches("[0-2]")||!fields[9].matches("[01]")||!fields[10].matches("[01]"))throw new IllegalArgumentException("PDF 双页设置无效");s.layout=Integer.parseInt(fields[8]);s.cover=fields[9].equals("1");s.rtl=fields[10].equals("1");}else s.layout=0;
        return s;
    }
    static PdfViewState load(String raw){try{return decode(raw);}catch(IllegalArgumentException e){return new PdfViewState();}}
}
