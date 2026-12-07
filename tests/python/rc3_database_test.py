"""Run production Java ResearchDatabase against a desktop SQLite bridge.
Only Android API wrappers are emulated. SQL, store rules, transaction and file publication
logic are real. This does not verify Android's SQLiteOpenHelper or CursorWindow. Importer format constants are stubbed; only TXT raw content-key verification is exercised.
"""
from pathlib import Path
import sys, tempfile, subprocess, textwrap

# Child protocol: one connection and one SQLite transaction across commands.
if len(sys.argv)>1 and sys.argv[1]=='--bridge':
    import base64, sqlite3
    db=sqlite3.connect(sys.argv[2], isolation_level=None)
    def enc(v):return '~' if v is None else base64.b64encode(str(v).encode()).decode()
    def dec(v):return None if v=='~' else base64.b64decode(v).decode()
    for line in sys.stdin:
        try:
            fields=line.rstrip('\n').split('\t'); sql=dec(fields[1]); args=[dec(x) for x in fields[2:]]
            c=db.execute(sql,args)
            if fields[0]=='q':
                rows=c.fetchall();print('OK\t'+str(len(rows)),flush=True)
                for row in rows:print('\t'.join(map(enc,row)),flush=True)
            else:print('OK\t'+str(c.rowcount),flush=True)
        except Exception as ex:print('ERR\t'+enc(str(ex)),flush=True)
    sys.exit(0)

