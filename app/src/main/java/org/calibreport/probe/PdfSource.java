package org.calibreport.probe;

import java.io.*;
import java.security.MessageDigest;
import java.util.Locale;

/** Byte identity shared by reference, managed and restored copies. */
final class PdfSource {
    static String key(File file) throws Exception {
        if(!file.isFile() || file.length()>BookLibrary.MAX_FILE || file.length()<8)throw new IOException("PDF 文件为空或超过 "+(BookLibrary.MAX_FILE/BookLimits.MIB)+" MiB");
        try(InputStream in=new FileInputStream(file)){return key(in);}
    }
    static String key(InputStream in) throws Exception {
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        byte[] head=new byte[5];new DataInputStream(in).readFully(head);
        if(!java.util.Arrays.equals(head,new byte[]{37,80,68,70,45}))throw new IOException("不是有效的 PDF 文件头");
        md.update(head);byte[] buf=new byte[65536];int n;long total=5;
        while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("读取已取消");total+=n;if(total>BookLibrary.MAX_FILE)throw new IOException("PDF 文件超过 "+(BookLibrary.MAX_FILE/BookLimits.MIB)+" MiB");md.update(buf,0,n);}
        if(total<8)throw new IOException("PDF 文件不完整");
        StringBuilder hash=new StringBuilder();for(byte b:md.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));return hash.toString();
    }
    static String title(String name){String s=name==null?"":name.trim();if(s.toLowerCase(Locale.ROOT).endsWith(".pdf"))s=s.substring(0,s.length()-4).trim();return s.isEmpty()?"未命名 PDF":s;}
}
