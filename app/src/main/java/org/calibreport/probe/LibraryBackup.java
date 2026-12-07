package org.calibreport.probe;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.zip.*;

/** Versioned, additive backup; only recognized library files are ever extracted. */
final class LibraryBackup {
    static final String FORMAT="shuheng-complete-1.0\n";
    static final long TOTAL=BookLimits.BACKUP_TOTAL, STATE=16L*1024*1024;
    static final int MAX_ENTRIES=30004;
    private static final String META="metadata.properties", COVER="cover.jpg", EPUB="book.epub";
    private static long max(String n){return META.equals(n)?1024*1024:COVER.equals(n)?256*1024:Math.max(BookLibrary.MAX_FILE,EpubImporter.MAX_FILE);}
    private static void checkInterrupted()throws IOException{if(Thread.currentThread().isInterrupted())throw new IOException("操作已取消");}
    private static long transfer(InputStream in, OutputStream out,long limit,CRC32 crc)throws IOException{
        byte[] b=new byte[65536];long total=0;int n;
        while((n=in.read(b))!=-1){checkInterrupted();total+=n;if(total>limit)throw new IOException("备份大小超过限制");out.write(b,0,n);if(crc!=null)crc.update(b,0,n);}return total;
    }
    // Preserve the existing identifier algorithms: EPUB hashes normalized entries,
    // PDF hashes raw bytes, other formats hash raw bytes with a format prefix.
    static String contentKey(File file,String format)throws IOException {
        final MessageDigest digest;
        try{digest=MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException ex){throw new IOException("无法校验书籍标识",ex);}
        String f=format==null?"EPUB":format;
        boolean raw=ExtraFormats.supports(f)||Arrays.asList("PDF","TXT","FB2","MOBI","DOCX").contains(f);
        if(!file.isFile()||file.length()==0||file.length()>BookLibrary.fileLimit(f))throw new IOException("托管文件缺失或超限");
        byte[] buf=new byte[65536];
        if(raw){
            if(!"PDF".equals(f))digest.update(("shuheng:"+f.toLowerCase(Locale.ROOT)+":v1\0").getBytes(StandardCharsets.UTF_8));
            try(InputStream in=new FileInputStream(file)){int n;long total=0;while((n=in.read(buf))!=-1){checkInterrupted();total+=n;if(total>BookLibrary.fileLimit(f))throw new IOException("托管文件超限");digest.update(buf,0,n);}}
        }else{
            Set<String> paths=new HashSet<>();long total=0;int count=0;
            try(ZipInputStream in=new ZipInputStream(new BufferedInputStream(new FileInputStream(file),65536))){ZipEntry entry;while((entry=in.getNextEntry())!=null){
                checkInterrupted();if(++count>16384)throw new IOException("EPUB 文件数量超限");
                if(entry.isDirectory()){if(in.read()!=-1)throw new IOException("EPUB 目录条目包含数据");continue;}
                String path=EpubImporter.normalize(entry.getName());if(!paths.add(path))throw new IOException("EPUB 存在重复文件路径");
                digest.update(path.getBytes(StandardCharsets.UTF_8));long size=0;int n;
                while((n=in.read(buf))!=-1){checkInterrupted();total+=n;size+=n;if(total>EpubImporter.LIMIT||size>EpubImporter.ENTRY_LIMIT)throw new IOException("EPUB 解压大小超限");digest.update(buf,0,n);}
            }}
            if(paths.isEmpty())throw new IOException("EPUB 文件为空");
        }
        StringBuilder result=new StringBuilder();for(byte b:digest.digest())result.append(String.format(Locale.ROOT,"%02x",b&255));return result.toString();
    }
    private static void verifyContent(File file,String format,String key)throws IOException{
        if(!key.equals(contentKey(file,format)))throw new IOException("托管文件内容与书籍标识不一致："+key);
    }
    private static void put(ZipOutputStream z,String name,byte[] bytes)throws IOException{z.putNextEntry(new ZipEntry(name));z.write(bytes);z.closeEntry();}
    static void exportTo(BookLibrary lib, String state, File research, OutputStream out)throws IOException{
        if(out==null)throw new IOException("无法写入备份");
        if(research==null||!research.isFile()||research.length()>QuoteBackup.TOTAL+4L*1024*1024)throw new IOException("引文备份缺失或超限");
        byte[] data=state.getBytes(StandardCharsets.UTF_8);if(data.length>STATE)throw new IOException("阅读记录过大");
        List<BookLibrary.Entry> books=lib.listChecked();if(books.size()>10000)throw new IOException("书籍数量超过本版备份上限");
        try(ZipOutputStream z=new ZipOutputStream(out)){
            put(z,"format.txt",FORMAT.getBytes(StandardCharsets.UTF_8));put(z,"reader-state.json",data);long total=data.length+FORMAT.length();
            z.putNextEntry(new ZipEntry("research.zip"));try(InputStream in=new FileInputStream(research)){total+=transfer(in,z,Math.min(QuoteBackup.TOTAL+4L*1024*1024,TOTAL-total-9),null);}z.closeEntry();
            for(BookLibrary.Entry e:books)for(String n:new String[]{META,COVER,EPUB}){
                checkInterrupted();if(META.equals(n)){ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(Writer w=new OutputStreamWriter(bytes,StandardCharsets.UTF_8)){lib.metadata(e).store(w,null);}byte[] metadata=bytes.toByteArray();if(metadata.length>max(META)||metadata.length>TOTAL-total-9)throw new IOException("备份元数据超限");put(z,"books/"+e.key+"/"+META,metadata);total+=metadata.length;continue;}if(EPUB.equals(n)&&!e.uri.isEmpty())continue;File f=new File(e.dir,n);
                if(!f.isFile()){if(COVER.equals(n))continue;throw new IOException("书库文件缺失："+e.title);}
                if(EPUB.equals(n))verifyContent(f,e.format,e.key);
                z.putNextEntry(new ZipEntry("books/"+e.key+"/"+n));try(InputStream in=new FileInputStream(f)){total+=transfer(in,z,Math.min(EPUB.equals(n)?BookLibrary.fileLimit(e.format):max(n),TOTAL-total-9),null);}z.closeEntry();
            }
            put(z,"complete.txt", "complete\n".getBytes(StandardCharsets.UTF_8));
        }
    }
    static final class Staged implements Closeable{
        final File folder,books;final String state;final List<String> keys;final QuoteBackup.Data research;
        Staged(File folder,String state,List<String> keys,QuoteBackup.Data research){this.folder=folder;this.books=new File(folder,"books");this.state=state;this.keys=keys;this.research=research;}
        int[] merge(BookLibrary lib,ResearchStorage.Work<Void> additional)throws IOException{return lib.restore(books,keys,additional); }
        public void close(){erase(folder);}
    }
    static Staged stage(BookLibrary lib, InputStream input)throws IOException{
        if(input==null)throw new IOException("无法读取备份");
        File folder=new File(lib.root.getParentFile(),".restore-"+UUID.randomUUID());if(!folder.mkdir())throw new IOException("无法创建恢复目录");
        boolean success=false;
        try{
            File zip=new File(folder,"incoming.zip");try(InputStream in=input;OutputStream out=new FileOutputStream(zip)){transfer(in,out,BookLimits.BACKUP_ARCHIVE,null);}
            File books=new File(folder,"books");if(!books.mkdir())throw new IOException("无法创建书库缓存");
            Set<String> paths=new HashSet<>();Set<String> keys=new LinkedHashSet<>();long total=0;
            try(ZipFile z=new ZipFile(zip)){
                Enumeration<? extends ZipEntry> it=z.entries();while(it.hasMoreElements()){
                    checkInterrupted();ZipEntry e=it.nextElement();String path=e.getName();
                    if(e.isDirectory()||!paths.add(path)||paths.size()>MAX_ENTRIES)throw new IOException("备份包含重复或不支持的条目");
                    File target;long limit;
                    if(path.equals("format.txt")||path.equals("complete.txt")){target=new File(folder,path);limit=128;}
                    else if(path.equals("reader-state.json")){target=new File(folder,path);limit=STATE;}
                    else if(path.equals("research.zip")){target=new File(folder,path);limit=QuoteBackup.TOTAL+4L*1024*1024;}
                    else if(path.matches("books/[a-f0-9]{64}/(metadata\\.properties|cover\\.jpg|book\\.epub)")){
                        String[] parts=path.split("/");keys.add(parts[1]);if(keys.size()>10000)throw new IOException("书籍数量超过上限");
                        File d=new File(books,parts[1]);if(!d.isDirectory()&&!d.mkdir())throw new IOException("无法创建书籍缓存");target=new File(d,parts[2]);limit=max(parts[2]);
                    }else throw new IOException("备份含未知或不安全的路径");
                    long size=e.getSize();if(size<0||size>limit||size>TOTAL-total)throw new IOException("备份条目超限");CRC32 crc=new CRC32();long actual;
                    try(InputStream in=z.getInputStream(e);OutputStream out=new FileOutputStream(target)){actual=transfer(in,out,Math.min(limit,TOTAL-total),crc);}
                    if(actual!=size||crc.getValue()!=e.getCrc())throw new IOException("备份校验失败");total+=actual;
                }
            }
            if(!paths.contains("format.txt")||!paths.contains("complete.txt")||!paths.contains("reader-state.json")||!paths.contains("research.zip")||!"complete\n".equals(read(new File(folder,"complete.txt")))||!FORMAT.equals(read(new File(folder,"format.txt"))))throw new IOException("不是受支持的书衡备份");
            for(String key:keys){File d=new File(books,key),meta=new File(d,META),epub=new File(d,EPUB);if(!meta.isFile())throw new IOException("缺少元数据");Properties p=new Properties();try(Reader r=new InputStreamReader(new FileInputStream(meta),StandardCharsets.UTF_8)){p.load(r);}
                p=BookLibrary.validateMetadata(p);String uri=p.getProperty("uri"),grant=p.getProperty("grant");if(uri.isEmpty()){if(!epub.isFile()||epub.length()==0)throw new IOException("托管文件缺失");if(epub.length()>BookLibrary.fileLimit(p.getProperty("format")))throw new IOException("托管文件超过对应格式大小上限");verifyContent(epub,p.getProperty("format"),key);}else if(!uri.startsWith("content://")||!grant.startsWith("content://")||epub.exists())throw new IOException("引用信息不合法");
            }
            QuoteBackup.Data research=QuoteBackup.read(new FileInputStream(new File(folder,"research.zip")),folder);
            String state=read(new File(folder,"reader-state.json"));if(!zip.delete())throw new IOException("无法释放临时备份");success=true;return new Staged(folder,state,new ArrayList<>(keys),research);
        }finally{if(!success)erase(folder);}
    }
    private static String read(File f)throws IOException{return new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8);}
    private static void erase(File f){File[] items=f.listFiles();if(items!=null)for(File child:items)erase(child);f.delete();}
}
