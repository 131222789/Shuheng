package org.calibreport.probe;
import java.io.IOException;
import java.util.*;
public class CorpusCatalogTest {
    static int count;
    static void check(boolean ok){if(!ok)throw new AssertionError("assertion "+count);count++;}
    interface Task{void run()throws Exception;}
    static void reject(Task t)throws Exception{try{t.run();throw new AssertionError("accepted invalid archive");}catch(IOException expected){count++;}}
    public static void main(String[] args)throws Exception{
        CorpusCatalog c=new CorpusCatalog();String a=UUID.randomUUID().toString(),b=UUID.randomUUID().toString();
        c.corpora.add(new CorpusCatalog.Corpus(a,"  陀思妥耶夫斯基  "));c.corpora.add(new CorpusCatalog.Corpus(b,"Русская литература"));
        c.units.add(new CorpusCatalog.Unit(a,"a".repeat(64),"罪与罚 😀","Достоевский","ru","EPUB"));
        c.units.add(new CorpusCatalog.Unit(b,"a".repeat(64),"罪与罚 😀","Достоевский","ru","EPUB"));
        String raw=c.encode();CorpusCatalog restored=CorpusCatalog.decode(raw);check(restored.corpora.size()==2);check(restored.units.size()==2);check(restored.corpora.get(0).name.equals("陀思妥耶夫斯基"));check(restored.units.get(0).title.equals("罪与罚 😀"));check(restored.encode().equals(raw));check(CorpusCatalog.decode("").corpora.isEmpty());
        reject(()->new CorpusCatalog.Corpus(a," "));reject(()->new CorpusCatalog.Corpus(a,"x\ny"));reject(()->new CorpusCatalog.Corpus("invalid","x"));reject(()->new CorpusCatalog.Unit(a,"wrong","a","b","","TXT"));reject(()->CorpusCatalog.decode("bad"));reject(()->CorpusCatalog.decode(raw+"junk\n"));reject(()->CorpusCatalog.decode(raw.substring(0,raw.length()-1)));reject(()->CorpusCatalog.decode(raw+raw.split("\n")[3]+"\n"));reject(()->CorpusCatalog.decode(raw.replace("C\t"+a,"C\t"+b)));reject(()->CorpusCatalog.decode(raw.replace("U\t"+a,"U\t"+UUID.randomUUID())));reject(()->CorpusCatalog.decode("shuheng-corpus-1\nC\t"+a+"\t////\n"));
        String legacy="shuheng-corpus-1\n"+raw.split("\n")[1]+"\n"+String.join("\t",Arrays.copyOf(raw.split("\n")[3].split("\t",-1),7))+"\n";
        check(CorpusCatalog.decode(legacy).units.get(0).kind.equals("book"));
        CorpusRange.Span base=new CorpusRange.Span(new CorpusRange.Point(1,0),new CorpusRange.Point(4,80));
        CorpusRange range=new CorpusRange(base,List.of(new CorpusRange.Span(new CorpusRange.Point(2,5),new CorpusRange.Point(2,25)),new CorpusRange.Span(new CorpusRange.Point(2,20),new CorpusRange.Point(3,0))));
        check(range.excluded.size()==1);check(range.included().size()==2);check(CorpusRange.decode(range.encode()).encode().equals(range.encode()));check(range.restore().excluded.isEmpty());
        reject(()->range.exclude(base));reject(()->range.exclude(new CorpusRange.Span(new CorpusRange.Point(0,0),new CorpusRange.Point(1,1))));reject(()->CorpusRange.decode("idx1;2:0-1:3"));reject(()->CorpusRange.checkPoint(new CorpusRange.Point(1,1),1,"😀"));
        check(Arrays.equals(CorpusRange.slice(range.included().get(0),2,30),new int[]{0,5}));check(CorpusRange.slice(range.included().get(1),2,30)==null);
        c.units.add(new CorpusCatalog.Unit(a,"a".repeat(64),"选段","","ru","EPUB","range",range.encode()));c.units.add(CorpusCatalog.independent(a,"独立文本","中文\nРусский 😀"));String v2=c.encode();check(CorpusCatalog.decode(v2).units.size()==4);check(CorpusCatalog.decode(v2).units.get(3).selector.equals("中文\nРусский 😀"));check(CorpusCatalog.decode(v2).encode().equals(v2));reject(()->CorpusCatalog.independent(a,"空"," "));reject(()->new CorpusCatalog.Unit(a,"a".repeat(64),"a","","","EPUB","page",range.encode()));
        System.out.println("Corpus codec: "+count+" assertions");
    }
}
