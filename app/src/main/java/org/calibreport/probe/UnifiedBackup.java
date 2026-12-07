package org.calibreport.probe;

import java.io.*;

/** Complete archive orchestration; book publication and research data share one transaction. */
final class UnifiedBackup {
    private UnifiedBackup(){}
    static void exportTo(BookLibrary library,ResearchStorage storage,String state,File cache,OutputStream out)throws IOException{
        File research=File.createTempFile("research-",".zip",cache);
        try{
            QuoteStore.Snapshot quotes;java.util.Map<String,String> saved;
            synchronized(QuoteStore.LOCK){
                quotes=new QuoteStore(storage).snapshot();saved=new QuoteTemplateLibrary(storage).snapshot();
            }
            try(OutputStream file=new FileOutputStream(research)){QuoteBackup.exportTo(quotes,saved,file);}
            try(InputStream in=new FileInputStream(research)){QuoteBackup.read(in,cache);}
            LibraryBackup.exportTo(library,state,research,out);
        }finally{research.delete();}
    }
    static final class Result {
        final int books,skipped,quotes,templates;
        Result(int[] bookCounts,QuoteArchiveService.Restore research){books=bookCounts[0];skipped=bookCounts[1];quotes=research.quotes;templates=research.templates;}
    }
    static Result merge(BookLibrary library,ResearchStorage storage,LibraryBackup.Staged staged,ResearchStorage.Work<Void> records)throws IOException{
        QuoteStore store=new QuoteStore(storage);QuoteTemplateLibrary templates=new QuoteTemplateLibrary(storage);
        QuoteArchiveService.Restore[] research=new QuoteArchiveService.Restore[1];
        int[] books=staged.merge(library,()->{research[0]=QuoteArchiveService.mergeData(store,templates,staged.research);records.run();return null;});
        return new Result(books,research[0]);
    }
}
