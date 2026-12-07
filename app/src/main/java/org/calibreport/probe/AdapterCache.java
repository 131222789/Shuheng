package org.calibreport.probe;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.zip.*;

/** Flat, private conversion workspace. Final reader resources own a separate cache. */
final class AdapterCache implements AutoCloseable {
    final File dir;
    AdapterCache(File parent)throws IOException { dir=EpubImporter.createCache(parent); }
    File temp()throws IOException {return File.createTempFile("part-", ".bin",dir);}
    static void check()throws InterruptedIOException {if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("文件读取取消");}
    static long copy(InputStream in,OutputStream out,long limit,MessageDigest digest)throws IOException {
        byte[] b=new byte[65536];long size=0;int n;while((n=in.read(b))!=-1){check();if(n>limit-size)throw new IOException("文件或解压资源超过限制");out.write(b,0,n);if(digest!=null)digest.update(b,0,n);size+=n;}return size;
    }
    static final class Source {final File file;final String key;final long size;Source(File f,String k,long n){file=f;key=k;size=n;}}
    Source source(InputStream in,String format,long limit)throws Exception {
        File f=temp();MessageDigest d=MessageDigest.getInstance("SHA-256");d.update(("shuheng:"+format.toLowerCase(Locale.ROOT)+":v1\0").getBytes(StandardCharsets.UTF_8));long n;
        try(OutputStream out=new FileOutputStream(f)){n=copy(in,out,limit,d);}StringBuilder key=new StringBuilder();for(byte b:d.digest())key.append(String.format(Locale.ROOT,"%02x",b&255));return new Source(f,key.toString(),n);
    }
    static void zipFile(ZipOutputStream z,String path,File f)throws IOException {z.putNextEntry(new ZipEntry(path));try(InputStream in=new FileInputStream(f)){copy(in,z,EpubImporter.ENTRY_LIMIT,null);}z.closeEntry();}
    EpubImporter.Result finish(File zip,File parent,String format,Source source,String publisher,String date)throws Exception {
        try(InputStream in=new FileInputStream(zip)){return EpubImporter.parseCached(in,parent,format,source.key,source.size,publisher,date);}
    }
    @Override public void close(){EpubImporter.deleteCache(dir);}
}
