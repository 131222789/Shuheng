package org.calibreport.probe;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
public class Stage132QuoteCollectionsTest {
    static int assertions;
    static void ck(boolean value){if(!value)throw new AssertionError("assertion "+(assertions+1));assertions++;}
    interface Action{void run()throws Exception;}
    static void rejects(Action a)throws Exception{try{a.run();throw new AssertionError("invalid operation accepted");}catch(IllegalArgumentException|IOException expected){assertions++;}}
    static QuoteStore.Quote make(String group,int at){return new QuoteStore.Quote(UUID.randomUUID().toString(),"a".repeat(64),"Преступление и наказание","陀思妥耶夫斯基","出版者","1866","ru","EPUB","ch1.xhtml","第一章",at,"свобода 😀\n中文", "前文", "后文",group,"备注\n原内容",1000L+at);}
    static QuoteStore.Quote get(QuoteStore s,String id)throws Exception{return s.list().stream().filter(q->q.id.equals(id)).findFirst().orElseThrow();}
    static List<Properties> records(QuoteStore s)throws Exception{List<Properties> rows=new ArrayList<>();for(QuoteStore.Quote q:s.list())rows.add(q.properties());return rows;}
    static boolean sameSource(QuoteStore.Quote a,QuoteStore.Quote b){return a.text.equals(b.text)&&a.start==b.start&&a.book.equals(b.book)&&a.chapter.equals(b.chapter)&&a.before.equals(b.before)&&a.after.equals(b.after)&&a.created==b.created;}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("quote-groups");
        try{
            QuoteStore store=new QuoteStore(TestResearchStorage.at(dir.toFile()));
            QuoteStore.Quote a=make("文学研究",17),b=make("语言学",41),c=make("未分类",70);store.add(a);store.add(b);store.add(c);
            
            QuoteStore.Snapshot initial=store.snapshot();ck(initial.quotes.size()==3);ck(initial.groups.equals(List.of("文学研究","语言学")));ck(initial.count("未分类")==1);ck(initial.count("文学研究")==1);ck(get(store,a.id).collections.equals(List.of("文学研究")));
            store.createCollection("空引文集");ck(store.snapshot().groups.contains("空引文集"));ck(store.snapshot().count("空引文集")==0);rejects(()->store.createCollection("  空引文集  "));rejects(()->store.createCollection("未分类"));rejects(()->store.createCollection(" "));rejects(()->store.createCollection("a\nb"));rejects(()->store.createCollection("x\ud800"));
            QuoteStore.Quote changed=store.edit(a.id,List.of("文学研究","语言学","语言学","未分类"),"新备注😀\n第二行");ck(changed.collections.equals(List.of("文学研究","语言学")));ck(changed.id.equals(a.id));ck(changed.text.equals(a.text));ck(changed.start==a.start);ck(changed.before.equals(a.before));ck(changed.created==a.created);ck(changed.citation().equals(a.citation()));ck(sameSource(a,get(store,a.id)));
            QuoteStore reopened=new QuoteStore(TestResearchStorage.at(dir.toFile()));ck(get(reopened,a.id).note.equals("新备注😀\n第二行"));ck(get(reopened,a.id).collections.equals(List.of("文学研究","语言学")));ck(reopened.snapshot().count("语言学")==2);ck(QuoteStore.filter(reopened.list(),"语言学","СВОБОДА").size()==2);ck(QuoteStore.filter(reopened.list(),null,"").size()==3);ck(QuoteStore.filter(reopened.list(),"未分类","").size()==1);
            List<Properties> stable=records(store);rejects(()->store.renameCollection("文学研究","语言学"));ck(stable.equals(records(store)));store.renameCollection("文学研究","俄国文学");ck(!store.snapshot().groups.contains("文学研究"));ck(get(store,a.id).collections.equals(List.of("俄国文学","语言学")));ck(store.snapshot().count("俄国文学")==1);ck(sameSource(a,get(store,a.id)));
            store.renameCollection("空引文集","空集改名");ck(store.snapshot().groups.contains("空集改名"));ck(store.snapshot().count("空集改名")==0);
            store.batch(List.of(a.id,b.id,c.id,a.id),List.of("专题"),QuoteStore.BatchMode.ADD);ck(store.snapshot().count("专题")==3);ck(store.snapshot().count("未分类")==0);ck(get(store,a.id).collections.equals(List.of("俄国文学","语言学","专题")));ck(get(store,b.id).note.equals(b.note));
            store.batch(List.of(a.id,b.id),List.of("语言学"),QuoteStore.BatchMode.REMOVE);ck(store.snapshot().count("语言学")==0);ck(store.snapshot().groups.contains("语言学"));ck(get(store,a.id).collections.equals(List.of("俄国文学","专题")));ck(get(store,b.id).collections.equals(List.of("专题")));
            store.batch(List.of(b.id,c.id),List.of("共同引文"),QuoteStore.BatchMode.REPLACE);ck(store.snapshot().count("共同引文")==2);ck(store.snapshot().count("专题")==1);ck(get(store,b.id).collections.equals(List.of("共同引文")));
            store.batch(List.of(c.id),List.of(),QuoteStore.BatchMode.REPLACE);ck(get(store,c.id).collections.isEmpty());ck(store.snapshot().count("未分类")==1);
            List<Properties> beforeFailure=records(store);rejects(()->store.batch(List.of(a.id,UUID.randomUUID().toString()),List.of("不会保存"),QuoteStore.BatchMode.ADD));ck(beforeFailure.equals(records(store)));ck(!store.snapshot().groups.contains("不会保存"));
            List<String> many=new ArrayList<>();for(int i=0;i<33;i++)many.add("集"+i);rejects(()->store.batch(List.of(a.id,b.id),many,QuoteStore.BatchMode.REPLACE));ck(beforeFailure.equals(records(store)));rejects(()->store.batch(List.of(a.id),List.of(),QuoteStore.BatchMode.ADD));rejects(()->store.batch(List.of(),List.of("专题"),QuoteStore.BatchMode.REMOVE));
            store.deleteCollection("专题");ck(store.list().size()==3);ck(get(store,a.id).collections.equals(List.of("俄国文学")));ck(!store.snapshot().groups.contains("专题"));store.deleteCollection("俄国文学");ck(get(store,a.id).collections.isEmpty());ck(store.snapshot().count("未分类")==2);ck(get(store,a.id).note.equals("新备注😀\n第二行"));
            store.createCollection("文学研究");ck(store.snapshot().count("文学研究")==0);ck(get(store,a.id).collections.isEmpty());ck(sameSource(a,get(store,a.id))); // retired legacy name never resurrects
            QuoteStore.Quote fresh=make("未分类",90).edited(List.of("文学研究","空集改名"),"新引文");store.add(fresh);ck(get(store,fresh.id).collections.equals(fresh.collections));ck(store.snapshot().count("文学研究")==1);store.delete(fresh.id);ck(store.snapshot().count("文学研究")==0);ck(store.snapshot().groups.contains("文学研究"));
            store.deleteCollection("空集改名");ck(!store.snapshot().groups.contains("空集改名"));ck(store.list().size()==3);
            store.delete(b.id);ck(store.list().stream().noneMatch(q->q.id.equals(b.id)));ck(store.list().size()==2);ck(store.snapshot().groups.contains("共同引文"));store.add(b.edited(List.of("新归属"),"重录"));ck(get(store,b.id).collections.equals(List.of("新归属")));ck(get(store,b.id).note.equals("重录"));
            ExecutorService executor=Executors.newFixedThreadPool(2);try{Future<?> f1=executor.submit(()->{new QuoteStore(TestResearchStorage.at(dir.toFile())).createCollection("并行1");return null;});Future<?> f2=executor.submit(()->{new QuoteStore(TestResearchStorage.at(dir.toFile())).createCollection("并行2");return null;});f1.get();f2.get();}finally{executor.shutdownNow();}ck(store.snapshot().groups.containsAll(List.of("并行1","并行2")));
            TestResearchStorage backend=TestResearchStorage.at(dir.toFile());backend.failRead=true;rejects(()->store.snapshot());rejects(()->store.createCollection("不应写入"));backend.failRead=false;ck(!store.snapshot().groups.contains("不应写入"));ck(get(store,a.id).note.equals("新备注😀\n第二行"));
            System.out.println("PASS "+assertions+" quotation collection assertions (multiple membership, counts, empty sets, rename/delete, atomic batch validation, original record fidelity, concurrent stores, read failure protection)");
        }finally{try(var stream=Files.walk(dir)){for(Path p:stream.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
    }
}
