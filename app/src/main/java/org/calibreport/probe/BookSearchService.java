package org.calibreport.probe;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Shared index lifecycle and query boundary for normal and live search. */
final class BookSearchService {
    private final LibraryTextIndex index;
    private final BookDocumentLoader loader;
    private final PdfTextDocument.Loader pdfLoader;
    BookSearchService(LibraryTextIndex index,BookDocumentLoader loader){this(index,loader,null);}
    BookSearchService(LibraryTextIndex index,BookDocumentLoader loader,PdfTextDocument.Loader pdfLoader){this.index=index;this.loader=loader;this.pdfLoader=pdfLoader;}
    private void ensureIndex(BookLibrary.Entry entry,boolean force,BooleanSupplier cancelled)throws Exception{
        if(force||!index.file(entry.key).isFile()){
            if("PDF".equals(entry.format)){if(pdfLoader==null)throw new IOException("PDF 文字提取不可用");try(PdfTextDocument doc=pdfLoader.open(entry)){index.buildPdf(entry.key,doc,cancelled);}return;}
            try(EpubImporter.Result book=loader.open(entry)){
                if(!book.key.equals(entry.key))throw new IOException("文件内容已变化");
                index.build(book,cancelled);
            }
        }
    }
    private List<LibraryTextIndex.Hit> search(String key,String term,boolean exact,int limit,BooleanSupplier cancelled)throws IOException{
        try{return index.search(key,term,exact,limit,cancelled);}
        catch(InterruptedIOException ex){throw ex;}
        catch(IOException ex){index.remove(key);throw ex;}
    }
    List<LibraryTextIndex.Hit> query(BookLibrary.Entry entry,boolean force,String term,boolean exact,int limit,BooleanSupplier buildCancelled,BooleanSupplier cancelled)throws Exception{
        LibraryTextIndex.acquire(cancelled);
        try{LibraryTextIndex.check(cancelled);LibraryTextIndex.check(buildCancelled);ensureIndex(entry,force,buildCancelled);LibraryTextIndex.check(cancelled);return search(entry.key,term,exact,limit,cancelled);}
        finally{LibraryTextIndex.release();}
    }
    /** Full UI query; no arbitrary per-book or global result cutoff. */
    List<LibraryTextIndex.Hit> queryAll(BookLibrary.Entry entry,boolean force,String term,boolean exact,BooleanSupplier buildCancelled,BooleanSupplier cancelled)throws Exception{
        return query(entry,force,term,exact,Integer.MAX_VALUE,buildCancelled,cancelled);
    }
    interface CorpusRead<T>{T read(File file)throws Exception;}
    <T> T corpus(BookLibrary.Entry entry,BooleanSupplier cancelled,CorpusRead<T> read)throws Exception{
        LibraryTextIndex.acquire(cancelled);try{ensureIndex(entry,false,cancelled);LibraryTextIndex.check(cancelled);return read.read(index.file(entry.key));}finally{LibraryTextIndex.release();}
    }
    void prune(Set<String> keys)throws IOException{index.prune(keys);}
}
