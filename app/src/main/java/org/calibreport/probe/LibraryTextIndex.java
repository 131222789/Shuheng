package org.calibreport.probe;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.TimeUnit;
import org.json.*;

/** Disposable per-book text cache. It stores no annotations or reading state. */
final class LibraryTextIndex {
    static final int MAGIC=0x53485431, MAX_SECTION=32*1024*1024, MAX_PDF_PAGES=1_000_000;
    static final long MAX_BOOK=256L*1024*1024, MAX_CACHE=512L*1024*1024;
    private static final long RESERVE=128L*1024*1024;
    private static final Set<String> SKIP=new HashSet<>(Arrays.asList("script","style","title","head"));
    private static final Set<String> IGNORE=new HashSet<>(Arrays.asList("img","math","rt","rp","rtc"));
    final File root;
    LibraryTextIndex(File cache)throws IOException{root=new File(cache,"library-text-v1");if(!root.isDirectory()&&!root.mkdirs()&&!root.isDirectory())throw new IOException("无法创建正文索引目录");}
    File file(String key){if(!key.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Invalid book key");return new File(root,key+".idx");}
    // Activity recreation can leave an older worker alive. Serialize index transactions
    // across instances, not just within one Activity's executor.
    private static final ReentrantLock CACHE_LOCK=new ReentrantLock(true);
    static void acquire(BooleanSupplier cancelled)throws IOException{
        try{for(;;){check(cancelled);if(CACHE_LOCK.tryLock(100,TimeUnit.MILLISECONDS))return;}}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException("搜索已取消");}
    }
    static void release(){CACHE_LOCK.unlock();}
    void remove(String key){CACHE_LOCK.lock();try{file(key).delete();}finally{release();}}
    void prune(Set<String> keys){CACHE_LOCK.lock();try{File[] fs=root.listFiles();if(fs!=null)for(File f:fs)if(f.getName().endsWith(".tmp")||f.getName().endsWith(".idx")&&!keys.contains(f.getName().substring(0,f.getName().length()-4)))f.delete();}finally{release();}}
    long size(){CACHE_LOCK.lock();try{long total=0;File[] files=root.listFiles(f->f.getName().endsWith(".idx")||f.getName().endsWith(".tmp"));if(files!=null)for(File f:files)total+=f.length();return total;}finally{release();}}
    void clear(){prune(Collections.emptySet());}
    void trim(File protectedFile){CACHE_LOCK.lock();try{File[] fs=root.listFiles(f->f.getName().endsWith(".idx"));if(fs==null)return;Arrays.sort(fs,Comparator.comparingLong(File::lastModified));long sum=0;for(File f:fs)sum+=f.length();for(File f:fs){if(sum<=MAX_CACHE)break;if(f.equals(protectedFile))continue;long n=f.length();if(f.delete())sum-=n;}}finally{release();}}
    static void check(BooleanSupplier cancelled)throws InterruptedIOException{if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("搜索已取消");}
    static String flatten(JSONObject root)throws Exception{StringBuilder b=new StringBuilder();JSONArray children=root.getJSONObject("tree").optJSONArray("c");if(children!=null)for(int i=0;i<children.length();i++){JSONObject c=children.getJSONObject(i);if("body".equals(c.optString("n")))append(c,false,b);}return b.toString();}
    private static void append(JSONObject n,boolean parentIgnored,StringBuilder b)throws Exception{
        String tag=n.optString("n");if(SKIP.contains(tag))return;boolean ignored=parentIgnored||IGNORE.contains(tag);
        if(!ignored)b.append(n.optString("x",""));JSONArray a=n.optJSONArray("c");if(a!=null)for(int i=0;i<a.length();i++)append(a.getJSONObject(i),ignored,b);
        if(!parentIgnored)b.append(n.optString("l",""));if(b.length()>MAX_SECTION)throw new IOException("单节正文索引过大");
    }
    private static void toc(JSONArray nodes,Map<String,String> map)throws Exception{if(nodes==null)return;for(int i=0;i<nodes.length();i++){JSONObject n=nodes.getJSONObject(i);String d=n.optString("dest",""),t=n.optString("title","");if(!d.isEmpty()&&!t.isEmpty())map.putIfAbsent(d,t);toc(n.optJSONArray("children"),map);}}
    static Map<String,String> chapterTitles(JSONObject manifest)throws Exception{Map<String,String> titles=new HashMap<>();JSONObject t=manifest.optJSONObject("toc");if(t!=null)toc(t.optJSONArray("children"),titles);return titles;}
    static int write(DataOutputStream o,String s)throws IOException{byte[] b=s.getBytes(StandardCharsets.UTF_8);if(b.length>MAX_SECTION)throw new IOException("单节索引过大");o.writeInt(b.length);o.write(b);return 4+b.length;}
    static String read(DataInputStream in)throws IOException{int n=in.readInt();if(n<0||n>MAX_SECTION)throw new IOException("索引长度无效");byte[] b=new byte[n];in.readFully(b);return new String(b,StandardCharsets.UTF_8);}
    void build(EpubImporter.Result book,BooleanSupplier cancelled)throws Exception{
        check(cancelled);if(root.getUsableSpace()<RESERVE)throw new IOException("正文索引可用空间不足");
        File dest=file(book.key),tmp=File.createTempFile(book.key+"-",".tmp",root);boolean done=false;
        try{JSONObject m=new JSONArray(new String(book.routes.get("/manifest").read(),StandardCharsets.UTF_8)).getJSONObject(0);JSONArray spine=m.getJSONArray("spine");Map<String,String> titles=chapterTitles(m);if(spine.length()>16384)throw new IOException("索引章节数超限");
            long total=8;try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))){out.writeInt(MAGIC);out.writeInt(spine.length());for(int i=0;i<spine.length();i++){check(cancelled);String path=spine.getString(i);EpubImporter.Resource res=book.routes.get("/book/"+path);if(res==null||res.size>64L*1024*1024)throw new IOException("章节索引资源无效或过大");String text=flatten(new JSONObject(new String(res.read(),StandardCharsets.UTF_8)));check(cancelled);total+=write(out,path);total+=write(out,titles.getOrDefault(path,"第 "+(i+1)+" 节"));total+=write(out,text);if(total>MAX_BOOK)throw new IOException("单书正文索引超过 256 MiB");if(root.getUsableSpace()<RESERVE)throw new IOException("正文索引可用空间不足");}}
            check(cancelled);Files.move(tmp.toPath(),dest.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);done=true;trim(dest);
        }finally{if(!done)tmp.delete();}
    }
    void buildPdf(String key,PdfTextDocument doc,BooleanSupplier cancelled)throws IOException{
        check(cancelled);if(!key.equals(doc.bookKey()))throw new IOException("PDF 文件内容已变化");int count=doc.count();if(count<1||count>MAX_PDF_PAGES)throw new IOException("PDF 页数超出索引安全限制");
        if(root.getUsableSpace()<RESERVE)throw new IOException("正文索引可用空间不足");File dest=file(key),tmp=File.createTempFile(key+"-",".tmp",root);boolean done=false;
        try{long total=8;try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))){out.writeInt(MAGIC);out.writeInt(count);for(int p=0;p<count;p++){check(cancelled);String text=doc.pageText(p);if(text==null)throw new IOException("PDF 第 "+(p+1)+" 页文字提取失败");total+=write(out,PdfTextSelection.chapter(p));total+=write(out,"第 "+(p+1)+" 页");total+=write(out,text);if(total>MAX_BOOK)throw new IOException("单书正文索引超过 256 MiB");if(root.getUsableSpace()<RESERVE)throw new IOException("正文索引可用空间不足");}}
        check(cancelled);Files.move(tmp.toPath(),dest.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);done=true;trim(dest);}finally{if(!done)tmp.delete();}
    }
    static final class Hit {
        final String path,chapter,text,before,after;final int section,offset;
        Hit(String p,String c,int s,int o,String t,String b,String a){path=p;chapter=c;section=s;offset=o;text=t;before=b;after=a;}
        JSONObject json()throws JSONException{return new JSONObject().put("path",path).put("offset",offset).put("text",text).put("before",before).put("after",after);}
    }
    static List<Hit> match(String path,String chapter,int section,String text,Pattern pattern,int limit,BooleanSupplier cancelled)throws IOException{
        List<Hit> hits=new ArrayList<>();Matcher m=pattern.matcher(text);while(hits.size()<limit&&m.find()){check(cancelled);int s=m.start(),e=m.end();hits.add(new Hit(path,chapter,section,s,m.group(),text.substring(Math.max(0,s-75),s),text.substring(e,Math.min(text.length(),e+75))));}return hits;
    }
    List<Hit> search(String key,String query,boolean exactCase,int limit,BooleanSupplier cancelled)throws IOException{
        check(cancelled);File f=file(key);List<Hit> hits=new ArrayList<>();Pattern p=Pattern.compile(Pattern.quote(query),exactCase?0:Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(f)))){if(in.readInt()!=MAGIC)throw new IOException("索引版本不符");int count=in.readInt();if(count<0||count>MAX_PDF_PAGES)throw new IOException("索引章节数无效");for(int i=0;i<count&&hits.size()<limit;i++){check(cancelled);String path=read(in),chapter=read(in),text=read(in);hits.addAll(match(path,chapter,i,text,p,limit-hits.size(),cancelled));}}check(cancelled);f.setLastModified(System.currentTimeMillis());return hits;
    }
}
