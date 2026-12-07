package org.calibreport.probe;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** Exercises production session, staging and archive services directly (no UI stubs). */
public class RC2ModuleServicesTest {
    static int checks;
    static void check(boolean result){if(!result)throw new AssertionError("check "+(checks+1));checks++;}
    static class Memory implements SessionPersistence.Storage {
        String snapshot="",split="";boolean succeeds=true;int commits;
        public String read(String k){return k.equals("snapshot")?snapshot:split;}
        public boolean commit(String snapshot,String split){commits++;if(!succeeds)return false;this.snapshot=snapshot;this.split=split==null?"":split;return true;}
    }
    static void sessions()throws Exception{
        Memory memory=new Memory();SessionPersistence persistence=new SessionPersistence(memory);
        ReadingSessions tabs=new ReadingSessions();String a="a".repeat(64),b="b".repeat(64);
        check(persistence.restore(tabs,k->"",x->{})==null);
        tabs.activate(a,"第一本",false);tabs.activate(b,"Вторая",false);tabs.activate(a,"第一本",false);
        SplitSessionState split=new SplitSessionState(a,b,true,true,.4f,true,true);
        check(persistence.save(tabs,true,true,split));check(memory.commits==1);
        check(memory.snapshot.equals(ReadingSessionStore.encode(tabs.list(),a,true,true)));check(memory.split.equals(split.encode()));
        ReadingSessions loaded=new ReadingSessions();SessionPersistence.Restored restored=persistence.restore(loaded,k->k.equals(a)?"修改书名":"Вторая",x->{});
        check(restored.resume&&restored.barOpen&&!restored.needsRewrite);check(restored.split!=null&&restored.split.encode().equals(split.encode()));
        check(loaded.active().equals(a)&&loaded.get(a).title.equals("修改书名"));check(loaded.size()==2);
        List<String> logs=new ArrayList<>();restored=persistence.restore(loaded,k->{if(k.equals(a))throw new IOException("missing");return "Вторая";},logs::add);
        check(!restored.resume&&restored.needsRewrite&&restored.split==null&&loaded.size()==1);check(logs.size()==1&&logs.get(0).contains(a));
        memory.split="bad";restored=persistence.restore(loaded,k->"书",x->{});check(restored.resume&&restored.split==null);
        check(persistence.save(tabs,false,true,split)&&memory.split.isEmpty());
        memory.succeeds=false;check(!persistence.save(tabs,true,true,split));
        memory.snapshot="broken";try{persistence.restore(loaded,k->"",x->{});throw new AssertionError();}catch(IllegalArgumentException expected){checks++;}
    }
    static QuoteStore.Quote quote(){return new QuoteStore.Quote(UUID.randomUUID().toString(),"a".repeat(64),"原书名","作者","出版社","2026","zh","EPUB","a.xhtml","第一章",4,"自由 свобода 😀","前文","后文",List.of("研究"),"备注",1);}
    static long files(File dir){String[] names=dir.list();if(names==null)throw new AssertionError("missing cache");return names.length;}
    static void exports(File cache)throws Exception{
        QuoteStore.Quote q=quote();QuoteStore.SourceMetadata metadata=new QuoteStore.SourceMetadata("新书名","新作者","出版社","2026","zh","EPUB");
        for(QuoteExportFormats.Format format:QuoteExportFormats.Format.values()){
            QuoteExportFormats.Options options=new QuoteExportFormats.Options(format,true,true,true,true);
            QuoteExportService.StagedQuoteExport generated=QuoteExportService.stage(cache,(sink,cancel)->sink.accept(q),options,()->false,k->metadata);
            check(generated.count==1&&generated.format==format&&generated.file.length()>0);check(files(cache)==1);
            if(format==QuoteExportFormats.Format.DOCX){try(java.util.zip.ZipFile zip=new java.util.zip.ZipFile(generated.file)){check(new String(zip.getInputStream(zip.getEntry("word/document.xml")).readAllBytes(),StandardCharsets.UTF_8).contains("新书名"));}}
            else check(Files.readString(generated.file.toPath()).contains("新书名"));
            check(generated.file.delete()&&files(cache)==0);
        }
        QuoteExportFormats.Options options=new QuoteExportFormats.Options(QuoteExportFormats.Format.TXT,true,true,true,true);
        try{QuoteExportService.stage(cache,(sink,cancel)->{},options,()->false,k->null);throw new AssertionError();}catch(IOException expected){check(files(cache)==0);}
        try{QuoteExportService.stage(cache,(sink,cancel)->sink.accept(q),options,()->true,k->null);throw new AssertionError();}catch(InterruptedIOException expected){check(files(cache)==0);}
        try{QuoteExportService.stage(cache,(sink,cancel)->{sink.accept(q);throw new IOException("source failed");},options,()->false,k->null);throw new AssertionError();}catch(IOException expected){check(files(cache)==0);}
        check(q.title.equals("原书名"));
    }
    static void archives(File root,File cache)throws Exception{
        File source=new File(root,"source"),dest=new File(root,"dest");check(source.mkdirs()&&dest.mkdirs());
        QuoteStore a=new QuoteStore(TestResearchStorage.at(source)),b=new QuoteStore(TestResearchStorage.at(dest));QuoteTemplateLibrary ta=new QuoteTemplateLibrary(TestResearchStorage.at(source)),tb=new QuoteTemplateLibrary(TestResearchStorage.at(dest));
        QuoteStore.Quote q=quote();a.add(q);a.createCollection("空引文集");ta.save("论文",QuoteTemplate.DEFAULT,false);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();QuoteArchiveService.exportTo(cache,a::snapshot,ta,()->bytes);check(bytes.size()>0&&files(cache)==0);
        QuoteArchiveService.Restore restored=QuoteArchiveService.merge(cache,b,tb,new ByteArrayInputStream(bytes.toByteArray()));check(restored.quotes==1&&restored.templates==1);check(b.snapshot().groups.contains("空引文集")&&b.snapshot().quotes.get(0).text.equals(q.text));
        check(tb.snapshot().get("论文").equals(QuoteTemplate.DEFAULT));
        restored=QuoteArchiveService.merge(cache,b,tb,new ByteArrayInputStream(bytes.toByteArray()));check(restored.quotes==0&&restored.templates==0);
        try{QuoteArchiveService.exportTo(cache,a::snapshot,ta,()->null);throw new AssertionError();}catch(IOException expected){check(files(cache)==0);}
        try{QuoteArchiveService.merge(cache,b,tb,new ByteArrayInputStream(new byte[]{1,2,3}));throw new AssertionError();}catch(IOException expected){check(b.snapshot().quotes.size()==1&&files(cache)==0);}
    }
    public static void main(String[] args)throws Exception{
        File root=Files.createTempDirectory(new File(args[0]).toPath(),"rc2-").toFile(),cache=new File(root,"cache");check(cache.mkdir());
        sessions();exports(cache);archives(root,cache);System.out.println("PASS "+checks+" production session/export/archive service assertions");
    }
}
