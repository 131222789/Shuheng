package org.calibreport.probe;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
public class Stage1341QuoteExportTest {
    static int n; static void ck(boolean b){if(!b)throw new AssertionError("assertion "+(n+1));n++;}
    static QuoteStore.Quote quote(String key,int offset){return new QuoteStore.Quote(UUID.randomUUID().toString(),key,"原书名","原作者","原出版社","1866","ru","EPUB","chapter.xhtml","第一章",offset,"原文 свобода\n第二行 😀","前文","后文",List.of("文学","研究"),"个人备注",1000);}
    public static void main(String[] args)throws Exception{
        String a="a".repeat(64),b="b".repeat(64);QuoteStore.Quote q=quote(a,1),q2=quote(a,2),q3=quote(b,3);List<QuoteStore.Quote> chosen=new ArrayList<>(List.of(q,q2,q3));
        QuoteTextExport.Request req=new QuoteTextExport.Request(chosen,true,true,true,true);chosen.clear();ck(req.quotes.size()==3);
        ByteArrayOutputStream out=new ByteArrayOutputStream();AtomicInteger reads=new AtomicInteger();QuoteTextExport.write(out,req,key->{reads.incrementAndGet();return a.equals(key)?new QuoteStore.SourceMetadata("新书名","新作者","新出版社","2026","zh","EPUB"):null;});String txt=out.toString(StandardCharsets.UTF_8);
        ck(reads.get()==2);ck(txt.contains("原文 свобода\n第二行 😀"));ck(txt.contains("新作者，《新书名》，新出版社，2026，第一章"));ck(txt.contains("原作者，《原书名》，原出版社，1866，第一章"));ck(txt.contains("引文集：文学、研究"));ck(txt.contains("备注：个人备注"));ck(txt.contains("前文：前文\n后文：后文"));ck(q.title.equals("原书名"));
        out.reset();QuoteTextExport.write(out,new QuoteTextExport.Request(List.of(q),false,false,false,false),key->{throw new AssertionError("unrequested metadata lookup");});ck(out.toString(StandardCharsets.UTF_8).equals(q.text+"\n"));
        out.reset();QuoteTextExport.write(out,new QuoteTextExport.Request(List.of(q),true,false,false,false),key->null);ck(out.toString(StandardCharsets.UTF_8).equals(q.citation()+"\n"));
        try{new QuoteTextExport.Request(List.of(),true,false,false,false);throw new AssertionError("empty selection accepted");}catch(IllegalArgumentException expected){n++;}
        try{QuoteTextExport.write(new OutputStream(){public void write(int b)throws IOException{throw new IOException("disk full");}},req,key->null);throw new AssertionError("write failure lost");}catch(IOException expected){n++;}
        System.out.println("PASS "+n+" quotation TXT export assertions");
    }
}
