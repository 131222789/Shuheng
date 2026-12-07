package org.calibreport.probe;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Private, bounded, content-addressed local font storage. Never use a supplied file name as a path. */
final class ImportedFonts {
    static final long PER_FILE=64L*1024*1024, TOTAL=256L*1024*1024;
    static final int MAX_FILES=32;
    final File dir;
    ImportedFonts(File dir){this.dir=dir;}
    synchronized List<File> files(){File[] fs=dir.listFiles(f->f.isFile()&&f.getName().matches("[0-9a-f]{64}\\.font"));List<File> list=fs==null?new ArrayList<>():new ArrayList<>(Arrays.asList(fs));list.sort(Comparator.comparing(File::getName));return list;}
    synchronized String add(InputStream in)throws IOException{
        if(in==null)throw new IOException("无法打开字体文件");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("无法建立字体目录");
        File temp=File.createTempFile("import-", ".tmp",dir);
        try{
            MessageDigest hash;try{hash=MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new IOException(e);}
            long count=0;byte[] buf=new byte[65536];
            try(OutputStream out=new FileOutputStream(temp)){int n;while((n=in.read(buf))!=-1){if(n==0)continue;count+=n;if(count>PER_FILE)throw new IOException("单个字体超过 64 MiB");hash.update(buf,0,n);out.write(buf,0,n);}}
            StringBuilder id=new StringBuilder();for(byte b:hash.digest())id.append(String.format(Locale.ROOT,"%02x",b&255));
            File dest=new File(dir,id+".font");if(dest.isFile())return "该字体已导入";
            List<File> existing=files();long bytes=0;for(File f:existing)bytes+=f.length();
            if(existing.size()>=MAX_FILES||bytes+count>TOTAL)throw new IOException("字体库达到容量上限（32 文件 / 256 MiB）");
            SystemFontCatalog catalog=SystemFontCatalog.read(Collections.singletonList(temp));
            if(catalog.families.isEmpty())throw new IOException("无法识别字体，请选择有效的 TTF、OTF、TTC 或 OTC 文件");
            try{Files.move(temp.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException e){Files.move(temp.toPath(),dest.toPath());}
            return "已导入："+String.join("、",catalog.families.keySet());
        }finally{temp.delete();}
    }
    synchronized boolean remove(String name){return name!=null&&name.matches("[0-9a-f]{64}\\.font")&&new File(dir,name).delete();}
}
