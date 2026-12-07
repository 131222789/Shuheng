package org.calibreport.probe;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.*;

/** Stream a single verified chapter, without the result limits of the interactive index. */
final class FullQuoteExtraction {
    interface SliceSink {void accept(SearchQuoteExtractor.Slice slice)throws IOException;}
    static long scan(SearchQuoteExtractor.Chapter chapter,Pattern pattern,String range,BooleanSupplier cancelled,SliceSink sink)throws IOException {
        String text=chapter.flat;Matcher matches=pattern.matcher(text);Set<Long> ranges=SearchQuoteExtractor.LABELS[0].equals(range)?null:new HashSet<>();long count=0;
        if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("导出已取消");
        while(matches.find()){
            if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("导出已取消");
            int start=matches.start(),end=matches.end();SearchQuoteExtractor.Slice a=chapter.extractRange(start,matches.group(),text.substring(Math.max(0,start-75),start),text.substring(end,Math.min(text.length(),end+75)),range);if(a==null)throw new IOException("某条引文范围不可用或超过长度限制，请选择较短范围");
            long identity=((long)a.start<<32)|(a.text.length()&0xffffffffL);if(ranges!=null&&!ranges.add(identity))continue;
            sink.accept(a);count++;
        }
        if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("导出已取消");
        return count;
    }
}
