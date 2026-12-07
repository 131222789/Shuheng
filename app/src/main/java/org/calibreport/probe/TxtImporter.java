package org.calibreport.probe;

import org.json.*;
import java.io.*;
import java.nio.charset.*;
import java.security.MessageDigest;
import java.util.*;

/** Streamed text adapter. Preserve the v1 raw-byte hash and exact section/paragraph boundaries. */
final class TxtImporter {
    static final int MAX=128*1024*1024, SECTION=48000, MAX_LINES=2000000;
    static final long MAX_RENDER=BookLimits.GIB;
    private static final String STYLE="white-space: pre-wrap; overflow-wrap: anywhere; margin: 0; text-indent: 0;";
    private static final byte[] HASH_PREFIX="shuheng:txt:v1\0".getBytes(StandardCharsets.UTF_8);

    private static Reader reader(File raw,Charset cs,int skip)throws IOException {
        InputStream in=new BufferedInputStream(new FileInputStream(raw),65536);
        try {
            for(int i=0;i<skip;i++)if(in.read()==-1)throw new EOFException("TXT BOM 不完整");
            return new BufferedReader(new InputStreamReader(in,cs.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)),16384);
        } catch(IOException|RuntimeException e){in.close();throw e;}
    }
    private static final class Encoding {
        final Charset cs;final int skip;
        Encoding(Charset c,int s){cs=c;skip=s;}
    }
    private static Encoding encoding(File raw)throws IOException {
        try(InputStream in=new FileInputStream(raw)){
            int a=in.read(),b=in.read(),c=in.read();
            if(a==239&&b==187&&c==191)return new Encoding(StandardCharsets.UTF_8,3);
            if(a==255&&b==254)return new Encoding(StandardCharsets.UTF_16LE,2);
            if(a==254&&b==255)return new Encoding(StandardCharsets.UTF_16BE,2);
        }
        // Full UTF-8 validation, not a prefix guess; preserve the existing GB18030 fallback.
        try(Reader r=reader(raw,StandardCharsets.UTF_8,0)){
            char[] buf=new char[16384];while(r.read(buf)!=-1)interrupted();
            return new Encoding(StandardCharsets.UTF_8,0);
        } catch(CharacterCodingException invalidUtf8){return new Encoding(Charset.forName("GB18030"),0);}
    }
    private static void interrupted()throws InterruptedIOException {
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("TXT 读取已中止");
    }
    private static byte[] bytes(Object value){return value.toString().getBytes(StandardCharsets.UTF_8);}
    private static String title(String name){
        String t=name==null?"":name.trim();if(t.toLowerCase(Locale.ROOT).endsWith(".txt"))t=t.substring(0,t.length()-4);if(t.isEmpty())t="未命名文本";return t.length()>512?t.substring(0,512):t;
    }
    /** For desktop callers; production uses the application cache directory. */
    static EpubImporter.Result parse(InputStream in,String name)throws Exception {
        return parseCached(in,name,new File(System.getProperty("java.io.tmpdir")));
    }
    static EpubImporter.Result parseCached(InputStream in,String name,File parent)throws Exception {
        File dir=EpubImporter.createCache(parent);boolean ok=false;
        try {
            File raw=new File(dir,"source.txt");MessageDigest digest=MessageDigest.getInstance("SHA-256");digest.update(HASH_PREFIX);
            long size=0;byte[] buf=new byte[65536];
            try(OutputStream out=new BufferedOutputStream(new FileOutputStream(raw),65536)){
                int n;while((n=in.read(buf))!=-1){interrupted();if(n==0){int b=in.read();if(b<0)break;buf[0]=(byte)b;n=1;}size+=n;if(size>MAX)throw new IOException("TXT 超过本版 128 MiB 上限");digest.update(buf,0,n);out.write(buf,0,n);}
            }
            StringBuilder h=new StringBuilder(64);for(byte b:digest.digest())h.append(String.format(Locale.ROOT,"%02x",b&255));
            String key=h.toString(),title=title(name);Encoding enc=encoding(raw);Sections sections=new Sections(dir,title);
            try(Reader r=reader(raw,enc.cs,enc.skip)){
                char[] chars=new char[16384];int n;boolean afterCR=false,nonblank=false;int lines=0;
                while((n=r.read(chars))!=-1){interrupted();for(int i=0;i<n;i++){
                    char c=chars[i];if((c<32&&c!='\r'&&c!='\n'&&c!='\t')||c==127)throw new IOException("文件包含非文本控制字符，或编码不受支持");
                    if(c=='\n'&&afterCR){afterCR=false;continue;}
                    afterCR=c=='\r';if(afterCR)c='\n';
                    if(c=='\n'&&++lines>MAX_LINES)throw new IOException("TXT 换行数超过本版 2000000 上限");
                    if(c>32)nonblank=true;
                    sections.append(c);
                }}
                if(!nonblank)throw new IOException("TXT 没有正文");
                sections.finish();
            }
            if(!raw.delete())throw new IOException("无法清理 TXT 临时源文件");
            EpubImporter.Result result=sections.result(key,size);ok=true;return result;
        } finally {if(!ok)EpubImporter.deleteCache(dir);}
    }
    private static final class Sections {
        final File dir;final String title;
        final Map<String,EpubImporter.Resource> routes=new LinkedHashMap<>();
        final JSONObject files=new JSONObject(),tocMap=new JSONObject();final JSONArray spine=new JSONArray(),toc=new JSONArray();
        final StringBuilder pending=new StringBuilder(SECTION+1);
        int index=0;long total=0,rendered=0;
        Sections(File dir,String title){this.dir=dir;this.title=title;}
        void append(char c)throws Exception {
            pending.append(c);if(pending.length()>SECTION){
                // One character of lookahead distinguishes EOF from the old non-final-section rule.
                int end=SECTION,nl=pending.lastIndexOf("\n",end-1);
                if(nl>SECTION/2)end=nl+1;else if(Character.isHighSurrogate(pending.charAt(end-1)))end--;
                emit(end);
            }
        }
        void finish()throws Exception {if(pending.length()>0)emit(pending.length());}
        void emit(int end)throws Exception {
            interrupted();String chunk=pending.substring(0,end);pending.delete(0,end);total+=chunk.length();
            String path="Text/part-"+(index+1)+".xhtml";File body=new File(dir,"part-"+(index+1)+".json");
            // Write each paragraph directly: no section-wide JSON object graph, even for dense short lines.
            try(Writer out=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(body),StandardCharsets.UTF_8),32768)){
                out.write("{\"version\":1,\"tree\":{\"n\":\"html\",\"c\":[{\"n\":\"head\",\"c\":[{\"n\":\"title\",\"x\":");out.write(JSONObject.quote(title));out.write("}]},{\"n\":\"body\",\"c\":[");
                int start=0;boolean first=true;while(start<chunk.length()){
                    int nl=chunk.indexOf('\n',start);if(nl<0)nl=chunk.length();if(!first)out.write(',');first=false;
                    out.write("{\"n\":\"p\",\"a\":[[\"style\",\"");out.write(STYLE);out.write("\"]],\"x\":");out.write(JSONObject.quote(nl==start?"\u00a0":chunk.substring(start,nl)));out.write('}');start=nl+1;
                }
                out.write("]}]},\"ns_map\":");out.write(new JSONArray(EpubImporter.NS).toString());out.write('}');
            }
            long size=body.length();rendered+=size;if(rendered>MAX_RENDER)throw new IOException("TXT 阅读缓存超过 1 GiB 上限");
            routes.put("/book/"+path,new EpubImporter.Resource("application/xhtml+xml",body,size));spine.put(path);
            files.put(path,new JSONObject().put("is_virtualized",false).put("mimetype","application/xhtml+xml").put("is_html",true).put("length",Math.max(1,chunk.length())).put("has_maths",false).put("anchor_map",new JSONArray()).put("size",size));
            toc.put(new JSONObject().put("title","第 "+(index+1)+" 节").put("dest",path).put("frag",JSONObject.NULL).put("children",new JSONArray()).put("id",index));tocMap.put(path,new JSONArray().put(new JSONObject().put("id",index).put("frag",JSONObject.NULL)));index++;
        }
        EpubImporter.Result result(String key,long size)throws Exception {
            JSONObject tree=new JSONObject().put("title",JSONObject.NULL).put("dest",JSONObject.NULL).put("frag",JSONObject.NULL).put("children",toc).put("id",index);
            JSONObject m=new JSONObject().put("version",1).put("toc",tree).put("book_format","TXT").put("spine",spine).put("link_uid","shuhenglink").put("book_hash",new JSONObject().put("size",size).put("mtime",0).put("hash",key)).put("is_comic",false).put("raster_cover_name",JSONObject.NULL).put("title_page_name",JSONObject.NULL).put("has_maths",false).put("total_length",total).put("spine_length",total).put("toc_anchor_map",tocMap).put("landmarks",new JSONArray()).put("link_to_map",new JSONObject()).put("page_progression_direction",JSONObject.NULL).put("page_list",new JSONArray()).put("page_list_anchor_map",new JSONObject()).put("has_smil",false).put("files",files);
            JSONObject meta=new JSONObject().put("title",title).put("authors",new JSONArray().put("未知作者")).put("languages",new JSONArray().put("und")).put("uuid",key).put("last_modified","2026-01-01T00:00:00+00:00");
            routes.put("/manifest",new EpubImporter.Resource("application/json",bytes(new JSONArray().put(m).put(meta))));routes.put("/book-info.js",new EpubImporter.Resource("text/javascript",bytes("window.portBook="+new JSONObject().put("key",key).put("title",title)+";")));
            return new EpubImporter.Result(routes,title,key,dir);
        }
    }
}
