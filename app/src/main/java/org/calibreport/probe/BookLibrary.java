package org.calibreport.probe;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

/** Private on-device library. Catalog is authoritative; book files are published before catalog commit. */
final class BookLibrary {
    static final long LEGACY_MAX_FILE = 64L * 1024 * 1024;
    static final long MAX_FILE = BookLimits.PDF_FILE;
    static long fileLimit(String format){if(ExtraFormats.supports(format))return ExtraFormats.limit(format);switch(normalizeFormat(format)){case "PDF":return MAX_FILE;case "EPUB":return EpubImporter.MAX_FILE;case "TXT":return TxtImporter.MAX;case "DOCX":return DocxImporter.MAX_FILE;case "MOBI":return MobiImporter.MAX_FILE;case "FB2":return Fb2Importer.MAX;default:return LEGACY_MAX_FILE;}}
    final File root;
    static final class Entry {
        final String key, title, author, uri, grant, publisher, language, date, format;
        final boolean enriched;
        final List<String> tags;
        final File dir, epub;
        final long recent;
        Entry(String key, String title, String author, File dir, String uri, String grant, Properties p) {
            this.key=key; this.title=title; this.author=author; this.dir=dir;
            this.format=normalizeFormat(p.getProperty("format")); this.publisher=p.getProperty("publisher", ""); this.language=p.getProperty("language", ""); this.date=p.getProperty("date", ""); this.enriched="1".equals(p.getProperty("details_ready"));
            this.tags=Collections.unmodifiableList(BookQuery.parseTags(p.getProperty("tags", "")));
            this.epub=new File(dir,"book.epub"); this.uri=uri; this.grant=grant; this.recent=Long.parseLong(p.getProperty("recent"));
        }
        @Override public String toString(){return title+"\n"+author+"（"+(uri.isEmpty()?"托管":"引用")+"）";}
    }
    private static String normalizeFormat(String f){return ExtraFormats.supports(f)||"TXT".equals(f)||"FB2".equals(f)||"PDF".equals(f)||"MOBI".equals(f)||"DOCX".equals(f)?f:"EPUB";}
    interface Catalog {
        Properties readBook(String key)throws IOException;
        Map<String,Properties> readBooks()throws IOException;
        void insertBook(String key,Properties p)throws IOException;
        void updateBook(String key,Properties p)throws IOException;
        void deleteBook(String key)throws IOException;
        <T> T transaction(ResearchStorage.Work<T> work)throws IOException;
    }
    private final Catalog catalog;
    BookLibrary(File files,Catalog catalog) throws IOException {
        this.catalog=Objects.requireNonNull(catalog);root=new File(files,"books");
        if(!root.isDirectory()&&!root.mkdirs())throw new IOException("无法创建书库目录");
    }
    private static boolean valid(String key){return key!=null&&key.matches("[a-f0-9]{64}");}
    private File dir(String key)throws IOException{if(!valid(key))throw new IOException("无效书籍标识");return new File(root,key);}
    private static String limit(String s){if(s==null)return "";int n=Math.min(512,s.length());if(n<s.length()&&n>0&&Character.isHighSurrogate(s.charAt(n-1)))n--;return s.substring(0,n);}
    private Entry entry(String key,Properties p)throws IOException {
        if(p==null)throw new IOException("书籍不存在");return new Entry(key,p.getProperty("title"),p.getProperty("author"),dir(key),p.getProperty("uri"),p.getProperty("grant"),p);
    }
    Entry get(String key)throws IOException {dir(key);return entry(key,catalog.readBook(key));}
    List<Entry> list(){try{return listChecked();}catch(IOException e){throw new UncheckedIOException(e);}}
    List<Entry> listChecked()throws IOException{
        List<Entry> entries=new ArrayList<>();for(Map.Entry<String,Properties> row:catalog.readBooks().entrySet())entries.add(entry(row.getKey(),row.getValue()));
        entries.sort(Comparator.comparingLong((Entry e)->e.recent).reversed().thenComparing(e->e.title).thenComparing(e->e.key));return entries;
    }
    boolean contains(String key)throws IOException{dir(key);return catalog.readBook(key)!=null;}
    private Properties properties(Entry e)throws IOException{Properties p=catalog.readBook(e.key);if(p==null)throw new IOException("书籍不存在");return p;}
    Properties metadata(Entry e)throws IOException{return properties(e);}
    private void writeProperties(Entry e,Properties p)throws IOException{catalog.updateBook(e.key,p);}
    static Properties validateMetadata(Properties p)throws IOException{
        Properties result=new Properties();for(String field:new String[]{"title","author","format","publisher","language","date","uri","grant","tags","details_ready","details_edited","recent"}){String value=p.getProperty(field);if(value==null)throw new IOException("缺少书籍字段："+field);result.setProperty(field,value);}
        if(!normalizeFormat(result.getProperty("format")).equals(result.getProperty("format")))throw new IOException("未知电子书格式");
        String uri=result.getProperty("uri"),grant=result.getProperty("grant");if(!(uri.isEmpty()&&grant.isEmpty())&&!(uri.startsWith("content://")&&grant.startsWith("content://")))throw new IOException("引用信息不合法");
        for(String f:new String[]{"title","author","publisher","language","date"})if(result.getProperty(f).length()>512)throw new IOException("书目信息超长");
        for(String f:new String[]{"details_ready","details_edited"})if(!Arrays.asList("0","1").contains(result.getProperty(f)))throw new IOException("无效元数据状态");
        try{if(Long.parseLong(result.getProperty("recent"))<0)throw new NumberFormatException();}catch(NumberFormatException e){throw new IOException("无效阅读时间",e);}result.setProperty("tags",String.join("\n",BookQuery.parseTags(result.getProperty("tags"))));return result;
    }
    private static Properties initial(String title,String author,String uri,String grant,String format){Properties p=new Properties();p.setProperty("format",normalizeFormat(format));p.setProperty("title",limit(title));p.setProperty("author",limit(author));for(String f:new String[]{"publisher","language","date","tags"})p.setProperty(f,"");p.setProperty("uri",uri);p.setProperty("grant",grant);p.setProperty("details_ready","0");p.setProperty("details_edited","0");p.setProperty("recent",Long.toString(System.currentTimeMillis()));return p;}
    // A previous interrupted import/delete may leave an unregistered private directory.
    // Quarantine it instead of overwriting or silently deleting book content.
    private void clearTarget(File target)throws IOException{if(target.exists())Files.move(target.toPath(),new File(root,".orphan-"+UUID.randomUUID()).toPath());}
    private static void erase(File folder)throws IOException{if(!folder.exists())return;try(java.util.stream.Stream<java.nio.file.Path> files=Files.walk(folder.toPath())){for(java.nio.file.Path path:files.sorted(Comparator.reverseOrder()).toArray(java.nio.file.Path[]::new))Files.delete(path);}}
    static void copy(InputStream in,File dest)throws IOException {
        copy(in,dest,"EPUB");
    }
    static void copy(InputStream in,File dest,String format)throws IOException {
        if(in==null)throw new IOException("无法读取文件");
        long limit=fileLimit(format);
        try(FileOutputStream out=new FileOutputStream(dest)){byte[] b=new byte[65536];long total=0;int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("复制已取消");total+=n;if(total>limit)throw new IOException("电子书文件超过 "+(limit/1048576)+" MiB");out.write(b,0,n);}out.getFD().sync();}
    }
    Entry add(File source,String key,String title,String author)throws IOException {
        return add(source,key,title,author,"EPUB");
    }
    Entry addReference(String key,String title,String author,String uri,String grant)throws IOException {
        if(uri==null||!uri.startsWith("content://")||grant==null||!grant.startsWith("content://"))throw new IOException("无效文件授权");
        return addReference(key,title,author,uri,grant,"EPUB");
    }
    Entry add(File source,String key,String title,String author,String format)throws IOException {
        return addInternal(source,key,title,author,"","",format);
    }
    Entry addReference(String key,String title,String author,String uri,String grant,String format)throws IOException {
        if(uri==null||!uri.startsWith("content://")||grant==null||!grant.startsWith("content://"))throw new IOException("无效文件授权");
        return addInternal(null,key,title,author,uri,grant,format);
    }
    private synchronized Entry addInternal(File source,String key,String title,String author,String uri,String grant,String format)throws IOException {
        File target=dir(key);if(contains(key))return get(key);
        File stage=new File(root,".import-"+UUID.randomUUID());if(!stage.mkdir())throw new IOException("无法创建导入缓存");
        boolean moved=false,committed=false;
        try{
            if(source!=null)try(InputStream in=new FileInputStream(source)){copy(in,new File(stage,"book.epub"),format);}
            Properties p=validateMetadata(initial(title,author,uri,grant,format));clearTarget(target);Files.move(stage.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE);moved=true;
            catalog.insertBook(key,p);committed=true;return entry(key,p);
        }finally{if(stage.exists())erase(stage);if(moved&&!committed&&!contains(key))erase(target);}
    }
    synchronized void touch(Entry e)throws IOException{Properties p=properties(e);p.setProperty("recent",Long.toString(System.currentTimeMillis()));writeProperties(e,p);}
    synchronized Entry relink(Entry entry,String uri,String grant)throws IOException {
        Entry e=get(entry.key);if(e.uri.isEmpty()||uri==null||grant==null||!uri.startsWith("content://")||!grant.startsWith("content://"))throw new IOException("无效引用");
        Properties p=properties(e);p.setProperty("uri",uri);p.setProperty("grant",grant);writeProperties(e,p);return get(e.key);
    }
    Entry edit(Entry e,String title,String author,String publisher,String language,String date)throws IOException {
        return edit(e,title,author,publisher,language,date,String.join("、",e.tags));
    }
    synchronized Entry edit(Entry e,String title,String author,String publisher,String language,String date,String tags)throws IOException {
        Properties p=properties(e);String t=limit(title).trim();if(t.isEmpty())throw new IOException("书名不能为空");
        p.setProperty("title",t);p.setProperty("author",limit(author));p.setProperty("publisher",limit(publisher));p.setProperty("language",limit(language));p.setProperty("date",limit(date));p.setProperty("tags",String.join("\n",BookQuery.parseTags(tags)));p.setProperty("details_edited","1");writeProperties(e,p);return get(e.key);
    }
    synchronized Entry enrich(Entry e,String publisher,String language,String date,byte[] cover)throws IOException {
        e=get(e.key);Properties p=properties(e);if(e.enriched)return e;
        if(!"1".equals(p.getProperty("details_edited"))){p.setProperty("publisher",limit(publisher));p.setProperty("language",limit(language));p.setProperty("date",limit(date));}
        if(cover!=null&&cover.length>0&&cover.length<=256*1024){File temp=new File(e.dir,"cover.new");try{try(FileOutputStream out=new FileOutputStream(temp)){out.write(cover);out.getFD().sync();}java.nio.file.Files.move(temp.toPath(),new File(e.dir,"cover.jpg").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);}finally{temp.delete();}}
        p.setProperty("details_ready","1");writeProperties(e,p);return get(e.key);
    }
    static final class StorageStats {
        int references, managed; long epubBytes, metadataBytes, coverBytes;
    }
    StorageStats storageStats(){
        StorageStats s=new StorageStats();for(Entry e:list()){
            if(e.uri.isEmpty())s.managed++;else s.references++;
            s.epubBytes+=e.epub.length();try{Properties p=metadata(e);for(String value:p.stringPropertyNames()){s.metadataBytes+=value.getBytes(StandardCharsets.UTF_8).length+p.getProperty(value).getBytes(StandardCharsets.UTF_8).length;}}catch(IOException ex){throw new UncheckedIOException(ex);}s.coverBytes+=new File(e.dir,"cover.jpg").length();
        }return s;
    }
    // Caller verifies that source is the same parsed book before conversion.
    synchronized Entry toManaged(Entry entry,File source)throws IOException {
        Entry e=get(entry.key);if(e.uri.isEmpty())return e;
        Properties p=properties(e);File temp=File.createTempFile(".convert-",".tmp",e.dir);
        boolean published=false,committed=false;
        try{
            try(InputStream in=new FileInputStream(source)){copy(in,temp,e.format);}
            java.nio.file.Files.move(temp.toPath(),e.epub.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);published=true;
            p.setProperty("uri","");p.setProperty("grant","");writeProperties(e,p);committed=true;
            return get(e.key);
        }finally{temp.delete();if(published&&!committed&& !get(e.key).uri.isEmpty())e.epub.delete();}
    }
    // Publish the reference before removing the private copy. The external source is untouched.
    synchronized Entry toReference(Entry entry,String uri,String grant)throws IOException {
        Entry e=get(entry.key);if(!e.uri.isEmpty())throw new IOException("此书已经是引用模式");
        if(uri==null||grant==null||!uri.startsWith("content://")||!grant.startsWith("content://"))throw new IOException("无效文件授权");
        Properties p=properties(e);p.setProperty("uri",uri);p.setProperty("grant",grant);writeProperties(e,p);
        // If deletion fails the valid reference remains; storage statistics still count the residual copy.
        e.epub.delete();return get(e.key);
    }
    boolean usesGrant(String grant){for(Entry e:list())if(grant.equals(e.grant))return true;return false;}
    synchronized void delete(String key)throws IOException {
        File d=dir(key);get(key);catalog.deleteBook(key);
        try{erase(d);}catch(IOException ex){throw new IOException("书籍已从书库移除，但内部文件清理失败",ex);}
    }
    // Restored metadata is staged with the files and committed as a single catalog transaction.
    synchronized int[] restore(File books,List<String> keys,ResearchStorage.Work<Void> additional)throws IOException{
        List<File> published=new ArrayList<>();int[] counts={0,0};
        try{return catalog.transaction(()->{for(String key:keys){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("操作已取消");if(contains(key)){counts[1]++;continue;}File source=new File(books,key),target=dir(key);Properties p=new Properties();try(Reader reader=Files.newBufferedReader(new File(source,"metadata.properties").toPath(),StandardCharsets.UTF_8)){p.load(reader);}p=validateMetadata(p);clearTarget(target);Files.move(source.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE);published.add(target);Files.delete(new File(target,"metadata.properties").toPath());catalog.insertBook(key,p);counts[0]++;}additional.run();return counts;});}
        catch(IOException|RuntimeException ex){for(File target:published)try{if(!contains(target.getName()))erase(target);}catch(Exception cleanup){ex.addSuppressed(cleanup);}throw ex;}
    }
}
