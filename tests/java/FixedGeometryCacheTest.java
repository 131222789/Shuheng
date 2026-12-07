package org.calibreport.probe;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public final class FixedGeometryCacheTest {
    static int checks;
    static void check(boolean ok){if(!ok)throw new AssertionError("check "+(checks+1));checks++;}
    public static void main(String[] args)throws Exception{
        File dir=Files.createTempDirectory("geometry-test-").toFile();
        try{
            FixedGeometryCache cache=new FixedGeometryCache(dir);String a="a".repeat(64),b="b".repeat(64);int count=200000;int[] w=new int[count],h=new int[count];
            for(int i=0;i<count;i++){w[i]=600+i%500;h[i]=800+i%700;}
            check(cache.read(false,a,count)==null);cache.write(false,a,w,h);check(cache.size()==1600076L);
            PdfStripLayout restored=cache.read(false,a,count);check(restored!=null);check(Arrays.equals(w,restored.widths));check(Arrays.equals(h,restored.heights));
            check(cache.read(false,b,count)==null);check(cache.read(false,a,count-1)==null);check(cache.read(true,a,count)==null);check(cache.read(false,a,count+1)==null);
            PdfStripLayout original=new PdfStripLayout(w,h);original.build(1440,900,1.8f,true,1,6,true,true,true);restored.build(1440,900,1.8f,true,1,6,true,true,true);
            check(Arrays.equals(original.tops,restored.tops));check(Arrays.equals(original.ws,restored.ws));check(Arrays.equals(original.hs,restored.hs));check(original.jump(count-1)==restored.jump(count-1));check(original.current(original.jump(170000))==restored.current(restored.jump(170000)));
            cache.write(true,b,new int[]{800,900},new int[]{1200,1400});check(cache.read(true,b,2)!=null);check(cache.read(false,a,count)!=null);check(cache.size()==1600076L+92);
            File f=new File(dir,"fixed-geometry-pdf-v1.bin");try(RandomAccessFile raw=new RandomAccessFile(f,"rw")){raw.seek(100);raw.writeByte(raw.readByte()^0x55);}check(cache.read(false,a,count)==null);
            cache.write(false,a,new int[]{1,2},new int[]{3,4});check(cache.read(false,a,2)!=null);check(cache.read(false,a,count)==null);cache.write(false,b,new int[]{1,0},new int[]{2,3});check(cache.read(false,a,2)!=null);
            try(RandomAccessFile raw=new RandomAccessFile(f,"rw")){raw.setLength(12);}check(cache.read(false,a,2)==null);cache.clear();check(cache.size()==0);check(cache.read(true,b,2)==null);check(dir.list().length==0);
            System.out.println("PASS "+checks+" geometry cache checks (200,000 pages, layout equivalence, hash/count/CRC, replacement, cleanup)");
        }finally{for(File f:dir.listFiles())f.delete();dir.delete();}
    }
}
