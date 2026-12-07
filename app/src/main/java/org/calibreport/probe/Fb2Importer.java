package org.calibreport.probe;

import org.w3c.dom.*;
import org.xml.sax.InputSource;
import javax.xml.parsers.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/** Bounded FB2-to-XHTML adapter; source and intermediate entries are disk backed. */
final class Fb2Importer {
    static final int MAX=128*1024*1024, MAX_NODES=100000, MAX_DEPTH=48;
    static final long LEGACY_CHARS=12L*1024*1024, LARGE_CHARS=64L*1024*1024;
    static final String NS="http://www.gribuser.ru/xml/fictionbook/2.0";
    static final String XLINK="http://www.w3.org/1999/xlink";
    static final Pattern ENCODING=Pattern.compile("(?i)^\\s*<\\?xml\\s+[^?]*?encoding\\s*=\\s*['\"]([^'\"]+)['\"]");
    static final Set<String> ENCODINGS=new HashSet<>(Arrays.asList("UTF-8","UTF-16","UTF-16LE","UTF-16BE","WINDOWS-1251","CP1251","WINDOWS-1252","KOI8-R","ISO-8859-5","GB18030","GBK"));
    static final String HEAD="<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>";
    final List<Chapter> chapters=new ArrayList<>();
    final Map<String,String> links=new LinkedHashMap<>(), images=new LinkedHashMap<>();
    final Set<String> noteTargets=new HashSet<>();
    boolean noteBody;
    final Map<String,File> files=new LinkedHashMap<>();
    final AdapterCache work;
    boolean large;
    javax.xml.transform.Transformer spoolTransformer;
    final IdentityHashMap<Element,File> spooled=new IdentityHashMap<>();
    final IdentityHashMap<Element,String> spoolLabels=new IdentityHashMap<>();
    final IdentityHashMap<Element,Integer> spoolSizes=new IdentityHashMap<>();
    Fb2Importer(AdapterCache work){this.work=work;}
    final Map<String,String> imageTypes=new LinkedHashMap<>();
    final IdentityHashMap<Element,String> anchors=new IdentityHashMap<>();
    int idCounter=0; long resourceBytes=0;
    static final class Chapter {final String path,label;final List<Element> nodes;final boolean notes;Chapter(int i,String l,List<Element> n,boolean notes){path="chapter-"+i+".xhtml";label=l;nodes=n;this.notes=notes;}}
    static Reader decoded(File file)throws IOException{
        byte[] raw=new byte[(int)Math.min(file.length(),1024)];try(DataInputStream in=new DataInputStream(new FileInputStream(file))){in.readFully(raw);}
        Charset cs=StandardCharsets.UTF_8;int skip=0;
        if(raw.length>=3&&(raw[0]&255)==239&&(raw[1]&255)==187&&(raw[2]&255)==191)skip=3;
        else if(raw.length>=2&&(raw[0]&255)==255&&(raw[1]&255)==254){cs=StandardCharsets.UTF_16LE;skip=2;}
        else if(raw.length>=2&&(raw[0]&255)==254&&(raw[1]&255)==255){cs=StandardCharsets.UTF_16BE;skip=2;}
        else if(raw.length>=4&&raw[0]==0&&raw[1]=='<')cs=StandardCharsets.UTF_16BE;
        else if(raw.length>=4&&raw[0]=='<'&&raw[1]==0)cs=StandardCharsets.UTF_16LE;
        else {Matcher m=ENCODING.matcher(new String(raw,0,Math.min(raw.length,1024),StandardCharsets.ISO_8859_1));if(m.find()){String n=m.group(1).toUpperCase(Locale.ROOT);if(!ENCODINGS.contains(n))throw new IOException("FB2 字符编码暂不支持: "+n);cs=Charset.forName(n);}}
        InputStream in=new FileInputStream(file);try{for(int i=0;i<skip;i++)if(in.read()==-1)throw new EOFException();return new BufferedReader(new InputStreamReader(in,cs.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)),65536);}catch(Exception ex){in.close();throw ex;}
    }
    // Reject the same forbidden XML declarations before parsing, even if a device parser ignores feature flags.
    static void validateXml(File file)throws IOException{try(Reader r=decoded(file)){char[] b=new char[65536];String tail="";int n;while((n=r.read(b))!=-1){AdapterCache.check();String s=tail+new String(b,0,n);if(s.contains("<!DOCTYPE")||s.contains("<!ENTITY")||s.indexOf(0)>=0)throw new IOException("不支持 FB2 自定义 XML 实体或 DTD");tail=s.substring(Math.max(0,s.length()-9));}}}
    // A lightweight pass distinguishes books formerly rejected for body size from old books
    // containing large embedded images. Legacy-compatible books keep their original chapter path.
    static boolean needsSpool(File raw)throws Exception{
        if(raw.length()<=LEGACY_CHARS)return false;
        validateXml(raw);SAXParserFactory f=SAXParserFactory.newInstance();f.setNamespaceAware(true);org.xml.sax.XMLReader parser=f.newSAXParser().getXMLReader();
        for(String feature:new String[]{"http://xml.org/sax/features/external-general-entities","http://xml.org/sax/features/external-parameter-entities","http://apache.org/xml/features/disallow-doctype-decl"})try{parser.setFeature(feature,feature.endsWith("disallow-doctype-decl"));}catch(org.xml.sax.SAXException ignored){}
        final org.xml.sax.SAXException enough=new org.xml.sax.SAXException("FB2 large body");
        org.xml.sax.helpers.DefaultHandler h=new org.xml.sax.helpers.DefaultHandler(){int depth=0;boolean binary=false;long chars=0;@Override public InputSource resolveEntity(String p,String u)throws org.xml.sax.SAXException{throw new org.xml.sax.SAXException("External entity disabled");}@Override public void startElement(String u,String l,String q,org.xml.sax.Attributes a)throws org.xml.sax.SAXException{if(++depth>MAX_DEPTH+1)throw new org.xml.sax.SAXException("FB2 结构过于复杂");if(depth==2&&"binary".equals(l))binary=true;}@Override public void endElement(String u,String l,String q){if(depth==2)binary=false;depth--;}@Override public void characters(char[] b,int p,int n)throws org.xml.sax.SAXException{try{AdapterCache.check();}catch(IOException ex){throw new org.xml.sax.SAXException(ex);}if(!binary&&(chars+=n)>LEGACY_CHARS)throw enough;}};
        parser.setContentHandler(h);parser.setEntityResolver(h);parser.setErrorHandler(h);try(Reader r=decoded(raw)){parser.parse(new InputSource(r));}catch(org.xml.sax.SAXException ex){if(ex==enough)return true;throw ex;}return false;
    }
    void spool(Element e,int size)throws Exception{
        if(spooled.size()>=20000)throw new IOException("FB2 正文块过多");Element placeholder=e.getOwnerDocument().createElementNS(e.getNamespaceURI(),e.getTagName());String t=tag(e);String l=text("title".equals(t)?e:child(e,"title")).replaceAll("\\s+"," ").trim();spoolLabels.put(placeholder,l.substring(0,Math.min(200,l.length())));
        File part=work.temp();if(spoolTransformer==null){spoolTransformer=javax.xml.transform.TransformerFactory.newInstance().newTransformer();spoolTransformer.setOutputProperty(javax.xml.transform.OutputKeys.OMIT_XML_DECLARATION,"yes");}try(OutputStream out=new BufferedOutputStream(new FileOutputStream(part))){spoolTransformer.transform(new javax.xml.transform.dom.DOMSource(e),new javax.xml.transform.stream.StreamResult(out));}if(part.length()>8L*1024*1024)throw new IOException("FB2 单个正文块过大");spooled.put(placeholder,part);spoolSizes.put(placeholder,size);e.getParentNode().replaceChild(placeholder,e);
    }
    List<Element> load(Chapter c)throws Exception{if(!large)return c.nodes;List<Element> out=new ArrayList<>();DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);DocumentBuilder b=f.newDocumentBuilder();b.setEntityResolver((p,u)->{throw new org.xml.sax.SAXException("External entity disabled");});for(Element e:c.nodes){File part=spooled.get(e);if(part==null)throw new IOException("FB2 正文缓存缺失");try(InputStream in=new FileInputStream(part)){out.add(b.parse(in).getDocumentElement());}}return out;}
    // SAX builds only the ordinary text DOM. Top-level binary data is streamed to a separate file.
    Element parseXml(File raw)throws Exception{
        validateXml(raw);DocumentBuilderFactory df=DocumentBuilderFactory.newInstance();df.setNamespaceAware(true);Document doc=df.newDocumentBuilder().newDocument();
        javax.xml.parsers.SAXParserFactory sf=javax.xml.parsers.SAXParserFactory.newInstance();sf.setNamespaceAware(true);
        org.xml.sax.XMLReader parser=sf.newSAXParser().getXMLReader();
        for(String feature:new String[]{"http://xml.org/sax/features/external-general-entities","http://xml.org/sax/features/external-parameter-entities","http://apache.org/xml/features/disallow-doctype-decl"})try{parser.setFeature(feature,feature.endsWith("disallow-doctype-decl"));}catch(org.xml.sax.SAXException ignored){}
        final class Handler extends org.xml.sax.helpers.DefaultHandler {
            final Deque<Element> stack=new ArrayDeque<>();StringBuilder text=new StringBuilder();int count=0;long chars=0,outerChars=0;int fragmentChars=0,fragmentNodes=0;boolean fragment=false;OutputStream binary;File encoded;Element binaryElement;
            void flush()throws org.xml.sax.SAXException{if(text.length()==0)return;if(!stack.isEmpty()){if(++count>(large?1000000:MAX_NODES)||large&&fragment&&++fragmentNodes>20000)throw new org.xml.sax.SAXException("FB2 结构过于复杂");stack.peek().appendChild(doc.createTextNode(text.toString()));}text.setLength(0);}
            @Override public org.xml.sax.InputSource resolveEntity(String p,String u)throws org.xml.sax.SAXException{throw new org.xml.sax.SAXException("External entity disabled");}
            @Override public void startElement(String uri,String local,String q,org.xml.sax.Attributes attrs)throws org.xml.sax.SAXException{try{AdapterCache.check();if(binary!=null)throw new IOException("FB2 binary 包含嵌套元素");flush();if(++count>(large?1000000:MAX_NODES)||stack.size()>MAX_DEPTH)throw new IOException("FB2 结构过于复杂");if(large&&stack.size()==2&&"body".equals(tag(stack.peek()))){fragment=true;fragmentChars=0;fragmentNodes=0;}if(large&&fragment&&++fragmentNodes>20000)throw new IOException("FB2 单个正文块结构过于复杂");Element e=doc.createElementNS(uri.isEmpty()?null:uri,q.isEmpty()?local:q);for(int i=0;i<attrs.getLength();i++){String u=attrs.getURI(i),name=attrs.getQName(i);if(large){int n=name.length()+attrs.getValue(i).length();if(fragment){if((fragmentChars+=n)>2*1024*1024)throw new IOException("FB2 单个正文块过大");}else if((outerChars+=n)>2L*1024*1024)throw new IOException("FB2 元数据过大");}e.setAttributeNS(u.isEmpty()?null:u,name.isEmpty()?attrs.getLocalName(i):name,attrs.getValue(i));}if(stack.isEmpty())doc.appendChild(e);else stack.peek().appendChild(e);stack.push(e);if(stack.size()==2&&"binary".equals(local)){encoded=work.temp();binary=new BufferedOutputStream(new FileOutputStream(encoded));binaryElement=e;}}catch(Exception ex){throw new org.xml.sax.SAXException(ex);}}
            @Override public void characters(char[] c,int start,int n)throws org.xml.sax.SAXException{try{AdapterCache.check();if(binary!=null){for(int i=start;i<start+n;i++){char v=c[i];if(v==' '||v=='\t'||v=='\r'||v=='\n'||v=='\f'||v=='\u000b')continue;binary.write(v<=127?v:0);}}else{if((chars+=n)>(large?LARGE_CHARS:LEGACY_CHARS))throw new IOException("FB2 正文字符超限");if(large){if(fragment){if((fragmentChars+=n)>2*1024*1024)throw new IOException("FB2 单个正文块过大");}else if((outerChars+=n)>2L*1024*1024)throw new IOException("FB2 元数据或正文间空白过大");}text.append(c,start,n);}}catch(IOException ex){throw new org.xml.sax.SAXException(ex);}}
            @Override public void endElement(String uri,String local,String q)throws org.xml.sax.SAXException{try{if(binary!=null&&stack.peek()==binaryElement){binary.close();binary=null;readImage(binaryElement,encoded);encoded.delete();encoded=null;binaryElement=null;}else flush();Element e=stack.pop();if(large&&fragment&&stack.size()==2&&"body".equals(tag(stack.peek()))){spool(e,fragmentChars+fragmentNodes*32);fragment=false;}}catch(Exception ex){throw new org.xml.sax.SAXException(ex);}}
        }
        Handler h=new Handler();parser.setContentHandler(h);parser.setEntityResolver(h);parser.setErrorHandler(h);try(Reader reader=decoded(raw)){parser.parse(new InputSource(reader));}finally{if(h.binary!=null)h.binary.close();}
        Element root=doc.getDocumentElement();if(root==null||!"FictionBook".equals(tag(root))||!(NS.equals(root.getNamespaceURI())||root.getNamespaceURI()==null))throw new IOException("不是受支持的 FictionBook 2 文件");return root;
    }
    static String tag(Element e){return e.getLocalName()==null?e.getTagName():e.getLocalName();}
    static List<Element> children(Element e){List<Element> a=new ArrayList<>();if(e!=null)for(Node n=e.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element)a.add((Element)n);return a;}
    static Element child(Element e,String tag){for(Element c:children(e))if(tag(c).equals(tag))return c;return null;}
    static String text(Element e){return e==null?"":e.getTextContent().trim();}
    static String esc(String s){return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");}
    static String href(Element e){String h=e.getAttributeNS(XLINK,"href");if(h.isEmpty())h=e.getAttribute("href");return h;}
    static String key(byte[] raw)throws Exception{MessageDigest d=MessageDigest.getInstance("SHA-256");d.update("shuheng:fb2:v1\0".getBytes(StandardCharsets.UTF_8));StringBuilder s=new StringBuilder();for(byte b:d.digest(raw))s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    void readImage(Element e,File encoded)throws IOException{
        String id=e.getAttribute("id"),mime=e.getAttribute("content-type").toLowerCase(Locale.ROOT);if(id.isEmpty()||images.containsKey(id))return;
        String ext;switch(mime){case "image/jpeg":case "image/jpg":mime="image/jpeg";ext="jpg";break;case "image/png":ext="png";break;case "image/gif":ext="gif";break;case "image/webp":ext="webp";break;default:return;}
        if(images.size()>=512)throw new IOException("FB2 图片数量超限");
        // The stream decoder stops at padding; check the whole encoded input first, like decode(byte[]).
        long length=0;int padding=0;try(InputStream in=new BufferedInputStream(new FileInputStream(encoded))){int c;while((c=in.read())!=-1){if((++length&65535)==0)AdapterCache.check();if(c=='='){if(++padding>2)return;}else if(padding!=0||!(c>='A'&&c<='Z'||c>='a'&&c<='z'||c>='0'&&c<='9'||c=='+'||c=='/'))return;}}
        if(padding>0&&(length%4!=0||(length-padding)%4!=4-padding)||padding==0&&length%4==1)return;
        File data=work.temp();long n=0;boolean valid=true;
        try(InputStream in=Base64.getDecoder().wrap(new BufferedInputStream(new FileInputStream(encoded)));OutputStream out=new FileOutputStream(data)){byte[] buf=new byte[65536];while(true){AdapterCache.check();int k;try{k=in.read(buf);}catch(IOException invalid){valid=false;break;}if(k==-1)break;if(k>8L*1024*1024-n)throw new IOException("FB2 单张图片超过 8 MiB");out.write(buf,0,k);n+=k;}}
        if(!valid){data.delete();return;}resourceBytes+=n;if(resourceBytes>MAX)throw new IOException("FB2 图片总量超限");String path="image-"+(images.size()+1)+"."+ext;images.put(id,path);imageTypes.put(path,mime);files.put(path,data);
    }
    String label(Element e,String fallback){String t=spoolLabels.get(e);if(t==null)t=spoolLabels.get(child(e,"title"));if(t==null)t=text(child(e,"title")).replaceAll("\\s+"," ").trim();return t.isEmpty()?fallback:t.substring(0,Math.min(200,t.length()));}
    void addChapter(List<Element> group,String label)throws IOException{if(group.isEmpty())return;if(chapters.size()>=(large?4096:1000))throw new IOException("FB2 章节数量超限");chapters.add(new Chapter(chapters.size()+1,label,new ArrayList<>(group),noteBody));}
    void group(List<Element> group,String label)throws IOException{if(!large){addChapter(group,label);return;}List<Element> chunk=new ArrayList<>();int size=0;for(Element e:group){int n=spoolSizes.getOrDefault(e,0);if(!chunk.isEmpty()&&(size+n>512000||chunk.size()>=256)){addChapter(chunk,label);chunk.clear();size=0;}chunk.add(e);size+=n;}addChapter(chunk,label);}
    void split(Element root)throws IOException{
        for(Element body:children(root))if(tag(body).equals("body")){
            String name=body.getAttribute("name");noteBody=Arrays.asList("notes","comments").contains(name.trim().toLowerCase(Locale.ROOT));String fallback=name.isEmpty()?"正文":name;List<Element> intro=new ArrayList<>();
            for(Element e:children(body)){if(tag(e).equals("section")){group(intro,label(body,fallback));intro.clear();group(Collections.singletonList(e),label(e,"第 "+(chapters.size()+1)+" 节"));}else intro.add(e);}
            group(intro,label(body,fallback));
        }
        if(chapters.isEmpty())throw new IOException("FB2 没有可阅读正文");
    }
    void index(Element e,String path,boolean notes)throws IOException{String id=e.getAttribute("id");if(!id.isEmpty()||tag(e).equals("section")){String a="fb2-"+(++idCounter);anchors.put(e,a);if(!id.isEmpty()){if(large&&(id.length()>1024||links.size()>=20000&&!links.containsKey(id)))throw new IOException("FB2 内链过多或过长");if(links.putIfAbsent(id,path+"#"+a)==null&&notes)noteTargets.add(id);}}for(Element c:children(e))index(c,path,notes);}
    static String htmlTag(String t){switch(t){case "section":return "section";case "title":return "div";case "subtitle":return "h3";case "p":case "v":case "text-author":case "date":return "p";case "strong":return "strong";case "emphasis":return "em";case "strikethrough":return "s";case "sub":case "sup":case "code":return t;case "cite":case "epigraph":return "blockquote";case "poem":case "stanza":case "annotation":return "div";case "table":case "tr":case "td":case "th":return t;case "a":return "a";default:return "span";}}
    void render(Element e,StringBuilder out,boolean notes){String t=tag(e),a=anchors.get(e),attr=a==null?"":" id=\""+a+"\"";
        if(t.equals("binary")||t.equals("script")||t.equals("stylesheet"))return;
        if(t.equals("image")){String h=href(e),p=h.startsWith("#")?images.get(h.substring(1)):null;if(p!=null)out.append("<img").append(attr).append(" src=\"").append(p).append("\" alt=\"").append(esc(e.getAttribute("alt"))).append("\" style=\"max-width:100%;height:auto\"/>");else if(a!=null)out.append("<span").append(attr).append("/>");return;}
        if(t.equals("empty-line")){out.append("<p").append(attr).append(">&#160;</p>");return;}
        String h=htmlTag(t);if(t.equals("a")){String ref=href(e),dest=ref.startsWith("#")?links.get(ref.substring(1)):null;if(dest==null)h="span";else {attr+=" href=\""+esc(dest)+"\"";if("note".equalsIgnoreCase(e.getAttribute("type").trim())||!notes&&noteTargets.contains(ref.substring(1)))attr+=" role=\"doc-noteref\"";}}
        if(notes&&t.equals("section")&&a!=null)attr+=" role=\"doc-footnote\"";
        if(t.equals("title"))attr+=" style=\"font-weight:bold;font-size:1.35em;text-align:center;margin:1em 0\"";
        if(t.equals("v"))attr+=" style=\"margin:0;text-indent:0\"";
        if(t.equals("stanza"))attr+=" style=\"margin:0.8em 0\"";
        if(t.equals("text-author"))attr+=" style=\"text-align:right;font-style:italic\"";
        if(h.equals("td")||h.equals("th"))for(String k:new String[]{"colspan","rowspan"}){String v=e.getAttribute(k);if(v.matches("[1-9][0-9]?") )attr+=" "+k+"=\""+v+"\"";}
        out.append('<').append(h).append(attr).append('>');for(Node n=e.getFirstChild();n!=null;n=n.getNextSibling()){if(n instanceof Element)render((Element)n,out,notes);else if(n.getNodeType()==Node.TEXT_NODE||n.getNodeType()==Node.CDATA_SECTION_NODE)out.append(esc(n.getNodeValue()));}out.append("</").append(h).append('>');
    }
    void navSection(Element e,String path,StringBuilder nav,int depth){if(depth>30)return;List<Element> nested=new ArrayList<>();for(Element c:children(e))if(tag(c).equals("section"))nested.add(c);String id=anchors.get(e);nav.append("<li><a href=\"").append(path).append('#').append(id).append("\">").append(esc(label(e,"小节"))).append("</a>");if(!nested.isEmpty()){nav.append("<ol>");for(Element c:nested)navSection(c,path,nav,depth+1);nav.append("</ol>");}nav.append("</li>");}
    void put(String path,String value)throws IOException{File f=work.temp();try(Writer w=new OutputStreamWriter(new FileOutputStream(f),StandardCharsets.UTF_8)){w.write(value);}files.put(path,f);}
    File packageBook(Element root,String title,List<String> authors,String lang,String cover)throws Exception{
        StringBuilder nav=new StringBuilder(HEAD+"目录</title></head><body><nav xmlns:epub=\"http://www.idpf.org/2007/ops\" epub:type=\"toc\"><ol>");StringBuilder manifest=new StringBuilder(),spine=new StringBuilder();int n=0;
        for(Chapter c:chapters){for(Element e:load(c))index(e,c.path,c.notes);if(large)anchors.clear();}if(large)idCounter=0;
        for(Chapter c:chapters){List<Element> elements=load(c);if(large)for(Element e:elements)index(e,c.path,c.notes);StringBuilder page=new StringBuilder(HEAD+esc(c.label)+"</title></head><body>");for(Element e:elements)render(e,page,c.notes);page.append("</body></html>");if(large&&page.length()>4*1024*1024)throw new IOException("FB2 单节转换后过大");put(c.path,page.toString());String id="ch"+(++n);manifest.append("<item id=\"").append(id).append("\" href=\"").append(c.path).append("\" media-type=\"application/xhtml+xml\"/>");spine.append("<itemref idref=\"").append(id).append("\"/>");if(elements.size()==1&&tag(elements.get(0)).equals("section"))navSection(elements.get(0),c.path,nav,0);else nav.append("<li><a href=\"").append(c.path).append("\">").append(esc(c.label)).append("</a></li>");if(large){anchors.clear();if(nav.length()>2*1024*1024)throw new IOException("FB2 目录过大");}}
        nav.append("</ol></nav></body></html>");put("nav.xhtml",nav.toString());manifest.append("<item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/>");int img=0;for(Map.Entry<String,String> e:imageTypes.entrySet())manifest.append("<item id=\"img").append(++img).append("\" href=\"").append(e.getKey()).append("\" media-type=\"").append(e.getValue()).append('"').append(e.getKey().equals(cover)?" properties=\"cover-image\"":"").append("/>");
        StringBuilder opf=new StringBuilder("<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\"><metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>"+esc(title)+"</dc:title><dc:language>"+esc(lang)+"</dc:language>");for(String author:authors)opf.append("<dc:creator>").append(esc(author)).append("</dc:creator>");opf.append("</metadata><manifest>").append(manifest).append("</manifest><spine>").append(spine).append("</spine></package>");put("book.opf",opf.toString());put("META-INF/container.xml","<container xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles><rootfile full-path=\"book.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>");
        long total=0;File zip=work.temp();try(ZipOutputStream z=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zip)))){for(Map.Entry<String,File> e:files.entrySet()){total+=e.getValue().length();if(total>256L*1024*1024||e.getValue().length()>EpubImporter.ENTRY_LIMIT)throw new IOException("FB2 中间渲染数据过大");AdapterCache.zipFile(z,e.getKey(),e.getValue());}}return zip;
    }
    static EpubImporter.Result parse(InputStream in,String name)throws Exception{return parseCached(in,name,new File(System.getProperty("java.io.tmpdir")));}
    static EpubImporter.Result parseCached(InputStream in,String name,File parent)throws Exception{try(AdapterCache work=new AdapterCache(parent)){
        return parseSource(work,work.source(in,"FB2",MAX),name,parent,"FB2");}}
    static EpubImporter.Result parseSource(AdapterCache work,AdapterCache.Source src,String name,File parent,String format)throws Exception{
        Fb2Importer f=new Fb2Importer(work);f.large=needsSpool(src.file);Element root=f.parseXml(src.file),desc=child(root,"description"),info=child(desc,"title-info"),pub=child(desc,"publish-info");String title=text(child(info,"book-title"));if(title.isEmpty()){title=name==null?"":name.replaceFirst("(?i)\\.fb2$","");if(title.trim().isEmpty())title="未命名电子书";}List<String> authors=new ArrayList<>();for(Element e:children(info))if(tag(e).equals("author")){List<String> parts=new ArrayList<>();for(String k:new String[]{"first-name","middle-name","last-name"}){String p=text(child(e,k));if(!p.isEmpty())parts.add(p);}String author=parts.isEmpty()?text(child(e,"nickname")):String.join(" ",parts);if(!author.isEmpty())authors.add(author);}
        String lang=text(child(info,"lang"));if(lang.isEmpty())lang="und";f.split(root);Element ci=child(child(info,"coverpage"),"image");String h=ci==null?"":href(ci);String cover=h.startsWith("#")?f.images.get(h.substring(1)):null;String date=text(child(pub,"year"));if(date.isEmpty()){Element de=child(info,"date");date=de==null?"":de.getAttribute("value");if(date.isEmpty())date=text(de);}
        File zip=f.packageBook(root,title,authors,lang,cover);return work.finish(zip,parent,format,src,text(child(pub,"publisher")),date);
    }
}
