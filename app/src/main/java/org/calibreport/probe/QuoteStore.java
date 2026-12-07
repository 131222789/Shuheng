package org.calibreport.probe;

import java.io.*;
import java.util.*;

/** Quotation rules and snapshots backed by one transactional storage interface. */
final class QuoteStore {
    static final String DEFAULT_COLLECTION="未分类";
    static final int MAX_TEXT=4000, MAX_CONTEXT=150, MAX_COLLECTION=80, MAX_NOTE=4000, MAX_ITEMS=5000;
    static final int MAX_GROUPS=1000, MAX_PER_QUOTE=32;
    static final Object LOCK=new Object();
    interface Backend { State readQuotes()throws IOException; void writeQuotes(State state)throws IOException; }
    private final Backend backend;
    QuoteStore(Backend backend){this.backend=Objects.requireNonNull(backend);}
    Backend backend(){return backend;}
    /** Current bibliographic metadata, resolved by immutable book key. Null means unavailable. */
    static final class SourceMetadata {
        final String title,author,publisher,date,language,format;
        SourceMetadata(String title,String author,String publisher,String date,String language,String format){
            this.title=title;this.author=author;this.publisher=publisher;this.date=date;this.language=language;this.format=format;
        }
    }
    static final class Quote {
        final String id,book,title,author,publisher,date,language,format,chapter,chapterTitle,text,before,after,collection,note;
        final List<String> collections;
        final int start; final long created;
        Quote(String id,String book,String title,String author,String publisher,String date,String language,String format,
              String chapter,String chapterTitle,int start,String text,String before,String after,String collection,String note,long created){
            this(id,book,title,author,publisher,date,language,format,chapter,chapterTitle,start,text,before,after,Collections.singletonList(collection),note,created);
        }
        Quote(String id,String book,String title,String author,String publisher,String date,String language,String format,
              String chapter,String chapterTitle,int start,String text,String before,String after,Collection<String> collections,String note,long created){
            this.id=id;this.book=book;this.title=title;this.author=author;this.publisher=publisher;this.date=date;this.language=language;this.format=format;
            this.chapter=chapter;this.chapterTitle=chapterTitle;this.start=start;this.text=text;this.before=before;this.after=after;
            this.collections=normalizeGroups(collections);this.collection=this.collections.isEmpty()?DEFAULT_COLLECTION:this.collections.get(0);this.note=note;this.created=created;
            validate();
        }
        private void validate(){
            if(id==null||!id.matches("[a-f0-9-]{36}")||book==null||!book.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("无效引文标识");
            check(title,4096);check(author,4096);check(publisher,4096);check(date,4096);check(language,512);check(format,64);
            check(chapter,4096);check(chapterTitle,4096);check(text,MAX_TEXT);check(before,MAX_CONTEXT);check(after,MAX_CONTEXT);check(collection,MAX_COLLECTION);check(note,MAX_NOTE);
            if(chapter.isEmpty()||text.trim().isEmpty()||!TextAnchor.validRange(start,(long)start+text.length(),text)||created<=0)throw new IllegalArgumentException("无效引文位置或正文");
        }
        Quote edited(String collection,String note){return new Quote(id,book,title,author,publisher,date,language,format,chapter,chapterTitle,start,text,before,after,collection,note,created);}
        Quote edited(Collection<String> groups,String note){return new Quote(id,book,title,author,publisher,date,language,format,chapter,chapterTitle,start,text,before,after,groups,note,created);}
        Quote withSource(SourceMetadata source){
            if(source==null)return this;
            return new Quote(id,book,source.title,source.author,source.publisher,source.date,source.language,source.format,
                chapter,chapterTitle,start,text,before,after,collections,note,created);
        }
        String groupLabel(){return collections.isEmpty()?DEFAULT_COLLECTION:String.join("、",collections);}
        boolean inGroup(String name){return DEFAULT_COLLECTION.equals(name)?collections.isEmpty():collections.contains(name);}
        String citation(){return text+"\n—— "+(author.isEmpty()?"":author+"，")+"《"+title+"》"+(publisher.isEmpty()?"":"，"+publisher)+(date.isEmpty()?"":"，"+date)+"，"+(chapterTitle.isEmpty()?chapter:chapterTitle);}
        Properties properties(){Properties p=new Properties();String[] names={"id","book","title","author","publisher","date","language","format","chapter","chapterTitle","text","before","after","collection","note"};String[] values={id,book,title,author,publisher,date,language,format,chapter,chapterTitle,text,before,after,collection,note};p.setProperty("version","2");p.setProperty("groups.count",Integer.toString(collections.size()));for(int i=0;i<collections.size();i++)p.setProperty("group."+i,collections.get(i));for(int i=0;i<names.length;i++)p.setProperty(names[i],values[i]);p.setProperty("start",Integer.toString(start));p.setProperty("created",Long.toString(created));return p;}
        static Quote from(Properties p){if(!"2".equals(p.getProperty("version")))throw new IllegalArgumentException("引文版本不符");List<String> groups=readGroups(p,"groups.count","group.",MAX_PER_QUOTE);return new Quote(p.getProperty("id"),p.getProperty("book"),p.getProperty("title"),p.getProperty("author"),p.getProperty("publisher"),p.getProperty("date"),p.getProperty("language"),p.getProperty("format"),p.getProperty("chapter"),p.getProperty("chapterTitle"),Integer.parseInt(p.getProperty("start")),p.getProperty("text"),p.getProperty("before"),p.getProperty("after"),groups,p.getProperty("note"),Long.parseLong(p.getProperty("created")));}
    }
    private static void check(String s,int max){if(s==null||s.length()>max)throw new IllegalArgumentException("引文字段缺失或过长");for(int i=0;i<s.length();i++){char c=s.charAt(i);if(Character.isHighSurrogate(c)){if(i+1>=s.length()||!Character.isLowSurrogate(s.charAt(++i)))throw new IllegalArgumentException("引文含有不完整字符");}else if(Character.isLowSurrogate(c))throw new IllegalArgumentException("引文含有不完整字符");}}
    static String normalizeCollection(String s){if(s==null)throw new IllegalArgumentException("引文集名称缺失");s=s.trim();if(s.isEmpty())return DEFAULT_COLLECTION;if(s.length()>MAX_COLLECTION||s.indexOf('\n')>=0||s.indexOf('\r')>=0)throw new IllegalArgumentException("引文集名称无效");check(s,MAX_COLLECTION);return s;}
    private static List<String> normalizeGroups(Collection<String> names){
        if(names==null)throw new IllegalArgumentException("引文集缺失");
        LinkedHashSet<String> groups=new LinkedHashSet<>();for(String s:names){String n=normalizeCollection(s);if(!DEFAULT_COLLECTION.equals(n))groups.add(n);}
        if(groups.size()>MAX_PER_QUOTE)throw new IllegalArgumentException("每条引文最多归入32个引文集");return Collections.unmodifiableList(new ArrayList<>(groups));
    }
    static String namedGroup(String name){String n=normalizeCollection(name);if(DEFAULT_COLLECTION.equals(n))throw new IllegalArgumentException("未分类为系统保留名称");return n;}
    private static int count(Properties p,String key,int max){int n=Integer.parseInt(p.getProperty(key));if(n<0||n>max)throw new IllegalArgumentException("引文集目录数量无效");return n;}
    private static List<String> readGroups(Properties p,String countKey,String prefix,int max){int n=count(p,countKey,max);List<String> out=new ArrayList<>();for(int i=0;i<n;i++)out.add(namedGroup(p.getProperty(prefix+i)));if(new HashSet<>(out).size()!=out.size())throw new IllegalArgumentException("引文集目录含重复名称");return out;}
    static final class State {
        final TreeSet<String> groups=new TreeSet<>();final LinkedHashMap<String,Quote> quotes=new LinkedHashMap<>();
    }
    static final class Snapshot {
        final List<Quote> quotes;final List<String> groups;final Map<String,Integer> counts;
        Snapshot(State s){this(s,null);}
        Snapshot(State s,java.util.function.Function<String,SourceMetadata> resolve){
            List<Quote> list=new ArrayList<>();Map<String,SourceMetadata> sources=new HashMap<>();
            for(Quote q:s.quotes.values()){
                if(resolve!=null&&!sources.containsKey(q.book))sources.put(q.book,resolve.apply(q.book));
                list.add(q.withSource(sources.get(q.book)));
            }list.sort(Comparator.comparingLong((Quote q)->q.created).reversed().thenComparing(q->q.id));quotes=Collections.unmodifiableList(list);groups=Collections.unmodifiableList(new ArrayList<>(s.groups));Map<String,Integer> c=new HashMap<>();for(Quote q:list){if(q.collections.isEmpty())c.merge(DEFAULT_COLLECTION,1,Integer::sum);else for(String g:q.collections)c.merge(g,1,Integer::sum);}counts=Collections.unmodifiableMap(c);}
        int count(String group){return counts.getOrDefault(group,0);}
    }
    private State load()throws IOException{return backend.readQuotes();}
    private void save(State s)throws IOException{if(s.groups.size()>MAX_GROUPS)throw new IllegalArgumentException("引文集数量已达上限");backend.writeQuotes(s);}
    private static Quote require(State s,String id)throws IOException{Quote q=s.quotes.get(id);if(q==null)throw new IOException("引文已不存在");return q;}
    private static void assign(State s,Quote q,Collection<String> groups,String note){Quote edited=q.edited(groups,note);s.groups.addAll(edited.collections);s.quotes.put(q.id,edited);}
    Snapshot snapshot()throws IOException{synchronized(LOCK){return new Snapshot(load());}}
    Snapshot snapshotWithSources(java.util.function.Function<String,SourceMetadata> resolve)throws IOException{
        synchronized(LOCK){return new Snapshot(load(),Objects.requireNonNull(resolve));}
    }
    List<Quote> list()throws IOException{return snapshot().quotes;}
    void add(Quote q)throws IOException{synchronized(LOCK){State s=load();if(s.quotes.containsKey(q.id))throw new IOException("引文已存在");if(s.quotes.size()>=MAX_ITEMS)throw new IOException("引文数量已达上限");s.groups.addAll(q.collections);s.quotes.put(q.id,q);save(s);}}
    /** Validate and commit the entire batch through the transactional backend. */
    int addBatch(Collection<Quote> quotes)throws IOException{synchronized(LOCK){
        State s=load();List<Quote> incoming=new ArrayList<>(quotes);if(incoming.isEmpty()||incoming.size()>500)throw new IllegalArgumentException("批量引文数量无效");
        if(incoming.size()>MAX_ITEMS-s.quotes.size())throw new IOException("引文数量已达上限");
        Set<String> ids=new HashSet<>();for(Quote q:incoming){if(!ids.add(q.id)||s.quotes.containsKey(q.id))throw new IOException("引文已存在");s.groups.addAll(q.collections);}
        for(Quote q:incoming)s.quotes.put(q.id,q);save(s);return incoming.size();
    }}
    Quote edit(String id,String collection,String note)throws IOException{return edit(id,Collections.singletonList(collection),note);}
    Quote edit(String id,Collection<String> groups,String note)throws IOException{synchronized(LOCK){State s=load();Quote q=require(s,id);assign(s,q,groups,note);save(s);return s.quotes.get(id);}}
    void createCollection(String name)throws IOException{synchronized(LOCK){State s=load();if(!s.groups.add(namedGroup(name)))throw new IllegalArgumentException("引文集已存在");save(s);}}
    void renameCollection(String oldName,String newName)throws IOException{synchronized(LOCK){State s=load();String a=namedGroup(oldName),b=namedGroup(newName);if(!s.groups.contains(a))throw new IOException("引文集已不存在");if(a.equals(b))return;if(s.groups.contains(b))throw new IllegalArgumentException("同名引文集已存在");for(Quote q:new ArrayList<>(s.quotes.values()))if(q.collections.contains(a)){List<String> groups=new ArrayList<>(q.collections);groups.set(groups.indexOf(a),b);assign(s,q,groups,q.note);}s.groups.remove(a);s.groups.add(b);save(s);}}
    void deleteCollection(String name)throws IOException{synchronized(LOCK){State s=load();String g=namedGroup(name);if(!s.groups.contains(g))throw new IOException("引文集已不存在");for(Quote q:new ArrayList<>(s.quotes.values()))if(q.collections.contains(g)){List<String> groups=new ArrayList<>(q.collections);groups.remove(g);assign(s,q,groups,q.note);}s.groups.remove(g);save(s);}}
    enum BatchMode{ADD,REMOVE,REPLACE}
    void batch(Collection<String> ids,Collection<String> groups,BatchMode mode)throws IOException{synchronized(LOCK){State s=load();List<String> targets=normalizeGroups(groups);if(ids==null||ids.isEmpty()||mode==null)throw new IllegalArgumentException("未选择引文");if(targets.isEmpty()&&mode!=BatchMode.REPLACE)throw new IllegalArgumentException("未选择引文集");for(String id:new LinkedHashSet<>(ids)){Quote q=require(s,id);LinkedHashSet<String> next=new LinkedHashSet<>(q.collections);if(mode==BatchMode.REPLACE)next.clear();if(mode==BatchMode.REMOVE)next.removeAll(targets);else next.addAll(targets);assign(s,q,next,q.note);}save(s);}}
    private static List<Quote> preflightMerge(State s,Collection<Quote> quotes,Collection<String> groups)throws IOException{
        for(String g:groups)s.groups.add(namedGroup(g));Set<String> seen=new HashSet<>();List<Quote> incoming=new ArrayList<>();
        for(Quote q:quotes){if(!seen.add(q.id))throw new IOException("备份含重复引文标识");if(s.quotes.containsKey(q.id))continue;incoming.add(q);s.groups.addAll(q.collections);}
        if(s.quotes.size()+incoming.size()>MAX_ITEMS||s.groups.size()>MAX_GROUPS)throw new IOException("恢复后引文或引文集数量超限");return incoming;
    }
    void validateMerge(Collection<Quote> quotes,Collection<String> groups)throws IOException{synchronized(LOCK){preflightMerge(load(),quotes,groups);}}
    int mergeBackup(Collection<Quote> quotes,Collection<String> groups)throws IOException{synchronized(LOCK){State s=load();List<Quote> incoming=preflightMerge(s,quotes,groups);for(Quote q:incoming)s.quotes.put(q.id,q);save(s);return incoming.size();}}
    void delete(String id)throws IOException{synchronized(LOCK){State s=load();require(s,id);s.quotes.remove(id);save(s);}}
    static List<Quote> filter(List<Quote> all,String collection,String query){String term=query.trim().toLowerCase(Locale.ROOT);List<Quote> result=new ArrayList<>();for(Quote q:all){if(collection!=null&&!q.inGroup(collection))continue;if(term.isEmpty()||(q.text+"\n"+q.title+"\n"+q.author+"\n"+q.note+"\n"+q.chapterTitle).toLowerCase(Locale.ROOT).contains(term))result.add(q);}return result;}
}
