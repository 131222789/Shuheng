package org.calibreport.probe;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Function;

/** Streaming UTF-8 export of a frozen selection, independent of Android. */
final class QuoteTextExport {
    static final class Request {
        final List<QuoteStore.Quote> quotes;
        final boolean source,groups,note,context;
        Request(List<QuoteStore.Quote> quotes,boolean source,boolean groups,boolean note,boolean context){
            if(quotes.isEmpty())throw new IllegalArgumentException("没有可导出的引文");
            this.quotes=Collections.unmodifiableList(new ArrayList<>(quotes));this.source=source;this.groups=groups;this.note=note;this.context=context;
        }
    }
    static void write(OutputStream out,Request request,Function<String,QuoteStore.SourceMetadata> resolve)throws IOException{
        Writer writer=new BufferedWriter(new OutputStreamWriter(out,StandardCharsets.UTF_8));
        Map<String,QuoteStore.SourceMetadata> sources=new HashMap<>();
        int n=0;for(QuoteStore.Quote original:request.quotes){
            QuoteStore.Quote q=original;if(request.source){if(!sources.containsKey(q.book))sources.put(q.book,resolve.apply(q.book));q=q.withSource(sources.get(q.book));}
            if(n++>0)writer.write("\n\n");
            writer.write(request.source?q.citation():q.text);
            if(request.groups)writer.write("\n引文集："+q.groupLabel());
            if(request.note&&!q.note.isEmpty())writer.write("\n备注："+q.note);
            if(request.context){if(!q.before.isEmpty())writer.write("\n前文："+q.before);if(!q.after.isEmpty())writer.write("\n后文："+q.after);}
        }writer.write("\n");writer.flush();
    }
}
