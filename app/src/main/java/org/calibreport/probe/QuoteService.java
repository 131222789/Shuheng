package org.calibreport.probe;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import static org.calibreport.probe.CrossSearchScope.*;

/** Quote use cases independent of Android UI, with an injected original-book reader. */
final class QuoteService {
    private final QuoteStore.Backend storage;
    private final BookLibrary library;
    private final BookDocumentLoader loader;
    @FunctionalInterface interface FixedTextLoader {String read(BookLibrary.Entry entry,int page)throws Exception;}
    private final FixedTextLoader fixedText;
    private final PdfTextDocument.Loader pdfLoader;
    QuoteService(QuoteStore.Backend storage,BookLibrary library,BookDocumentLoader loader){this(storage,library,loader,null,null);}
    QuoteService(QuoteStore.Backend storage,BookLibrary library,BookDocumentLoader loader,FixedTextLoader fixedText){this(storage,library,loader,fixedText,null);}
    QuoteService(QuoteStore.Backend storage,BookLibrary library,BookDocumentLoader loader,FixedTextLoader fixedText,PdfTextDocument.Loader pdfLoader){this.storage=storage;this.library=library;this.loader=loader;this.fixedText=fixedText;this.pdfLoader=pdfLoader;}
    static final class FullQuoteSearch {
        final List<String> keys;final String term;final boolean exact,includesPdf;
        FullQuoteSearch(List<BookLibrary.Entry> books,String term,boolean exact){LinkedHashSet<String> set=new LinkedHashSet<>();boolean pdf=false;for(BookLibrary.Entry e:books)if(searchableFormat(e.format)){set.add(e.key);pdf|="PDF".equals(e.format);}includesPdf=pdf;keys=Collections.unmodifiableList(new ArrayList<>(set));this.term=term;this.exact=exact;}
    }
    QuoteStore quoteStore()throws IOException{return new QuoteStore(storage);}
    // Use current bibliographic metadata for all presentation and future export paths.
    // Keep the captured metadata intact as a fallback when the source book is missing.
    QuoteStore.Snapshot quoteSnapshot()throws IOException{
        return quoteStore().snapshotWithSources(this::resolveQuoteSource);
    }
    // Capture explicit result selections; background queries may continue, but cannot change this snapshot.
    private static SearchQuoteExtractor.Node quoteTreeNode(JSONObject n,int depth,int[] count)throws Exception{
        if(depth>102||++count[0]>100000)throw new IOException("章节结构超过安全上限");
        List<SearchQuoteExtractor.Node> children=new ArrayList<>();JSONArray a=n.optJSONArray("c");if(a!=null)for(int i=0;i<a.length();i++)children.add(quoteTreeNode(a.getJSONObject(i),depth+1,count));
        Object x=n.opt("x"),l=n.opt("l");return new SearchQuoteExtractor.Node(n.optString("n"),x instanceof String?(String)x:"",l instanceof String?(String)l:"",children);
    }
    private SearchQuoteExtractor.Chapter quoteChapter(EpubImporter.Result book,String path)throws Exception{return quoteChapter(book,path,true);}
    private SearchQuoteExtractor.Chapter quoteChapter(EpubImporter.Result book,String path,boolean verifyIndex)throws Exception{
        EpubImporter.Resource resource=book.routes.get("/book/"+path);if(resource==null||resource.size>BookLimits.REFLOW_CHAPTER)throw new IOException("章节缺失或超出阅读器限制");
        byte[] bytes=resource.read();if(bytes.length>BookLimits.REFLOW_CHAPTER)throw new IOException("章节超出阅读器限制");JSONObject data=new JSONObject(new String(bytes,StandardCharsets.UTF_8));if(data.optInt("version")!=1||data.has("tag_map")&&!data.isNull("tag_map"))throw new IOException("章节结构不支持");
        SearchQuoteExtractor.Node root=quoteTreeNode(data.getJSONObject("tree"),0,new int[]{0});if(!"html".equals(root.tag))throw new IOException("章节结构不支持");
        for(SearchQuoteExtractor.Node node:root.children)if("body".equals(node.tag)){SearchQuoteExtractor.Chapter chapter=new SearchQuoteExtractor.Chapter(node);if(verifyIndex&&!chapter.flat.equals(LibraryTextIndex.flatten(data)))throw new IOException("章节索引投影与阅读器不一致");return chapter;}throw new IOException("缺少正文");
    }
    static final class PreparedSearchQuotes {
        final List<QuoteStore.Quote> quotes=new ArrayList<>();final List<String> errors=new ArrayList<>();final Map<String,QuoteStore.Quote> ranges=new LinkedHashMap<>();int failed,duplicates;
        void fail(CrossRow row,Exception e){failed++;if(errors.size()<4)errors.add(row.book.title+"："+String.valueOf(e.getMessage()));}
    }
    PreparedSearchQuotes prepareSearchQuotes(List<CrossRow> rows,String range,java.util.function.BooleanSupplier cancelled)throws Exception{
        PreparedSearchQuotes prepared=new PreparedSearchQuotes();Set<List<String>> seen=new HashSet<>();long now=System.currentTimeMillis();
        for(CrossGroup group:buildCrossGroups(rows)){
            LibraryTextIndex.check(cancelled);
            try{BookLibrary.Entry entry=library.get(group.book.key);
                if("PDF".equals(entry.format)){
                    try(PdfTextDocument doc=openPdf(entry)){int previous=-1;PdfQuoteRanges.Page page=null;for(CrossRow row:group.hits){LibraryTextIndex.check(cancelled);try{int p=PdfTextSelection.page(row.hit.path);if(p!=row.hit.section||p>=doc.count())throw new IOException("PDF 索引页码不一致");if(p!=previous){page=new PdfQuoteRanges.Page(doc.pageText(p));previous=p;}Map<String,SearchQuoteExtractor.Slice> slices=page.extract(row.hit.offset,row.hit.text,row.hit.before,row.hit.after,range);if(range!=null&&!slices.containsKey(range))throw new IOException("PDF 所选范围不可用");String id=UUID.randomUUID().toString();for(Map.Entry<String,SearchQuoteExtractor.Slice> item:slices.entrySet()){if(range!=null&&!range.equals(item.getKey()))continue;SearchQuoteExtractor.Slice a=item.getValue();QuoteStore.Quote q=pdfQuote(id,entry,p,a,now);if(range==null)prepared.ranges.put(item.getKey(),q);else if(seen.add(SearchQuoteExtractor.identity(entry.key,row.hit.path,a)))prepared.quotes.add(q);else prepared.duplicates++;}}catch(Exception ex){prepared.fail(row,ex);}}}continue;
                }
                try(EpubImporter.Result book=loader.open(entry)){
                    if(!entry.key.equals(book.key))throw new IOException("文件内容已变化，请重新检索");
                    JSONArray spine=new JSONArray(new String(book.routes.get("/manifest").read(),StandardCharsets.UTF_8)).getJSONObject(0).getJSONArray("spine");
                    String path=null;SearchQuoteExtractor.Chapter chapter=null;
                    for(CrossRow row:group.hits){LibraryTextIndex.check(cancelled);
                        try{if(row.hit.section<0||row.hit.section>=spine.length()||!row.hit.path.equals(spine.getString(row.hit.section)))throw new IOException("索引章节不一致，请重建索引");if(chapter==null||!row.hit.path.equals(path)){chapter=null;path=row.hit.path;chapter=quoteChapter(book,path);}
                            Map<String,SearchQuoteExtractor.Slice> slices=chapter.extract(row.hit.offset,row.hit.text,row.hit.before,row.hit.after);
                            if(range!=null&&!slices.containsKey(range))throw new IOException("所选范围不可用或超过引文长度限制");
                            String id=UUID.randomUUID().toString();for(Map.Entry<String,SearchQuoteExtractor.Slice> item:slices.entrySet()){
                                if(range!=null&&!range.equals(item.getKey()))continue;SearchQuoteExtractor.Slice a=item.getValue();
                                QuoteStore.Quote q=new QuoteStore.Quote(id,entry.key,entry.title,entry.author,entry.publisher,entry.date,entry.language,entry.format,path,row.hit.chapter,a.start,a.text,a.before,a.after,QuoteStore.DEFAULT_COLLECTION,"",now);
                                if(range==null)prepared.ranges.put(item.getKey(),q);else if(seen.add(SearchQuoteExtractor.identity(entry.key,path,a)))prepared.quotes.add(q);else prepared.duplicates++;
                            }
                        }catch(Exception ex){prepared.fail(row,ex);}
                    }
                }
            }catch(InterruptedIOException ex){throw ex;}catch(Exception ex){for(CrossRow row:group.hits)prepared.fail(row,ex);}
        }LibraryTextIndex.check(cancelled);return prepared;
    }
    private PdfTextDocument openPdf(BookLibrary.Entry e)throws Exception{if(pdfLoader==null)throw new IOException("PDF 文字提取不可用");PdfTextDocument doc=pdfLoader.open(e);if(!e.key.equals(doc.bookKey())){doc.close();throw new IOException("PDF 文件内容已变化");}return doc;}
    private static QuoteStore.Quote pdfQuote(String id,BookLibrary.Entry e,int p,SearchQuoteExtractor.Slice a,long now)throws IOException{return new QuoteStore.Quote(id,e.key,e.title,e.author,e.publisher,e.date,e.language,e.format,PdfTextSelection.chapter(p),"第 "+(p+1)+" 页",a.start,a.text,a.before,a.after,QuoteStore.DEFAULT_COLLECTION,"",now);}
    void streamFullSearchQuotes(FullQuoteSearch request,String range,QuoteExportFormats.Sink sink,java.util.function.BooleanSupplier cancelled)throws Exception{
        java.util.regex.Pattern pattern=java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(request.term),request.exact?0:java.util.regex.Pattern.CASE_INSENSITIVE|java.util.regex.Pattern.UNICODE_CASE);
        for(String key:request.keys){LibraryTextIndex.check(cancelled);BookLibrary.Entry entry=library.get(key);
            if("PDF".equals(entry.format)){try(PdfTextDocument doc=openPdf(entry)){for(int p=0;p<doc.count();p++){LibraryTextIndex.check(cancelled);String raw=doc.pageText(p);PdfQuoteRanges.Page page=new PdfQuoteRanges.Page(raw);java.util.regex.Matcher matches=pattern.matcher(raw);Set<Long> seen=new HashSet<>();while(matches.find()){LibraryTextIndex.check(cancelled);int a=matches.start(),b=matches.end();SearchQuoteExtractor.Slice slice=page.extract(a,matches.group(),raw.substring(Math.max(0,a-75),a),raw.substring(b,Math.min(raw.length(),b+75)),range).get(range);if(slice==null)throw new IOException("PDF 第 "+(p+1)+" 页引文范围不可用");long identity=((long)slice.start<<32)|(slice.text.length()&0xffffffffL);if(seen.add(identity))sink.accept(pdfQuote(UUID.randomUUID().toString(),entry,p,slice,System.currentTimeMillis()));}}}continue;}
            try(EpubImporter.Result book=loader.open(entry)){
                if(!key.equals(book.key))throw new IOException("文件内容已变化，请重新检索");
                JSONObject manifest=new JSONArray(new String(book.routes.get("/manifest").read(),StandardCharsets.UTF_8)).getJSONObject(0);JSONArray spine=manifest.getJSONArray("spine");Map<String,String> titles=LibraryTextIndex.chapterTitles(manifest);
                for(int section=0;section<spine.length();section++){LibraryTextIndex.check(cancelled);String path=spine.getString(section);SearchQuoteExtractor.Chapter chapter=quoteChapter(book,path);String title=titles.getOrDefault(path,"第 "+(section+1)+" 节");
                    try{FullQuoteExtraction.scan(chapter,pattern,range,cancelled,a->sink.accept(new QuoteStore.Quote(UUID.randomUUID().toString(),key,entry.title,entry.author,entry.publisher,entry.date,entry.language,entry.format,path,title,a.start,a.text,a.before,a.after,QuoteStore.DEFAULT_COLLECTION,"",System.currentTimeMillis())));}catch(InterruptedIOException ex){throw ex;}catch(IOException ex){throw new IOException(title+"："+ex.getMessage(),ex);}
                }
            }catch(InterruptedIOException ex){throw ex;}catch(Exception ex){throw new IOException(entry.title+"："+String.valueOf(ex.getMessage()),ex);}
        }
    }
    QuoteStore.SourceMetadata resolveQuoteSource(String key){try{BookLibrary.Entry e=library.get(key);return new QuoteStore.SourceMetadata(e.title,e.author,e.publisher,e.date,e.language,e.format);}catch(IOException ex){return null;}}
    QuoteReadingContext readContext(QuoteStore.Quote q)throws Exception{
        BookLibrary.Entry entry=library.get(q.book);
        if("PDF".equals(entry.format)){if(fixedText==null)throw new IOException("PDF 文字提取不可用");if(!PdfTextSelection.verifiedChapter(q.chapter))throw new IOException("原页文字未能唯一核验，仅保留页码及所选文字");return QuoteReadingContext.recover(q,fixedText.read(entry,PdfTextSelection.page(q.chapter)),1000);}
        try(EpubImporter.Result book=loader.open(entry)){
            if(!q.book.equals(book.key))throw new IOException("原书内容已变化");
            return QuoteReadingContext.recover(q,quoteChapter(book,q.chapter,false).raw,1000);
        }
    }
}