ROOT=Path(__file__).resolve().parents[2]; J=ROOT/'app/src/main/java/org/calibreport/probe'
SOURCES={
'android/content/Context.java':'''package android.content;
import java.io.*;import java.util.*;
public class Context {public static final int MODE_PRIVATE=0;private final File files;private final Map<String,SharedPreferences> prefs=new HashMap<>();public Context(File f){files=f;}public Context getApplicationContext(){return this;}public File getFilesDir(){return files;}public SharedPreferences getSharedPreferences(String name,int mode){return prefs.computeIfAbsent(name,k->new SharedPreferences());}}''',
'android/content/SharedPreferences.java':'''package android.content;
import java.util.*;public class SharedPreferences {private final Map<String,String> data=new HashMap<>();public String getString(String key,String fallback){return data.getOrDefault(key,fallback);}public void set(String k,String v){data.put(k,v);}}''',
'android/content/ContentValues.java':'''package android.content;
import java.util.*;public class ContentValues extends LinkedHashMap<String,Object>{public void put(String k,String v){super.put(k,v);}public void put(String k,Integer v){super.put(k,v);}public void put(String k,Long v){super.put(k,v);}public void putNull(String k){super.put(k,null);}}''',
'android/database/Cursor.java':'''package android.database;
import java.util.*;public class Cursor implements AutoCloseable {private final List<String[]> rows;private int i=-1;public Cursor(List<String[]> rows){this.rows=rows;}public boolean moveToFirst(){i=0;return i<rows.size();}public boolean moveToNext(){return ++i<rows.size();}public String getString(int n){return rows.get(i)[n];}public int getInt(int n){return Integer.parseInt(getString(n));}public long getLong(int n){return Long.parseLong(getString(n));}public void close(){}}''',
'android/database/sqlite/SQLiteException.java':'''package android.database.sqlite;public class SQLiteException extends RuntimeException{public SQLiteException(String m){super(m);}}''',
'android/database/sqlite/SQLiteDatabase.java':'''package android.database.sqlite;
import android.content.*;import android.database.*;import java.io.*;import java.util.*;import java.nio.charset.StandardCharsets;
public class SQLiteDatabase {
 public static final int CONFLICT_REPLACE=5;private final BufferedReader in;private final BufferedWriter out;private boolean tx,success;
 public SQLiteDatabase(String path){try{Process p=new ProcessBuilder(System.getProperty("python"),System.getProperty("bridge"),"--bridge",path).start();in=new BufferedReader(new InputStreamReader(p.getInputStream(),StandardCharsets.UTF_8));out=new BufferedWriter(new OutputStreamWriter(p.getOutputStream(),StandardCharsets.UTF_8));}catch(IOException e){throw new SQLiteException(e.toString());}}
 static String enc(Object v){return v==null?"~":Base64.getEncoder().encodeToString(v.toString().getBytes(StandardCharsets.UTF_8));}
 static String dec(String s){return s.equals("~")?null:new String(Base64.getDecoder().decode(s),StandardCharsets.UTF_8);}
 int call(String op,String sql,Object[] args){try{out.write(op+"\\t"+enc(sql));if(args!=null)for(Object a:args)out.write("\\t"+enc(a));out.newLine();out.flush();String[] h=in.readLine().split("\\t",-1);if(!h[0].equals("OK"))throw new SQLiteException(dec(h[1]));return Integer.parseInt(h[1]);}catch(IOException e){throw new SQLiteException(e.toString());}}
 public Cursor rawQuery(String sql,String[] args){int n=call("q",sql,args);List<String[]> rows=new ArrayList<>();try{for(int i=0;i<n;i++){String[] row=in.readLine().split("\\t",-1);for(int j=0;j<row.length;j++)row[j]=dec(row[j]);rows.add(row);}}catch(IOException e){throw new SQLiteException(e.toString());}return new Cursor(rows);}
 public void execSQL(String sql){call("e",sql,null);}public void setForeignKeyConstraintsEnabled(boolean on){execSQL("PRAGMA foreign_keys="+(on?"ON":"OFF"));}
 public void beginTransaction(){if(tx)throw new SQLiteException("unexpected nested transaction");execSQL("BEGIN IMMEDIATE");tx=true;success=false;}public boolean inTransaction(){return tx;}public void setTransactionSuccessful(){success=true;}public void endTransaction(){try{execSQL(success?"COMMIT":"ROLLBACK");}finally{tx=false;success=false;}}
 public Cursor query(String table,String[] cols,String selection,String[] args,String group,String having,String order){return rawQuery("SELECT "+String.join(",",cols)+" FROM "+table+(selection==null?"":" WHERE "+selection)+(order==null?"":" ORDER BY "+order),args);}
 private long insert(String table,ContentValues values,boolean replace){call("e","INSERT "+(replace?"OR REPLACE ":"")+"INTO "+table+" ("+String.join(",",values.keySet())+") VALUES ("+String.join(",",Collections.nCopies(values.size(),"?"))+")",values.values().toArray());return 1;}
 public long insertOrThrow(String table,String nullCol,ContentValues values){return insert(table,values,false);}public long insertWithOnConflict(String table,String nullCol,ContentValues values,int policy){return insert(table,values,policy==CONFLICT_REPLACE);}
 public int delete(String table,String where,String[] args){return call("e","DELETE FROM "+table+(where==null?"":" WHERE "+where),args);}
 public int update(String table,ContentValues values,String where,String[] args){List<String> sets=new ArrayList<>();for(String k:values.keySet())sets.add(k+"=?");List<Object> all=new ArrayList<>(values.values());if(args!=null)Collections.addAll(all,args);return call("e","UPDATE "+table+" SET "+String.join(",",sets)+(where==null?"":" WHERE "+where),all.toArray());}
}''',
'android/database/sqlite/SQLiteOpenHelper.java':'''package android.database.sqlite;
import android.content.Context;import android.database.Cursor;import java.io.File;
public abstract class SQLiteOpenHelper {private final Context c;private final String name;private final int version;private SQLiteDatabase db;public SQLiteOpenHelper(Context c,String name,Object factory,int version){this.c=c;this.name=name;this.version=version;}
 public synchronized SQLiteDatabase getWritableDatabase(){if(db==null){db=new SQLiteDatabase(new File(c.getFilesDir(),name).getPath());onConfigure(db);int old;try(Cursor r=db.rawQuery("PRAGMA user_version",null)){r.moveToFirst();old=r.getInt(0);}if(old!=version){db.beginTransaction();try{if(old==0)onCreate(db);else onUpgrade(db,old,version);db.execSQL("PRAGMA user_version="+version);db.setTransactionSuccessful();}finally{db.endTransaction();}}}return db;}
 public void onConfigure(SQLiteDatabase db){}public abstract void onCreate(SQLiteDatabase db);public abstract void onUpgrade(SQLiteDatabase db,int old,int next);
}''',
 'org/calibreport/probe/EpubImporter.java':'''package org.calibreport.probe;import java.io.*;class EpubImporter {static final long MAX_FILE=BookLimits.EPUB_FILE,LIMIT=BookLimits.EPUB_EXPANDED;static final int ENTRY_LIMIT=64*1024*1024;static String normalize(String s)throws IOException{throw new IOException("EPUB normalization not covered by this test");}}''',
 'org/calibreport/probe/TxtImporter.java':'''package org.calibreport.probe;class TxtImporter {static final int MAX=128*1024*1024;}''',
 'org/calibreport/probe/DocxImporter.java':'''package org.calibreport.probe;class DocxImporter {static final int MAX_FILE=256*1024*1024;}''',
 'org/calibreport/probe/MobiImporter.java':'''package org.calibreport.probe;class MobiImporter {static final int MAX_FILE=512*1024*1024;}''',
 'org/calibreport/probe/Fb2Importer.java':'''package org.calibreport.probe;class Fb2Importer {static final int MAX=128*1024*1024;}''',
 'org/calibreport/probe/ExtraFormats.java':'''package org.calibreport.probe;class ExtraFormats {static boolean supports(String f){return java.util.Arrays.asList("FB2.ZIP","HTML","MD","CBZ","RTF","AZW3","DJVU").contains(f);}static long limit(String f){throw new UnsupportedOperationException("not covered");}}''',
'org/calibreport/probe/DatabaseProbe.java':'''package org.calibreport.probe;
import java.io.*;import java.nio.file.*;import java.util.*;import android.content.Context;
public class DatabaseProbe {
 static int n;static void ck(boolean b){if(!b)throw new AssertionError("check "+(n+1));n++;}interface Task{void run()throws Exception;}static void reject(Task work)throws Exception{try{work.run();throw new AssertionError("expected failure");}catch(IOException|IllegalArgumentException e){n++;}}
 static QuoteStore.Quote q(String id,String note){return new QuoteStore.Quote(id,"a".repeat(64),"书名","Автор","出版社","1864","ru","EPUB","ch.xhtml","第一章",5,"свобода 😀","前","后",List.of("甲","乙"),note,100);}
 static String id(int i){return String.format(Locale.ROOT,"00000000-0000-0000-0000-%012d",i);}
 public static void main(String[] args)throws Exception{File f=new File(args[0]);Context context=new Context(f);ResearchDatabase db=ResearchDatabase.get(context);QuoteStore store=new QuoteStore(db);QuoteTemplateLibrary templates=new QuoteTemplateLibrary(db);
 BookLibrary lib=new BookLibrary(f,db);
 if(args[1].equals("corpus")){
 ck(lib.list().size()==2);ck(store.list().size()==2);ck(db.readCorpora().corpora.isEmpty());
 String a=db.createCorpus("  陀思妥耶夫斯基  "),b=db.createCorpus("Русская литература");
 List<BookLibrary.Entry> books=lib.list();db.addCorpusBooks(a,books);db.addCorpusBooks(a,books);db.addCorpusBooks(b,List.of(books.get(0)));ck(db.readCorpora().units.size()==3);
 db.renameCorpus(a,"俄语文学");ck(db.readCorpora().corpora.stream().anyMatch(c->c.id.equals(a)&&c.name.equals("俄语文学")));
 String archive=db.readCorpusArchive();ck(CorpusCatalog.decode(archive).units.size()==3);reject(()->CorpusCatalog.decode(archive+"bad\\n"));
 db.removeCorpusBook(a,books.get(0).key);ck(db.readCorpora().units.size()==2);ck(lib.list().size()==2);db.mergeCorpusArchive(archive);ck(db.readCorpora().units.size()==3);db.mergeCorpusArchive(archive);ck(db.readCorpora().units.size()==3);
 db.deleteCorpus(a);ck(db.readCorpora().corpora.size()==1);ck(db.readCorpora().units.size()==1);ck(lib.list().size()==2);ck(store.list().size()==2);
 db.mergeCorpusArchive(archive);ck(db.readCorpora().corpora.size()==2);ck(db.readCorpora().units.size()==3);Properties saved=lib.metadata(books.get(0));db.deleteBook(books.get(0).key);ck(db.readCorpora().units.size()==3);db.insertBook(books.get(0).key,saved);ck(lib.list().size()==2);
 CorpusRange.Span span=new CorpusRange.Span(new CorpusRange.Point(0,0),new CorpusRange.Point(1,8));CorpusRange range=new CorpusRange(span,List.of());
 CorpusCatalog.Unit fragment=new CorpusCatalog.Unit(a,books.get(0).key,"片段","","ru","TXT","range",range.encode());CorpusCatalog.Unit text=CorpusCatalog.independent(a,"独立文本","中文 Русский 😀");
 db.addCorpusUnit(fragment);db.addCorpusUnit(fragment);db.addCorpusUnit(text);ck(db.readCorpora().units.size()==5);
 CorpusRange excluded=range.exclude(new CorpusRange.Span(new CorpusRange.Point(0,1),new CorpusRange.Point(0,3)));CorpusCatalog.Unit edited=new CorpusCatalog.Unit(a,fragment.book,"片段","","ru","TXT","range",excluded.encode());db.replaceCorpusUnit(fragment,edited);ck(db.readCorpora().units.stream().anyMatch(u->u.selector.equals(excluded.encode())));ck(db.readCorpora().units.size()==5);
 String newArchive=db.readCorpusArchive();db.removeCorpusUnit(edited);db.removeCorpusUnit(text);ck(db.readCorpora().units.size()==3);db.mergeCorpusArchive(newArchive);db.mergeCorpusArchive(newArchive);ck(db.readCorpora().units.size()==5);ck(db.readCorpora().units.stream().anyMatch(u->u.kind.equals("text")&&u.selector.equals("中文 Русский 😀")));
 db.removeCorpusUnit(edited);db.removeCorpusUnit(text);ck(db.readCorpora().units.size()==3);ck(lib.list().size()==2);
 System.out.println("Corpus CRUD, source retention, archive merge: "+n+" checks");
 return;
 }
 if(args[1].equals("reopen")){ck(store.list().size()==2);ck(store.list().stream().noneMatch(x->x.id.equals(id(1))));ck(store.snapshot().groups.contains("空集"));ck(templates.snapshot().get("论文").endsWith("本地"));ck(db.read("snapshot").equals("new"));ck(db.read("split").isEmpty());ck(lib.list().size()==2);ck(lib.list().stream().anyMatch(e->e.title.equals("新书名")&&e.tags.equals(List.of("研究","俄语"))&&e.epub.isFile()));ck(lib.list().stream().anyMatch(e->e.title.equals("引用书")&&e.uri.equals("content://test/book")));ck(db.readRecord("reflow","a".repeat(64)).equals("Русский 中文 😀".repeat(40000)));ck(db.readRecord("fixed","b".repeat(64)).equals(new FixedReadingRecord(14,new PdfViewState()).encode()));ck(db.readRecord("ink","a".repeat(64))==null);ck(db.readRecords("stats").size()==1);System.out.println("Reopen from SQLite: "+n+" checks");return;}
 // Historical files, preferences and an unrelated directory must never become active records.
 new File(f,"quotations-v1").mkdir();Files.writeString(new File(f,"quotations-v1/old.properties").toPath(),"old");Files.writeString(new File(f,"quote-templates-v1.properties").toPath(),"old");new File(f,"library-v1").mkdir();context.getSharedPreferences("reading-sessions-v1",0).set("snapshot","old");
 ck(store.list().isEmpty());ck(templates.snapshot().isEmpty());ck(lib.list().isEmpty());ck(db.read("snapshot").isEmpty());ck(db.read("split").isEmpty());ck(db.commit("new",null));ck(db.read("split").isEmpty());
 store.add(q(id(1),"原备注"));store.edit(id(1),List.of("乙","甲"),"更新备注");store.createCollection("空集");templates.save("论文","{引文正文} 本地",false);
 ck(store.list().size()==1);ck(store.list().get(0).collections.equals(List.of("乙","甲")));ck(store.list().get(0).note.equals("更新备注"));ck(store.snapshot().groups.contains("空集"));ck(templates.snapshot().size()==1);
 store.addBatch(List.of(q(id(2),"二"),q(id(3),"三")));ck(store.list().size()==3);reject(()->store.addBatch(List.of(q(id(4),"四"),q(id(2),"重复"))));ck(store.list().size()==3);store.renameCollection("甲","改名");ck(store.snapshot().count("改名")==3);store.deleteCollection("乙");ck(store.snapshot().count("改名")==3);ck(store.list().stream().allMatch(x->x.collections.equals(List.of("改名"))));store.delete(id(1));ck(store.list().size()==2);
 // Trigger a real SQLite constraint failure after the first batch insert.
 db.getWritableDatabase().execSQL("CREATE TRIGGER stop_batch BEFORE INSERT ON quotes WHEN NEW.id='"+id(5)+"' BEGIN SELECT RAISE(ABORT,'test'); END");reject(()->store.addBatch(List.of(q(id(4),"四"),q(id(5),"五"))));ck(store.list().size()==2);ck(!store.snapshot().groups.contains("甲"));db.getWritableDatabase().execSQL("DROP TRIGGER stop_batch");
 // Archive import must roll back both quote and template changes on template failure.
 QuoteStore.State incoming=new QuoteStore.State();QuoteStore.Quote iq=q(id(6),"六");incoming.quotes.put(iq.id,iq);incoming.groups.addAll(iq.collections);ByteArrayOutputStream out=new ByteArrayOutputStream();QuoteBackup.exportTo(new QuoteStore.Snapshot(incoming),Map.of("新模板","{引文正文}"),out);
 db.getWritableDatabase().execSQL("CREATE TRIGGER stop_template BEFORE INSERT ON templates WHEN NEW.name='新模板' BEGIN SELECT RAISE(ABORT,'test'); END");reject(()->QuoteArchiveService.merge(f,store,templates,new ByteArrayInputStream(out.toByteArray())));ck(store.list().size()==2);ck(templates.snapshot().size()==1);db.getWritableDatabase().execSQL("DROP TRIGGER stop_template");
 QuoteArchiveService.Restore result=QuoteArchiveService.merge(f,store,templates,new ByteArrayInputStream(out.toByteArray()));ck(result.quotes==1&&result.templates==1);ck(store.list().size()==3);result=QuoteArchiveService.merge(f,store,templates,new ByteArrayInputStream(out.toByteArray()));ck(result.quotes==0&&result.templates==0);store.delete(id(6));ck(store.list().size()==2);
 ck(store.snapshotWithSources(k->new QuoteStore.SourceMetadata("新书名","新作者","","","ru","EPUB")).quotes.stream().allMatch(x->x.title.equals("新书名")));ck(store.list().stream().allMatch(x->x.title.equals("书名")));ck(templates.snapshot().get("论文").endsWith("本地"));ck(new File(f,"quotations-v1").isDirectory());ck(new File(f,"quote-templates-v1.properties").isFile());books(f,db,lib);reading(db);System.out.println("Production Java + SQLite: "+n+" checks");}
 static void reading(ResearchDatabase db)throws Exception{
  String a="a".repeat(64),b="b".repeat(64),c="c".repeat(64),large="Русский 中文 😀".repeat(40000);
  ck(db.readRecord("reflow",a)==null);db.writeRecord("reflow",a,large);db.writeRecord("reflow",b,"second");ck(db.readRecord("reflow",a).equals(large));ck(db.readRecords("reflow").size()==2);
  FixedReadingRecord fixed=new FixedReadingRecord(14,new PdfViewState());db.writeRecord("fixed",b,fixed.encode());ck(FixedReadingRecord.decode(db.readRecord("fixed",b)).page==14);ck(FixedReadingRecord.decode(db.readRecord("fixed",b)).view.layout==2);
  db.writeRecord("stats",b,"stat");db.writeRecord("ink",c,"ink");db.writeRecord("stats",c,"stat");db.writeRecord("reflow",c,"third");db.eraseRecords(c);ck(db.readRecord("ink",c)==null&&db.readRecord("stats",c)==null&&db.readRecord("reflow",c)==null);ck(db.readRecord("reflow",b).equals("second"));
  reject(()->db.writeRecord("other",a,"x"));reject(()->db.writeRecord("reflow","../bad","x"));reject(()->db.writeRecord("reflow",a,"x".repeat(1000001)));reject(()->db.writeRecord("reflow",a,""));ck(db.readRecord("reflow",a).equals(large));
  reject(()->db.transaction(()->{db.writeRecord("fixed",b,new FixedReadingRecord(99,new PdfViewState()).encode());db.eraseRecords(a);throw new IOException("rollback");}));ck(db.readRecord("fixed",b).equals(fixed.encode()));ck(db.readRecord("reflow",a).equals(large));
  db.getWritableDatabase().execSQL("CREATE TRIGGER stop_reading BEFORE INSERT ON reading_records WHEN NEW.kind='reflow' AND NEW.book_key='"+a+"' BEGIN SELECT RAISE(ABORT,'test'); END");reject(()->db.writeRecord("reflow",a,"new"));ck(db.readRecord("reflow",a).equals(large));db.getWritableDatabase().execSQL("DROP TRIGGER stop_reading");
 }
 static void books(File f,ResearchDatabase db,BookLibrary lib)throws Exception{
  File raw=new File(f,"text.txt");Files.writeString(raw.toPath(),"Русский 中文 😀");String key=LibraryBackup.contentKey(raw,"TXT"),ref="b".repeat(64),failed="c".repeat(64);
  BookLibrary.Entry e=lib.add(raw,key,"书名","作者","TXT");ck(e.epub.isFile());ck(!new File(e.dir,"metadata.properties").exists());ck(lib.contains(key));ck(lib.add(raw,key,"重复","其他","TXT").title.equals("书名"));
  e=lib.edit(e,"新书名","新作者","出版社","ru","1866","研究、俄语");ck(e.tags.equals(List.of("研究","俄语")));long recent=e.recent;
  e=lib.enrich(e,"不覆盖","zh","2026",new byte[]{1,2,3});ck(e.publisher.equals("出版社")&&e.language.equals("ru")&&e.date.equals("1866")&&e.enriched);ck(e.recent==recent);ck(new File(e.dir,"cover.jpg").isFile());lib.touch(e);ck(lib.get(key).recent>=recent);
  lib.toReference(e,"content://test/original","content://test/tree");ck(!lib.get(key).epub.exists()&&lib.usesGrant("content://test/tree"));ck(raw.isFile());lib.relink(lib.get(key),"content://test/relinked","content://test/new");ck(lib.get(key).uri.equals("content://test/relinked"));ck(!lib.usesGrant("content://test/tree"));
  lib.toManaged(lib.get(key),raw);ck(lib.get(key).uri.isEmpty()&&lib.get(key).epub.isFile());ck(lib.get(key).title.equals("新书名"));
  lib.addReference(ref,"引用书","作者","content://test/book","content://test/book","TXT");ck(lib.list().size()==2);ck(lib.storageStats().references==1&&lib.storageStats().managed==1);
  db.getWritableDatabase().execSQL("CREATE TRIGGER stop_book BEFORE INSERT ON books WHEN NEW.book_key='"+failed+"' BEGIN SELECT RAISE(ABORT,'test'); END");reject(()->lib.add(raw,failed,"不保存","作者","TXT"));ck(!lib.contains(failed));ck(!new File(lib.root,failed).exists());db.getWritableDatabase().execSQL("DROP TRIGGER stop_book");
  db.getWritableDatabase().execSQL("CREATE TRIGGER stop_conversion BEFORE UPDATE ON books WHEN NEW.uri='' AND OLD.uri!='' BEGIN SELECT RAISE(ABORT,'test'); END");reject(()->lib.toManaged(lib.get(ref),raw));ck(!lib.get(ref).uri.isEmpty()&&!lib.get(ref).epub.exists());db.getWritableDatabase().execSQL("DROP TRIGGER stop_conversion");
  QuoteStore store=new QuoteStore(db);QuoteTemplateLibrary templates=new QuoteTemplateLibrary(db);store.add(q(id(70),"完整备份"));templates.save("完整模板","{引文正文}",false);
  ByteArrayOutputStream archive=new ByteArrayOutputStream();UnifiedBackup.exportTo(lib,db,"{}",f,archive);byte[] data=archive.toByteArray();try(LibraryBackup.Staged staged=LibraryBackup.stage(lib,new ByteArrayInputStream(data))){UnifiedBackup.Result result=UnifiedBackup.merge(lib,db,staged,()->null);ck(result.books==0&&result.skipped==2&&result.quotes==0&&result.templates==0);ck(staged.state.equals("{}"));}
  store.delete(id(70));templates.delete("完整模板");
  lib.delete(key);lib.delete(ref);ck(lib.list().isEmpty());ck(raw.isFile());ck(!new File(lib.root,key).exists());
  db.getWritableDatabase().execSQL("CREATE TRIGGER stop_restore BEFORE INSERT ON books WHEN NEW.book_key='"+ref+"' BEGIN SELECT RAISE(ABORT,'test'); END");try(LibraryBackup.Staged staged=LibraryBackup.stage(lib,new ByteArrayInputStream(data))){reject(()->UnifiedBackup.merge(lib,db,staged,()->null));}ck(lib.list().isEmpty());ck(!new File(lib.root,key).exists()&&!new File(lib.root,ref).exists());db.getWritableDatabase().execSQL("DROP TRIGGER stop_restore");
  // Fail after publishing both books and merging research, during reading-state write.
  db.getWritableDatabase().execSQL("CREATE TRIGGER stop_complete BEFORE INSERT ON reading_records WHEN NEW.book_key='"+key+"' BEGIN SELECT RAISE(ABORT,'test'); END");
  try(LibraryBackup.Staged staged=LibraryBackup.stage(lib,new ByteArrayInputStream(data))){reject(()->UnifiedBackup.merge(lib,db,staged,()->{db.writeRecord("fixed",key,new FixedReadingRecord(9,new PdfViewState()).encode());return null;}));}
  ck(lib.list().isEmpty());ck(!new File(lib.root,key).exists()&&!new File(lib.root,ref).exists());ck(store.list().stream().noneMatch(x->x.id.equals(id(70))));ck(!templates.snapshot().containsKey("完整模板"));ck(db.readRecord("fixed",key)==null);db.getWritableDatabase().execSQL("DROP TRIGGER stop_complete");
  try(LibraryBackup.Staged staged=LibraryBackup.stage(lib,new ByteArrayInputStream(data))){UnifiedBackup.Result result=UnifiedBackup.merge(lib,db,staged,()->{db.writeRecord("fixed",key,new FixedReadingRecord(9,new PdfViewState()).encode());return null;});ck(result.books==2&&result.skipped==0&&result.quotes==1&&result.templates==1);}
  ck(store.list().stream().anyMatch(x->x.id.equals(id(70))));ck(templates.snapshot().containsKey("完整模板"));ck(FixedReadingRecord.decode(db.readRecord("fixed",key)).page==9);db.eraseRecords(key);store.delete(id(70));templates.delete("完整模板");
  // Missing or corrupt nested research must be rejected before any restore is attempted.
  for(boolean corrupt:new boolean[]{false,true}){ByteArrayOutputStream bad=new ByteArrayOutputStream();try(java.util.zip.ZipInputStream zi=new java.util.zip.ZipInputStream(new ByteArrayInputStream(data));java.util.zip.ZipOutputStream zo=new java.util.zip.ZipOutputStream(bad)){java.util.zip.ZipEntry z;while((z=zi.getNextEntry())!=null){if(z.getName().equals("research.zip")){if(corrupt){zo.putNextEntry(new java.util.zip.ZipEntry(z.getName()));zo.write(new byte[]{1,2,3});zo.closeEntry();}continue;}zo.putNextEntry(new java.util.zip.ZipEntry(z.getName()));zi.transferTo(zo);zo.closeEntry();}}reject(()->{try(LibraryBackup.Staged ignored=LibraryBackup.stage(lib,new ByteArrayInputStream(bad.toByteArray()))){};});}ck(lib.get(key).epub.isFile());ck(lib.get(key).title.equals("新书名"));ck(!new File(lib.get(key).dir,"metadata.properties").exists());ck(lib.get(ref).uri.equals("content://test/book"));ck(!lib.get(ref).epub.exists());ck(new File(lib.get(key).dir,"cover.jpg").isFile());
  // A missing managed file must remain visible rather than being silently removed from the catalog.
  File managed=lib.get(key).epub;File moved=new File(f,"moved.txt");Files.move(managed.toPath(),moved.toPath());ck(lib.contains(key)&&lib.list().size()==2);reject(()->UnifiedBackup.exportTo(lib,db,"{}",f,new ByteArrayOutputStream()));Files.move(moved.toPath(),managed.toPath());
  // Simulate an interrupted private import: do not overwrite its file or treat it as a record.
  File orphan=new File(lib.root,failed);orphan.mkdir();Files.writeString(new File(orphan,"book.epub").toPath(),"保留");ck(!lib.contains(failed));lib.addReference(failed,"临时","","content://test/orphan","content://test/orphan","TXT");ck(Arrays.stream(lib.root.listFiles()).anyMatch(x->x.getName().startsWith(".orphan-")));lib.delete(failed);ck(lib.list().size()==2);
 }

}'''
}
with tempfile.TemporaryDirectory(prefix='rc3-db-') as d:
    d=Path(d); sources=[]
    for name,code in SOURCES.items():
        path=d/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(code,encoding='utf-8');sources.append(path)
    names=['ResearchDatabase','ResearchStorage','ResearchSchema','QuoteStore','QuoteTemplateLibrary','QuoteTemplate','QuoteBackup','QuoteArchiveService','SessionPersistence','ReadingSessions','ReadingSessionStore','SplitSessionState','BookLibrary','BookQuery','BookLimits','LibraryBackup','UnifiedBackup','ReadingRecordStorage','TextAnchor','FixedReadingRecord','PdfViewState']
    subprocess.run(['javac','-encoding','UTF-8','-sourcepath',str(J.parent.parent.parent)+':'+str(d) if sys.platform!='win32' else str(J.parent.parent.parent)+';'+str(d),'-d',str(d),*map(str,sources),*[str(J/(n+'.java')) for n in names]],check=True)
    data=d/'data';data.mkdir()
    for mode in ['first','reopen']:
        subprocess.run(['java','-Dpython='+sys.executable,'-Dbridge='+str(Path(__file__).resolve()),'-cp',str(d),'org.calibreport.probe.DatabaseProbe',str(data),mode],check=True)
    import sqlite3
    with sqlite3.connect(data/'shuheng.db') as db:
        db.execute('DROP TABLE corpus_units');db.execute('DROP TABLE corpora');db.execute('PRAGMA user_version=2')
    for mode in ['corpus','reopen']:
        subprocess.run(['java','-Dpython='+sys.executable,'-Dbridge='+str(Path(__file__).resolve()),'-cp',str(d),'org.calibreport.probe.DatabaseProbe',str(data),mode],check=True)
    with sqlite3.connect(data/'shuheng.db') as db:
        assert db.execute('PRAGMA integrity_check').fetchone()==('ok',)
        assert db.execute('PRAGMA foreign_key_check').fetchall()==[]
        assert db.execute('PRAGMA user_version').fetchone()==(3,)
        assert db.execute('SELECT COUNT(*) FROM corpora').fetchone()==(2,)
        assert db.execute('SELECT COUNT(*) FROM corpus_units').fetchone()==(3,)
        assert db.execute('SELECT COUNT(*) FROM quotes').fetchone()==(2,)
        assert db.execute('SELECT COUNT(*) FROM quote_memberships').fetchone()==(2,)
        assert db.execute('SELECT COUNT(*) FROM books').fetchone()==(2,)
        assert db.execute('SELECT COUNT(*) FROM reading_records').fetchone()==(4,)
        assert db.execute("SELECT COUNT(*) FROM sqlite_master WHERE name='storage_meta'").fetchone()==(0,)
        print('PASS actual SQLite integrity, references, schema version and persisted row counts')
