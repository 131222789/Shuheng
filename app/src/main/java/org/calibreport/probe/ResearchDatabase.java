package org.calibreport.probe;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteException;
import java.io.*;
import java.util.*;

/** Application-owned SQLite store. No UI references. All read/modify/write operations
 * use the same process lock; nested operations join the archive's outer transaction. */
final class ResearchDatabase extends SQLiteOpenHelper implements ResearchStorage, BookLibrary.Catalog {
    private static ResearchDatabase instance;
    private static final String[] QUOTE_COLUMNS={"id","book","title","author","publisher","published","language","format","chapter","chapter_title","start","text","before_text","after_text","note","created"};
    static ResearchDatabase get(Context context){synchronized(QuoteStore.LOCK){if(instance==null)instance=new ResearchDatabase(context.getApplicationContext());return instance;}}
    private ResearchDatabase(Context context){super(context,ResearchSchema.NAME,null,ResearchSchema.VERSION);}
    @Override public void onConfigure(SQLiteDatabase db){super.onConfigure(db);db.setForeignKeyConstraintsEnabled(true);}
    @Override public void onCreate(SQLiteDatabase db){for(String sql:ResearchSchema.CREATE)db.execSQL(sql);for(String sql:ResearchSchema.CORPUS_CREATE)db.execSQL(sql);}
    @Override public void onUpgrade(SQLiteDatabase db,int from,int to){if(from==2&&to==3){for(String sql:ResearchSchema.CORPUS_CREATE)db.execSQL(sql);return;}throw new SQLiteException("缺少适用的数据库迁移，请保留现有数据及备份："+from+" -> "+to);}
    private static IOException failure(RuntimeException e){return new IOException("无法读取或保存研究数据",e);}
    private SQLiteDatabase db()throws IOException{try{return getWritableDatabase();}catch(RuntimeException e){throw failure(e);}}
    private static <T> T atomic(SQLiteDatabase db,Work<T> work)throws IOException{
        boolean outer=!db.inTransaction();
        try{
            if(outer)db.beginTransaction();
            try{T value=work.run();if(outer)db.setTransactionSuccessful();return value;}
            finally{if(outer)db.endTransaction();}
        }catch(SQLiteException e){throw failure(e);}
    }
    @Override public <T>T transaction(Work<T> work)throws IOException{synchronized(QuoteStore.LOCK){return atomic(db(),work);}}
    private static final String[] BOOK_COLUMNS={"book_key","title","author","format","publisher","language","published","uri","grant_uri","tags","details_ready","details_edited","recent"};
    private static final String[] BOOK_FIELDS={"title","author","format","publisher","language","date","uri","grant","tags","details_ready","details_edited","recent"};
    private static Properties bookProperties(Cursor c){Properties p=new Properties();for(int i=0;i<BOOK_FIELDS.length;i++)p.setProperty(BOOK_FIELDS[i],c.getString(i+1));return p;}
    private static ContentValues bookValues(String key,Properties p){ContentValues v=new ContentValues();v.put("book_key",key);for(int i=0;i<BOOK_FIELDS.length;i++)v.put(BOOK_COLUMNS[i+1],p.getProperty(BOOK_FIELDS[i]));return v;}
    @Override public Properties readBook(String key)throws IOException{synchronized(QuoteStore.LOCK){try(Cursor c=db().query("books",BOOK_COLUMNS,"book_key=?",new String[]{key},null,null,null)){return c.moveToFirst()?bookProperties(c):null;}catch(RuntimeException e){throw failure(e);}}}
    @Override public Map<String,Properties> readBooks()throws IOException{synchronized(QuoteStore.LOCK){Map<String,Properties> rows=new LinkedHashMap<>();try(Cursor c=db().query("books",BOOK_COLUMNS,null,null,null,null,"recent DESC,title,book_key")){while(c.moveToNext())rows.put(c.getString(0),bookProperties(c));return rows;}catch(RuntimeException e){throw failure(e);}}}
    @Override public void insertBook(String key,Properties p)throws IOException{synchronized(QuoteStore.LOCK){SQLiteDatabase db=db();atomic(db,()->{db.insertOrThrow("books",null,bookValues(key,p));return null;});}}
    @Override public void updateBook(String key,Properties p)throws IOException{synchronized(QuoteStore.LOCK){SQLiteDatabase db=db();atomic(db,()->{if(db.update("books",bookValues(key,p),"book_key=?",new String[]{key})!=1)throw new IOException("书籍不存在");return null;});}}
    @Override public void deleteBook(String key)throws IOException{synchronized(QuoteStore.LOCK){SQLiteDatabase db=db();atomic(db,()->{if(db.delete("books","book_key=?",new String[]{key})!=1)throw new IOException("书籍不存在");return null;});}}
    private static QuoteStore.State loadQuotes(SQLiteDatabase db)throws IOException{
        QuoteStore.State s=new QuoteStore.State();Map<String,List<String>> membership=new HashMap<>();
        try(Cursor c=db.rawQuery("SELECT name FROM quote_groups ORDER BY name",null)){while(c.moveToNext()){if(s.groups.size()>=QuoteStore.MAX_GROUPS)throw new IOException("引文集数量超限");s.groups.add(QuoteStore.namedGroup(c.getString(0)));}}
        try(Cursor c=db.rawQuery("SELECT quote_id,group_name FROM quote_memberships ORDER BY quote_id,ordinal",null)){while(c.moveToNext()){
            List<String> groups=membership.computeIfAbsent(c.getString(0),k->new ArrayList<>());if(groups.size()>=QuoteStore.MAX_PER_QUOTE)throw new IOException("引文归属数量超限");groups.add(c.getString(1));
        }}
        try(Cursor c=db.query("quotes",QUOTE_COLUMNS,null,null,null,null,"created DESC,id")){while(c.moveToNext()){
            if(s.quotes.size()>=QuoteStore.MAX_ITEMS)throw new IOException("引文数量超限");
            QuoteStore.Quote q=new QuoteStore.Quote(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getString(6),c.getString(7),c.getString(8),c.getString(9),c.getInt(10),c.getString(11),c.getString(12),c.getString(13),membership.getOrDefault(c.getString(0),Collections.emptyList()),c.getString(14),c.getLong(15));
            if(!s.groups.containsAll(q.collections))throw new IOException("引文归属缺失");s.quotes.put(q.id,q);
        }}
        if(!s.quotes.keySet().containsAll(membership.keySet()))throw new IOException("引文归属损坏");return s;
    }
    private static ContentValues quoteValues(QuoteStore.Quote q){ContentValues v=new ContentValues();String[] values={q.id,q.book,q.title,q.author,q.publisher,q.date,q.language,q.format,q.chapter,q.chapterTitle};for(int i=0;i<values.length;i++)v.put(QUOTE_COLUMNS[i],values[i]);v.put("start",q.start);v.put("text",q.text);v.put("before_text",q.before);v.put("after_text",q.after);v.put("note",q.note);v.put("created",q.created);return v;}
    private static void replaceQuotes(SQLiteDatabase db,QuoteStore.State next)throws IOException{
        if(next.groups.size()>QuoteStore.MAX_GROUPS||next.quotes.size()>QuoteStore.MAX_ITEMS)throw new IOException("引文数据数量超限");
        QuoteStore.State old=loadQuotes(db);
        for(String name:next.groups)if(!old.groups.contains(name)){ContentValues v=new ContentValues();v.put("name",name);db.insertOrThrow("quote_groups",null,v);}
        for(String id:old.quotes.keySet())if(!next.quotes.containsKey(id))db.delete("quotes","id=?",new String[]{id});
        for(QuoteStore.Quote q:next.quotes.values()){
            if(!next.groups.containsAll(q.collections))throw new IOException("引文归属缺失");
            QuoteStore.Quote prev=old.quotes.get(q.id);
            if(prev!=null&&prev.properties().equals(q.properties()))continue;
            if(prev==null)db.insertOrThrow("quotes",null,quoteValues(q));
            else if(db.update("quotes",quoteValues(q),"id=?",new String[]{q.id})!=1)throw new IOException("引文更新失败");
            db.delete("quote_memberships","quote_id=?",new String[]{q.id});
            for(int i=0;i<q.collections.size();i++){ContentValues v=new ContentValues();v.put("quote_id",q.id);v.put("group_name",q.collections.get(i));v.put("ordinal",i);db.insertOrThrow("quote_memberships",null,v);}
        }
        for(String name:old.groups)if(!next.groups.contains(name))db.delete("quote_groups","name=?",new String[]{name});
    }
    @Override public QuoteStore.State readQuotes()throws IOException{synchronized(QuoteStore.LOCK){SQLiteDatabase db=db();try{return loadQuotes(db);}catch(RuntimeException e){throw failure(e);}}}
    @Override public void writeQuotes(QuoteStore.State state)throws IOException{synchronized(QuoteStore.LOCK){SQLiteDatabase db=db();atomic(db,()->{replaceQuotes(db,state);return null;});}}
    private static LinkedHashMap<String,String> loadTemplates(SQLiteDatabase db)throws IOException{
        LinkedHashMap<String,String> map=new LinkedHashMap<>();try(Cursor c=db.rawQuery("SELECT name,body FROM templates ORDER BY ordinal",null)){while(c.moveToNext()){if(map.size()>=QuoteTemplateLibrary.MAX)throw new IOException("模板数量超限");map.put(c.getString(0),c.getString(1));}}
        QuoteTemplateLibrary.encode(map);return map;
    }
    private static void replaceTemplates(SQLiteDatabase db,Map<String,String> map){QuoteTemplateLibrary.encode(map);db.delete("templates",null,null);int i=0;for(Map.Entry<String,String> entry:map.entrySet()){ContentValues v=new ContentValues();v.put("name",entry.getKey());v.put("body",entry.getValue());v.put("ordinal",i++);db.insertOrThrow("templates",null,v);}}
    @Override public LinkedHashMap<String,String> readTemplates()throws IOException{synchronized(QuoteStore.LOCK){SQLiteDatabase db=db();try{return loadTemplates(db);}catch(RuntimeException e){throw failure(e);}}}
    @Override public void writeTemplates(Map<String,String> map)throws IOException{synchronized(QuoteStore.LOCK){SQLiteDatabase db=db();atomic(db,()->{replaceTemplates(db,map);return null;});}}
    private static void putSession(SQLiteDatabase db,String snapshot,String split){ContentValues v=new ContentValues();v.put("id",1);v.put("snapshot",snapshot);if(split==null)v.putNull("split");else v.put("split",split);if(db.insertWithOnConflict("reading_session",null,v,SQLiteDatabase.CONFLICT_REPLACE)==-1)throw new SQLiteException("Session write failed");}
    @Override public String read(String key){synchronized(QuoteStore.LOCK){if(!"snapshot".equals(key)&&!"split".equals(key))throw new IllegalArgumentException("Invalid session key");try(Cursor c=db().rawQuery("SELECT snapshot,split FROM reading_session WHERE id=1",null)){if(!c.moveToFirst())return "";String value=c.getString("snapshot".equals(key)?0:1);return value==null?"":value;}catch(IOException e){throw new IllegalStateException(e);}}}
    @Override public boolean commit(String snapshot,String split){synchronized(QuoteStore.LOCK){try{SQLiteDatabase db=db();atomic(db,()->{putSession(db,snapshot,split);return null;});return true;}catch(IOException e){return false;}}}
    // Read in bounded slices: one multilingual JSON record may exceed a CursorWindow.
    private static String readRecord(SQLiteDatabase db,String kind,String key)throws IOException{
        StringBuilder value=new StringBuilder();int offset=1;
        while(true){
            try(Cursor c=db.rawQuery("SELECT substr(payload,?,65536) FROM reading_records WHERE book_key=? AND kind=?",new String[]{Integer.toString(offset),key,kind})){
                if(!c.moveToFirst())return null;
                String part=c.getString(0);value.append(part);
                if(value.length()>ReadingRecordStorage.MAX_CHARS)throw new IOException("阅读记录超限");
                int n=part.codePointCount(0,part.length());if(n<65536)break;offset+=n;
            }
        }
        String raw=value.toString();ReadingRecordStorage.payload(raw);return raw;
    }
    @Override public String readRecord(String kind,String key)throws IOException{
        ReadingRecordStorage.kind(kind);ReadingRecordStorage.key(key);synchronized(QuoteStore.LOCK){try{return readRecord(db(),kind,key);}catch(RuntimeException e){throw failure(e);}}
    }
    @Override public void writeRecord(String kind,String key,String payload)throws IOException{
        ReadingRecordStorage.kind(kind);ReadingRecordStorage.key(key);ReadingRecordStorage.payload(payload);
        synchronized(QuoteStore.LOCK){SQLiteDatabase db=db();atomic(db,()->{ContentValues v=new ContentValues();v.put("book_key",key);v.put("kind",kind);v.put("payload",payload);if(db.insertWithOnConflict("reading_records",null,v,SQLiteDatabase.CONFLICT_REPLACE)==-1)throw new IOException("阅读记录保存失败");return null;});}
    }
    @Override public Map<String,String> readRecords(String kind)throws IOException{
        ReadingRecordStorage.kind(kind);synchronized(QuoteStore.LOCK){SQLiteDatabase db=db();Map<String,String> out=new LinkedHashMap<>();try(Cursor c=db.rawQuery("SELECT book_key FROM reading_records WHERE kind=? ORDER BY book_key",new String[]{kind})){while(c.moveToNext()){String key=c.getString(0);out.put(key,readRecord(db,kind,key));}return out;}catch(RuntimeException e){throw failure(e);}}
    }
    @Override public void eraseRecords(String key)throws IOException{
        ReadingRecordStorage.key(key);synchronized(QuoteStore.LOCK){SQLiteDatabase db=db();atomic(db,()->{db.delete("reading_records","book_key=?",new String[]{key});return null;});}
    }
    CorpusCatalog readCorpora()throws IOException{synchronized(QuoteStore.LOCK){try{SQLiteDatabase db=db();CorpusCatalog out=new CorpusCatalog();try(Cursor c=db.rawQuery("SELECT id,name FROM corpora ORDER BY name,id",null)){while(c.moveToNext())out.corpora.add(new CorpusCatalog.Corpus(c.getString(0),c.getString(1)));}try(Cursor c=db.rawQuery("SELECT corpus_id,book_key,title,author,language,format,kind,selector FROM corpus_units ORDER BY title,book_key,kind,selector",null)){while(c.moveToNext())out.units.add(new CorpusCatalog.Unit(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getString(6),c.getString(7)));}return out;}catch(RuntimeException e){throw failure(e);}}}
    private static void insertCorpus(SQLiteDatabase db,CorpusCatalog.Corpus c){ContentValues v=new ContentValues();v.put("id",c.id);v.put("name",c.name);db.insertOrThrow("corpora",null,v);}
    private static void insertUnit(SQLiteDatabase db,CorpusCatalog.Unit u){ContentValues v=new ContentValues();v.put("corpus_id",u.corpus);v.put("book_key",u.book);v.put("kind",u.kind);v.put("selector",u.selector);v.put("title",u.title);v.put("author",u.author);v.put("language",u.language);v.put("format",u.format);db.insertOrThrow("corpus_units",null,v);}
    String createCorpus(String name)throws IOException{CorpusCatalog.Corpus c=new CorpusCatalog.Corpus(UUID.randomUUID().toString(),name);return transaction(()->{insertCorpus(db(),c);return c.id;});}
    void renameCorpus(String id,String name)throws IOException{CorpusCatalog.Corpus c=new CorpusCatalog.Corpus(id,name);transaction(()->{ContentValues v=new ContentValues();v.put("name",c.name);if(db().update("corpora",v,"id=?",new String[]{id})!=1)throw new IOException("语料库不存在");return null;});}
    void deleteCorpus(String id)throws IOException{CorpusCatalog.uuid(id);transaction(()->{db().delete("corpora","id=?",new String[]{id});return null;});}
    void removeCorpusBook(String id,String key)throws IOException{CorpusCatalog.uuid(id);transaction(()->{db().delete("corpus_units","corpus_id=? AND book_key=? AND kind='book' AND selector=''",new String[]{id,key});return null;});}
    void addCorpusBooks(String id,List<BookLibrary.Entry> books)throws IOException{CorpusCatalog.uuid(id);transaction(()->{SQLiteDatabase db=db();Set<String> existing=new HashSet<>();try(Cursor c=db.rawQuery("SELECT book_key FROM corpus_units WHERE corpus_id=? AND kind='book' AND selector=''",new String[]{id})){while(c.moveToNext())existing.add(c.getString(0));}for(BookLibrary.Entry b:books){if(!existing.add(b.key))continue;insertUnit(db,new CorpusCatalog.Unit(id,b.key,b.title,b.author,b.language,b.format));}return null;});}
    private static String[] unitKey(CorpusCatalog.Unit u){return new String[]{u.corpus,u.book,u.kind,u.selector};}
    private static final String UNIT_WHERE="corpus_id=? AND book_key=? AND kind=? AND selector=?";
    void addCorpusUnit(CorpusCatalog.Unit u)throws IOException{transaction(()->{for(CorpusCatalog.Unit old:readCorpora().units)if(CorpusCatalog.identity(old).equals(CorpusCatalog.identity(u)))return null;insertUnit(db(),u);return null;});}
    void removeCorpusUnit(CorpusCatalog.Unit u)throws IOException{transaction(()->{db().delete("corpus_units",UNIT_WHERE,unitKey(u));return null;});}
    void replaceCorpusUnit(CorpusCatalog.Unit old,CorpusCatalog.Unit next)throws IOException{transaction(()->{if(CorpusCatalog.identity(old).equals(CorpusCatalog.identity(next)))return null;if(db().delete("corpus_units",UNIT_WHERE,unitKey(old))!=1)throw new IOException("语料成员不存在");insertUnit(db(),next);return null;});}
    @Override public String readCorpusArchive()throws IOException{CorpusCatalog c=readCorpora();return c.corpora.isEmpty()?"":c.encode();}
    @Override public void mergeCorpusArchive(String raw)throws IOException{CorpusCatalog incoming=CorpusCatalog.decode(raw);transaction(()->{SQLiteDatabase db=db();CorpusCatalog current=readCorpora();Set<String> ids=new HashSet<>(),members=new HashSet<>();for(CorpusCatalog.Corpus c:current.corpora)ids.add(c.id);for(CorpusCatalog.Unit u:current.units)members.add(CorpusCatalog.identity(u));for(CorpusCatalog.Corpus c:incoming.corpora)if(ids.add(c.id))insertCorpus(db,c);for(CorpusCatalog.Unit u:incoming.units)if(members.add(CorpusCatalog.identity(u)))insertUnit(db,u);return null;});}
}
