package org.calibreport.probe;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Stage 14.2: source references, versioned ranges and independent texts. */
final class CorpusCatalog {
    static final String BACKUP_KEY="shuheng.corpus.catalog.v1";
    static final int MAX_ARCHIVE=8*1024*1024;
    static final class Corpus {
        final String id,name;
        Corpus(String id,String name)throws IOException{this.id=uuid(id);this.name=name(name);}
    }
    static final class Unit {
        final String corpus,book,title,author,language,format,kind,selector;
        static final int MAX_TEXT=262144;
        Unit(String corpus,String book,String title,String author,String language,String format)throws IOException{
            this(corpus,book,title,author,language,format,"book","");
        }
        Unit(String corpus,String book,String title,String author,String language,String format,String kind,String selector)throws IOException{
            this.corpus=uuid(corpus);if(book==null||!book.matches("[a-f0-9]{64}"))throw new IOException("无效语料来源");this.book=book;
            this.title=text(title,512);this.author=text(author,512);this.language=text(language,512);this.format=text(format,32);this.kind=kind;this.selector=selector;
            if("book".equals(kind)){if(!"".equals(selector))throw new IOException("整书选择器无效");}
            else if("text".equals(kind)){if(text(selector,MAX_TEXT).trim().isEmpty()||!TextAnchor.wellFormed(selector)||!book.equals(textKey(selector))||!"TEXT".equals(format))throw new IOException("独立文本无效");}
            else if(Arrays.asList("chapter","range","page").contains(kind)){CorpusRange r=CorpusRange.decode(selector);if(!r.encode().equals(selector)||("page".equals(kind)&&!"PDF".equals(format)))throw new IOException("语料范围无效");}
            else throw new IOException("未知语料类型");
        }
    }
    static String textKey(String text)throws IOException{try{byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));StringBuilder b=new StringBuilder();for(byte x:digest)b.append(String.format(Locale.ROOT,"%02x",x&255));return b.toString();}catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}}
    static Unit independent(String corpus,String title,String content)throws IOException{return new Unit(corpus,textKey(content),name(title),"","","TEXT","text",content);}
    static String identity(Unit u){return u.corpus+":"+u.book+":"+u.kind+":"+u.selector;}
    final List<Corpus> corpora=new ArrayList<>(); final List<Unit> units=new ArrayList<>();
    static String uuid(String id)throws IOException{if(id==null||!id.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}"))throw new IOException("无效语料库标识");return id;}
    static String name(String name)throws IOException{String n=text(name==null?null:name.trim(),100);if(n.isEmpty()||n.chars().anyMatch(c->c<32||c==127))throw new IOException("语料库名称不能为空或包含控制字符");return n;}
    private static String text(String s,int max)throws IOException{if(s==null||s.length()>max||s.indexOf('\0')>=0)throw new IOException("语料元数据无效");return s;}
    private static String enc(String s){return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));}
    private static String dec(String s)throws IOException{try{byte[] b=Base64.getDecoder().decode(s);String v=new String(b,StandardCharsets.UTF_8);if(!Arrays.equals(b,v.getBytes(StandardCharsets.UTF_8)))throw new IOException("语料备份字符无效");return v;}catch(IllegalArgumentException e){throw new IOException("语料备份编码无效",e);}}
    String encode()throws IOException{
        StringBuilder s=new StringBuilder("shuheng-corpus-2\n");
        for(Corpus c:corpora)s.append("C\t").append(c.id).append('\t').append(enc(c.name)).append('\n');
        for(Unit u:units){s.append("U\t").append(u.corpus).append('\t').append(u.book);for(String v:new String[]{u.title,u.author,u.language,u.format,u.kind,u.selector})s.append('\t').append(enc(v));s.append('\n');if(s.length()>MAX_ARCHIVE)throw new IOException("语料库备份过大");}
        if(s.length()>MAX_ARCHIVE)throw new IOException("语料库备份过大");return s.toString();
    }
    static CorpusCatalog decode(String raw)throws IOException{
        CorpusCatalog out=new CorpusCatalog();if(raw==null||raw.isEmpty())return out;
        if(raw.length()>MAX_ARCHIVE||!(raw.startsWith("shuheng-corpus-1\n")||raw.startsWith("shuheng-corpus-2\n"))||!raw.endsWith("\n"))throw new IOException("语料库备份无效");
        Set<String> ids=new HashSet<>(),members=new HashSet<>();try(java.io.BufferedReader r=new java.io.BufferedReader(new java.io.StringReader(raw))){boolean legacy="shuheng-corpus-1".equals(r.readLine());String line;while((line=r.readLine())!=null){String[] p=line.split("\t",-1);if(p.length==3&&p[0].equals("C")){Corpus c=new Corpus(p[1],dec(p[2]));if(!ids.add(c.id))throw new IOException("重复语料库标识");out.corpora.add(c);}else if(p.length==(legacy?7:9)&&p[0].equals("U")){Unit u=new Unit(p[1],p[2],dec(p[3]),dec(p[4]),dec(p[5]),dec(p[6]),legacy?"book":dec(p[7]),legacy?"":dec(p[8]));if(!ids.contains(u.corpus)||!members.add(identity(u)))throw new IOException("无效或重复语料成员");out.units.add(u);}else throw new IOException("语料备份条目无效");}}
        return out;
    }
}
