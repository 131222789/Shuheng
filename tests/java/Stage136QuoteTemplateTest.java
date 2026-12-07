package org.calibreport.probe;
import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.*;import java.util.*;import java.util.function.UnaryOperator;import java.util.zip.*;import javax.xml.parsers.*;
public class Stage136QuoteTemplateTest {
    static int n;static void ck(boolean b){if(!b)throw new AssertionError("assertion "+(n+1));n++;}
    static void rejected(String s){try{QuoteTemplate.compile(s);throw new AssertionError("invalid template accepted: "+s);}catch(IllegalArgumentException expected){n++;}}
    static QuoteStore.Quote quote(String text,int start,String before,String after){return new QuoteStore.Quote(UUID.randomUUID().toString(),"a".repeat(64),"原书名","原作者","原出版社","1866","ru","EPUB","chapter.xhtml","第一章",start,text,before,after,List.of("研究","文学"),"备注",1000);}
    static String utf(ByteArrayOutputStream b){return b.toString(StandardCharsets.UTF_8);}
    public static void main(String[] args)throws Exception{
        QuoteStore.Quote q=quote("原文 {作者} *自由* <tag> & 😀\n第二行",4,"前文😀","后文");
        var template=QuoteTemplate.compile("{序号}. {引文正文}\n《{书名}》/{作者}/{章节}/{出版社}/{出版日期}\n{前文}|{后文}\n{{{文种}}} {格式} {章节路径} {正文偏移} {书籍标识}\n{引文集} {备注}");
        String rendered=template.render(q,7,UnaryOperator.identity());
        ck(rendered.startsWith("7. "+q.text));ck(rendered.contains("《原书名》/原作者/第一章/原出版社/1866"));ck(rendered.contains("前文😀|后文"));ck(rendered.contains("{ru} EPUB chapter.xhtml 4 "+q.book));ck(rendered.contains("研究、文学 备注"));ck(rendered.contains("{作者}"));
        ck(QuoteTemplate.compile(QuoteTemplate.DEFAULT).render(q,1,UnaryOperator.identity()).contains(q.citation()));
        ck(QuoteTemplate.compile("{引文正文} {{ }}").render(q,1,UnaryOperator.identity()).equals(q.text+" { }"));
        for(String invalid:List.of("","{作者}","{引文正文}{不存在}","{引文正文}{作者","{引文正文}}","{{引文正文}}","{引文正文}"+"a".repeat(8192),"{引文正文}\ud800"))rejected(invalid);
        try{new QuoteExportFormats.Options(QuoteExportFormats.Format.CSV,false,false,false,false,template);throw new AssertionError();}catch(IllegalArgumentException expected){n++;}
        var updated=new QuoteStore.SourceMetadata("新书名","新作者","新出版社","2026","zh","EPUB");
        for(var f:List.of(QuoteExportFormats.Format.TXT,QuoteExportFormats.Format.MARKDOWN,QuoteExportFormats.Format.DOCX)){
            ByteArrayOutputStream out=new ByteArrayOutputStream();int[] calls={0};ck(QuoteExportFormats.write(out,new QuoteExportFormats.Options(f,false,false,false,false,template),sink->{sink.accept(q);sink.accept(q);},key->{calls[0]++;return updated;})==2);ck(calls[0]==1);
            if(f==QuoteExportFormats.Format.DOCX){Path path=Path.of(args[0],"custom.docx");Files.write(path,out.toByteArray());try(ZipFile zip=new ZipFile(path.toFile())){var doc=DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(zip.getInputStream(zip.getEntry("word/document.xml")));String text=doc.getDocumentElement().getTextContent();ck(text.contains("新书名"));ck(text.contains("1. 原文 {作者} *自由* <tag> & 😀"));ck(text.contains("2. 原文"));}}
            else{String text=utf(out);ck(text.contains("新书名"));ck(text.contains("2. 原文"));if(f==QuoteExportFormats.Format.TXT)ck(text.contains(q.text));else{ck(text.contains("\\*自由\\* &lt;tag&gt; &amp;"));ck(text.contains("\\{作者\\}"));}}
        }
        ByteArrayOutputStream all=new ByteArrayOutputStream();ck(QuoteExportFormats.write(all,new QuoteExportFormats.Options(QuoteExportFormats.Format.TXT,false,false,false,false,QuoteTemplate.compile("{序号} {引文正文}")),sink->{for(int i=0;i<1200;i++)sink.accept(q);},key->null)==1200);ck(utf(all).contains("1200. ")==false);ck(utf(all).contains("1200 原文"));
        String before="开头\n"+"甲😀".repeat(400),after="乙😀".repeat(400)+"\n结尾",raw=before+"自由\nслово"+after;
        String selected="自由\nслово";var anchor=quote(selected,before.length(),before.substring(before.length()-150),after.substring(0,150));
        var saved=QuoteReadingContext.saved(anchor);ck(!saved.extended);ck(saved.display(false).equals(selected));ck(saved.display(true).substring(saved.quoteStart(true),saved.quoteStart(true)+selected.length()).equals(selected));
        var expanded=QuoteReadingContext.verified(anchor,raw,1000);ck(expanded.extended);ck(expanded.before.length()<=1000&&expanded.before.length()>150);ck(expanded.after.length()<=1000&&expanded.after.length()>150);ck(expanded.moreBefore&&expanded.moreAfter);ck(expanded.display(true).substring(expanded.quoteStart(true),expanded.quoteStart(true)+selected.length()).equals(selected));ck(!Character.isLowSurrogate(expanded.before.charAt(0)));ck(!Character.isHighSurrogate(expanded.after.charAt(expanded.after.length()-1)));ck(expanded.display(false).equals(selected));
        for(String changed:List.of(raw.replace(selected,"其他词语"),raw.substring(0,before.length()-1)+"X"+selected+after,raw.substring(0,before.length()+selected.length())+"X"+after.substring(1),"")){try{QuoteReadingContext.verified(anchor,changed,1000);throw new AssertionError();}catch(IOException expected){n++;}}
        var edge=quote("首",0,"","尾");var atEdge=QuoteReadingContext.verified(edge,"首尾",1000);ck(atEdge.display(true).equals("首尾"));ck(!atEdge.moreBefore&&!atEdge.moreAfter);ck(atEdge.quoteStart(true)==0);ck(q.title.equals("原书名"));
        System.out.println("PASS "+n+" template and verified reading-context assertions");
    }
}
