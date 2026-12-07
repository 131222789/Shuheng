"""Real index writer/reader and service with a synthetic book/JSON fixture, not an EPUB parser test."""
from pathlib import Path
import tempfile, subprocess
root=Path(__file__).resolve().parents[2]
j=root/'app/src/main/java/org/calibreport/probe'
files={
 'org/json/JSONException.java':'package org.json; public class JSONException extends Exception {}',
 'org/json/JSONObject.java':'''package org.json; import java.util.*;
public class JSONObject { public static final Map<String,JSONObject> FIXTURES=new HashMap<>(); private final Map<String,Object> values;
public JSONObject(){values=new HashMap<>();} public JSONObject(String s){values=FIXTURES.get(s).values;}
public JSONObject put(String k,Object v){values.put(k,v);return this;}public JSONObject getJSONObject(String k){return (JSONObject)values.get(k);}public JSONObject optJSONObject(String k){return (JSONObject)values.get(k);}public JSONArray optJSONArray(String k){return (JSONArray)values.get(k);}public JSONArray getJSONArray(String k){return (JSONArray)values.get(k);}public String optString(String k){return optString(k,"");}public String optString(String k,String d){Object o=values.get(k);return o==null?d:o.toString();}}''',
 'org/json/JSONArray.java':'''package org.json; import java.util.*;
public class JSONArray {public static JSONArray MANIFEST;private final List<Object> values;public JSONArray(){values=new ArrayList<>();}public JSONArray(String s){values=MANIFEST.values;}public JSONArray put(Object o){values.add(o);return this;}public int length(){return values.size();}public JSONObject getJSONObject(int i){return (JSONObject)values.get(i);}public String getString(int i){return (String)values.get(i);}}''',
 'org/calibreport/probe/BookLibrary.java':'package org.calibreport.probe; class BookLibrary {static class Entry {final String key,format;Entry(String k){this(k,"EPUB");}Entry(String k,String f){key=k;format=f;}}}',
 'org/calibreport/probe/EpubImporter.java':'''package org.calibreport.probe;import java.nio.charset.StandardCharsets;import java.util.*;
class EpubImporter {static class Resource {final byte[] data;final long size;Resource(String s){data=s.getBytes(StandardCharsets.UTF_8);size=data.length;}byte[] read(){return data;}}
static class Result implements AutoCloseable {final String key;final Map<String,Resource> routes;Result(String k,Map<String,Resource> r){key=k;routes=r;}public void close(){}}}''',
 'org/calibreport/probe/Rc5IndexStress.java':'''package org.calibreport.probe;
import java.io.*;import java.nio.file.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;import org.json.*;
public class Rc5IndexStress {
 static int n;static void check(boolean b){if(!b)throw new AssertionError("assertion "+(n+1));n++;}
 static final String KEY="a".repeat(64),OTHER="b".repeat(64),THIRD="c".repeat(64);
 static EpubImporter.Result fixture(String key,int count,int chars){
   JSONArray spine=new JSONArray();Map<String,EpubImporter.Resource> routes=new HashMap<>();routes.put("/manifest",new EpubImporter.Resource("manifest"));
   JSONObject.FIXTURES.clear();String common="x".repeat(chars)+" Русский 中文 ";
   JSONObject.FIXTURES.put("chapter",new JSONObject().put("tree",new JSONObject().put("c",new JSONArray().put(new JSONObject().put("n","body").put("x",common)))));
   JSONObject.FIXTURES.put("last",new JSONObject().put("tree",new JSONObject().put("c",new JSONArray().put(new JSONObject().put("n","body").put("x",common+"独有终点")))));
   for(int i=0;i<count;i++){String path="chapter-"+i+".xhtml";spine.put(path);routes.put("/book/"+path,new EpubImporter.Resource(i==count-1?"last":"chapter"));}
   JSONArray.MANIFEST=new JSONArray().put(new JSONObject().put("spine",spine));return new EpubImporter.Result(key,routes);
 }
 static void sparse(File f,long size)throws Exception{try(RandomAccessFile r=new RandomAccessFile(f,"rw")){r.setLength(size);}}
 public static void main(String[] args)throws Exception{
   File root=new File(args[0]);LibraryTextIndex index=new LibraryTextIndex(root);BookLibrary.Entry entry=new BookLibrary.Entry(KEY);
   EpubImporter.Result book=fixture(KEY,240,600000);AtomicInteger opens=new AtomicInteger();BookSearchService service=new BookSearchService(index,e->{opens.incrementAndGet();return book;});
   long start=System.nanoTime();var hits=service.query(entry,false,"独有终点",true,100,()->false,()->false);long millis=(System.nanoTime()-start)/1000000;
   check(hits.size()==1);check(hits.get(0).section==239);check(hits.get(0).path.equals("chapter-239.xhtml"));check(index.file(KEY).length()>128L*1024*1024);check(index.file(KEY).length()<LibraryTextIndex.MAX_BOOK);check(opens.get()==1);
   check(service.query(entry,false,"русский",false,240,()->false,()->false).size()==240);check(service.query(entry,false,"русский",true,240,()->false,()->false).isEmpty());check(opens.get()==1);
   long size=index.file(KEY).length();AtomicInteger steps=new AtomicInteger();try{service.query(entry,true,"独有终点",true,100,()->steps.incrementAndGet()>6,()->false);throw new AssertionError("cancelled build published");}catch(InterruptedIOException ok){n++;}
   check(index.file(KEY).length()==size);check(index.root.listFiles(f->f.getName().endsWith(".tmp")).length==0);check(service.query(entry,false,"独有终点",true,100,()->false,()->false).size()==1);
   // LRU must keep the just-published file even if it has an artificially old timestamp.
   sparse(index.file(OTHER),250L*1024*1024);sparse(index.file(THIRD),250L*1024*1024);index.file(KEY).setLastModified(1);index.file(OTHER).setLastModified(2);index.file(THIRD).setLastModified(3);index.trim(index.file(KEY));check(index.file(KEY).isFile());check(!index.file(OTHER).exists());check(index.file(THIRD).exists());check(index.size()<=LibraryTextIndex.MAX_CACHE);
   index.clear();check(index.size()==0);check(index.root.isDirectory());
   // Full-result production query: no 100/500 limit, multiple books, last exact offset.
   EpubImporter.Result dense=fixture(KEY,3,1000);JSONObject.FIXTURES.get("chapter").getJSONObject("tree").optJSONArray("c").getJSONObject(0).put("x","标记 ".repeat(700));JSONObject.FIXTURES.get("last").getJSONObject("tree").optJSONArray("c").getJSONObject(0).put("x","标记 ".repeat(700)+"终点");
   BookSearchService full=new BookSearchService(index,e->dense);var all=full.queryAll(entry,true,"标记",true,()->false,()->false);check(all.size()==2100);check(all.get(2099).section==2);check(all.get(2099).offset==2097);check(all.get(2099).after.equals(" 终点"));check(full.queryAll(entry,false,"终点",true,()->false,()->false).size()==1);
   index.clear();
   BookLibrary.Entry pdfEntry=new BookLibrary.Entry(OTHER,"PDF");AtomicInteger pdfOpens=new AtomicInteger();AtomicInteger pdfClosed=new AtomicInteger();
   BookSearchService pdf=new BookSearchService(index,e->{throw new AssertionError("PDF sent to EPUB converter");},e->{pdfOpens.incrementAndGet();return new PdfTextDocument(){public String bookKey(){return OTHER;}public int count(){return 320;}public String pageText(int p){return p==0?"": "自由 свобода Свобода 自由 "+p;}public void close(){pdfClosed.incrementAndGet();}};});
   var pdfHits=pdf.queryAll(pdfEntry,false,"自由",true,()->false,()->false);check(pdfHits.size()==638);check(pdfHits.get(0).section==1);check(pdfHits.get(637).section==319);check(pdfHits.get(0).path.equals("pdf-page:1"));check(pdfHits.get(0).offset!=pdfHits.get(1).offset);check(pdfOpens.get()==1&&pdfClosed.get()==1);
   check(pdf.queryAll(pdfEntry,false,"свобода",false,()->false,()->false).size()==638);check(pdf.queryAll(pdfEntry,false,"свобода",true,()->false,()->false).size()==319);check(pdfOpens.get()==1);
   AtomicInteger cancelledSteps=new AtomicInteger();try{pdf.queryAll(pdfEntry,true,"自由",true,()->cancelledSteps.incrementAndGet()>10,()->false);throw new AssertionError("cancel failed");}catch(InterruptedIOException ok){n++;}
   check(pdf.queryAll(pdfEntry,false,"自由",true,()->false,()->false).size()==638);check(index.root.listFiles(f->f.getName().endsWith(".tmp")).length==0);check(pdfClosed.get()==2);index.clear();
   // Two workers asking for the same index must build once, and pruning must wait for a running query.
   EpubImporter.Result small=fixture(KEY,3,1000);AtomicInteger builds=new AtomicInteger();CountDownLatch entered=new CountDownLatch(1),allow=new CountDownLatch(1);BookSearchService one=new BookSearchService(index,e->{builds.incrementAndGet();entered.countDown();if(!allow.await(5,TimeUnit.SECONDS))throw new IOException("fixture timeout");return small;});BookSearchService two=new BookSearchService(new LibraryTextIndex(root),e->{builds.incrementAndGet();return small;});ExecutorService pool=Executors.newFixedThreadPool(3);
   try{
     Future<Integer> first=pool.submit(()->one.query(entry,false,"独有终点",true,100,()->false,()->false).size());check(entered.await(3,TimeUnit.SECONDS));
     AtomicBoolean cancelled=new AtomicBoolean();Future<Boolean> waiting=pool.submit(()->{try{two.query(entry,false,"独有终点",true,100,()->false,cancelled::get);return false;}catch(InterruptedIOException ok){return true;}});cancelled.set(true);check(waiting.get(3,TimeUnit.SECONDS));check(builds.get()==1);
     Future<Integer> second=pool.submit(()->two.query(entry,false,"独有终点",true,100,()->false,()->false).size());allow.countDown();check(first.get(5,TimeUnit.SECONDS)==1);check(second.get(5,TimeUnit.SECONDS)==1);check(builds.get()==1);
     CountDownLatch locked=new CountDownLatch(1),unlock=new CountDownLatch(1);Future<?> holder=pool.submit(()->{LibraryTextIndex.acquire(()->false);try{locked.countDown();unlock.await();}finally{LibraryTextIndex.release();}return null;});check(locked.await(3,TimeUnit.SECONDS));CountDownLatch pruneStarted=new CountDownLatch(1);Future<?> prune=pool.submit(()->{pruneStarted.countDown();index.clear();});check(pruneStarted.await(3,TimeUnit.SECONDS));try{prune.get(150,TimeUnit.MILLISECONDS);throw new AssertionError("prune did not wait");}catch(TimeoutException ok){n++;}check(index.file(KEY).exists());unlock.countDown();holder.get(5,TimeUnit.SECONDS);prune.get(5,TimeUnit.SECONDS);check(index.size()==0);
   }finally{allow.countDown();pool.shutdownNow();}
   System.out.printf("PASS %d index assertions; 240 sections, %.2f MiB, build + end hit %d ms (desktop fixture)%n",n,size/1048576.0,millis);
 }
}'''
}
with tempfile.TemporaryDirectory() as d:
    d=Path(d)
    for name,source in files.items():
        f=d/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(source,encoding='utf-8')
    src=[j/x for x in ['LibraryTextIndex.java','BookSearchService.java','BookDocumentLoader.java','PdfTextDocument.java','PdfTextSelection.java','TextAnchor.java','FixedTextSearch.java']]
    subprocess.run(['javac','-encoding','UTF-8','-d',str(d),*[str(d/k) for k in files],*[str(x) for x in src]],check=True)
    (d/'data').mkdir();subprocess.run(['java','-Xmx192m','-cp',str(d),'org.calibreport.probe.Rc5IndexStress',str(d/'data')],check=True,timeout=90)
