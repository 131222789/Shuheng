package org.calibreport.probe;

import java.io.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;

/** Disposable, versioned converted-reader cache. Never stores reading records or original files.
 * Exact raw source hash is verified on every hit; existing library identity remains authoritative.
 * All disk mutations are serialized; leases prevent eviction of resources used by a live reader.
 */
final class ReaderDiskCache {
    static final long TOTAL=2*BookLimits.GIB, PER_BOOK=BookLimits.GIB, RESERVE=512*BookLimits.MIB;
    static final int MAX_BOOKS=32, MAX_ROUTES=20000, MAX_INDEX=8*1024*1024, MAX_MEMORY=16*1024*1024;
    private static final String MAGIC="shuheng-reader-cache-v2"; // bump whenever converter output changes
    private static final String FB2_MAGIC="shuheng-reader-fb2-cache-v3";
    private static String magic(String format,boolean deferred){return deferred?FLOW_MAGIC:("FB2".equals(format)||"FB2.ZIP".equals(format))?FB2_MAGIC:MAGIC;}
    private static final String FLOW_MAGIC="shuheng-reader-flow-cache-v2";
    private static final String FLOW_SUFFIX=".flow";
    private static final String CHAPTER_PREFIX="chapter-";
    // Charge the entire chapter allowance to the shared disk budget when a deferred book is published.
    private static final long CHAPTER_BUDGET=EpubImporter.FLOW_CONVERTED_BYTES;
    private static final Object DISK=new Object();
    private static final Object CHAPTER_FILES=new Object();
    private static final EpubImporter.ChapterStore CHAPTERS=new EpubImporter.ChapterStore(){
        @Override public byte[] read(File book,File source){return readChapter(book,source);}
        @Override public void save(File book,File source,byte[] data){saveChapter(book,source,data);}
    };
    private static final Map<String,Integer> PINS=new HashMap<>();
    private final File root;
    private final long total,perBook,reserve;
    private final int maxBooks;
    interface Source { InputStream open() throws Exception; }
    interface Parser { EpubImporter.Result parse(InputStream in) throws Exception; }
    interface Reporter { void log(String s); }
    ReaderDiskCache(File parent){this(parent,TOTAL,PER_BOOK,RESERVE,MAX_BOOKS);}
    ReaderDiskCache(File parent,long t,long p,long r,int count){root=new File(parent,"reader-cache-v1");total=t;perBook=p;reserve=r;maxBooks=count;}
    private static boolean key(String s){return s!=null&&s.matches("[a-f0-9]{64}");}
    private static String hex(byte[] b){StringBuilder h=new StringBuilder(b.length*2);for(byte v:b){h.append(Character.forDigit((v>>4)&15,16));h.append(Character.forDigit(v&15,16));}return h.toString();}
    private static MessageDigest digest(){try{return MessageDigest.getInstance("SHA-256");}catch(Exception impossible){throw new IllegalStateException(impossible);}}
    private static final class Fingerprint extends FilterInputStream {
        final MessageDigest sha=digest(); final long limit; long size;
        Fingerprint(InputStream in,long limit){super(in);this.limit=limit;}
        private void count(int n)throws IOException{AdapterCache.check();if(n>limit-size)throw new IOException("原始文件超过容量限制");size+=n;}
        @Override public int read()throws IOException{int b=in.read();if(b>=0){count(1);sha.update((byte)b);}return b;}
        @Override public int read(byte[] b,int off,int len)throws IOException{int n=in.read(b,off,len);if(n>0){count(n);sha.update(b,off,n);}return n;}
        @Override public long skip(long n)throws IOException{if(n<=0)return 0;byte[] b=new byte[(int)Math.min(n,65536)];long left=n;while(left>0){int k=read(b,0,(int)Math.min(left,b.length));if(k<0)break;if(k==0){if(read()<0)break;k=1;}left-=k;}return n-left;}
        @Override public boolean markSupported(){return false;}
        @Override public void mark(int n){}
        @Override public void reset()throws IOException{throw new IOException("mark/reset unsupported");}
        @Override public void close(){} // parser may close its wrapper; source owner closes actual stream
        String finish()throws IOException{byte[] b=new byte[65536];int n;while((n=read(b))!=-1){if(n==0&&read()<0)break;}return hex(sha.digest());}
    }
    private static boolean pinned(File f){synchronized(PINS){return PINS.containsKey(f.getAbsolutePath());}}
    private static Runnable pin(File f){String path=f.getAbsolutePath();synchronized(PINS){PINS.put(path,PINS.getOrDefault(path,0)+1);}return ()->{synchronized(PINS){int n=PINS.getOrDefault(path,0);if(n<=1)PINS.remove(path);else PINS.put(path,n-1);}};}
    private static boolean plain(File f){return f.isFile()&&!Files.isSymbolicLink(f.toPath());}
    private static boolean dir(File f){return f.isDirectory()&&!Files.isSymbolicLink(f.toPath());}
    private static boolean removeDir(File f){if(pinned(f))return false;if(dir(f)){File[] list=f.listFiles();if(list==null)return false;for(File child:list){if(dir(child))return false;if(!child.delete())return false;}}return !f.exists()||f.delete();}
    private static boolean flow(File file){return file.getName().endsWith(FLOW_SUFFIX);}
    private static String bookKey(File file){
        String name=file.getName();
        return flow(file)?name.substring(0,name.length()-FLOW_SUFFIX.length()):name;
    }
    private File flowDir(String key){return new File(root,key+FLOW_SUFFIX);}
    private File[] dirs(){
        File[] a=dir(root)?root.listFiles(f->key(bookKey(f))&&dir(f)):null;
        return a==null?new File[0]:a;
    }
    private void ensure()throws IOException{if(!dir(root)&&!root.mkdir())throw new IOException("无法创建阅读缓存目录");File[] files=root.listFiles(f->f.getName().startsWith(".pending-"));if(files!=null)for(File f:files)removeDir(f);}
    private static long bytes(File f,boolean budget){
        File[] files=f.listFiles();
        if(files==null)return Long.MAX_VALUE;
        long n=budget&&flow(f)?CHAPTER_BUDGET:0;
        for(File x:files){
            if(budget&&flow(f)&&x.getName().startsWith(CHAPTER_PREFIX))continue;
            if(!plain(x)||x.length()>Long.MAX_VALUE-n)return Long.MAX_VALUE;
            n+=x.length();
        }
        return n;
    }
    private static long add(long a,long b){return b>Long.MAX_VALUE-a?Long.MAX_VALUE:a+b;}
    long size(){
        synchronized(DISK){synchronized(CHAPTER_FILES){
            long n=0;
            for(File f:dirs())n=add(n,bytes(f,false));
            return n==Long.MAX_VALUE?0:n;
        }}
    }
    int clear(){
        synchronized(DISK){
            Set<String> cleared=new HashSet<>();
            for(File f:dirs())if(removeDir(f))cleared.add(bookKey(f));
            return cleared.size();
        }
    }
    void prune(Set<String> keys)throws IOException{synchronized(DISK){ensure();for(File f:dirs())if(!keys.contains(bookKey(f))&&!pinned(f))removeDir(f);}}
    void remove(String k)throws IOException{synchronized(DISK){if(!key(k))throw new IOException("无效书籍标识");if(root.exists()&&!dir(root))throw new IOException("阅读缓存目录无效");File f=new File(root,k);if(pinned(f)||pinned(flowDir(k))||!removeDir(f)||!removeDir(flowDir(k)))throw new IOException("无法清除该书的阅读缓存，请关闭阅读器后重试");}}
    private boolean room(long needed,File exclude)throws IOException{
        if(needed>perBook||needed>total||maxBooks<=0)return false;
        File[] a=dirs();Arrays.sort(a,Comparator.comparingLong(File::lastModified));
        long used=0;int count=0;for(File f:a)if(!f.equals(exclude)){used=add(used,bytes(f,true));count++;}
        for(File f:a){if(used<=total-needed&&count<maxBooks&&root.getUsableSpace()>=reserve+needed)break;if(f.equals(exclude)||pinned(f))continue;long old=bytes(f,true);if(removeDir(f)){count--;if(used==Long.MAX_VALUE){used=0;for(File r:dirs())if(!r.equals(exclude))used=add(used,bytes(r,true));}else used-=old;}}
        return used<=total-needed&&count<maxBooks&&root.getUsableSpace()>=reserve+needed;
    }
    private static boolean route(String path){return path.equals("/manifest")||path.equals("/book-info.js")||(path.startsWith("/book/")&&path.length()>6);}
    private static final class Header {String raw,format,name,title;int count;}
    private static Header header(DataInputStream in,String k,boolean deferred)throws IOException{
        String version=in.readUTF();if(!k.equals(in.readUTF()))throw new IOException("阅读缓存版本或标识不一致");Header h=new Header();h.raw=in.readUTF();h.format=in.readUTF();if(!magic(h.format,deferred).equals(version))throw new IOException("阅读缓存版本或标识不一致");h.name=in.readUTF();h.title=in.readUTF();h.count=in.readInt();if(!key(h.raw)||h.count<2||h.count>MAX_ROUTES)throw new IOException("阅读缓存索引无效");return h;
    }
    private DataInputStream index(File d)throws IOException{File f=new File(d,"index.bin"),sig=new File(d,"index.sha256");if(!plain(f)||f.length()>MAX_INDEX||!plain(sig)||sig.length()!=32)throw new IOException("阅读缓存索引缺失");byte[] data=Files.readAllBytes(f.toPath());if(data.length>MAX_INDEX||!MessageDigest.isEqual(digest().digest(data),Files.readAllBytes(sig.toPath())))throw new IOException("阅读缓存索引校验失败");return new DataInputStream(new ByteArrayInputStream(data));}
    private EpubImporter.Result load(File d,String k,String format,String name,String raw)throws IOException{
        if(!dir(d))return null;
        try(DataInputStream in=index(d)){
            boolean deferred=flow(d);Header h=header(in,k,deferred);if(!h.raw.equals(raw)||!h.format.equals(format)||!h.name.equals(name))return null;
            Map<String,EpubImporter.Resource> map=new LinkedHashMap<>();long used=0,mem=0;
            Map<File,Long> stamps="EPUB".equals(format)&&h.count<=4096?new LinkedHashMap<>():null;
            for(int i=0;i<h.count;i++){
                String path=in.readUTF(),mime=in.readUTF();long n=in.readLong();boolean memory=in.readBoolean();long modified=in.readLong();File f=new File(d,"r"+i);
                if(!route(path)||mime.isEmpty()||n<0||n>perBook-used||!plain(f)||f.length()!=n||f.lastModified()!=modified||map.containsKey(path))throw new IOException("阅读缓存资源缺失或无效");used+=n;
                if(stamps!=null)stamps.put(f,modified);
                EpubImporter.Resource resource;
                if(memory||!path.startsWith("/book/")){mem+=n;if(mem>MAX_MEMORY)throw new IOException("阅读缓存元数据超限");byte[] expected=new byte[32];in.readFully(expected);byte[] b=Files.readAllBytes(f.toPath());if(b.length!=n||!MessageDigest.isEqual(expected,digest().digest(b)))throw new IOException("阅读缓存元数据校验失败");resource=new EpubImporter.Resource(mime,b);}
                else resource=new EpubImporter.Resource(mime,f,n);
                map.put(path,resource);
            }
            if(in.read()!=-1||!map.containsKey("/manifest")||!map.containsKey("/book-info.js"))throw new IOException("阅读缓存索引不完整");
            d.setLastModified(System.currentTimeMillis());
            Runnable release=pin(d);
            if(!deferred){EpubImporter.Result book=new EpubImporter.Result(map,h.title,k,null,release);if(stamps!=null){book.verifiedRaw=raw;book.verifiedFiles=stamps;}return book;}
            boolean ok=false;
            try{EpubImporter.Result book=EpubImporter.reopenDeferred(map,h.title,k,d,release,CHAPTERS);if(stamps!=null){book.verifiedRaw=raw;book.verifiedFiles=stamps;}ok=true;return book;}
            finally{if(!ok)release.run();}
        }
    }
    private boolean save(File target,String raw,String format,String name,EpubImporter.Result book)throws IOException{
        if(pinned(target)||book.routes.size()>MAX_ROUTES||book.routes.size()<2)return false;
        long need=book.deferred?CHAPTER_BUDGET:0,mem=0,indexEstimate=256L+3L*(raw.length()+format.length()+name.length()+book.title.length());
        for(var e:book.routes.entrySet()){EpubImporter.Resource r=e.getValue().cacheSource();if(!route(e.getKey())||r.size<0||r.size>perBook-need)return false;need+=r.size;indexEstimate+=64L+3L*(e.getKey().length()+r.mime.length());if(r.bytes!=null||!e.getKey().startsWith("/book/"))mem+=r.size;}
        if(indexEstimate>MAX_INDEX||mem>MAX_MEMORY||!book.routes.containsKey("/manifest")||!book.routes.containsKey("/book-info.js"))return false;
        if(!removeDir(target)||!room(add(need,indexEstimate),target))return false;
        File stage=Files.createTempDirectory(root.toPath(),".pending-").toFile();
        try{
            File meta=new File(stage,"index.bin");
            try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(meta)))){
                out.writeUTF(magic(format,book.deferred));out.writeUTF(book.key);out.writeUTF(raw);out.writeUTF(format);out.writeUTF(name);out.writeUTF(book.title);out.writeInt(book.routes.size());int i=0;
                for(var e:book.routes.entrySet()){
                    AdapterCache.check();EpubImporter.Resource r=e.getValue().cacheSource();File f=new File(stage,"r"+(i++));boolean memory=r.bytes!=null||!e.getKey().startsWith("/book/");out.writeUTF(e.getKey());out.writeUTF(r.mime);out.writeLong(r.size);out.writeBoolean(memory);
                    byte[] memoryHash=null;
                    if(memory){byte[] b=r.read();if(b.length!=r.size)throw new IOException("阅读资源已变化");try(OutputStream dst=new FileOutputStream(f)){dst.write(b);}memoryHash=digest().digest(b);}
                    else{boolean linked=false;if(r.file!=null&&plain(r.file)&&r.file.length()==r.size){try{Files.createLink(f.toPath(),r.file.toPath());linked=true;}catch(IOException|UnsupportedOperationException|SecurityException ignored){}}
                        if(!linked)try(InputStream src=r.open();OutputStream dst=new FileOutputStream(f)){if(AdapterCache.copy(src,dst,r.size,null)!=r.size)throw new IOException("阅读资源已变化");}
                    }
                    if(!plain(f)||f.length()!=r.size)throw new IOException("阅读缓存写入不完整");out.writeLong(f.lastModified());if(memoryHash!=null)out.write(memoryHash);
                }
            }
            if(meta.length()>MAX_INDEX)throw new IOException("阅读缓存索引超限");try(OutputStream out=new FileOutputStream(new File(stage,"index.sha256"))){out.write(digest().digest(Files.readAllBytes(meta.toPath())));}
            if(!stage.renameTo(target))throw new IOException("无法提交阅读缓存");target.setLastModified(System.currentTimeMillis());
            return true;
        }finally{if(stage.exists())removeDir(stage);}
    }
    /** Reuse only an already-validated EPUB lease; still read/hash the complete original. */
    boolean verifyWarmEpub(EpubImporter.Result book,Source src)throws Exception{
        if(book==null||book.verifiedRaw==null||book.verifiedFiles==null)return false;
        try(InputStream actual=source(src)){
            if(!book.verifiedRaw.equals(new Fingerprint(actual,BookLibrary.fileLimit("EPUB")).finish()))return false;
        }
        // Android may reclaim cache files; retain original disk index stamp checks.
        for(Map.Entry<File,Long> f:book.verifiedFiles.entrySet())if(!plain(f.getKey())||f.getKey().lastModified()!=f.getValue())return false;
        for(EpubImporter.Resource route:book.routes.values()){
            EpubImporter.Resource r=route.cacheSource();
            if(r.file!=null&&(!plain(r.file)||r.file.length()!=r.size))return false;
        }
        return true;
    }
    private static InputStream source(Source src)throws Exception{InputStream in=src.open();if(in==null)throw new IOException("无法读取原始文件");return in;}
    /** Seed a cache from the exact import stream without reopening the source. */
    EpubImporter.Result importEpub(InputStream actual,Parser parser,Reporter log)throws Exception{
        if(actual==null)throw new IOException("无法读取原始文件");
        synchronized(DISK){
            EpubImporter.Result book=null;boolean success=false;
            try{
                Fingerprint in=new Fingerprint(actual,BookLibrary.fileLimit("EPUB"));book=parser.parse(in);String raw=in.finish();if(!key(book.key))throw new IOException("无效书籍标识");
                try{ensure();book=saveAndBind(book,raw,"EPUB","");}
                catch(InterruptedIOException e){throw e;}catch(IOException|RuntimeException|OutOfMemoryError e){log.log("Import cache write skipped: "+e.getClass().getSimpleName());}
                success=true;return book;
            }finally{if(!success&&book!=null)book.close();}
        }
    }
    EpubImporter.Result open(String k,String format,String inputName,Source src,Parser parser,Reporter log)throws Exception{
        return open(k,format,inputName,src,parser,log,false);
    }
    EpubImporter.Result open(String k,String format,String inputName,Source src,Parser parser,Reporter log,boolean allowDeferred)throws Exception{
        if(!key(k))throw new IOException("无效书籍标识");String name=("EPUB".equals(format)||"AZW3".equals(format)||"FB2.ZIP".equals(format))?"":(inputName==null?"":inputName);
        synchronized(DISK){
            File target=new File(root,k);boolean enabled=true;
            try{ensure();}catch(IOException|SecurityException ex){enabled=false;log.log("Reader cache unavailable: "+ex.getClass().getSimpleName());}
            long limit=BookLibrary.fileLimit(format);
            File flowTarget=flowDir(k);
            if(enabled&&(dir(target)||(allowDeferred&&dir(flowTarget)))){
                String raw;try(InputStream actual=source(src)){raw=new Fingerprint(actual,limit).finish();}
                for(File candidate:allowDeferred?new File[]{target,flowTarget}:new File[]{target}){
                    try{
                        EpubImporter.Result cached=load(candidate,k,format,name,raw);
                        if(cached!=null){log.log((cached.deferred?"Deferred EPUB cache hit: ":"Reader cache hit: ")+k);return cached;}
                    }catch(IOException|RuntimeException|OutOfMemoryError ex){log.log("Reader cache invalid: "+candidate.getName());}
                }
            }
            EpubImporter.Result book=null;boolean success=false;
            try(InputStream actual=source(src)){
                Fingerprint in=new Fingerprint(actual,limit);book=parser.parse(in);String raw=in.finish();if(!k.equals(book.key))throw new IOException("书籍内容与标识不一致");
                if(enabled)try{book=saveAndBind(book,raw,format,name);}catch(InterruptedIOException ex){throw ex;}catch(IOException|RuntimeException|OutOfMemoryError ex){log.log("Reader cache write skipped: "+ex.getClass().getSimpleName());}
                log.log("Reader cache miss: "+k);success=true;return book;
            }finally{if(!success&&book!=null)book.close();}
        }
    }

    private EpubImporter.Result saveAndBind(EpubImporter.Result book,String raw,String format,String name)throws IOException{
        File target=book.deferred?flowDir(book.key):new File(root,book.key);
        EpubImporter.Result bound=null;
        if(book.deferred){
            try{bound=load(target,book.key,format,name,raw);}
            catch(IOException ignored){/* The buffer from the current parse can replace a broken cache. */}
        }
        if(bound==null){
            if(!save(target,raw,format,name,book)||!book.deferred)return book;
            bound=load(target,book.key,format,name,raw);
        }
        if(bound==null)return book;
        book.close();
        return bound;
    }

    private static File chapter(File book,File source){
        return new File(book,CHAPTER_PREFIX+source.getName()+".bin");
    }
    private static byte[] readChapter(File book,File source){
        synchronized(CHAPTER_FILES){
            File file=chapter(book,source);
            long size=file.length();
            if(!plain(file))return null;
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))){
                if(size<=32||size>32L+EpubImporter.FLOW_CHAPTER_BYTES)throw new IOException("Invalid chapter size");
                byte[] stamp=new byte[32],data=new byte[(int)size-32];
                in.readFully(stamp);in.readFully(data);
                if(in.read()!=-1||!MessageDigest.isEqual(stamp,digest().digest(data)))throw new IOException("Invalid chapter checksum");
                file.setLastModified(System.currentTimeMillis());
                return data;
            }catch(IOException e){file.delete();return null;}
        }
    }
    private static void saveChapter(File book,File source,byte[] data){
        synchronized(CHAPTER_FILES){
            File target=chapter(book,source);
            if(target.exists())return;
            try{
                File[] entries=book.listFiles(f->{
                    if(!f.getName().startsWith(CHAPTER_PREFIX))return false;
                    return !f.getName().endsWith(".tmp")||!f.delete();
                });
                if(entries==null)return;
                Arrays.sort(entries,Comparator.comparingLong(File::lastModified));
                long needed=data.length+32L,used=0;
                if(needed>CHAPTER_BUDGET||book.getUsableSpace()<RESERVE+needed)return;
                int count=entries.length;
                for(File file:entries)used+=file.length();
                for(File file:entries){
                    if(count<EpubImporter.FLOW_CONVERTED_COUNT&&used+needed<=CHAPTER_BUDGET)break;
                    long size=file.length();
                    if(!file.delete())return;
                    used-=size;count--;
                }
                File temp=File.createTempFile(CHAPTER_PREFIX,".tmp",book);
                try{
                    try(OutputStream out=new BufferedOutputStream(new FileOutputStream(temp))){
                        out.write(digest().digest(data));out.write(data);
                    }
                    Files.move(temp.toPath(),target.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                }finally{temp.delete();}
            }catch(IOException|RuntimeException ignored){/* Chapter caching is optional. */}
        }
    }

}
