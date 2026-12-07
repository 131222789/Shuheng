package org.calibreport.probe;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/** Limited legacy Mobipocket adapter. Never executes original markup or external URLs. */
final class MobiImporter {
    static final int MAX_FILE=512*1024*1024, MAX_TEXT=128*1024*1024;
    static final int LEGACY_TEXT=8*1024*1024, MAX_RECORDS=65535, MAX_SECTIONS=4096, MAX_TOKENS=2000000;
    static IOException bad(String message){return new IOException(message);}
    static int u16(byte[] b,int p)throws IOException{if(p<0||p>b.length-2)throw bad("MOBI 记录不完整");return ((b[p]&255)<<8)|(b[p+1]&255);}
    static long u32(byte[] b,int p)throws IOException{if(p<0||p>b.length-4)throw bad("MOBI 记录不完整");return ((long)u16(b,p)<<16)|u16(b,p+2);}
    static int bounded(long n,int max)throws IOException{if(n<0||n>max)throw bad("MOBI 记录大小或偏移无效");return (int)n;}
    static boolean magic(byte[] b,int p,String s){if(p<0||p>b.length-s.length())return false;for(int i=0;i<s.length();i++)if(b[p+i]!=(byte)s.charAt(i))return false;return true;}
    static String decode(byte[] b,Charset c)throws IOException{return c.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString();}
    static String meta(byte[] b,Charset c)throws IOException{return clean(decode(b,c)).replace("\u0000","").trim();}
    static String clean(String s){StringBuilder o=new StringBuilder(s.length());s.codePoints().forEach(c->{if(c==9||c==10||c==13||c>=32&&c<=0xd7ff||c>=0xe000&&c<=0xfffd||c>=0x10000&&c<=0x10ffff)o.appendCodePoint(c);});return o.toString();}
    static int trimmedEnd(byte[] b,int start,int end,int flags)throws IOException{
        for(int bit=flags>>>1;bit!=0;bit>>>=1)if((bit&1)!=0){int n=0,shift=0,p=end-1;boolean stop=false;while(p>=start&&shift<28){int x=b[p--]&255;n|=(x&127)<<shift;shift+=7;if((x&128)!=0){stop=true;break;}}if(!stop||n<shift/7||n>end-start)throw bad("MOBI 尾部索引异常");end-=n;}
        if((flags&1)!=0){if(end<=start)throw bad("MOBI 尾部字符数据缺失");end-=(b[end-1]&3)+1;if(end<start)throw bad("MOBI 尾部字符数据异常");}return end;
    }
    static byte[] decompress(byte[] b,int start,int end,int max)throws IOException{
        byte[] out=new byte[max];int n=0;
        for(int i=start;i<end;){int c=b[i++]&255;if(c>=1&&c<=8){if(c>end-i||c>max-n)throw bad("PalmDOC 字面量越界");System.arraycopy(b,i,out,n,c);i+=c;n+=c;}else if(c<128){if(n==max)throw bad("PalmDOC 解压超限");out[n++]=(byte)c;}else if(c>=192){if(n>max-2)throw bad("PalmDOC 解压超限");out[n++]=32;out[n++]=(byte)(c^128);}else{if(i>=end)throw bad("PalmDOC 压缩记录截断");int v=(c<<8)|(b[i++]&255),dist=(v>>3)&2047,len=(v&7)+3;if(dist==0||dist>n||len>max-n)throw bad("PalmDOC 回引用越界");while(len-->0){out[n]=out[n-dist];n++;}}}return Arrays.copyOf(out,n);
    }
    static String key(byte[] raw)throws Exception{MessageDigest d=MessageDigest.getInstance("SHA-256");d.update("shuheng:mobi:v1\0".getBytes(StandardCharsets.UTF_8));StringBuilder h=new StringBuilder();for(byte b:d.digest(raw))h.append(String.format(Locale.ROOT,"%02x",b&255));return h.toString();}
    static final Pattern ENTITY=Pattern.compile("&(#(?:[xX][0-9a-fA-F]{1,8}|[0-9]{1,10})|[a-zA-Z][a-zA-Z0-9]{0,20});");
    static final Map<String,String> ENT=new HashMap<>();
    static {for(String[] e:new String[][]{new String[]{"amp","&"},new String[]{"lt","<"},new String[]{"gt",">"},new String[]{"quot","\""},new String[]{"apos","'"},new String[]{"nbsp","\u00a0"},new String[]{"mdash","—"},new String[]{"ndash","–"},new String[]{"hellip","…"},new String[]{"laquo","«"},new String[]{"raquo","»"},new String[]{"rsquo","’"},new String[]{"lsquo","‘"},new String[]{"rdquo","”"},new String[]{"ldquo","“"},new String[]{"copy","©"}})ENT.put(e[0],e[1]);}
    static String entities(String s){Matcher m=ENTITY.matcher(s);StringBuffer out=new StringBuffer();while(m.find()){String e=m.group(1),v=ENT.get(e);if(e.startsWith("#"))try{int n=e.startsWith("#x")||e.startsWith("#X")?Integer.parseInt(e.substring(2),16):Integer.parseInt(e.substring(1));if(Character.isValidCodePoint(n)&&!(n>=0xd800&&n<=0xdfff))v=new String(Character.toChars(n));}catch(Exception ignored){}m.appendReplacement(out,Matcher.quoteReplacement(v==null?m.group():v));}m.appendTail(out);return clean(out.toString());}
    static String esc(String s){return Fb2Importer.esc(clean(s));}
    static String mime(byte[] b,int p,int end){if(end-p>=8&&b[p]==(byte)0x89&&magic(b,p+1,"PNG\r\n\032\n"))return "image/png";if(end-p>=3&&b[p]==(byte)255&&b[p+1]==(byte)216&&b[p+2]==(byte)255)return "image/jpeg";if(end-p>=6&&(magic(b,p,"GIF87a")||magic(b,p,"GIF89a")))return "image/gif";return null;}
    static final class Img {final String path,mime;final int start,end;Img(int i,String m,int start,int end){mime=m;path="image-"+i+"."+(m.equals("image/png")?"png":m.equals("image/gif")?"gif":"jpg");this.start=start;this.end=end;}}
    static final Set<String> BLOCK=new HashSet<>(Arrays.asList("p","div","h1","h2","h3","h4","h5","h6","blockquote","pre","li","center","tr"));
    static final Set<String> INLINE=new HashSet<>(Arrays.asList("b","i","em","strong","u","s","strike","sub","sup","code"));
    static final Set<String> SKIP=new HashSet<>(Arrays.asList("head","script","style","iframe","object","form","svg","math","video","audio","title","guide"));
    static final Pattern TAG=Pattern.compile("^\\s*(/?)\\s*([A-Za-z][A-Za-z0-9:_-]*)");
    static final Pattern REC=Pattern.compile("(?i)\\brecindex\\s*=\\s*(?:\"([0-9]{1,8})\"|'([0-9]{1,8})'|([0-9]{1,8})(?=\\s|/|$))");
    interface SectionSink {void write(String section)throws IOException;}
    static final class Render {
        final SectionSink sink;final int maxSections;final StringBuilder section=new StringBuilder(),block=new StringBuilder();final Deque<String> inline=new ArrayDeque<>();String blockTag="p",skip;boolean content=false;int sections=0;
        Render(SectionSink sink,int maxSections){this.sink=sink;this.maxSections=maxSections;}
        void flush()throws IOException{while(!inline.isEmpty())block.append("</").append(inline.pop()).append('>');if(content){section.append('<').append(blockTag).append('>').append(block).append("</").append(blockTag).append('>');}block.setLength(0);content=false;blockTag="p";if(section.length()>=128000)split();}
        void split()throws IOException{if(section.length()>0){if(++sections>maxSections)throw bad("MOBI 分节过多");sink.write(section.toString());section.setLength(0);}}
        void text(String t){String v=entities(t);if(!v.trim().isEmpty())content=true;block.append(esc(v));}
        void tag(String raw,Map<Integer,Img> images)throws IOException{
            Matcher m=TAG.matcher(raw);if(!m.find())return;boolean close=!m.group(1).isEmpty();String tag=m.group(2).toLowerCase(Locale.ROOT);
            if(skip!=null){if(close&&tag.equals(skip))skip=null;return;}if(SKIP.contains(tag)){if(!close&&!raw.endsWith("/"))skip=tag;return;}
            if(tag.equals("mbp:pagebreak")||tag.equals("pagebreak")){flush();split();return;}
            if(BLOCK.contains(tag)){flush();if(!close)blockTag=tag.matches("h[1-6]")||tag.equals("blockquote")||tag.equals("pre")?tag:"p";return;}
            if(tag.equals("br")||tag.equals("hr")){block.append("<br/>");content=true;return;}
            if(tag.equals("img")&&!close){Matcher a=REC.matcher(raw);if(a.find()){String num=a.group(1)!=null?a.group(1):a.group(2)!=null?a.group(2):a.group(3);Img img=images.get(Integer.parseInt(num));if(img!=null){block.append("<img src=\"").append(img.path).append("\"/>");content=true;}}return;}
            if(INLINE.contains(tag)){if(tag.equals("strike"))tag="s";if(close){if(inline.contains(tag)){while(!inline.isEmpty()){String x=inline.pop();block.append("</").append(x).append('>');if(x.equals(tag))break;}}}else if(inline.size()<24){inline.push(tag);block.append('<').append(tag).append('>');}}
            if(block.length()>400000){flush();split();}
        }
    }
    // One bounded lookahead for a tag; comments and text are consumed incrementally.
    // Existing books retain the exact old paragraph and section boundaries. The large-book
    // path may split exceptionally long paragraphs, closing and reopening inline markup.
    static void render(BufferedReader in,Map<Integer,Img> images,SectionSink sink,boolean large)throws IOException{
        Render r=new Render(sink,MAX_SECTIONS);StringBuilder text=new StringBuilder();int tokens=0,c;long chars=0;boolean ended=false;
        while((c=in.read())!=-1){
            if((++chars&65535)==0)AdapterCache.check();
            if(c!='<'){
                if(r.skip==null){text.append((char)c);if((text.length()&65535)==0)AdapterCache.check();if(large&&text.length()>=262144){int cut=text.length();int amp=text.lastIndexOf("&");if(amp>=cut-32&&amp>=0)cut=amp;if(cut>0&&Character.isHighSurrogate(text.charAt(cut-1)))cut--;r.text(text.substring(0,cut));text.delete(0,cut);if(r.block.length()>400000){String blockTag=r.blockTag;Deque<String> tags=new ArrayDeque<>(r.inline);r.flush();r.split();r.blockTag=blockTag;for(Iterator<String> it=tags.descendingIterator();it.hasNext();){String tag=it.next();r.inline.push(tag);r.block.append('<').append(tag).append('>');}}}}
                continue;
            }
            AdapterCache.check();if(++tokens>MAX_TOKENS)throw bad("MOBI 正文结构过于复杂");if(text.length()>0){r.text(text.toString());text.setLength(0);}
            in.mark(8200);int a=in.read(),b=in.read(),d=in.read();
            if(a=='!'&&b=='-'&&d=='-'){int prev=0,prev2=0;long n=0;while((c=in.read())!=-1){if(c=='>'&&prev=='-'&&prev2=='-')break;prev2=prev;prev=c;if((++n&65535)==0)AdapterCache.check();}if(c==-1){ended=true;break;}continue;}
            in.reset();StringBuilder raw=new StringBuilder();char quote=0;boolean found=false;
            for(int k=1;k<=8192;k++){c=in.read();if(c==-1)break;char ch=(char)c;if(quote!=0){if(ch==quote)quote=0;}else if(ch=='\''||ch=='\"')quote=ch;else if(ch=='>'){found=true;break;}raw.append(ch);}
            if(!found){in.reset();if(r.skip==null){r.text("<");if(large&&r.block.length()>400000){r.flush();r.split();}}continue;}
            r.tag(raw.toString(),images);if(large&&r.block.length()>400000){r.flush();r.split();}
        }
        if(!ended&&text.length()>0)r.text(text.toString());r.flush();r.split();if(r.sections==0)throw bad("MOBI 没有可阅读的正文");
    }
    static void zipPut(ZipOutputStream z,String path,byte[] b)throws IOException{z.putNextEntry(new ZipEntry(path));z.write(b);z.closeEntry();}
    static void zipText(ZipOutputStream z,String path,String text)throws IOException{zipPut(z,path,text.getBytes(StandardCharsets.UTF_8));}
    static byte[] record(RandomAccessFile f,int start,int end,int limit)throws IOException{if(end<start||end-start>limit)throw bad("MOBI 单条记录超限");byte[] b=new byte[end-start];f.seek(start);f.readFully(b);return b;}
    static EpubImporter.Result parse(InputStream in,String name)throws Exception{return parseCached(in,name,new File(System.getProperty("java.io.tmpdir")));}
    static EpubImporter.Result parseCached(InputStream in,String name,File parent)throws Exception{
      try(AdapterCache work=new AdapterCache(parent)){
        AdapterCache.Source source=work.source(in,"MOBI",MAX_FILE);
        try(RandomAccessFile file=new RandomAccessFile(source.file,"r")){
        int size=(int)source.size;if(size<86)throw bad("不是传统 MOBI 文件");byte[] lead=record(file,0,78,78);if(!magic(lead,60,"BOOKMOBI"))throw bad("不是传统 MOBI 文件");int count=u16(lead,76);if(count<2||count>MAX_RECORDS||78+8*count>size)throw bad("MOBI 记录表无效");byte[] table=record(file,78,78+8*count,8*MAX_RECORDS);int[] offsets=new int[count+1];offsets[count]=size;for(int i=0;i<count;i++){offsets[i]=bounded(u32(table,8*i),size);if(offsets[i]<78+8*count||i>0&&offsets[i]<=offsets[i-1])throw bad("MOBI 记录表越界");}if(offsets[count-1]>=size)throw bad("MOBI 最末记录缺失");
        byte[] h=record(file,offsets[0],offsets[1],4*1024*1024);if(h.length<116||!magic(h,16,"MOBI"))throw bad("缺少 MOBI 文件头");int header=bounded(u32(h,20),h.length-16);if(header<100)throw bad("MOBI 文件头过短");long version=u32(h,36);if(version<1||version>7)throw bad("暂不支持 KF8/AZW3 等新版 MOBI");if(u16(h,12)!=0)throw bad("不支持加密或 DRM 保护的 MOBI");int compression=u16(h,0);if(compression!=1&&compression!=2)throw bad("暂不支持 HUFF/CDIC 压缩 MOBI");int length=bounded(u32(h,4),MAX_TEXT),records=u16(h,8),recordSize=u16(h,10);if(length==0||records<1||records>=count||recordSize<1||recordSize>32768)throw bad("MOBI 文本记录无效");long code=u32(h,28);Charset charset=code==65001?StandardCharsets.UTF_8:code==1252?Charset.forName("windows-1252"):null;if(charset==null)throw bad("暂不支持此 MOBI 字符编码");int flags=header>=228&&version>=5?u16(h,242):0;
        File body=work.temp();long decoded=0;int written=0;
        try(OutputStream text=new BufferedOutputStream(new FileOutputStream(body),65536)){
            for(int i=1;i<=records;i++){AdapterCache.check();byte[] rec=record(file,offsets[i],offsets[i+1],2*1024*1024);int end=trimmedEnd(rec,0,rec.length,flags);byte[] data=compression==2?decompress(rec,0,end,recordSize):Arrays.copyOf(rec,end);decoded+=data.length;if(decoded>MAX_TEXT||data.length>recordSize)throw bad("MOBI 解压正文超限");int n=Math.min(data.length,length-written);text.write(data,0,n);written+=n;}
        }if(written<length)throw bad("MOBI 正文不完整");
        String title="",publisher="",date="",lang="und";List<String> authors=new ArrayList<>();int cover=-1;long titleAt=u32(h,84),titleLen=u32(h,88);if(titleLen>0&&titleLen<=65536&&titleAt<=h.length&&titleLen<=h.length-titleAt)title=meta(Arrays.copyOfRange(h,(int)titleAt,(int)(titleAt+titleLen)),charset);int ex=16+header;if(header>=116&&(u32(h,128)&64)!=0){if(!magic(h,ex,"EXTH")||h.length-ex<12)throw bad("MOBI 扩展元数据损坏");int ext=bounded(u32(h,ex+4),h.length-ex),num=bounded(u32(h,ex+8),4096),p=ex+12;if(ext<12)throw bad("MOBI 扩展元数据过短");for(int i=0;i<num;i++){if(p>ex+ext-8)throw bad("MOBI 元数据记录截断");long type=u32(h,p);int n=bounded(u32(h,p+4),ex+ext-p);if(n<8)throw bad("MOBI 元数据记录过短");if(type==201&&n==12){long cv=u32(h,p+8);if(cv<MAX_RECORDS)cover=(int)cv+1;}else if(n<=65544&&(type==100||type==101||type==106||type==503||type==524)){String v=meta(Arrays.copyOfRange(h,p+8,p+n),charset);if(!v.isEmpty()){if(type==100)authors.add(v);else if(type==101)publisher=v;else if(type==106)date=v;else if(type==503)title=v;else lang=v;}}p+=n;}}
        if(title.isEmpty())title=name==null?"未命名电子书":name.replaceFirst("(?i)\\.mobi$","");if(title.trim().isEmpty())title="未命名电子书";
        Map<Integer,Img> images=new LinkedHashMap<>();long first=u32(h,108);long imageTotal=0;if(first>records&&first<count){for(int i=(int)first;i<count;i++){int start=offsets[i],end=offsets[i+1];AdapterCache.check();byte[] probe=record(file,start,Math.min(end,start+8),8);String m=mime(probe,0,probe.length);if(m!=null&&end-start<=EpubImporter.ENTRY_LIMIT){imageTotal+=end-start;if(imageTotal>MAX_FILE)throw bad("MOBI 图片总大小超限");int idx=i-(int)first+1;images.put(idx,new Img(idx,m,start,end));}}}
        StringBuilder opf=new StringBuilder("<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\"><metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>"+esc(title)+"</dc:title><dc:language>"+esc(lang)+"</dc:language>");for(String a:authors)opf.append("<dc:creator>").append(esc(a)).append("</dc:creator>");opf.append("</metadata><manifest>");StringBuilder spine=new StringBuilder();File zip=work.temp();try(ZipOutputStream z=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zip)))){int[] j={0};try(BufferedReader reader=new BufferedReader(new InputStreamReader(new FileInputStream(body),charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)),65536)){render(reader,images,section->{String id="part"+(++j[0]),path=id+".xhtml";String page="<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>第 "+j[0]+" 节</title></head><body>"+section+"</body></html>";zipText(z,path,page);opf.append("<item id=\"").append(id).append("\" href=\"").append(path).append("\" media-type=\"application/xhtml+xml\"/>");spine.append("<itemref idref=\"").append(id).append("\"/>");},length>LEGACY_TEXT);}body.delete();for(Map.Entry<Integer,Img> e:images.entrySet()){Img im=e.getValue();z.putNextEntry(new ZipEntry(im.path));file.seek(im.start);byte[] chunk=new byte[65536];for(int remain=im.end-im.start;remain>0;){AdapterCache.check();int n=Math.min(remain,chunk.length);file.readFully(chunk,0,n);z.write(chunk,0,n);remain-=n;}z.closeEntry();opf.append("<item id=\"img").append(e.getKey()).append("\" href=\"").append(im.path).append("\" media-type=\"").append(im.mime).append('"').append(e.getKey()==cover?" properties=\"cover-image\"":"").append("/>");}opf.append("</manifest><spine>").append(spine).append("</spine></package>");zipText(z,"book.opf",opf.toString());zipText(z,"META-INF/container.xml","<container xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles><rootfile full-path=\"book.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>");}
        return work.finish(zip,parent,"MOBI",source,publisher,date);
        }
      }
    }
}
