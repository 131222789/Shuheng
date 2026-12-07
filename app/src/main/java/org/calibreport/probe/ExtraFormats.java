package org.calibreport.probe;

import java.io.*;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/** Offline adapters. All package paths are generated locally; input archive names are never extracted. */
final class ExtraFormats {
    static final long FBZ_MAX=128L*1024*1024, HTML_MAX=32L*1024*1024, MD_MAX=32L*1024*1024, CBZ_MAX=512L*1024*1024;
    static final long CBZ_EXPANDED=1024L*1024*1024;
    static final int MAX_PAGES=4096, MAX_ENTRIES=16384;
    static String detect(String name,String mime){
        String n=name==null?"":name.toLowerCase(Locale.ROOT);
        if(n.endsWith(".fb2.zip"))return "FB2.ZIP";
        if(n.endsWith(".html")||n.endsWith(".htm")||n.endsWith(".xhtml"))return "HTML";
        if(n.endsWith(".md")||n.endsWith(".markdown"))return "MD";
        if(n.endsWith(".cbz"))return "CBZ";
        if(n.endsWith(".rtf"))return "RTF";
        if(n.endsWith(".azw3")||n.endsWith(".kf8"))return "AZW3";
        if(n.endsWith(".djvu")||n.endsWith(".djv"))return "DJVU";
        if("application/vnd.amazon.mobi8-ebook".equals(mime)||"application/x-mobi8-ebook".equals(mime))return "AZW3";
        if("image/vnd.djvu".equals(mime)||"image/x-djvu".equals(mime))return "DJVU";
        if("application/rtf".equals(mime)||"text/rtf".equals(mime)||"application/x-rtf".equals(mime))return "RTF";
        if("text/html".equals(mime)||"application/xhtml+xml".equals(mime))return "HTML";
        if("text/markdown".equals(mime)||"text/x-markdown".equals(mime))return "MD";
        if("application/vnd.comicbook+zip".equals(mime)||"application/x-cbz".equals(mime))return "CBZ";
        return null;
    }
    static boolean supports(String f){return "FB2.ZIP".equals(f)||"HTML".equals(f)||"MD".equals(f)||"CBZ".equals(f)||"RTF".equals(f)||"AZW3".equals(f)||"DJVU".equals(f);}
    static long limit(String f){switch(f){case "FB2.ZIP":return FBZ_MAX;case "HTML":return HTML_MAX;case "MD":return MD_MAX;case "CBZ":return CBZ_MAX;case "RTF":return RtfImporter.MAX;case "AZW3":return BookLimits.AZW3_FILE;case "DJVU":return BookLimits.DJVU_FILE;default:throw new IllegalArgumentException(f);}}
    static String esc(String s){return MobiImporter.esc(s);}
    static String base(String n){if(n==null)return "未命名电子书";int p=Math.max(n.lastIndexOf('/'),n.lastIndexOf('\\'));String s=n.substring(p+1).replaceFirst("(?i)\\.(fb2\\.zip|fb2|html?|xhtml|md|markdown|cbz|rtf|azw3|kf8|djvu|djv)$","").trim();return s.isEmpty()?"未命名电子书":s.substring(0,Math.min(512,s.length()));}
    static List<ZipEntry> entries(ZipFile z)throws IOException{
        List<ZipEntry> list=new ArrayList<>();Set<String> seen=new HashSet<>();Enumeration<? extends ZipEntry> en=z.entries();int n=0;
        while(en.hasMoreElements()){AdapterCache.check();ZipEntry e=en.nextElement();if(++n>MAX_ENTRIES)throw new IOException("压缩包条目过多");String p=e.getName();if(p.length()>2048||p.startsWith("/")||p.contains("\\")||p.contains("\0")||p.contains(":")||Arrays.asList(p.split("/")).contains("..")||!seen.add(p))throw new IOException("压缩包路径无效或重复");if(!e.isDirectory())list.add(e);}
        return list;
    }
    static long extract(ZipFile z,ZipEntry e,File f,long max)throws IOException{
        if(e.getSize()<0||e.getSize()>max||e.getCrc()<0)throw new IOException("压缩条目大小或校验信息无效");CRC32 crc=new CRC32();long n;
        try(CheckedInputStream in=new CheckedInputStream(z.getInputStream(e),crc);OutputStream out=new BufferedOutputStream(new FileOutputStream(f))){n=AdapterCache.copy(in,out,max,null);}
        if(n!=e.getSize()||crc.getValue()!=e.getCrc())throw new IOException("压缩条目校验失败");return n;
    }
    static EpubImporter.Result parse(InputStream in,String name,String format,File parent)throws Exception{
        if(format.equals("AZW3"))return NativeFormats.azw3(in,parent);
        if(format.equals("DJVU"))throw new IOException("DjVu 需使用固定版式阅读器");
        try(AdapterCache work=new AdapterCache(parent)){
            AdapterCache.Source src=work.source(in,format,limit(format));
            if(format.equals("FB2.ZIP")){
                try(ZipFile z=new ZipFile(src.file)){ZipEntry book=null;for(ZipEntry e:entries(z))if(e.getName().toLowerCase(Locale.ROOT).endsWith(".fb2")){if(book!=null)throw new IOException("FB2.ZIP 只支持包含一部 FB2 的压缩包");book=e;}if(book==null)throw new IOException("压缩包内没有 FB2 文件");File raw=work.temp();extract(z,book,raw,Fb2Importer.MAX);return Fb2Importer.parseSource(work,new AdapterCache.Source(raw,src.key,src.size),base(book.getName()),parent,format);}
            }
            File zip=work.temp();String title=base(name);
            if(format.equals("CBZ"))comic(src.file,zip,title,work);else if(format.equals("RTF")){try(InputStream r=new FileInputStream(src.file);Pack p=new Pack(zip,title)){RtfImporter.render(r,p);p.finish();}}else{
                try(BufferedReader r=reader(src.file,format);Pack p=new Pack(zip,title)){
                    if(format.equals("HTML"))MobiImporter.render(r,Collections.emptyMap(),s->p.page(s,"第 "+(p.count+1)+" 节"),true);
                    else markdown(r,p);
                    p.finish();
                }
            }
            return work.finish(zip,parent,format,src,"","");
        }
    }
    static final Pattern META=Pattern.compile("(?is)<meta\\b[^>]{0,2048}\\bcharset\\s*=\\s*[\"']?([a-z0-9._-]+)");
    static BufferedReader reader(File file,String format)throws IOException{
        BufferedInputStream in=new BufferedInputStream(new FileInputStream(file),65536);
        try{
            in.mark(16385);byte[] b=new byte[16384];int n=0;while(n<b.length){int k=in.read(b,n,b.length-n);if(k<0)break;n+=k;}in.reset();Charset cs=StandardCharsets.UTF_8;int skip=0;
            if(n>=3&&(b[0]&255)==239&&(b[1]&255)==187&&(b[2]&255)==191)skip=3;
            else if(n>=2&&(b[0]&255)==255&&(b[1]&255)==254){cs=StandardCharsets.UTF_16LE;skip=2;}
            else if(n>=2&&(b[0]&255)==254&&(b[1]&255)==255){cs=StandardCharsets.UTF_16BE;skip=2;}
            else if(format.equals("HTML")){Matcher m=META.matcher(new String(b,0,n,StandardCharsets.ISO_8859_1));if(m.find()){String declared=m.group(1).toLowerCase(Locale.ROOT);if(!Arrays.asList("utf-8","utf8","gb18030","gbk","gb2312","windows-1251","cp1251","koi8-r","windows-1252","iso-8859-1","us-ascii").contains(declared))throw new IOException("不支持的 HTML 字符编码: "+declared);cs=Charset.forName(declared);}}
            for(int i=0;i<skip;i++)if(in.read()<0)throw new EOFException("文件 BOM 不完整");
            return new BufferedReader(new InputStreamReader(in,cs.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)),65536);
        }catch(IOException|RuntimeException e){in.close();throw e;}
    }
    static final class Pack implements AutoCloseable{
        final ZipOutputStream z;final String title;final StringBuilder manifest=new StringBuilder(),spine=new StringBuilder(),nav=new StringBuilder();int count=0;long total=0;
        Pack(File file,String title)throws IOException{this.title=title;z=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(file)));}
        void page(String body,String label)throws IOException{
            if(++count>MAX_PAGES)throw new IOException("章节或页面数量超限");String id="p"+count,path=id+".xhtml";String page="<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>"+esc(label)+"</title></head><body>"+body+"</body></html>";
            total+=page.getBytes(StandardCharsets.UTF_8).length;if(total>256L*1024*1024)throw new IOException("正文转换资源超过限制");MobiImporter.zipText(z,path,page);manifest.append("<item id=\"").append(id).append("\" href=\"").append(path).append("\" media-type=\"application/xhtml+xml\"/>");spine.append("<itemref idref=\"").append(id).append("\"/>");nav.append("<li><a href=\"").append(path).append("\">").append(esc(label)).append("</a></li>");
        }
        void image(File f,String path,String mime,int index)throws IOException{AdapterCache.zipFile(z,path,f);manifest.append("<item id=\"img").append(index).append("\" href=\"").append(path).append("\" media-type=\"").append(mime).append('"').append(index==1?" properties=\"cover-image\"":"").append("/>");}
        void finish()throws IOException{
            if(count==0)throw new IOException("没有可阅读正文或图片");
            MobiImporter.zipText(z,"nav.xhtml","<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>目录</title></head><body><nav xmlns:epub=\"http://www.idpf.org/2007/ops\" epub:type=\"toc\"><ol>"+nav+"</ol></nav></body></html>");
            MobiImporter.zipText(z,"book.opf","<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\"><metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>"+esc(title)+"</dc:title><dc:language>und</dc:language></metadata><manifest>"+manifest+"<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/></manifest><spine>"+spine+"</spine></package>");
            MobiImporter.zipText(z,"META-INF/container.xml","<container xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles><rootfile full-path=\"book.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>");
        }
        public void close()throws IOException{z.close();}
    }
    static final Pattern HEADING=Pattern.compile("^(#{1,6})[ \\t]+(.+)$"), BULLET=Pattern.compile("^(?:[-+*]|[0-9]{1,9}\\.)[ \\t]+(.+)$");
    // A bounded, deliberately small Markdown subset. Unknown syntax remains visible as text.
    static final Pattern INLINE=Pattern.compile("`([^`]+)`|\\*\\*([^*]+)\\*\\*|(?<!\\*)\\*([^*]+)\\*(?!\\*)");
    static String inline(String s){Matcher m=INLINE.matcher(s);StringBuilder out=new StringBuilder();int pos=0;while(m.find()){out.append(esc(s.substring(pos,m.start())));String tag=m.group(1)!=null?"code":m.group(2)!=null?"strong":"em";String content=m.group(1)!=null?m.group(1):m.group(2)!=null?m.group(2):m.group(3);out.append('<').append(tag).append('>').append(esc(content)).append("</").append(tag).append('>');pos=m.end();}return out.append(esc(s.substring(pos))).toString();}
    static String line(Reader r)throws IOException{StringBuilder b=new StringBuilder();int c;while((c=r.read())!=-1){if(c=='\n')break;if(c=='\r'){r.mark(1);if(r.read()!='\n')r.reset();break;}if(b.length()>=262144)throw new IOException("Markdown 单行过长");b.append((char)c);}return c==-1&&b.length()==0?null:b.toString();}
    static void markdown(BufferedReader r,Pack p)throws IOException{
        StringBuilder body=new StringBuilder();String label="正文",s;char fence=0;int fenceLen=0;int lines=0;
        while((s=line(r))!=null){AdapterCache.check();if(++lines>500000)throw new IOException("Markdown 行数超限");String t=s.trim();if(fence!=0){int n=0;while(n<t.length()&&t.charAt(n)==fence)n++;if(n>=fenceLen&&t.substring(n).trim().isEmpty()){fence=0;}else body.append("<pre><code>").append(esc(s)).append("</code></pre>");}
            else if(t.startsWith("```")||t.startsWith("~~~")){fence=t.charAt(0);fenceLen=0;while(fenceLen<t.length()&&t.charAt(fenceLen)==fence)fenceLen++;}
            else{Matcher h=HEADING.matcher(s),b=BULLET.matcher(s);if(h.matches()){if(body.length()>0){p.page(body.toString(),label);body.setLength(0);}label=h.group(2).substring(0,Math.min(256,h.group(2).length()));int level=h.group(1).length();body.append("<h").append(level).append('>').append(inline(h.group(2))).append("</h").append(level).append('>');}
                else if(b.matches())body.append("<p style=\"margin-left:1em\"> ").append(inline(s)).append("</p>");
                else if(s.startsWith("> "))body.append("<blockquote>").append(inline(s.substring(2))).append("</blockquote>");
                else if(!t.isEmpty())body.append("<p>").append(inline(s)).append("</p>");}
            if(body.length()>=128000){p.page(body.toString(),label);body.setLength(0);}
        }
        if(body.length()>0)p.page(body.toString(),label);
    }
    static boolean imageName(String n){return n.toLowerCase(Locale.ROOT).matches(".*\\.(jpe?g|png|gif|webp|bmp)$");}
    static String imageMime(File f)throws IOException{byte[] b=new byte[12];int n;try(InputStream in=new FileInputStream(f)){n=in.read(b);}String m=MobiImporter.mime(b,0,Math.max(0,n));if(m!=null)return m;if(n>=12&&MobiImporter.magic(b,0,"RIFF")&&MobiImporter.magic(b,8,"WEBP"))return "image/webp";if(n>=2&&MobiImporter.magic(b,0,"BM"))return "image/bmp";throw new IOException("CBZ 图片格式无效");}
    static int natural(String x,String y){int i=0,j=0;while(i<x.length()&&j<y.length()){char a=Character.toLowerCase(x.charAt(i)),b=Character.toLowerCase(y.charAt(j));if(a>='0'&&a<='9'&&b>='0'&&b<='9'){int e=i,k=j;while(e<x.length()&&x.charAt(e)>='0'&&x.charAt(e)<='9')e++;while(k<y.length()&&y.charAt(k)>='0'&&y.charAt(k)<='9')k++;int u=i,v=j;while(u<e-1&&x.charAt(u)=='0')u++;while(v<k-1&&y.charAt(v)=='0')v++;int c=Integer.compare(e-u,k-v);if(c==0)c=x.substring(u,e).compareTo(y.substring(v,k));if(c!=0)return c;i=e;j=k;}else{if(a!=b)return Character.compare(a,b);i++;j++;}}int c=Integer.compare(x.length()-i,y.length()-j);return c!=0?c:x.compareTo(y);}
    static void comic(File raw,File zip,String title,AdapterCache work)throws IOException{
        try(ZipFile z=new ZipFile(raw);Pack p=new Pack(zip,title)){List<ZipEntry> imgs=new ArrayList<>();for(ZipEntry e:entries(z)){String n=e.getName();if(!n.startsWith("__MACOSX/")&&!n.substring(n.lastIndexOf('/')+1).startsWith(".")&&imageName(n))imgs.add(e);}if(imgs.size()>MAX_PAGES)throw new IOException("CBZ 图片数量超限");imgs.sort((a,b)->natural(a.getName(),b.getName()));long total=0;File tmp=work.temp();int i=0;
            for(ZipEntry e:imgs){AdapterCache.check();total+=extract(z,e,tmp,Math.min(EpubImporter.ENTRY_LIMIT,CBZ_EXPANDED-total));String mime=imageMime(tmp);String ext=mime.equals("image/jpeg")?"jpg":mime.substring(6);String path="image-"+(++i)+"."+ext;p.image(tmp,path,mime,i);p.page("<div style=\"text-align:center;margin:0\"><img src=\""+path+"\" alt=\"第 "+i+" 页\" style=\"max-width:100%;height:auto\"/></div>","第 "+i+" 页");}tmp.delete();p.finish();}
    }
}
