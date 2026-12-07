package org.calibreport.probe;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;

/** Android document I/O boundary; owns no UI or session state. */
final class BookAccess {
    private final Context context;
    private final Consumer<String> log;
    BookAccess(Context context, Consumer<String> log){this.context=context;this.log=log;}
    EpubImporter.Result open(BookLibrary.Entry entry)throws Exception{
        return entry.uri.isEmpty()?parse(entry.epub,entry.title,entry.format):parseUri(Uri.parse(entry.uri),entry.title,entry.format);
    }
    String displayName(Uri uri){try(android.database.Cursor c=context.getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()&&!c.isNull(0))return c.getString(0);}catch(Exception ignored){}return "";}
    String fileFormat(Uri uri,String name)throws IOException{String extra=ExtraFormats.detect(name,null);if(extra!=null)return extra;String n=name.toLowerCase(Locale.ROOT);if(n.endsWith(".docx"))return "DOCX";if(n.endsWith(".mobi"))return "MOBI";if(n.endsWith(".pdf"))return "PDF";if(n.endsWith(".fb2"))return "FB2";if(n.endsWith(".txt"))return "TXT";if(n.endsWith(".epub"))return "EPUB";String mime=context.getContentResolver().getType(uri);extra=ExtraFormats.detect(name,mime);if(extra!=null)return extra;if("application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(mime))return "DOCX";if("application/x-mobipocket-ebook".equals(mime))return "MOBI";if("application/pdf".equals(mime))return "PDF";if("application/epub+zip".equals(mime))return "EPUB";if("application/x-fictionbook+xml".equals(mime)||"application/x-fictionbook".equals(mime))return "FB2";if("text/plain".equals(mime))return "TXT";throw new IOException("请选择受支持的电子书文件");}
    EpubImporter.Result parseStream(InputStream in,String name,String format)throws Exception{if(in==null)throw new IOException("无法读取原始文件");if("DJVU".equals(format))return DjvuSession.inspect(in,name,context.getCacheDir());if("PDF".equals(format)){File tmp=File.createTempFile("pdf-inspect-",".pdf",context.getCacheDir());try{BookLibrary.copy(in,tmp,"PDF");return PdfImporter.parse(tmp,name);}finally{tmp.delete();}}try{return ExtraFormats.supports(format)?ExtraFormats.parse(in,name,format,context.getCacheDir()):"DOCX".equals(format)?DocxImporter.parseCached(in,name,context.getCacheDir()):"MOBI".equals(format)?MobiImporter.parseCached(in,name,context.getCacheDir()):"FB2".equals(format)?Fb2Importer.parseCached(in,name,context.getCacheDir()):"TXT".equals(format)?TxtImporter.parseCached(in,name,context.getCacheDir()):EpubImporter.parseCached(in,context.getCacheDir());}catch(OutOfMemoryError oom){throw new IOException("文件解析所需内存超过当前手机可用容量，请尝试较小的文件",oom);}}
    EpubImporter.Result parsePreviewEpub(InputStream in)throws Exception{try{return EpubImporter.parsePreviewCached(in,context.getCacheDir());}catch(OutOfMemoryError oom){throw new IOException("EPUB 解析内存不足",oom);}}
    EpubImporter.Result parseNewImport(InputStream in,String name,String format)throws Exception{
        if(ReaderEnginePolicy.deferredRequested(format,false))return new ReaderDiskCache(context.getCacheDir()).importEpub(in,src->parsePreviewEpub(src),log::accept);
        return parseStream(in,name,format);
    }
    EpubImporter.Result parseUri(Uri uri,String name,String format)throws Exception{if("PDF".equals(format)){try(PdfSession s=PdfSession.open(context.getContentResolver(),uri,context.getCacheDir())){return PdfImporter.parse(s,name);}}try(InputStream in=context.getContentResolver().openInputStream(uri)){return parseStream(in,name,format);}}
    EpubImporter.Result parse(File file,String name,String format)throws Exception{if("PDF".equals(format))return PdfImporter.parse(file,name);try(InputStream in=new FileInputStream(file)){return parseStream(in,name,format);}}
}
