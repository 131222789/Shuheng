package org.calibreport.probe;

import java.io.*;
import java.util.function.BooleanSupplier;

/** Creates a verified temporary export; caller owns the returned file and its lifetime. */
final class QuoteExportService {
    private QuoteExportService(){}
    static final class StagedQuoteExport {
        final File file;final QuoteExportFormats.Format format;final long count;
        StagedQuoteExport(File f,QuoteExportFormats.Format fmt,long n){file=f;format=fmt;count=n;}
    }
    interface QuoteExportSource {void produce(QuoteExportFormats.Sink sink,java.util.function.BooleanSupplier cancelled)throws Exception;}
    static StagedQuoteExport stage(File cache,QuoteExportSource source,QuoteExportFormats.Options options,BooleanSupplier cancelled,java.util.function.Function<String,QuoteStore.SourceMetadata> resolver)throws Exception{
        File temp=null;
        try{
            temp=File.createTempFile("quote-export-",".tmp",cache);
            long count;
            try(OutputStream out=new BufferedOutputStream(new FileOutputStream(temp))){
                count=QuoteExportFormats.write(out,options,sink->source.produce(sink,cancelled),resolver);
            }
            if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("搜索已取消");
            if(count==0)throw new IOException("没有匹配的引文");
            StagedQuoteExport ready=new StagedQuoteExport(temp,options.format,count);
            temp=null;return ready;
        }finally{if(temp!=null)temp.delete();}
    }
}
