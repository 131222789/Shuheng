package org.calibreport.probe;

import org.json.*;
import org.w3c.dom.*;
import javax.xml.parsers.*;
import org.xml.sax.InputSource;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import java.util.concurrent.*;

/** Experimental, offline EPUB 2/3 adapter for Calibre 8.8's standalone renderer. */
final class EpubImporter {
    static final long MAX_FILE=BookLimits.EPUB_FILE, LIMIT=BookLimits.EPUB_EXPANDED;
    static final int ENTRY_LIMIT=64*1024*1024, XML_LIMIT=32*1024*1024;
    static final String XHTML="http://www.w3.org/1999/xhtml", SVG="http://www.w3.org/2000/svg", XLINK="http://www.w3.org/1999/xlink", XML="http://www.w3.org/XML/1998/namespace", EPUB="http://www.idpf.org/2007/ops", MATH="http://www.w3.org/1998/Math/MathML";
    static final List<String> NS=Arrays.asList(XHTML,SVG,XLINK,XML,EPUB,MATH);
    static final Set<String> SAFE_TAGS=new HashSet<>(Arrays.asList(("html head body title link style div span p h1 h2 h3 h4 h5 h6 a img br hr b i u s em strong small big sub sup blockquote pre code kbd samp var q cite abbr dfn del ins mark ruby rt rp rtc ul ol li dl dt dd table caption colgroup col thead tbody tfoot tr td th section article aside header footer nav main figure figcaption address wbr center font svg g path rect circle ellipse line polyline polygon image text tspan defs clipPath linearGradient radialGradient stop use symbol desc").split(" ")));
    static final Set<String> MATH_TAGS=new HashSet<>(Arrays.asList(("math mrow mi mn mo mtext mspace ms mfrac msqrt mroot msub msup msubsup munder mover munderover mmultiscripts mprescripts none mtable mtr mtd mstyle merror mpadded mphantom menclose mfenced semantics").split(" ")));
    static final Set<String> MATH_ATTRS=new HashSet<>(Arrays.asList(("display mathvariant mathsize mathcolor mathbackground scriptlevel displaystyle stretchy symmetric fence separator form lspace rspace minsize maxsize movablelimits accent accentunder linethickness numalign denomalign notation rowalign columnalign rowspacing columnspacing columnspan rowspan width height depth voffset lspace open close separators encoding").split(" ")));
    static final Set<String> BLOCKED=new HashSet<>(Arrays.asList("script iframe frame frameset object embed form input button select textarea meta base foreignObject animate animateTransform set audio video source".split(" ")));
    static final Set<String> SAFE_ATTR=new HashSet<>(Arrays.asList(("id class style title lang dir alt width height align valign border cellpadding cellspacing colspan rowspan start value type role aria-label name rel media href src viewBox preserveAspectRatio x y x1 x2 y1 y2 cx cy r rx ry d points fill stroke stroke-width transform opacity fill-opacity stroke-opacity offset stop-color stop-opacity clip-path font-size font-family text-anchor version").split(" ")));
    static class Resource {
        final String mime; final byte[] bytes; final File file; final long size;
        Resource(String m,byte[] b){mime=m;bytes=b;file=null;size=b.length;}
        Resource(String m,File f,long n){mime=m;file=f;bytes=null;size=n;}
        InputStream open()throws IOException{return file==null?new ByteArrayInputStream(bytes):new FileInputStream(file);}
        byte[] read()throws IOException{return file==null?bytes:java.nio.file.Files.readAllBytes(file.toPath());}
        Resource cacheSource(){return this;}
        Resource withMime(String m){return file==null?new Resource(m,bytes):new Resource(m,file,size);}
    }
    static final class Result implements AutoCloseable {
        final Map<String,Resource> routes;final String title,key;final File cache;final boolean deferred;
        Result(Map<String,Resource> r,String t,String k){this(r,t,k,null);}
        String verifiedRaw; // Assigned only by ReaderDiskCache after validating a disk-backed lease.
        Map<File,Long> verifiedFiles; // Resource stamps from the checked disk index.
        private final Runnable release;
        private final java.util.concurrent.atomic.AtomicBoolean closed=new java.util.concurrent.atomic.AtomicBoolean();
        Result(Map<String,Resource> r,String t,String k,File c){this(r,t,k,c,()->deleteCache(c));}
        Result(Map<String,Resource> r,String t,String k,File c,Runnable release){this(r,t,k,c,release,false);}
        Result(Map<String,Resource> r,String t,String k,File c,Runnable release,boolean deferred){routes=Collections.unmodifiableMap(r);title=t;key=k;cache=c;this.release=release;this.deferred=deferred;}
        @Override public void close(){if(closed.compareAndSet(false,true))release.run();}
    }
    private static final String SESSION=UUID.randomUUID().toString();
    private static boolean swept;
    static synchronized void sweepOldCaches(File parent){if(swept)return;swept=true;File[] dirs=parent.listFiles();if(dirs!=null)for(File f:dirs)if(f.isDirectory()&&!java.nio.file.Files.isSymbolicLink(f.toPath())&&f.getName().startsWith("epub-cache-")&&!f.getName().startsWith("epub-cache-"+SESSION))deleteCache(f);}
    static void deleteCache(File dir){if(dir==null)return;File[] files=dir.listFiles();if(files!=null)for(File f:files)f.delete();dir.delete();}
    static File createCache(File parent)throws IOException{
        sweepOldCaches(parent);return java.nio.file.Files.createTempDirectory(parent.toPath(),"epub-cache-"+SESSION+"-").toFile();
    }
    static Result parseCached(InputStream input,File parent)throws Exception{
        return parseCached(input,parent,"EPUB",null,0,"","");
    }
    static Result parseCached(InputStream input,File parent,String format,String key,long size,String publisher,String date)throws Exception{
        return parseCached(input,parent,format,key,size,publisher,date,shouldParallel());
    }
    static boolean shouldParallel(){return Runtime.getRuntime().availableProcessors()>=2&&Runtime.getRuntime().maxMemory()>=192L*1024*1024;}
    // Explicit switch also allows deterministic equivalence tests. Only real EPUB uses the pipeline.
    static Result parseCached(InputStream input,File parent,String format,String key,long size,String publisher,String date,boolean parallel)throws Exception{
        File dir=createCache(parent);
        boolean ok=false;try{EpubImporter parser=new EpubImporter(dir);parser.parallel=parallel&&"EPUB".equals(format);Result result=parser.parse(input,format,key,size,publisher,date);ok=true;return result;}finally{if(!ok)deleteCache(dir);}
    }
    // Cold path: scan and verify the complete ZIP before publishing a deferred reader.
    static Result parsePreviewCached(InputStream input,File parent)throws Exception{
        File dir=createCache(parent);boolean ok=false;
        try{EpubImporter parser=new EpubImporter(dir);parser.parallel=shouldParallel();parser.requestDeferred=true;Result result=parser.parse(input);ok=true;return result;}
        finally{if(!ok)deleteCache(dir);}
    }
    static final int FLOW_CHAPTER_BYTES=BookLimits.REFLOW_CHAPTER;
    static final long FLOW_CONVERTED_BYTES=64L*1024*1024;
    static final int FLOW_CONVERTED_COUNT=64;
    // One converter per session, disk-backed LRU. Never publish a partial conversion.
    interface ChapterStore {
        byte[] read(File book,File source);
        void save(File book,File source,byte[] data);
    }
    static Result reopenDeferred(Map<String,Resource> stored,String title,String key,File dir,Runnable release,ChapterStore store){
        Map<String,String> types=new LinkedHashMap<>();
        stored.forEach((path,resource)->{if(path.startsWith("/book/"))types.put(path.substring(6),resource.mime);});
        EpubImporter importer=new EpubImporter(dir,types);
        LazySession session=importer.new LazySession(release,store);
        Map<String,Resource> routes=new LinkedHashMap<>();
        stored.forEach((path,resource)->routes.put(path,path.startsWith("/book/")&&isHtml(resource.mime)
                ?new LazyResource(session,path.substring(6),resource,resource.mime):resource));
        return new Result(routes,title,key,null,session::close,true);
    }
    private final class LazySession implements AutoCloseable {
        final java.util.concurrent.locks.ReentrantLock lock=new java.util.concurrent.locks.ReentrantLock();
        final LinkedHashMap<String,Resource> ready=new LinkedHashMap<>(16,.75f,true);
        private final Runnable release;
        private final ChapterStore store;
        volatile boolean closed;
        private boolean released;
        long used;
        LazySession(){this(null,null);}
        LazySession(Runnable release,ChapterStore store){this.release=release;this.store=store;}
        private void cleanup(){
            if(!closed||!lock.tryLock())return;
            try{
                if(released)return;
                released=true;
                if(release==null)deleteCache(cache);
                else release.run();
                ready.clear();used=0;
            }finally{lock.unlock();}
        }
        @Override public void close(){closed=true;cleanup();}
        InputStream open(String path,Resource source,String mime)throws IOException{
            try{lock.lockInterruptibly();}catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException("章节读取取消");}
            try{
                if(closed)throw new IOException("阅读会话已关闭");
                if(store!=null){
                    byte[] data=store.read(cache,source.file);
                    if(data==null){
                        data=convert(path,source);
                        store.save(cache,source.file,data);
                    }
                    return new ByteArrayInputStream(data);
                }
                Resource r=ready.get(path);
                if(r==null){
                    byte[] data=convert(path,source);
                    while(!ready.isEmpty()&&(ready.size()>=FLOW_CONVERTED_COUNT||used+data.length>FLOW_CONVERTED_BYTES)){
                        Iterator<Map.Entry<String,Resource>> i=ready.entrySet().iterator();Resource old=i.next().getValue();
                        if(!old.file.delete()&&old.file.exists())throw new IOException("无法回收章节缓存");used-=old.size;i.remove();
                    }
                    File target=File.createTempFile("lazy-route-",".bin",cache);boolean saved=false;
                    try{try(OutputStream out=new FileOutputStream(target)){out.write(data);}r=new Resource(mime,target,data.length);ready.put(path,r);used+=r.size;saved=true;}finally{if(!saved)target.delete();}
                }
                return r.open();
            }catch(IOException e){throw e;}catch(OutOfMemoryError e){throw new IOException("章节转换内存不足",e);}catch(Exception e){throw new IOException("章节转换失败: "+path,e);}finally{lock.unlock();cleanup();}
        }
        private byte[] convert(String path,Resource source)throws Exception{
            Chapter c=isolatedChapter(path,source,false,false);
            if(closed)throw new IOException("阅读会话已关闭");
            if(c.data.length>FLOW_CHAPTER_BYTES)throw new IOException("章节资源超过连续阅读上限");
            return c.data;
        }
    }
    private static final class LazyResource extends Resource {
        final LazySession owner;final String path;final Resource source;
        LazyResource(LazySession owner,String path,Resource source,String mime){super(mime,new byte[0]);this.owner=owner;this.path=path;this.source=source;}
        @Override Resource cacheSource(){return source.withMime(mime);}
        @Override InputStream open()throws IOException{return owner.open(path,source,mime);}
        @Override byte[] read()throws IOException{try(InputStream in=open();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();}}
    }
    final File cache;
    EpubImporter(){this(null);}
    private EpubImporter(File c){this(c,new LinkedHashMap<>());}
    private EpubImporter(File c,Map<String,String> t){cache=c;types=t;}
    private boolean parallel,requestDeferred;
    private List<LinkRef> localLinks;
    final Map<String,Resource> raw=new LinkedHashMap<>();
    String legacyHash;
    private void discardRaw(String path){Resource r=raw.remove(path);if(r!=null&&r.file!=null&&!routes.containsKey("/book/"+path))r.file.delete();}
    final Map<String,Resource> routes=new LinkedHashMap<>();
    final Map<String,String> types;
    final Map<String,String> ids=new LinkedHashMap<>();
    final Map<String,String> chapterTitles=new LinkedHashMap<>();
    final JSONObject fileInfo=new JSONObject(), links=new JSONObject();
    JSONObject tocMap=new JSONObject();
    final String uid="shuhenglink"; int tocId=0, nodeCount=0, sectionNodes=0;
    long expanded=0, output=0;
    private static String name(Node n){return n.getLocalName()==null?n.getNodeName():n.getLocalName();}
    private static final Set<String> STATS_BLOCKS=new HashSet<>(Arrays.asList("p","div","li","br","hr","h1","h2","h3","h4","h5","h6","td","th","tr","section","article","blockquote","pre","dt","dd","figure","figcaption"));
    private static void statsText(Node node,StringBuilder out){if(node.getNodeType()==Node.TEXT_NODE||node.getNodeType()==Node.CDATA_SECTION_NODE){out.append(node.getNodeValue());return;}if(node.getNodeType()!=Node.ELEMENT_NODE)return;String tag=name(node);if(BLOCKED.contains(tag)||tag.equals("style")||tag.equals("rt")||tag.equals("rp")||tag.equals("rtc"))return;boolean block=STATS_BLOCKS.contains(tag);if(block)out.append(' ');for(Node ch=node.getFirstChild();ch!=null;ch=ch.getNextSibling())statsText(ch,out);if(block)out.append(' ');}
    private static String text(Element e){return e==null?"":e.getTextContent().trim();}
    private static List<Element> children(Element e,String tag){List<Element> a=new ArrayList<>(); if(e!=null)for(Node n=e.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element&&(tag==null||tag.equals(name(n))))a.add((Element)n);return a;}
    private static List<Element> descendants(Element e,String tag){List<Element> a=new ArrayList<>();if(e!=null){NodeList ns=e.getElementsByTagNameNS("*",tag);for(int i=0;i<ns.getLength();i++)a.add((Element)ns.item(i));}return a;}
    private static Element first(Element e,String tag){List<Element> a=descendants(e,tag);return a.isEmpty()?null:a.get(0);}
    static String normalize(String p)throws IOException {if(p==null||p.isEmpty()||p.startsWith("/")||p.contains("\\")||p.contains("\u0000"))throw new IOException("不安全的 EPUB 路径");Deque<String> parts=new ArrayDeque<>();for(String s:p.split("/")){if(s.isEmpty()||s.equals("."))continue;if(s.equals("..")){if(parts.isEmpty())throw new IOException("EPUB 路径越界");parts.removeLast();}else parts.add(s);}String n=String.join("/",parts);if(n.isEmpty()||n.startsWith("__")||n.contains("?")||n.contains("#")||n.contains("%")||n.contains(":"))throw new IOException("暂不支持该 EPUB 路径: "+p);return n;}
    static final class Ref {final String path,frag;Ref(String p,String f){path=p;frag=f;}}
    static Ref resolve(String base,String href)throws Exception {URI u=new URI(href.replace(" ","%20"));if(u.isAbsolute()||u.getRawAuthority()!=null||u.getRawQuery()!=null||href.startsWith("/"))return null;String p=u.getPath();if(p==null||p.isEmpty())return new Ref(base,u.getFragment()==null?"":u.getFragment());int i=base.lastIndexOf('/');return new Ref(normalize((i<0?"":base.substring(0,i+1))+p),u.getFragment()==null?"":u.getFragment());}
    private static boolean hasDoctype(String s){for(int i=s.indexOf('<');i>=0;i=s.indexOf('<',i+1))if(s.regionMatches(true,i,"<!DOCTYPE",0,9))return true;return false;}
    private Element xml(String p)throws Exception {Resource entry=raw.get(p);if(entry==null)throw new IOException("EPUB 缺少文件: "+p);if(entry.size>XML_LIMIT)throw new IOException("EPUB 单个 XML 超过 32 MiB");byte[] b=entry.read();DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setExpandEntityReferences(false); // Android parser: external entities are also rejected by the resolver.
        try{f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);}catch(Exception ignored){}
        try{f.setFeature("http://xml.org/sax/features/external-general-entities",false);}catch(Exception ignored){}
        try{f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);}catch(Exception ignored){}
        // Permit common external XHTML/NCX DOCTYPE declarations by stripping them, never an internal subset.
        String probe=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString();if(probe.indexOf(0)>=0)throw new IOException("暂不支持 UTF-16 XML");if(hasDoctype(probe)){if(probe.matches("(?is).*<!DOCTYPE[^>]*\\[.*"))throw new IOException("不支持自定义 XML 实体");probe=probe.replaceFirst("(?is)<!DOCTYPE[^>]*>","");b=probe.getBytes(StandardCharsets.UTF_8);}
        DocumentBuilder parser=f.newDocumentBuilder();parser.setEntityResolver((pub,sys)->{throw new org.xml.sax.SAXException("External entity disabled");});Document d=parser.parse(new ByteArrayInputStream(b));if(d.getDoctype()!=null)throw new IOException("不支持 XML DTD");return d.getDocumentElement();}
    private static final class LimitedInput extends FilterInputStream {
        private final long limit; private long count;
        LimitedInput(InputStream in,long limit){super(in);this.limit=limit;}
        private void add(int n)throws IOException{if(n>0&&(count+=n)>limit)throw new IOException("EPUB 原始文件超过 "+(limit/BookLimits.MIB)+" MiB");}
        @Override public int read()throws IOException{int v=in.read();if(v!=-1)add(1);return v;}
        @Override public int read(byte[] b,int off,int len)throws IOException{int n=in.read(b,off,len);add(n);return n;}
        @Override public long skip(long n)throws IOException{long v=in.skip(Math.min(n,limit-count+1));if(v>0&&(count+=v)>limit)throw new IOException("EPUB 原始文件超过 "+(limit/BookLimits.MIB)+" MiB");return v;}
    }
    private void unzip(InputStream input)throws Exception{
        LimitedInput bounded=new LimitedInput(new BufferedInputStream(input,65536),cache==null?128L*1024*1024:MAX_FILE);MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(ZipInputStream z=new ZipInputStream(bounded)){ZipEntry e;int count=0;byte[] buf=new byte[65536];while((e=z.getNextEntry())!=null){
            if(++count>(cache==null?4096:16384))throw new IOException("EPUB 文件数量超限");if(e.isDirectory()){if(z.read()!=-1)throw new IOException("EPUB 目录条目包含数据");continue;}
            String p=normalize(e.getName());if(raw.containsKey(p))throw new IOException("EPUB 存在重复文件路径");digest.update(p.getBytes(StandardCharsets.UTF_8));
            File f=cache==null?null:new File(cache,"raw-"+count);ByteArrayOutputStream mem=f==null?new ByteArrayOutputStream():null;long size=0;
            try(OutputStream out=f==null?mem:new FileOutputStream(f)){int n;while((n=z.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("EPUB 读取取消");expanded+=n;size+=n;if(expanded>(cache==null?192L*1024*1024:LIMIT)||size>(cache==null?32*1024*1024:ENTRY_LIMIT))throw new IOException("EPUB 解压大小超限");digest.update(buf,0,n);out.write(buf,0,n);}}
            raw.put(p,f==null?new Resource("",mem.toByteArray()):new Resource("",f,size));
        }while(bounded.read(buf)!=-1){/* count trailing ZIP bytes */}}
        StringBuilder hash=new StringBuilder();for(byte b:digest.digest())hash.append(String.format(Locale.ROOT,"%02x",b&255));legacyHash=hash.toString();
    }
    private void addResource(String path,Resource resource)throws Exception{output+=resource.size;if(output>(cache==null?192L*1024*1024:LIMIT))throw new IOException("渲染数据超过 "+((cache==null?192L*1024*1024:LIMIT)/BookLimits.MIB)+" MiB");routes.put(path,resource);}
    private void add(String path,String mime,byte[] data)throws Exception{
        if(cache==null||!path.startsWith("/book/")){addResource(path,new Resource(mime,data));return;}
        File f=File.createTempFile("route-",".bin",cache);try(OutputStream out=new FileOutputStream(f)){out.write(data);}addResource(path,new Resource(mime,f,data.length));
    }
    private static byte[] bytes(Object o){return o.toString().getBytes(StandardCharsets.UTF_8);}
    private static JSONArray pair(String k,String v){return new JSONArray().put(k).put(v);}
    private String localResource(String base,String href)throws Exception{Ref r=resolve(base,href);if(r==null||!types.containsKey(r.path)||!safeResource(types.get(r.path)))return null;return "/book/"+new URI(null,null,r.path,null).toASCIIString()+(r.frag.isEmpty()?"":"#"+r.frag);}
    private static boolean safeResource(String mime){return Arrays.asList("text/css","image/jpeg","image/png","image/gif","image/webp","image/bmp","image/avif","font/ttf","font/otf","font/woff","font/woff2","application/font-woff","application/vnd.ms-opentype","application/x-font-ttf","application/x-font-opentype").contains(mime);}
    private static boolean isHtml(String m){return "application/xhtml+xml".equals(m)||"text/html".equals(m);}
    private static void tail(JSONObject o,String t)throws JSONException{if(!t.isEmpty())o.put("l",o.optString("l","")+t);}
    private JSONObject tree(Element e,String path,JSONArray anchors,int depth)throws Exception{
        if(depth>100||++nodeCount>(cache==null?600000:2000000)||++sectionNodes>200000)throw new IOException("EPUB 正文结构过于复杂");if((sectionNodes&1023)==0)AdapterCache.check();String tag=name(e);if(BLOCKED.contains(tag))return null;
        String ns=e.getNamespaceURI();boolean svg=SVG.equals(ns), math=MATH.equals(ns);if(ns!=null&&!ns.isEmpty()&&!XHTML.equals(ns)&&!svg&&!math)return null;
        if(math&&!MATH_TAGS.contains(tag))return null;
        if(!math&&!SAFE_TAGS.contains(tag))tag="span";
        if(tag.equals("link")&&!"stylesheet".equalsIgnoreCase(e.getAttribute("rel")))return null;
        JSONObject o=new JSONObject().put("n",tag);if(svg)o.put("s",1);if(math)o.put("m",1);JSONArray attrs=new JSONArray();
        NamedNodeMap aa=e.getAttributes();for(int i=0;i<aa.getLength();i++){Node a=aa.item(i);String k=name(a), v=a.getNodeValue(), an=a.getNamespaceURI();if(k.toLowerCase(Locale.ROOT).startsWith("on")||(!SAFE_ATTR.contains(k)&&!(math&&MATH_ATTRS.contains(k))))continue;
            if(k.equals("href")||k.equals("src")){
                if(tag.equals("a")&&k.equals("href")){try{Ref r=resolve(path,v);if(r!=null&&isHtml(types.get(r.path))){attrs.put(pair("href","javascript:void(0)"));attrs.put(pair("data-"+uid,new JSONObject().put("name",r.path).put("frag",r.frag).toString()));recordLink(r.path,r.frag,path);}}catch(Exception ignored){}continue;}
                if(tag.equals("use")&&v.startsWith("#")){attrs.put(pair(k,v));continue;}
                try{v=localResource(path,v);}catch(Exception ex){v=null;}if(v==null)continue;
            }
            if(k.equals("id"))anchors.put(v);
            if(EPUB.equals(an)&&k.equals("type")){attrs.put(pair("data-epub-type",v));continue;}
            if(XLINK.equals(an))attrs.put(pair(k,v).put(2));else if(XML.equals(an))attrs.put(pair(k,v).put(3));else attrs.put(pair(k,v));
        }
        if(attrs.length()>0)o.put("a",attrs);JSONArray cs=new JSONArray();StringBuilder lead=new StringBuilder();JSONObject previous=null;
        for(Node n=e.getFirstChild();n!=null;n=n.getNextSibling()){if(n instanceof Element){JSONObject child=tree((Element)n,path,anchors,depth+1);if(child!=null){cs.put(child);previous=child;}}else if(n.getNodeType()==Node.TEXT_NODE||n.getNodeType()==Node.CDATA_SECTION_NODE){String t=n.getNodeValue();if(previous==null)lead.append(t);else tail(previous,t);}}
        if(lead.length()>0)o.put("x",lead.toString());if(cs.length()>0)o.put("c",cs);return o;
    }
    private static final class LinkRef {final String dest,frag,from;LinkRef(String d,String f,String s){dest=d;frag=f;from=s;}}
    private void recordLink(String dest,String frag,String fromPath)throws JSONException{
        if(localLinks!=null){localLinks.add(new LinkRef(dest,frag,fromPath));return;}
        JSONObject by=links.optJSONObject(dest);if(by==null){by=new JSONObject();links.put(dest,by);}JSONArray from=by.optJSONArray(frag);if(from==null){from=new JSONArray();by.put(frag,from);}from.put(fromPath);
    }
    private static final class Chapter {
        String title; Element nav; byte[] data; JSONArray anchors; int len,nodes; ReadingStats.Amount stats; List<LinkRef> refs;
    }
    private Chapter convertChapter(String p,boolean navigation,boolean inSpine)throws Exception{
        AdapterCache.check();Element doc=xml(p);Chapter c=new Chapter();if(navigation)c.nav=doc;c.title=text(first(doc,"title"));sectionNodes=0;if(!name(doc).equals("html"))throw new IOException("正文非 XHTML: "+p);
        c.anchors=new JSONArray();JSONObject html=tree(doc,p,c.anchors,0);c.data=bytes(new JSONObject().put("version",1).put("tree",html).put("ns_map",new JSONArray(NS)));Element body=first(doc,"body");c.len=Math.max(1,body==null?1:body.getTextContent().length());
        c.stats=new ReadingStats.Amount();if(inSpine&&body!=null){StringBuilder t=new StringBuilder();statsText(body,t);c.stats.add(ReadingStats.count(t));}c.nodes=nodeCount;c.refs=localLinks;return c;
    }
    // Read-only manifest MIME map, one raw chapter and private link accumulator per worker.
    private Chapter isolatedChapter(String p,Resource resource,boolean navigation,boolean inSpine)throws Exception{
        EpubImporter one=new EpubImporter(cache,types);one.raw.put(p,resource);one.localLinks=new ArrayList<>();return one.convertChapter(p,navigation,inSpine);
    }
    private static boolean parallelRoom(){Runtime r=Runtime.getRuntime();return r.maxMemory()-(r.totalMemory()-r.freeMemory())>=96L*1024*1024;}
    private boolean smallChapter(Map.Entry<String,String> e){Resource r=raw.get(e.getKey());return isHtml(e.getValue())&&r!=null&&r.size<=256*1024;}
    private void mergeChapter(Chapter c)throws Exception{
        if(c.refs==null)return; // sequential converter already updated the shared counters and links
        if(c.nodes>2000000-nodeCount)throw new IOException("EPUB 正文结构过于复杂");nodeCount+=c.nodes;for(LinkRef r:c.refs)recordLink(r.dest,r.frag,r.from);
    }
    private static Chapter awaitChapter(Future<Chapter> f)throws Exception{
        try{return f.get();}catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException("EPUB 读取取消");}catch(ExecutionException e){Throwable cause=e.getCause();if(cause instanceof Exception)throw (Exception)cause;if(cause instanceof Error)throw (Error)cause;throw new IOException(cause);}
    }
    private JSONObject toc(String label,Ref r,JSONArray kids)throws Exception{int id=tocId++;JSONObject o=new JSONObject().put("title",label).put("dest",r==null?JSONObject.NULL:r.path).put("frag",r==null||r.frag.isEmpty()?JSONObject.NULL:r.frag).put("children",kids).put("id",id);if(r!=null){JSONArray list=tocMap.optJSONArray(r.path);if(list==null){list=new JSONArray();tocMap.put(r.path,list);}list.put(new JSONObject().put("id",id).put("frag",r.frag.isEmpty()?JSONObject.NULL:r.frag));}return o;}
    private JSONArray navList(Element ol,String path,int depth)throws Exception{if(depth>32)throw new IOException("目录嵌套过深");JSONArray out=new JSONArray();for(Element li:children(ol,"li")){Element anchor=null,sub=null;for(Element c:children(li,null)){if(name(c).equals("a")||name(c).equals("span"))anchor=c;if(name(c).equals("ol"))sub=c;}Ref r=null;if(anchor!=null&&anchor.hasAttribute("href")){try{r=resolve(path,anchor.getAttribute("href"));if(r!=null&&!isHtml(types.get(r.path)))r=null;}catch(Exception ignored){}}JSONArray kids=sub==null?new JSONArray():navList(sub,path,depth+1);if(r!=null||kids.length()>0)out.put(toc(text(anchor).isEmpty()?"章节":text(anchor),r,kids));}return out;}
    private JSONArray ncxList(Element map,String path,int depth)throws Exception{if(depth>32)throw new IOException("目录嵌套过深");JSONArray out=new JSONArray();for(Element p:children(map,"navPoint")){Element content=null, label=null;for(Element c:children(p,null)){if(name(c).equals("content"))content=c;if(name(c).equals("navLabel"))label=c;}Ref r=null;try{if(content!=null){r=resolve(path,content.getAttribute("src"));if(r!=null&&!isHtml(types.get(r.path)))r=null;}}catch(Exception ignored){}JSONArray kids=ncxList(p,path,depth+1);if(r!=null||kids.length()>0)out.put(toc(text(label).isEmpty()?"章节":text(label),r,kids));}return out;}
    private static boolean navType(Element e,String kind){String t=e.getAttributeNS(EPUB,"type");if(t.isEmpty())t=e.getAttribute("epub:type");return Arrays.asList(t.trim().split("\\s+")).contains(kind);}
    private JSONArray navigationToc(Element navDoc,String nav,String ncx)throws Exception{JSONArray toc=new JSONArray();if(navDoc!=null){Element fallback=null;for(Element n:descendants(navDoc,"nav")){if(navType(n,"toc")){Element ol=first(n,"ol");if(ol!=null)toc=navList(ol,nav,0);break;}if(fallback==null&&!navType(n,"page-list")&&!navType(n,"landmarks"))fallback=n;}if(toc.length()==0&&fallback!=null){Element ol=first(fallback,"ol");if(ol!=null)toc=navList(ol,nav,0);}}if(toc.length()==0&&ncx!=null){Element n=first(xml(ncx),"navMap");if(n!=null)toc=ncxList(n,ncx,0);}return toc;}
    private void addNavigation(JSONArray list,Set<String> seen,String base,String href,String label,String type,Set<String> spinePaths)throws Exception{
        if(list.length()>=16384||label.isEmpty()||label.length()>500||href.length()>8192)return;Ref r;try{r=resolve(base,href);}catch(Exception e){return;}if(r==null||r.frag.length()>1024||!spinePaths.contains(r.path)||!isHtml(types.get(r.path)))return;
        String key=r.path+"\n"+r.frag+"\n"+label;if(!seen.add(key))return;
        JSONObject item=new JSONObject().put("title",label).put("dest",r.path).put("frag",r.frag);if(!type.isEmpty())item.put("type",type);list.put(item);
    }
    private JSONArray extraNavigation(Element navDoc,String nav,Element ncxDoc,String ncx,Element pkg,String opf,Set<String> spinePaths,boolean pages)throws Exception{
        JSONArray out=new JSONArray();Set<String> seen=new HashSet<>();String kind=pages?"page-list":"landmarks";
        if(navDoc!=null)for(Element n:descendants(navDoc,"nav"))if(navType(n,kind))for(Element a:descendants(n,"a"))addNavigation(out,seen,nav,a.getAttribute("href"),text(a),a.getAttributeNS(EPUB,"type"),spinePaths);
        if(out.length()==0&&pages&&ncxDoc!=null){Element list=first(ncxDoc,"pageList");for(Element target:descendants(list,"pageTarget")){Element content=first(target,"content");if(content!=null){String label=text(first(target,"navLabel"));if(label.isEmpty())label=target.getAttribute("value");addNavigation(out,seen,ncx,content.getAttribute("src"),label,target.getAttribute("type"),spinePaths);}}}
        if(out.length()==0&&!pages){Element guide=first(pkg,"guide");for(Element r:children(guide,"reference")){String label=r.getAttribute("title"),type=r.getAttribute("type");addNavigation(out,seen,opf,r.getAttribute("href"),label.isEmpty()?type:label,type,spinePaths);}}
        return out;
    }
    Result parse(InputStream in)throws Exception{return parse(in,"EPUB",null,0,"","");}
    Result parse(InputStream in,String format,String originalKey,long originalSize,String publisher,String publicationDate)throws Exception{
        unzip(in);if(raw.containsKey("META-INF/encryption.xml"))throw new IOException("暂不支持加密或混淆字体的 EPUB");Element container=xml("META-INF/container.xml");Element root=first(container,"rootfile");if(root==null)throw new IOException("未找到 EPUB package");String opf=normalize(root.getAttribute("full-path"));Element pkg=xml(opf);Element md=first(pkg,"metadata"), manifest=first(pkg,"manifest"), spine=first(pkg,"spine");if(manifest==null||spine==null)throw new IOException("EPUB 缺少 manifest/spine");
        String title=text(first(md,"title"));if(title.isEmpty())title="未命名电子书";JSONArray authors=new JSONArray();for(Element e:descendants(md,"creator"))if(!text(e).isEmpty())authors.put(text(e));if(authors.length()==0)authors.put("未知作者");String lang=text(first(md,"language"));String nav=null,ncx=null,cover=null;boolean hasMath=false;
        for(Element item:children(manifest,"item")){Ref r=resolve(opf,item.getAttribute("href"));if(r==null||!raw.containsKey(r.path))continue;String mime=item.getAttribute("media-type");types.put(r.path,mime);ids.put(item.getAttribute("id"),r.path);String props=" "+item.getAttribute("properties")+" ";if(props.contains(" mathml "))hasMath=true;if(props.contains(" nav "))nav=r.path;if(props.contains(" cover-image ")&&safeResource(mime))cover=r.path;if(mime.equals("application/x-dtbncx+xml"))ncx=r.path;}
        if(cover==null)for(Element m:descendants(md,"meta"))if("cover".equals(m.getAttribute("name")))cover=ids.get(m.getAttribute("content"));
        JSONArray order=new JSONArray();Set<String> seen=new HashSet<>();for(Element item:children(spine,"itemref")){String p=ids.get(item.getAttribute("idref"));if(p!=null&&isHtml(types.get(p))&&seen.add(p))order.put(p);}if(order.length()==0)throw new IOException("未找到可阅读的 XHTML 章节");
        // A fixed-layout rendition requires a separate viewport-based engine; do not silently reflow it.
        for(Element m:descendants(md,"meta"))if("rendition:layout".equals(m.getAttribute("property"))&&"pre-paginated".equals(text(m)))throw new IOException("暂不支持固定版式 EPUB（pre-paginated）");
        for(Element item:children(spine,"itemref"))if(Arrays.asList(item.getAttribute("properties").trim().split("\\s+")).contains("rendition:layout-pre-paginated"))throw new IOException("暂不支持含固定版式页面的 EPUB");
        Element extraNavDoc=nav==null?null:xml(nav),extraNcxDoc=null;
        if(ncx!=null)try{extraNcxDoc=xml(ncx);}catch(Exception ignored){/* NCX is optional when EPUB 3 provides a valid TOC. */}
        JSONArray pages=extraNavigation(extraNavDoc,nav,extraNcxDoc,ncx,pkg,opf,seen,true),landmarks=extraNavigation(extraNavDoc,nav,extraNcxDoc,ncx,pkg,opf,seen,false);
        JSONObject pageAnchors=new JSONObject();for(int i=0;i<pages.length();i++){JSONObject row=pages.getJSONObject(i);String dest=row.getString("dest");JSONArray rows=pageAnchors.optJSONArray(dest);if(rows==null){rows=new JSONArray();pageAnchors.put(dest,rows);}rows.put(new JSONObject().put("index",i).put("frag",row.getString("frag")));}
        // Preserve the legacy hash before releasing raw entries. Keep only the navigation DOM.
        String key=originalKey==null?legacyHash:originalKey;
        Element navDoc=null;long total=0,spineLen=0;ReadingStats.Amount statsCount=new ReadingStats.Amount();
        // Retain the full converter for small books and books without a usable TOC.
        long htmlBytes=0;for(String p:seen)htmlBytes+=raw.get(p).size;
        JSONArray earlyToc=null;
        if(requestDeferred&&cache!=null&&"EPUB".equals(format)&&(order.length()>=24||htmlBytes>=4L*1024*1024)){
            earlyToc=navigationToc(extraNavDoc,nav,ncx);
            if(earlyToc.length()==0){tocId=0;tocMap=new JSONObject();}
        }
        boolean deferred=earlyToc!=null&&earlyToc.length()>0;
        LazySession lazy=deferred?new LazySession():null;
        // Keep manifest order and all legacy metadata. At most two small chapter conversions overlap.
        List<Map.Entry<String,String>> entries=new ArrayList<>(types.entrySet());ExecutorService pool=null;Future<Chapter> ahead=null;int aheadIndex=-1;
        try{
        for(int i=0;i<entries.size();i++){
            Map.Entry<String,String> ent=entries.get(i);String p=ent.getKey(),mime=ent.getValue();Resource resource=raw.get(p);
            JSONObject info=new JSONObject().put("is_virtualized",false).put("mimetype",mime).put("is_html",isHtml(mime));long size;
            if(isHtml(mime)&&deferred){
                // Size is unknown until conversion; flow fetch enforces actual byte/node limits.
                routes.put("/book/"+p,new LazyResource(lazy,p,resource,mime));raw.remove(p);
                info.put("length",1).put("has_maths",false).put("anchor_map",new JSONArray());size=0;
            }else if(isHtml(mime)){
                Chapter c;
                if(aheadIndex==i){c=awaitChapter(ahead);ahead=null;aheadIndex=-1;}
                else if(parallel&&parallelRoom()&&i+1<entries.size()&&smallChapter(ent)&&smallChapter(entries.get(i+1))){
                    if(pool==null)pool=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"shuheng-epub-chapter");t.setDaemon(true);return t;});
                    final String q=entries.get(i+1).getKey();final Resource next=raw.get(q);final boolean navNext=q.equals(nav),spineNext=seen.contains(q);
                    ahead=pool.submit(()->isolatedChapter(q,next,navNext,spineNext));aheadIndex=i+1;c=isolatedChapter(p,resource,p.equals(nav),seen.contains(p));
                }else c=convertChapter(p,p.equals(nav),seen.contains(p));
                mergeChapter(c);if(c.nav!=null)navDoc=c.nav;chapterTitles.put(p,c.title);total+=c.len;if(seen.contains(p)){spineLen+=c.len;statsCount.add(c.stats);}info.put("length",c.len).put("has_maths",false).put("anchor_map",c.anchors);add("/book/"+p,mime,c.data);size=c.data.length;
                raw.remove(p);if(resource.file!=null)resource.file.delete();
            }else if(safeResource(mime)){addResource("/book/"+p,resource.withMime(mime));size=resource.size;}
            else {if(!p.equals(ncx))discardRaw(p);continue;}
            info.put("size",size);fileInfo.put(p,info);if(!p.equals(ncx))discardRaw(p);
        }
        }finally{if(ahead!=null)ahead.cancel(true);if(pool!=null)pool.shutdownNow();}
        JSONArray toc=deferred?earlyToc:navigationToc(extraNavDoc,nav,ncx);if(toc.length()==0)for(int i=0;i<order.length();i++){String p=order.getString(i);String label=chapterTitles.getOrDefault(p,"");if(label.isEmpty())label="第 "+(i+1)+" 节";toc.put(toc(label,new Ref(p,""),new JSONArray()));}
        for(String p:new ArrayList<>(raw.keySet()))discardRaw(p);JSONObject tree=new JSONObject().put("title",JSONObject.NULL).put("dest",JSONObject.NULL).put("frag",JSONObject.NULL).put("children",toc).put("id",tocId++);
        
        JSONObject m=new JSONObject().put("version",1).put("toc",tree).put("book_format",format).put("spine",order).put("link_uid",uid).put("book_hash",new JSONObject().put("size",originalKey==null?expanded:originalSize).put("mtime",0).put("hash",key)).put("is_comic",false).put("raster_cover_name",cover!=null&&fileInfo.has(cover)?cover:JSONObject.NULL).put("title_page_name",JSONObject.NULL).put("has_maths",hasMath).put("total_length",Math.max(1,total)).put("spine_length",Math.max(1,spineLen)).put("sh_stats_chars",statsCount.chars).put("sh_stats_words",statsCount.words).put("toc_anchor_map",tocMap).put("landmarks",landmarks).put("link_to_map",links).put("page_progression_direction",Arrays.asList("rtl","ltr").contains(spine.getAttribute("page-progression-direction"))?spine.getAttribute("page-progression-direction"):JSONObject.NULL).put("page_list",pages).put("page_list_anchor_map",pageAnchors).put("has_smil",false).put("files",fileInfo);
        if(deferred)m.put("sh_lazy_epub",true);
        JSONObject meta=new JSONObject().put("title",title).put("authors",authors).put("languages",new JSONArray().put(lang.isEmpty()?"und":lang)).put("uuid",key).put("last_modified","2026-01-01T00:00:00+00:00");if(!publisher.isEmpty())meta.put("publisher",publisher);if(!publicationDate.isEmpty())meta.put("publication_date",publicationDate);add("/manifest","application/json",bytes(new JSONArray().put(m).put(meta)));add("/book-info.js","text/javascript",bytes("window.portBook="+new JSONObject().put("key",key).put("title",title).toString()+";"));return deferred?new Result(routes,title,key,cache,lazy::close,true):new Result(routes,title,key,cache);
    }
}
