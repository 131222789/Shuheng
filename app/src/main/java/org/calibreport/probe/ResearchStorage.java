package org.calibreport.probe;
import java.io.IOException;
/** One transaction boundary for research records and session snapshots. */
interface ResearchStorage extends QuoteStore.Backend, QuoteTemplateLibrary.Backend, SessionPersistence.Storage, ReadingRecordStorage {
    interface Work<T>{T run()throws IOException;}
    default String readCorpusArchive()throws IOException{return "";}
    default void mergeCorpusArchive(String raw)throws IOException{if(raw!=null&&!raw.isEmpty())throw new IOException("语料库恢复不可用");}
    <T> T transaction(Work<T> work)throws IOException;
}
