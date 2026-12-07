package org.calibreport.probe;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Function;
import java.util.zip.*;

/** Streaming, Android-independent exporters. A producer can supply an entire search without retaining its hits. */
final class QuoteExportFormats {
    enum Format {
        TXT("TXT（UTF-8）","txt","text/plain"), DOCX("Word（DOCX）","docx","application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        MARKDOWN("Markdown","md","text/markdown"), CSV("CSV（UTF-8）","csv","text/csv");
        final String label,ext,mime;Format(String label,String ext,String mime){this.label=label;this.ext=ext;this.mime=mime;}
    }
    static final class Options {
        final Format format;final boolean source,groups,note,context;final QuoteTemplate template;
        Options(Format f,boolean s,boolean g,boolean n,boolean c){this(f,s,g,n,c,null);}
        Options(Format f,boolean s,boolean g,boolean n,boolean c,QuoteTemplate t){format=Objects.requireNonNull(f);source=s;groups=g;note=n;context=c;template=t;if(f==Format.CSV&&t!=null)throw new IllegalArgumentException("CSV 使用固定字段结构");}
    }
    interface Sink {void accept(QuoteStore.Quote q)throws IOException;}
    interface Producer {void produce(Sink sink)throws Exception;}
    static long write(OutputStream out,Options o,Producer producer,Function<String,QuoteStore.SourceMetadata> resolve)throws Exception {
        try(ZipOutputStream zip=o.format==Format.DOCX?new ZipOutputStream(new FilterOutputStream(out){@Override public void close()throws IOException{flush();}}):null){
        if(zip!=null){
            entry(zip,"[Content_Types].xml","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>");
            entry(zip,"_rels/.rels","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>");
            zip.putNextEntry(new ZipEntry("word/document.xml"));
        }
        Writer w=new BufferedWriter(new OutputStreamWriter(zip==null?out:zip,StandardCharsets.UTF_8));
        if(zip!=null)w.write("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
        if(o.format==Format.CSV){w.write('\ufeff');List<String> h=new ArrayList<>(Collections.singletonList("引文正文"));if(o.source)Collections.addAll(h,"书名","作者","出版社","出版日期","文种","格式","章节","章节路径","正文偏移","书籍标识");if(o.groups)h.add("引文集");if(o.note)h.add("备注");if(o.context)Collections.addAll(h,"前文","后文");csv(w,h);}
        Map<String,QuoteStore.SourceMetadata> sources=new HashMap<>();long[] n={0};
        producer.produce(original->{QuoteStore.Quote q=original;if(o.source||o.template!=null){if(!sources.containsKey(q.book))sources.put(q.book,resolve.apply(q.book));q=q.withSource(sources.get(q.book));}
            if(o.format==Format.CSV){List<String> row=new ArrayList<>(Collections.singletonList(q.text));if(o.source)Collections.addAll(row,q.title,q.author,q.publisher,q.date,q.language,q.format,q.chapterTitle,q.chapter,Integer.toString(q.start),q.book);if(o.groups)row.add(q.groupLabel());if(o.note)row.add(q.note);if(o.context)Collections.addAll(row,q.before,q.after);csv(w,row);}
            else if(o.template!=null){
                String rendered=renderTemplate(o.template,q,n[0]+1,o.format);
                if(n[0]>0){if(zip!=null)paragraph(w,"");else w.write("\n\n");}
                if(zip!=null){for(String part:rendered.split("\\r\\n|\\r|\\n",-1))paragraph(w,part);}else w.write(rendered);
            }else {List<String> lines=new ArrayList<>();lines.add(o.source?q.citation():q.text);if(o.groups)lines.add("引文集："+q.groupLabel());if(o.note&&!q.note.isEmpty())lines.add("备注："+q.note);if(o.context){if(!q.before.isEmpty())lines.add("前文："+q.before);if(!q.after.isEmpty())lines.add("后文："+q.after);}
                if(n[0]>0){if(zip!=null)paragraph(w,"");else w.write("\n\n");}
                if(zip!=null){for(String line:lines)for(String part:line.split("\\r\\n|\\r|\\n",-1))paragraph(w,part);}
                else if(o.format==Format.MARKDOWN){for(int i=0;i<lines.size();i++){if(i>0)w.write("\n\n");w.write(markdown(lines.get(i)));}}
                else w.write(String.join("\n",lines));
            }n[0]++;
        });
        if(zip!=null){w.write("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>");w.flush();zip.closeEntry();zip.finish();zip.flush();}
        else{if(o.format!=Format.CSV&&n[0]>0)w.write('\n');w.flush();}return n[0];
        }
    }
    static String renderTemplate(QuoteTemplate template,QuoteStore.Quote q,long index,Format format){return template.render(q,index,format==Format.MARKDOWN?QuoteExportFormats::markdown:java.util.function.UnaryOperator.identity());}
    private static void entry(ZipOutputStream z,String name,String content)throws IOException{z.putNextEntry(new ZipEntry(name));z.write(content.getBytes(StandardCharsets.UTF_8));z.closeEntry();}
    private static void csv(Writer w,List<String> values)throws IOException{for(int i=0;i<values.size();i++){if(i>0)w.write(',');w.write('"');w.write(values.get(i).replace("\"","\"\""));w.write('"');}w.write("\r\n");}
    private static String markdown(String s){StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c=='&')b.append("&amp;");else if(c=='<')b.append("&lt;");else if(c=='>')b.append("&gt;");else if(c=='\r'){if(i+1<s.length()&&s.charAt(i+1)=='\n')i++;b.append("  \n");}else if(c=='\n')b.append("  \n");else{if("\\`*_{}[]()#+-.!|~".indexOf(c)>=0)b.append('\\');b.append(c);}}return b.toString();}
    private static void paragraph(Writer w,String s)throws IOException{w.write("<w:p><w:r><w:t xml:space=\"preserve\">");for(int i=0;i<s.length();){int c=s.codePointAt(i);i+=Character.charCount(c);if(c=='&')w.write("&amp;");else if(c=='<')w.write("&lt;");else if(c=='>')w.write("&gt;");else if(c=='\t')w.write("</w:t><w:tab/><w:t xml:space=\"preserve\">");else if(c>=32&&c!=0xfffe&&c!=0xffff)w.write(Character.toChars(c));else throw new IOException("引文包含 DOCX 不支持的控制字符，请选择 TXT");}w.write("</w:t></w:r></w:p>");}
}
