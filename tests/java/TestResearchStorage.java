package org.calibreport.probe;
import java.io.*;
import java.util.*;
/** Isolated in-memory fixture, not packaged into the Android app. Real SQLite is tested separately. */
final class TestResearchStorage implements ResearchStorage {
    private static final Map<File,TestResearchStorage> fixtures=new HashMap<>();
    static TestResearchStorage at(File directory){synchronized(QuoteStore.LOCK){return fixtures.computeIfAbsent(directory.getAbsoluteFile(),k->new TestResearchStorage());}}
    private QuoteStore.State state=new QuoteStore.State(); private LinkedHashMap<String,String> templates=new LinkedHashMap<>();
    private Map<String,Map<String,String>> records=new HashMap<>();
    private String snapshot="",split=""; boolean failRead;
    private static QuoteStore.State copy(QuoteStore.State in){QuoteStore.State out=new QuoteStore.State();out.groups.addAll(in.groups);out.quotes.putAll(in.quotes);return out;}
    public QuoteStore.State readQuotes()throws IOException{if(failRead)throw new IOException("fixture read failure");return copy(state);}
    public void writeQuotes(QuoteStore.State s){state=copy(s);}
    public LinkedHashMap<String,String> readTemplates(){return new LinkedHashMap<>(templates);}
    public void writeTemplates(Map<String,String> map){templates=new LinkedHashMap<>(map);}
    public String read(String key){return "snapshot".equals(key)?snapshot:split;}
    public boolean commit(String s,String t){snapshot=s;split=t==null?"":t;return true;}
    public String readRecord(String kind,String key){return records.getOrDefault(kind,Collections.emptyMap()).get(key);}
    public void writeRecord(String kind,String key,String raw){records.computeIfAbsent(kind,k->new HashMap<>()).put(key,raw);}
    public Map<String,String> readRecords(String kind){return new HashMap<>(records.getOrDefault(kind,Collections.emptyMap()));}
    public void eraseRecords(String key){for(Map<String,String> m:records.values())m.remove(key);}
    public <T> T transaction(Work<T> work)throws IOException{synchronized(QuoteStore.LOCK){QuoteStore.State old=copy(state);LinkedHashMap<String,String> prev=readTemplates();String a=snapshot,b=split;Map<String,Map<String,String>> saved=new HashMap<>();for(Map.Entry<String,Map<String,String>> e:records.entrySet())saved.put(e.getKey(),new HashMap<>(e.getValue()));try{return work.run();}catch(IOException|RuntimeException e){state=old;templates=prev;snapshot=a;split=b;records=saved;throw e;}}}
}
