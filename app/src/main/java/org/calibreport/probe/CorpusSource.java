package org.calibreport.probe;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Reads the shared text index one section at a time; no whole-book text copy. */
final class CorpusSource {
    static final class Section {
        final String path,title;final int length;
        Section(String path,String title,int length){this.path=path;this.title=title;this.length=length;}
    }
    interface Visitor { boolean visit(int number,String path,String title,String text)throws IOException; }
    static void walk(File f,BooleanSupplier cancelled,Visitor visitor)throws IOException{
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(f)))){
            if(in.readInt()!=LibraryTextIndex.MAGIC)throw new IOException("正文索引版本不符");int count=in.readInt();if(count<1||count>LibraryTextIndex.MAX_PDF_PAGES)throw new IOException("正文索引节数无效");
            for(int i=0;i<count;i++){LibraryTextIndex.check(cancelled);String path=LibraryTextIndex.read(in),title=LibraryTextIndex.read(in),text=LibraryTextIndex.read(in);if(!visitor.visit(i,path,title,text))break;}
        }
    }
    static List<Section> sections(File f,BooleanSupplier cancelled)throws IOException{List<Section> result=new ArrayList<>();walk(f,cancelled,(i,p,t,s)->{result.add(new Section(p,t,s.length()));return true;});return result;}
    static String section(File f,int n,BooleanSupplier cancelled)throws IOException{String[] text={null};walk(f,cancelled,(i,p,t,s)->{if(i==n){text[0]=s;return false;}return true;});if(text[0]==null)throw new IOException("正文节不存在");return text[0];}
    static CorpusRange full(List<Section> sections)throws IOException{if(sections.isEmpty())throw new IOException("没有正文");int n=sections.size()-1;return new CorpusRange(new CorpusRange.Span(new CorpusRange.Point(0,0),new CorpusRange.Point(n,sections.get(n).length)),Collections.emptyList());}
    static final class Preview {final String text;final LibraryTextIndex.Hit first;final long length;Preview(String text,LibraryTextIndex.Hit first,long length){this.text=text;this.first=first;this.length=length;}}
    static Preview preview(File f,CorpusRange range,int limit,BooleanSupplier cancelled)throws IOException{
        List<CorpusRange.Span> spans=range.included();List<CorpusRange.Point> points=new ArrayList<>();points.add(range.base.start);points.add(range.base.end);for(CorpusRange.Span e:range.excluded){points.add(e.start);points.add(e.end);}points.sort(Comparator.naturalOrder());int[] point={0},cursor={0};StringBuilder preview=new StringBuilder();LibraryTextIndex.Hit[] first={null};long[] length={0};
        walk(f,cancelled,(i,p,t,s)->{
            while(point[0]<points.size()&&points.get(point[0]).section==i){CorpusRange.checkPoint(points.get(point[0]),i,s);point[0]++;}
            while(cursor[0]<spans.size()&&spans.get(cursor[0]).end.section<i)cursor[0]++;
            for(int j=cursor[0];j<spans.size();j++){CorpusRange.Span span=spans.get(j);if(span.start.section>i)break;int[] slice=CorpusRange.slice(span,i,s.length());if(slice==null)continue;int a=slice[0],b=slice[1];length[0]+=b-a;
                if(first[0]==null){int end=Math.min(b,a+48);if(!TextAnchor.boundary(s,end))end--;first[0]=new LibraryTextIndex.Hit(p,t,i,a,s.substring(a,end),s.substring(Math.max(0,a-75),a),s.substring(end,Math.min(s.length(),end+75)));}
                if(preview.length()<limit){if(preview.length()>0)preview.append('\n');int end=Math.min(b,a+Math.max(0,limit-preview.length()));if(!TextAnchor.boundary(s,end))end--;preview.append(s,a,end);}
            }return i<range.base.end.section;
        });if(point[0]!=points.size()||length[0]==0)throw new IOException("语料范围没有有效正文或来源已变化");return new Preview(preview.toString(),first[0],length[0]);
    }
}
