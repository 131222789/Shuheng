package org.calibreport.probe;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
public class Stage133QuoteSourceTest {
    static int n;
    static void ck(boolean value){if(!value)throw new AssertionError("assertion "+(n+1));n++;}
    static QuoteStore.Quote quote(String book,int offset){return new QuoteStore.Quote(UUID.randomUUID().toString(),book,"原书名","原作者","原出版社","1866","ru","EPUB","chapter.xhtml","第一章",offset,"中文 Русский 😀","前文","后文",List.of("研究","语言学"),"备注",1000+offset);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("quote-source");
        try{
            QuoteStore store=new QuoteStore(TestResearchStorage.at(dir.toFile()));String a="a".repeat(64),b="b".repeat(64);
            QuoteStore.Quote first=quote(a,2),second=quote(a,33),other=quote(b,2);
            store.add(first);store.add(second);store.add(other);store.edit(first.id,List.of("研究","文学"),"新备注");
            Properties before=store.list().stream().filter(x->x.id.equals(first.id)).findFirst().orElseThrow().properties();
            Map<String,QuoteStore.SourceMetadata> metadata=new HashMap<>();metadata.put(a,new QuoteStore.SourceMetadata("新书名","新作者","新出版社","2026","zh","EPUB"));
            AtomicInteger calls=new AtomicInteger();QuoteStore.Snapshot snapshot=store.snapshotWithSources(key->{calls.incrementAndGet();return metadata.get(key);});
            ck(calls.get()==2);ck(snapshot.quotes.size()==3);ck(snapshot.count("研究")==3);ck(snapshot.count("文学")==1);
            List<QuoteStore.Quote> changed=QuoteStore.filter(snapshot.quotes,null,"新书名");ck(changed.size()==2);ck(QuoteStore.filter(snapshot.quotes,null,"新作者").size()==2);
            QuoteStore.Quote q=changed.stream().filter(x->x.id.equals(first.id)).findFirst().orElseThrow();
            ck(q.title.equals("新书名"));ck(q.author.equals("新作者"));ck(q.publisher.equals("新出版社"));ck(q.date.equals("2026"));ck(q.language.equals("zh"));ck(q.format.equals("EPUB"));
            ck(q.citation().contains("新作者，《新书名》，新出版社，2026"));ck(!q.citation().contains("原书名"));ck(q.text.equals(first.text));ck(q.chapter.equals(first.chapter));ck(q.start==first.start);ck(q.before.equals(first.before));ck(q.after.equals(first.after));ck(q.created==first.created);ck(q.collections.equals(List.of("研究","文学")));ck(q.note.equals("新备注"));
            ck(before.equals(store.list().stream().filter(x->x.id.equals(first.id)).findFirst().orElseThrow().properties()));ck(QuoteStore.filter(snapshot.quotes,null,"原书名").size()==1);
            metadata.put(a,new QuoteStore.SourceMetadata("再次修改","","","","","EPUB"));
            q=store.snapshotWithSources(metadata::get).quotes.stream().filter(x->x.id.equals(first.id)).findFirst().orElseThrow();ck(q.title.equals("再次修改"));ck(q.author.isEmpty());ck(q.publisher.isEmpty());ck(q.date.isEmpty());ck(!q.citation().contains("新出版社"));
            metadata.clear();q=store.snapshotWithSources(metadata::get).quotes.stream().filter(x->x.id.equals(first.id)).findFirst().orElseThrow();ck(q.title.equals("原书名"));ck(q.note.equals("新备注"));ck(q.collections.equals(List.of("研究","文学")));
            ck(before.equals(store.list().stream().filter(x->x.id.equals(first.id)).findFirst().orElseThrow().properties()));
            System.out.println("PASS "+n+" live source metadata assertions");
        }finally{try(var paths=Files.walk(dir)){for(Path p:paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
    }
}
