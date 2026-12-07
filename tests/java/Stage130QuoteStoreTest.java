package org.calibreport.probe;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class Stage130QuoteStoreTest {
    static int count;
    static void ck(boolean b){if(!b)throw new AssertionError("assertion "+(count+1));count++;}
    static QuoteStore.Quote quote(String book,int offset,String group,String text,long time){return new QuoteStore.Quote(UUID.randomUUID().toString(),book,"罪与罚","Достоевский","出版社","1866","ru","EPUB","chapter.xhtml","第一章",offset,text,"前文😀","после",group,"备注\n第二行",time);}
    public static void main(String[] args)throws Exception{
        File dir=Files.createTempDirectory("quotes-test").toFile();
        try{
            String a="a".repeat(64),b="b".repeat(64),text="Русский 😀\n中文\t第二段\\=：";
            QuoteStore store=new QuoteStore(TestResearchStorage.at(dir));ck(store.list().isEmpty());
            QuoteStore.Quote q=quote(a,27," 研究 ",text,1000),same=quote(a,129,"研究",text,2000),other=quote(b,27,"",text,3000);
            store.add(q);store.add(same);store.add(other);ck(store.list().size()==3);
            store=new QuoteStore(TestResearchStorage.at(dir));List<QuoteStore.Quote> all=store.list();ck(all.get(0).id.equals(other.id));ck(all.get(0).collection.equals(QuoteStore.DEFAULT_COLLECTION));ck(all.get(1).start==129);ck(all.get(2).start==27);ck(all.get(2).text.equals(text));ck(all.get(2).before.equals("前文😀"));ck(all.get(2).note.equals("备注\n第二行"));ck(all.get(2).collection.equals("研究"));ck(all.get(0).book.equals(b));ck(all.get(2).book.equals(a));
            ck(QuoteStore.filter(all,"研究","РУССКИЙ").size()==2);ck(QuoteStore.filter(all,null,"罪与罚").size()==3);ck(QuoteStore.filter(all,null,"missing").isEmpty());
            QuoteStore.Quote edited=store.edit(q.id,"新研究","补充备注");ck(edited.text.equals(text));ck(edited.start==q.start);ck(edited.created==q.created);ck(edited.id.equals(q.id));ck(edited.book.equals(q.book));ck(edited.citation().contains("1866"));ck(edited.citation().contains("第一章"));ck(!edited.citation().contains("第27页"));ck(QuoteStore.filter(store.list(),"新研究","补充备注").size()==1);
            try{store.add(q);throw new AssertionError("duplicate accepted");}catch(IOException e){count++;}ck(store.list().size()==3);
            try{store.edit(q.id,"x\ny","bad");throw new AssertionError("bad collection accepted");}catch(IllegalArgumentException e){count++;}ck(QuoteStore.filter(store.list(),"新研究","补充备注").size()==1);
            try{quote(a,-1,"a","b",1);throw new AssertionError("negative offset accepted");}catch(IllegalArgumentException e){count++;}
            try{quote(a,1,"a","x".repeat(4001),1);throw new AssertionError("large quote accepted");}catch(IllegalArgumentException e){count++;}
            try{quote(a,1,"a","x\ud800",1);throw new AssertionError("bad unicode accepted");}catch(IllegalArgumentException e){count++;}
            store.delete(same.id);ck(store.list().size()==2);ck(QuoteStore.filter(store.list(),"研究","").isEmpty());
            TestResearchStorage backend=TestResearchStorage.at(dir);backend.failRead=true;try{store.list();throw new AssertionError("read error swallowed");}catch(IOException e){count++;}backend.failRead=false;ck(store.list().size()==2);
            System.out.println("PASS "+count+" quote store assertions (reopen, multilingual fidelity, duplicate positions, grouping, edits, deletion, corruption protection)");
        }finally{try(var stream=Files.walk(dir.toPath())){for(Path p:stream.sorted(Comparator.reverseOrder()).toArray(Path[]::new))Files.deleteIfExists(p);}}
    }
}
