package org.calibreport.probe;

import java.io.IOException;
import java.util.*;

/** Versioned half-open ranges of canonical index sections / UTF-16 offsets.
 * A whole section ends at its text length; the source key identifies immutable content. */
final class CorpusRange {
    static final class Point implements Comparable<Point> {
        final int section,offset;
        Point(int section,int offset)throws IOException{if(section<0||offset<0)throw new IOException("无效文本位置");this.section=section;this.offset=offset;}
        public int compareTo(Point p){int c=Integer.compare(section,p.section);return c==0?Integer.compare(offset,p.offset):c;}
        public String toString(){return section+":"+offset;}
        static Point parse(String s)throws IOException{try{String[] p=s.split(":",-1);if(p.length!=2)throw new IllegalArgumentException();return new Point(Integer.parseInt(p[0]),Integer.parseInt(p[1]));}catch(IllegalArgumentException e){throw new IOException("无效文本位置",e);}}
    }
    static final class Span {
        final Point start,end;
        Span(Point start,Point end)throws IOException{if(start.compareTo(end)>=0)throw new IOException("起点必须早于终点");this.start=start;this.end=end;}
        boolean contains(Span s){return start.compareTo(s.start)<=0&&end.compareTo(s.end)>=0;}
        public String toString(){return start+"-"+end;}
        static Span parse(String s)throws IOException{String[] p=s.split("-",-1);if(p.length!=2)throw new IOException("无效文本范围");return new Span(Point.parse(p[0]),Point.parse(p[1]));}
    }
    final Span base;final List<Span> excluded;
    CorpusRange(Span base,List<Span> exclusions)throws IOException{
        this.base=base;List<Span> sorted=new ArrayList<>(exclusions);sorted.sort(Comparator.comparing(s->s.start));List<Span> merged=new ArrayList<>();
        for(Span s:sorted){if(!base.contains(s))throw new IOException("排除范围必须位于语料范围内");if(!merged.isEmpty()){Span last=merged.get(merged.size()-1);if(last.end.compareTo(s.start)>=0){merged.set(merged.size()-1,new Span(last.start,last.end.compareTo(s.end)>=0?last.end:s.end));continue;}}merged.add(s);}
        excluded=Collections.unmodifiableList(merged);if(included().isEmpty())throw new IOException("排除后没有剩余正文");
    }
    List<Span> included()throws IOException{List<Span> result=new ArrayList<>();Point cursor=base.start;for(Span s:excluded){if(cursor.compareTo(s.start)<0)result.add(new Span(cursor,s.start));cursor=s.end;}if(cursor.compareTo(base.end)<0)result.add(new Span(cursor,base.end));return result;}
    String encode(){StringBuilder b=new StringBuilder("idx1;").append(base);for(Span s:excluded)b.append(';').append(s);return b.toString();}
    static CorpusRange decode(String raw)throws IOException{if(raw==null||raw.length()>65536)throw new IOException("语料范围过大");String[] p=raw.split(";",-1);if(p.length<2||!p[0].equals("idx1"))throw new IOException("语料范围版本无效");List<Span> e=new ArrayList<>();for(int i=2;i<p.length;i++)e.add(Span.parse(p[i]));return new CorpusRange(Span.parse(p[1]),e);}
    CorpusRange exclude(Span s)throws IOException{List<Span> e=new ArrayList<>(excluded);e.add(s);return new CorpusRange(base,e);}
    CorpusRange restore()throws IOException{return new CorpusRange(base,Collections.emptyList());}
    /** Bounds in a given section; never concatenate separate included spans across a gap. */
    static int[] slice(Span s,int section,int length){if(section<s.start.section||section>s.end.section)return null;int a=section==s.start.section?s.start.offset:0,b=section==s.end.section?s.end.offset:length;return a>=0&&b<=length&&a<b?new int[]{a,b}:null;}
    static void checkPoint(Point p,int section,String text)throws IOException{if(p.section==section&&!TextAnchor.boundary(text,p.offset))throw new IOException("文本边界无效或来源已变化");}
}
