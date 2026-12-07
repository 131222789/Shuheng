package org.calibreport.probe;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/** Bounded MDict 2.x container reader. Only the index and individual record blocks are inflated. */
final class MdictFile implements Closeable {
    static final int BLOCK_LIMIT=32*1024*1024, RECORD_LIMIT=16*1024*1024;
    static final long FILE_LIMIT=1024L*1024*1024;
    interface KeySink {void add(String key,long offset)throws IOException;}
    private final RandomAccessFile file;
    final String title; final Charset encoding; final boolean resource,plain;
    final long entries,total; private final long keyStart; private final Block[] keys,records;
    static final class Block {final long at,start;final int compressed,size; Block(long a,long s,int c,int n){at=a;start=s;compressed=c;size=n;}}
    private static IOException bad(String text){return new IOException(text);}
    private static int bound(long x,int max)throws IOException{if(x<0||x>max)throw bad("词典数据超出限制");return (int)x;}
    private static long plus(long a,long b,long max)throws IOException{if(a<0||b<0||a>max-b)throw bad("词典数据长度错误");return a+b;}
    private static String attr(String h,String n){Matcher m=Pattern.compile("(?:^|\\s)"+n+"\\s*=\\s*(['\"])(.*?)\\1",Pattern.DOTALL|Pattern.CASE_INSENSITIVE).matcher(h);return m.find()?m.group(2).replace("&quot;","\"").replace("&apos;","'").replace("&lt;","<").replace("&gt;",">").replace("&amp;","&"):"";}
    MdictFile(File path,boolean resource)throws IOException{this(path,resource,true);}
    MdictFile(File path,boolean resource,boolean scanKeys)throws IOException{
        this.resource=resource;file=new RandomAccessFile(path,"r");
        try{
            long length=file.length();if(length>FILE_LIMIT)throw bad("单个词典文件超过 1 GiB");
            byte[] header=new byte[bound(file.readInt(),1024*1024)];file.readFully(header);int sum=Integer.reverseBytes(file.readInt());check(header,sum);
            String h=new String(header,StandardCharsets.UTF_16LE);String v=attr(h,"GeneratedByEngineVersion");if(!v.matches("2(?:\\.\\d+)?"))throw bad("暂仅支持 MDict 2.x 格式（此文件版本："+v+"）");
            String enc=attr(h,"Encrypted");if(!enc.isEmpty()&&!enc.equals("0")&&!enc.equals("2")&&!enc.equalsIgnoreCase("No"))throw bad("暂不支持需注册或密码的词典（Encrypted="+enc+"）");
            if(!resource&&attr(h,"Compact").equalsIgnoreCase("Yes"))throw bad("暂不支持 Compact 样式词典");
            title=attr(h,"Title").trim();plain=attr(h,"Format").equalsIgnoreCase("Text");String e=attr(h,"Encoding");
            encoding=resource||e.toUpperCase(Locale.ROOT).startsWith("UTF-16")?StandardCharsets.UTF_16LE:Charset.forName(e.isEmpty()?"UTF-8":e.equalsIgnoreCase("GBK")||e.equalsIgnoreCase("GB2312")?"GB18030":e);
            int unit=encoding.equals(StandardCharsets.UTF_16LE)?2:1;
            byte[] nums=new byte[40];file.readFully(nums);check(nums,file.readInt());ByteBuffer n=ByteBuffer.wrap(nums);
            int count=bound(n.getLong(),200000);entries=n.getLong();if(entries<1||entries>3000000||count<1)throw bad("词条数量超限或无词条");
            int infoSize=bound(n.getLong(),BLOCK_LIMIT),infoComp=bound(n.getLong(),BLOCK_LIMIT);long keyBytes=n.getLong();
            if(scanKeys){byte[] packed=read(infoComp);if(enc.equals("2"))MdictIndexCodec.unmask(packed);byte[] info=inflate(packed,infoSize);ByteBuffer idx=ByteBuffer.wrap(info);keys=new Block[count];keyStart=file.getFilePointer();long at=keyStart,seen=0;
            for(int i=0;i<count;i++){long k=idx.getLong();seen=plus(seen,k,entries);for(int j=0;j<2;j++){int chars=idx.getShort()&65535;idx.position(idx.position()+(chars+1)*unit);}int c=bound(idx.getLong(),BLOCK_LIMIT),s=bound(idx.getLong(),BLOCK_LIMIT);if(c<8)throw bad("无效词条块");keys[i]=new Block(at,k,c,s);at=plus(at,c,length);}
            if(idx.hasRemaining()||seen!=entries||at-keyStart!=keyBytes)throw bad("词条索引长度不符");file.seek(at);}else{keys=new Block[0];keyStart=plus(file.getFilePointer(),infoComp,length);file.seek(plus(keyStart,keyBytes,length));}
            int rc=bound(file.readLong(),200000);long re=file.readLong(),ri=file.readLong(),rb=file.readLong();if(rc<1||re!=entries||ri!=16L*rc)throw bad("释义索引长度不符");
            long dataAt=plus(file.getFilePointer(),ri,length),pos=dataAt,start=0;records=new Block[rc];
            for(int i=0;i<rc;i++){int c=bound(file.readLong(),BLOCK_LIMIT),s=bound(file.readLong(),BLOCK_LIMIT);if(c<8||s==0)throw bad("无效释义块");records[i]=new Block(pos,start,c,s);pos=plus(pos,c,length);start=plus(start,s,8L*FILE_LIMIT);}
            if(pos-dataAt!=rb)throw bad("释义块长度不符");total=start;
            if(scanKeys)for(Block block:records){file.seek(block.at);int type=file.readUnsignedByte();if(type!=0&&type!=2)throw bad("暂不支持 LZO 或其他释义压缩类型");}
        }catch(IOException|RuntimeException ex){try{file.close();}catch(IOException ignored){}if(ex instanceof IOException)throw (IOException)ex;throw bad("词典结构或编码不受支持："+ex.getMessage());}
    }
    private byte[] read(int n)throws IOException{byte[] b=new byte[n];file.readFully(b);return b;}
    private static void check(byte[] b,int expected)throws IOException{Adler32 a=new Adler32();a.update(b);if((int)a.getValue()!=expected)throw bad("词典校验失败");}
    static byte[] inflate(byte[] b,int expected)throws IOException{
        if(b.length<8||expected<0||expected>BLOCK_LIMIT)throw bad("无效压缩块");int type=b[0]&255;if(b[1]!=0||b[2]!=0||b[3]!=0)throw bad("未知压缩类型");
        byte[] out;if(type==0){if(b.length-8!=expected)throw bad("未压缩块长度错误");out=Arrays.copyOfRange(b,8,b.length);}else if(type==2){out=new byte[expected];Inflater z=new Inflater();try{z.setInput(b,8,b.length-8);int off=0;while(off<out.length&&!z.finished()){int got=z.inflate(out,off,out.length-off);if(got==0)break;off+=got;}if(off!=expected||!z.finished()||z.getRemaining()!=0)throw bad("ZLIB 数据长度错误");}catch(DataFormatException ex){throw bad("ZLIB 解压失败");}finally{z.end();}}else throw bad("暂不支持 LZO 或其他压缩类型");check(out,ByteBuffer.wrap(b,4,4).getInt());return out;
    }
    private byte[] block(Block b)throws IOException{file.seek(b.at);return inflate(read(b.compressed),b.size);}
    void keys(KeySink sink)throws IOException{
        long prev=-1,seen=0;int unit=encoding.equals(StandardCharsets.UTF_16LE)?2:1;
        for(Block kb:keys){byte[] bytes=block(kb);ByteBuffer b=ByteBuffer.wrap(bytes);long count=0;while(b.hasRemaining()){
            if(b.remaining()<8)throw bad("词条偏移缺失");long off=b.getLong();if(off<prev||off>total)throw bad("词条偏移无效");prev=off;int from=b.position(),p=from;while(p+unit<=bytes.length&&(bytes[p]!=0||(unit==2&&bytes[p+1]!=0)))p+=unit;
            if(p+unit>bytes.length||p-from>16384)throw bad("词条名称长度无效");String key=new String(bytes,from,p-from,encoding);b.position(p+unit);sink.add(key,off);count++;seen++;}
            if(count!=kb.start)throw bad("词条块数量错误");}
        if(seen!=entries)throw bad("词条数量错误");
    }
    byte[] record(long start,long end)throws IOException{
        int size=bound(end-start,RECORD_LIMIT);if(start<0||end>total)throw bad("释义偏移超限");byte[] out=new byte[size];int offset=0;while(start<end){int lo=0,hi=records.length-1;while(lo<hi){int m=(lo+hi+1)/2;if(records[m].start<=start)lo=m;else hi=m-1;}Block b=records[lo];byte[] raw=block(b);int from=(int)(start-b.start);int len=(int)Math.min(end-start,b.size-from);if(len<=0)throw bad("释义长度错误");System.arraycopy(raw,from,out,offset,len);offset+=len;start+=len;}return out;
    }
    String text(byte[] bytes){String s=new String(bytes,encoding);int end=s.length();while(end>0&&s.charAt(end-1)==0)end--;return s.substring(0,end);}
    static String normalize(String s,boolean resource){s=Normalizer.normalize(s,Normalizer.Form.NFC);if(resource){s=s.replace('\\','/');while(s.startsWith("/"))s=s.substring(1);}return s.trim().toLowerCase(Locale.ROOT);}
    @Override public void close()throws IOException{file.close();}
}
