package org.calibreport.probe;
import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;import java.nio.charset.StandardCharsets;
public class Stage137QuotesTest {
    static int n;static void ck(boolean b){if(!b)throw new AssertionError("assertion "+(n+1));n++;}
    interface Action{void run()throws Exception;}static void reject(Action a)throws Exception{try{a.run();throw new AssertionError("accepted invalid operation");}catch(IOException|IllegalArgumentException expected){n++;}}
    static QuoteStore.Quote q(int offset,String before,String after){return new QuoteStore.Quote(UUID.randomUUID().toString(),"a".repeat(64),"旧书名","作者","出版社","1866","ru","EPUB","chapter.xhtml","第一章",offset,"свобода 😀",before,after,List.of("研究","语言学"),"备注",1000);}
    static byte[] archive(QuoteStore store,QuoteTemplateLibrary lib)throws Exception{ByteArrayOutputStream out=new ByteArrayOutputStream();QuoteBackup.exportTo(store.snapshot(),lib.snapshot(),out);return out.toByteArray();}
    static QuoteBackup.Data decode(byte[] b,File cache)throws Exception{return QuoteBackup.read(new ByteArrayInputStream(b),cache);}
    public static void main(String[] a)throws Exception{
        File root=Files.createTempDirectory("stage137").toFile();try{
            String prefix="甲😀".repeat(300),suffix="乙😀".repeat(300);QuoteStore.Quote legacy=q(5,"前文","后文");String raw=prefix+"前文"+legacy.text+"后文"+suffix;
            var c=QuoteReadingContext.recover(legacy,raw,1000);ck(c.extended);ck(c.before.endsWith("前文"));ck(c.before.length()>150);ck(c.after.startsWith("后文"));ck(c.after.length()>150);ck(c.display(true).substring(c.quoteStart(true),c.quoteStart(true)+legacy.text.length()).equals(legacy.text));ck(legacy.start==5);
            reject(()->QuoteReadingContext.recover(legacy,raw+raw,1000));reject(()->QuoteReadingContext.recover(legacy,raw.replace("前文","不同"),1000));reject(()->QuoteReadingContext.recover(legacy,raw.replace(legacy.text,"别的原文"),1000));
            QuoteStore.Quote exact=q(prefix.length()+2,"前文","后文");ck(QuoteReadingContext.recover(exact,raw+raw,1000).before.equals(c.before));
            QuoteStore.Quote unique=q(999,"","");ck(QuoteReadingContext.recover(unique,"a"+unique.text+"b",1000).extended);reject(()->QuoteReadingContext.recover(unique,unique.text+unique.text,1000));
            File source=new File(root,"source"),target=new File(root,"target");source.mkdir();target.mkdir();QuoteStore store=new QuoteStore(TestResearchStorage.at(source));QuoteTemplateLibrary lib=new QuoteTemplateLibrary(TestResearchStorage.at(source));
            ck(lib.snapshot().isEmpty());lib.save("临时模板","{作者}\n{引文正文}",false);ck(lib.snapshot().size()==1);
            lib.save("论文","{引文正文}\n{出处}",false);lib.save("语料","{序号} {引文正文}",false);ck(new QuoteTemplateLibrary(TestResearchStorage.at(source)).snapshot().size()==3);reject(()->lib.save("论文","{引文正文}",false));reject(()->lib.save("新模板","{作者}",false));reject(()->lib.save("不存在","{引文正文}",true));
            lib.save("论文","{引文正文}\n{书名}",true);ck(lib.snapshot().get("论文").endsWith("{书名}"));lib.rename("论文","论文引用");ck(!lib.snapshot().containsKey("论文"));ck(lib.snapshot().containsKey("论文引用"));reject(()->lib.rename("论文引用","语料"));lib.delete("临时模板");ck(!lib.snapshot().containsKey("临时模板"));
            store.add(legacy);store.edit(legacy.id,List.of("研究","语言学"),"更新备注");store.createCollection("空引文集");byte[] bytes=archive(store,lib);QuoteBackup.Data data=decode(bytes,root);ck(data.quotes.size()==1);ck(data.groups.contains("空引文集"));ck(data.templates.equals(lib.snapshot()));ck(data.quotes.get(0).note.equals("更新备注"));ck(data.quotes.get(0).text.equals(legacy.text));ck(data.quotes.get(0).start==legacy.start);ck(data.quotes.get(0).collections.equals(legacy.collections));
            QuoteStore dest=new QuoteStore(TestResearchStorage.at(target));QuoteTemplateLibrary destLib=new QuoteTemplateLibrary(TestResearchStorage.at(target));destLib.save("语料","{引文正文} 本地",false);dest.validateMerge(data.quotes,data.groups);destLib.validateMerge(data.templates);ck(dest.mergeBackup(data.quotes,data.groups)==1);ck(destLib.merge(data.templates)==1);ck(dest.snapshot().groups.contains("空引文集"));ck(destLib.snapshot().get("语料").endsWith("本地"));dest.edit(legacy.id,List.of("本地"),"本地备注");ck(dest.mergeBackup(data.quotes,data.groups)==0);ck(destLib.merge(data.templates)==0);ck(dest.list().get(0).note.equals("本地备注"));ck(dest.list().get(0).collections.equals(List.of("本地")));
            reject(()->decode(Arrays.copyOf(bytes,bytes.length-12),root));reject(()->dest.validateMerge(List.of(legacy,legacy),List.of()));ByteArrayOutputStream bad=new ByteArrayOutputStream();try(ZipOutputStream z=new ZipOutputStream(bad)){z.putNextEntry(new ZipEntry("../escape"));z.write(1);z.closeEntry();}reject(()->decode(bad.toByteArray(),root));ck(!new File(root,"escape").exists());ck(dest.list().size()==1);
            Map<String,String> tooMany=new LinkedHashMap<>();for(int i=0;i<101;i++)tooMany.put("模板"+i,"{引文正文}");reject(()->QuoteTemplateLibrary.encode(tooMany));ck(destLib.snapshot().size()==2);
            System.out.println("PASS "+n+" legacy context, named templates and backup assertions");
        }finally{try(var paths=Files.walk(root.toPath())){for(Path p:paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
    }
}
