package org.calibreport.probe;

import java.io.IOException;

/** The display uses a single continuous excerpt. Extended context must verify the original anchor. */
final class QuoteReadingContext {
    final String before,text,after; final boolean extended,moreBefore,moreAfter;
    private QuoteReadingContext(String before,String text,String after,boolean extended,boolean moreBefore,boolean moreAfter){this.before=before;this.text=text;this.after=after;this.extended=extended;this.moreBefore=moreBefore;this.moreAfter=moreAfter;}
    static QuoteReadingContext saved(QuoteStore.Quote q){return new QuoteReadingContext(q.before,q.text,q.after,false,q.start>q.before.length(),false);}
    static QuoteReadingContext verified(QuoteStore.Quote q,String raw,int limit)throws IOException{
        if(limit<0||limit>2000)throw new IllegalArgumentException("上下文范围无效");
        int a=q.start,b=a+q.text.length();
        if(!TextAnchor.matches(raw,a,q.text)||a<q.before.length()||raw.length()-b<q.after.length()||!raw.regionMatches(a-q.before.length(),q.before,0,q.before.length())||!raw.regionMatches(b,q.after,0,q.after.length())||!boundary(raw,a)||!boundary(raw,b))throw new IOException("原文位置或已保存上下文不匹配");
        int x=Math.max(0,a-limit),y=b+Math.min(raw.length()-b,limit);if(!boundary(raw,x))x++;if(!boundary(raw,y))y--;
        return new QuoteReadingContext(raw.substring(x,a),q.text,raw.substring(b,y),true,x>0,y<raw.length());
    }
    /** Older anchors may use a different text projection. Re-anchor only by a unique exact
     * saved passage (including all available context), never by a closest-offset guess. */
    static QuoteReadingContext recover(QuoteStore.Quote q,String raw,int limit)throws IOException{
        try{return verified(q,raw,limit);}catch(IOException mismatch){
            String needle=q.before+q.text+q.after;
            int match=raw.indexOf(needle);
            if(match<0||raw.indexOf(needle,match+1)>=0)throw new IOException("旧引文原文或上下文无法唯一匹配",mismatch);
            int a=match+q.before.length();
            QuoteStore.Quote relocated=new QuoteStore.Quote(q.id,q.book,q.title,q.author,q.publisher,q.date,q.language,q.format,q.chapter,q.chapterTitle,a,q.text,q.before,q.after,q.collections,q.note,q.created);
            return verified(relocated,raw,limit);
        }
    }
    private static boolean boundary(String s,int n){return TextAnchor.boundary(s,n);}
    String display(boolean context){return context?(moreBefore?"…":"")+before+text+after+(moreAfter?"…":""):text;}
    int quoteStart(boolean context){return context?before.length()+(moreBefore?1:0):0;}
}
