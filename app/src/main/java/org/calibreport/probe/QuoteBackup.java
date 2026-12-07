package org.calibreport.probe;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Independent quotation archive. No book content or paths are extracted. */
final class QuoteBackup {
    static final long TOTAL=64L*1024*1024;
    private static final String FORMAT="shuheng-research-1.0\n";
    private static byte[] properties(Properties p)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();try(Writer w=new OutputStreamWriter(out,StandardCharsets.UTF_8)){p.store(w,null);}return out.toByteArray();}
    private static Properties parse(byte[] bytes)throws IOException{Properties p=new Properties();try(Reader r=new InputStreamReader(new ByteArrayInputStream(bytes),StandardCharsets.UTF_8)){p.load(r);}return p;}
    private static void put(ZipOutputStream z,String path,byte[] bytes,long[] total)throws IOException{total[0]+=bytes.length;if(total[0]>TOTAL)throw new IOException("引文备份超过64 MiB");z.putNextEntry(new ZipEntry(path));z.write(bytes);z.closeEntry();}
    static void exportTo(QuoteStore.Snapshot snapshot,Map<String,String> templates,OutputStream out)throws IOException{
        if(out==null)throw new IOException("无法写入引文备份");long[] total={0};Properties groups=new Properties();groups.setProperty("count",Integer.toString(snapshot.groups.size()));for(int i=0;i<snapshot.groups.size();i++)groups.setProperty("group."+i,snapshot.groups.get(i));
        try(ZipOutputStream z=new ZipOutputStream(out)){put(z,"format.txt",FORMAT.getBytes(StandardCharsets.UTF_8),total);put(z,"groups.properties",properties(groups),total);put(z,"templates.properties",properties(QuoteTemplateLibrary.encode(templates)),total);for(QuoteStore.Quote q:snapshot.quotes)put(z,"quotes/"+q.id+".properties",properties(q.properties()),total);put(z,"complete.txt","complete\n".getBytes(StandardCharsets.UTF_8),total);}
    }
    static final class Data {
        final List<QuoteStore.Quote> quotes;final Set<String> groups;final Map<String,String> templates;
        Data(List<QuoteStore.Quote> q,Set<String> g,Map<String,String> t){quotes=q;groups=g;templates=t;}
    }
    private static long copy(InputStream in,OutputStream out,long max,CRC32 crc)throws IOException{byte[] buffer=new byte[32768];long sum=0;int n;while((n=in.read(buffer))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("备份操作已取消");sum+=n;if(sum>max)throw new IOException("引文备份超限");out.write(buffer,0,n);if(crc!=null)crc.update(buffer,0,n);}return sum;}
    static Data read(InputStream in,File cache)throws IOException{
        if(in==null)throw new IOException("无法读取引文备份");File tmp=File.createTempFile("quotes-restore-",".zip",cache);try{
            try(InputStream source=in;OutputStream out=new FileOutputStream(tmp)){copy(source,out,TOTAL+4L*1024*1024,null);}
            Set<String> paths=new HashSet<>();List<QuoteStore.Quote> quotes=new ArrayList<>();Set<String> groups=null;Map<String,String> templates=null;String format=null,complete=null;long total=0;
            try(ZipFile zip=new ZipFile(tmp)){Enumeration<? extends ZipEntry> entries=zip.entries();while(entries.hasMoreElements()){
                ZipEntry e=entries.nextElement();String path=e.getName();if(e.isDirectory()||!paths.add(path)||paths.size()>QuoteStore.MAX_ITEMS+4)throw new IOException("重复或不支持的备份条目");
                long max;if(path.equals("format.txt")||path.equals("complete.txt"))max=128;else if(path.equals("groups.properties"))max=1024*1024;else if(path.equals("templates.properties"))max=8L*1024*1024;else if(path.matches("quotes/[a-f0-9-]{36}\\.properties"))max=256*1024;else throw new IOException("未知备份条目");
                if(e.getSize()<0||e.getSize()>max||e.getSize()>TOTAL-total)throw new IOException("备份条目超限");ByteArrayOutputStream bytes=new ByteArrayOutputStream();CRC32 crc=new CRC32();long n;try(InputStream content=zip.getInputStream(e)){n=copy(content,bytes,Math.min(max,TOTAL-total),crc);}if(n!=e.getSize()||crc.getValue()!=e.getCrc())throw new IOException("备份校验失败");total+=n;byte[] raw=bytes.toByteArray();
                if(path.equals("format.txt"))format=new String(raw,StandardCharsets.UTF_8);else if(path.equals("complete.txt"))complete=new String(raw,StandardCharsets.UTF_8);else if(path.equals("templates.properties"))templates=QuoteTemplateLibrary.decode(parse(raw));else if(path.equals("groups.properties")){Properties p=parse(raw);int count=Integer.parseInt(p.getProperty("count"));if(count<0||count>QuoteStore.MAX_GROUPS)throw new IOException("引文集数量无效");groups=new LinkedHashSet<>();for(int i=0;i<count;i++)if(!groups.add(QuoteStore.namedGroup(p.getProperty("group."+i))))throw new IOException("重复引文集");}else{QuoteStore.Quote q=QuoteStore.Quote.from(parse(raw));if(!path.equals("quotes/"+q.id+".properties"))throw new IOException("引文标识不一致");quotes.add(q);}
            }}
            if(!FORMAT.equals(format)||!"complete\n".equals(complete)||groups==null||templates==null||quotes.size()>QuoteStore.MAX_ITEMS)throw new IOException("引文备份不完整或版本不支持");for(QuoteStore.Quote q:quotes)if(!groups.containsAll(q.collections))throw new IOException("引文集归属缺失");return new Data(quotes,groups,templates);
        }catch(IllegalArgumentException ex){throw new IOException("引文备份格式错误",ex);}finally{tmp.delete();}
    }
}
