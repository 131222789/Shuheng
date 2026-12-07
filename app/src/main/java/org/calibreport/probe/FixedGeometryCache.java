package org.calibreport.probe;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.zip.CRC32;

/** Disposable last-opened geometry per decoder. Content hash, count and checksum must all match. */
final class FixedGeometryCache {
    static final int MAX_PAGES=200000;
    private static final int MAGIC=0x53474631, HEADER=4+64+4;
    private final File root;
    FixedGeometryCache(File cache){root=cache;}
    private File file(boolean djvu){return new File(root,djvu?"fixed-geometry-djvu-v1.bin":"fixed-geometry-pdf-v1.bin");}
    private static boolean valid(String key,int n){return key!=null&&key.matches("[a-f0-9]{64}")&&n>0&&n<=MAX_PAGES;}
    private static long checksum(byte[] bytes){CRC32 crc=new CRC32();crc.update(bytes,0,bytes.length-4);return crc.getValue();}
    PdfStripLayout read(boolean djvu,String key,int count){
        if(!valid(key,count))return null;File f=file(djvu);int expected=HEADER+count*8+4;
        try{if(!f.isFile()||f.length()!=expected)return null;byte[] bytes=new byte[expected];
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(f)))){in.readFully(bytes);if(in.read()!=-1)return null;}
            ByteBuffer data=ByteBuffer.wrap(bytes);if(data.getInt()!=MAGIC)return null;byte[] stored=new byte[64];data.get(stored);
            if(!key.equals(new String(stored,StandardCharsets.US_ASCII))||data.getInt()!=count)return null;
            if(Integer.toUnsignedLong(data.getInt(expected-4))!=checksum(bytes))return null;
            int[] w=new int[count],h=new int[count];for(int i=0;i<count;i++){w[i]=data.getInt();h[i]=data.getInt();if(w[i]<1||h[i]<1)return null;}
            return new PdfStripLayout(w,h);
        }catch(IOException|RuntimeException e){return null;}
    }
    void write(boolean djvu,String key,int[] w,int[] h){
        if(!valid(key,w.length)||w.length!=h.length)return;
        File temp=null;
        try{byte[] bytes=new byte[HEADER+w.length*8+4];ByteBuffer data=ByteBuffer.wrap(bytes);data.putInt(MAGIC).put(key.getBytes(StandardCharsets.US_ASCII)).putInt(w.length);
            for(int i=0;i<w.length;i++){if(w[i]<1||h[i]<1)return;data.putInt(w[i]).putInt(h[i]);}data.putInt((int)checksum(bytes));
            temp=File.createTempFile("fixed-geometry-", ".tmp",root);try(OutputStream out=new BufferedOutputStream(new FileOutputStream(temp))){out.write(bytes);}
            Files.move(temp.toPath(),file(djvu).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(IOException|RuntimeException ignored){/* cache failure must not prevent reading */}finally{if(temp!=null)temp.delete();}
    }
    long size(){return file(false).length()+file(true).length();}
    void clear()throws IOException{for(boolean djvu:new boolean[]{false,true}){File f=file(djvu);if(f.exists()&&!f.delete())throw new IOException("无法清理固定版式页面缓存");}File[] temps=root.listFiles(f->f.getName().startsWith("fixed-geometry-")&&f.getName().endsWith(".tmp"));if(temps!=null)for(File f:temps)if(f.exists()&&!f.delete())throw new IOException("无法清理固定版式临时缓存");}
}
