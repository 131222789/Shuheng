package org.calibreport.probe;

import java.io.*;

/** Quote backup orchestration. File selection and UI notifications belong to the caller. */
final class QuoteArchiveService {
    @FunctionalInterface interface Snapshot {QuoteStore.Snapshot read()throws Exception;}
    @FunctionalInterface interface Destination {OutputStream open()throws IOException;}
    private QuoteArchiveService(){}
    static void exportTo(File cache,Snapshot snapshot,QuoteTemplateLibrary templates,Destination dest)throws Exception{
        File tmp=File.createTempFile("quote-backup-",".zip",cache);
        try{
            QuoteStore.Snapshot quotes;java.util.Map<String,String> saved;
            synchronized(QuoteStore.LOCK){quotes=snapshot.read();saved=templates.snapshot();}
            try(OutputStream out=new FileOutputStream(tmp)){QuoteBackup.exportTo(quotes,saved,out);}
            try(InputStream in=new FileInputStream(tmp)){QuoteBackup.read(in,cache);}
            try(InputStream in=new FileInputStream(tmp);OutputStream out=dest.open()){
                if(out==null)throw new IOException("无法打开保存位置");
                byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
            }
        }finally{tmp.delete();}
    }
    static final class Restore {
        final int quotes,templates;
        Restore(int quotes,int templates){this.quotes=quotes;this.templates=templates;}
    }
    static Restore merge(File cache,QuoteStore store,QuoteTemplateLibrary templates,InputStream in)throws IOException{
        return mergeData(store,templates,QuoteBackup.read(in,cache));
    }
    static Restore mergeData(QuoteStore store,QuoteTemplateLibrary templates,QuoteBackup.Data data)throws IOException{
        if(!(store.backend() instanceof ResearchStorage)||store.backend()!=templates.backend())throw new IOException("引文和模板必须使用同一数据库");
        ResearchStorage storage=(ResearchStorage)store.backend();
        return storage.transaction(()->{store.validateMerge(data.quotes,data.groups);templates.validateMerge(data.templates);return new Restore(store.mergeBackup(data.quotes,data.groups),templates.merge(data.templates));});
    }
}
