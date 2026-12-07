package org.calibreport.probe;
import java.io.IOException;
import java.text.BreakIterator;
import java.util.*;
/** PDF page-text ranges. Paragraph structure is not inferred from renderer line breaks. */
final class PdfQuoteRanges {
    static boolean supports(int index){return index!=2&&index!=3&&index!=4;}
    static Map<String,SearchQuoteExtractor.Slice> extract(String raw,int start,String text,String before,String after)throws IOException{
        return new Page(raw).extract(start,text,before,after,null);
    }
    static final class Page {
      final String raw; private BreakIterator sentences;
      Page(String raw){this.raw=Objects.requireNonNull(raw);}
      Map<String,SearchQuoteExtractor.Slice> extract(int start,String text,String before,String after,String only)throws IOException{
        if(!TextAnchor.matches(raw,start,text)||start<before.length()||raw.length()-start-text.length()<after.length()||!raw.regionMatches(start-before.length(),before,0,before.length())||!raw.regionMatches(start+text.length(),after,0,after.length()))throw new IOException("PDF 索引文字或上下文不一致，请重建索引");
        int end=start+text.length();Map<String,SearchQuoteExtractor.Slice> out=new LinkedHashMap<>();if(only==null||only.equals(SearchQuoteExtractor.LABELS[0]))put(out,0,raw,start,end);
        if(only==null||only.equals(SearchQuoteExtractor.LABELS[1])){if(sentences==null){sentences=BreakIterator.getSentenceInstance(Locale.ROOT);sentences.setText(raw);}BreakIterator it=sentences;int a=it.isBoundary(start)?start:it.preceding(start),b=it.isBoundary(end)?end:it.following(end);if(a>=0&&b>=end){while(a<start&&Character.isWhitespace(raw.charAt(a)))a++;while(b>end&&Character.isWhitespace(raw.charAt(b-1)))b--;put(out,1,raw,a,b);}}
        int[] lengths={50,150,300,500};for(int i=0;i<lengths.length;i++)if(only==null||only.equals(SearchQuoteExtractor.LABELS[5+i]))put(out,5+i,raw,Math.max(0,start-lengths[i]),Math.min(raw.length(),end+lengths[i]));return out;
    }
    }
    private static void put(Map<String,SearchQuoteExtractor.Slice> out,int label,String raw,int a,int b){if(!TextAnchor.boundary(raw,a))a--;if(!TextAnchor.boundary(raw,b))b++;if(b-a>QuoteStore.MAX_TEXT||b<=a)return;int x=Math.max(0,a-QuoteStore.MAX_CONTEXT),y=Math.min(raw.length(),b+QuoteStore.MAX_CONTEXT);if(!TextAnchor.boundary(raw,x))x++;if(!TextAnchor.boundary(raw,y))y--;out.put(SearchQuoteExtractor.LABELS[label],new SearchQuoteExtractor.Slice(a,raw.substring(a,b),raw.substring(x,a),raw.substring(b,y)));}
}
