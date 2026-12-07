package org.calibreport.probe;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class Stage134SearchQuotesTest {
    static int n;static void ck(boolean b){if(!b)throw new AssertionError("assertion "+(n+1));n++;}
    static SearchQuoteExtractor.Node node(String tag,String text,String tail,SearchQuoteExtractor.Node... children){return new SearchQuoteExtractor.Node(tag,text,tail,List.of(children));}
    static Map<String,SearchQuoteExtractor.Slice> extract(SearchQuoteExtractor.Chapter c,int pos,String text)throws Exception {return c.extract(pos,text,c.flat.substring(Math.max(0,pos-75),pos),c.flat.substring(pos+text.length(),Math.min(c.flat.length(),pos+text.length()+75)));}
    static QuoteStore.Quote quote(SearchQuoteExtractor.Slice s,String key){return new QuoteStore.Quote(UUID.randomUUID().toString(),key,"书名","作者","出版社","2026","ru","EPUB","chapter.xhtml","第一章",s.start,s.text,s.before,s.after,List.of("研究","语料"),"",1000);}
    public static void main(String[] args)throws Exception{
        var c=new SearchQuoteExtractor.Chapter(node("body","","",node("p","前文。","\n",node("ruby","字","。",node("rt","зи","")),node("span"," свобода. Новое предложение. Свобода снова!","")),node("p","第二段。自由。下一句。","",node("script","不得进入"," 😀"))));
        ck(c.raw.contains("字зи"));ck(!c.flat.contains("зи"));ck(!c.raw.contains("不得进入"));ck(c.raw.endsWith(" 😀"));
        int a=c.flat.indexOf("свобода"),b=c.flat.indexOf("Свобода");var x=extract(c,a,"свобода");var y=extract(c,b,"Свобода");
        ck(x.get("命中词句").start==a+2);ck(y.get("命中词句").start==b+2);ck(x.get("完整段落").text.equals(y.get("完整段落").text));ck(x.get("完整段落").start==y.get("完整段落").start);ck(x.get("完整段落").text.contains("字зи"));
        ck(x.get("完整句子").text.equals("свобода."));ck(y.get("完整句子").text.equals("Свобода снова!"));ck(x.get("段内前后各一句").text.contains("Новое предложение."));ck(!x.get("完整段落").text.contains("第二段"));
        var z=extract(c,c.flat.indexOf("自由"),"自由");ck(z.get("完整句子").text.equals("自由。"));ck(z.get("完整段落").text.startsWith("第二段"));
        for(var map:List.of(x,y,z))for(var s:map.values()){ck(c.raw.substring(s.start,s.start+s.text.length()).equals(s.text));ck(c.raw.substring(s.start-s.before.length(),s.start).equals(s.before));ck(c.raw.substring(s.start+s.text.length(),s.start+s.text.length()+s.after.length()).equals(s.after));quote(s,"a".repeat(64));}
        try{c.extract(a,"свобода","错误前文","");throw new AssertionError("stale context accepted");}catch(IOException expected){n++;}
        try{c.extract(-1,"свобода","","");throw new AssertionError("bad offset accepted");}catch(IOException expected){n++;}
        Set<List<String>> distinct=new HashSet<>();ck(distinct.add(SearchQuoteExtractor.identity("A","ch",x.get("完整段落"))));ck(!distinct.add(SearchQuoteExtractor.identity("A","ch",y.get("完整段落"))));ck(distinct.add(SearchQuoteExtractor.identity("B","ch",y.get("完整段落"))));ck(distinct.add(SearchQuoteExtractor.identity("A","other",y.get("完整段落"))));ck(distinct.add(SearchQuoteExtractor.identity("A","ch",x.get("命中词句"))));ck(distinct.add(SearchQuoteExtractor.identity("A","ch",y.get("命中词句"))));
        var ruby=extract(c,c.flat.indexOf("字。"),"字。");ck(ruby.get("命中词句").text.equals("字зи。"));
        var maths=new SearchQuoteExtractor.Chapter(node("body","前","",node("math",""," 后文",node("mfrac","","",node("mi","x",""),node("mn","2","")))));ck(maths.raw.equals("前x2 后文"));ck(maths.flat.equals("前 后文"));ck(extract(maths,2,"后文").get("命中词句").start==4);
        var huge=new SearchQuoteExtractor.Chapter(node("body","","",node("p","A".repeat(4100)+" 关键词","")));var big=extract(huge,huge.flat.indexOf("关键词"),"关键词");ck(!big.containsKey("完整段落"));ck(big.containsKey("命中词句"));
        var emoji=new SearchQuoteExtractor.Chapter(node("body","😀"+"a".repeat(49)+"词"+"a".repeat(49)+"😀",""));var e=extract(emoji,51,"词");ck(e.get("前后各 50 字符").text.startsWith("😀"));ck(e.get("前后各 50 字符").text.endsWith("😀"));quote(e.get("前后各 50 字符"),"b".repeat(64));
        Path dir=Files.createTempDirectory("batch-quotes");try{QuoteStore store=new QuoteStore(TestResearchStorage.at(dir.toFile()));var q1=quote(x.get("命中词句"),"a".repeat(64));var q2=quote(y.get("命中词句"),"a".repeat(64));var q3=quote(z.get("完整段落"),"b".repeat(64));ck(store.addBatch(List.of(q1,q2,q3))==3);ck(store.snapshot().count("研究")==3);ck(store.snapshot().count("语料")==3);ck(store.list().stream().anyMatch(q->q.book.equals(q3.book)&&q.text.equals(q3.text)));var q4=quote(x.get("完整段落"),"a".repeat(64));try{store.addBatch(List.of(q4,q1));throw new AssertionError("existing ID accepted");}catch(IOException expected){n++;}ck(store.list().size()==3);try{store.addBatch(List.of(q4,q4));throw new AssertionError("duplicate ID accepted");}catch(IOException expected){n++;}ck(store.list().size()==3);ck(store.addBatch(List.of(q4))==1);ck(store.list().size()==4);}
        finally{try(var walk=Files.walk(dir)){for(Path p:walk.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}}
        System.out.println("PASS "+n+" search quotation extraction, exact anchors, Unicode, bulk storage and rejection assertions");
    }
}
