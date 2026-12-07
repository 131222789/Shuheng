"""Run the actual Java EPUB converter on ZIP fixtures, using a small org.json writer fixture.
No Android device or Android org.json implementation is involved.
"""
from pathlib import Path
import json, subprocess, tempfile, zipfile
root=Path(__file__).resolve().parents[2]; java=root/'app/src/main/java/org/calibreport/probe'
# EpubImporter builds JSON but does not parse it. This fixture implements only its writer API.
classes={
'org/json/JSONException.java': 'package org.json; public class JSONException extends Exception {public JSONException(String s){super(s);}}',
'org/json/JSONObject.java': r'''package org.json; import java.util.*;
public class JSONObject {public static final Object NULL=new Object(); final Map<String,Object> m=new LinkedHashMap<>();
public JSONObject put(String k,Object v){m.put(k,v);return this;} public boolean has(String k){return m.containsKey(k);} public String getString(String k){return (String)m.get(k);} public String optString(String k,String d){Object v=m.get(k);return v==null||v==NULL?d:String.valueOf(v);} public JSONObject optJSONObject(String k){return m.get(k) instanceof JSONObject?(JSONObject)m.get(k):null;} public JSONArray optJSONArray(String k){return m.get(k) instanceof JSONArray?(JSONArray)m.get(k):null;}
static String quote(String s){StringBuilder b=new StringBuilder("\"");for(char c:s.toCharArray()){if(c=='"'||c=='\\')b.append('\\').append(c);else if(c<32)b.append(String.format("\\u%04x",(int)c));else b.append(c);}return b.append('"').toString();}
static String value(Object o){return o==null||o==NULL?"null":o instanceof String?quote((String)o):o.toString();}
public String toString(){StringJoiner j=new StringJoiner(",","{","}");m.forEach((k,v)->j.add(quote(k)+":"+value(v)));return j.toString();}}''',
'org/json/JSONArray.java': '''package org.json; import java.util.*; public class JSONArray{final List<Object> a=new ArrayList<>();public JSONArray(){}public JSONArray(Collection<?> c){a.addAll(c);}public JSONArray put(Object v){a.add(v);return this;}public int length(){return a.size();}public JSONObject getJSONObject(int i){return (JSONObject)a.get(i);}public String getString(int i){return (String)a.get(i);}public String toString(){StringJoiner j=new StringJoiner(",","[","]");a.forEach(o->j.add(JSONObject.value(o)));return j.toString();}}''',
'org/calibreport/probe/Rc613Fixture.java': '''package org.calibreport.probe; import java.io.*;import java.nio.file.*;import java.nio.charset.StandardCharsets;
public class Rc613Fixture {public static void main(String[] args)throws Exception{if(!ReaderEnginePolicy.compatible(false,"rtl",true,false)||ReaderEnginePolicy.compatible(true,"ltr",false,false)||ReaderEnginePolicy.compatible(false,"rtl",false,true)||!ReaderEnginePolicy.chapterCompatible(true,false,12L*1024*1024)||ReaderEnginePolicy.chapterCompatible(true,false,12L*1024*1024+1)||ReaderEnginePolicy.chapterCompatible(false,false,1)||ReaderEnginePolicy.chapterCompatible(true,true,1))throw new AssertionError("policy");
try(InputStream in=Files.newInputStream(Path.of(args[0]))){try(EpubImporter.Result book=args[2].equals("lazy")?EpubImporter.parsePreviewCached(in,new File(args[3])):new EpubImporterTestAccess().parse(in,new File(args[3]))){Files.write(Path.of(args[1],"manifest.json"),book.routes.get("/manifest").read());try(InputStream chapter=book.routes.get("/book/ch0.xhtml").open()){Files.write(Path.of(args[1],"chapter.json"),chapter.readAllBytes());}}catch(IOException e){System.out.println(e.getMessage());System.exit(7);}}}}
class EpubImporterTestAccess{EpubImporter.Result parse(InputStream in,File parent)throws Exception{return EpubImporter.parseCached(in,parent,"EPUB",null,0,"","",false);}}'''
}
X='http://www.w3.org/1999/xhtml'; E='http://www.idpf.org/2007/ops'; M='http://www.w3.org/1998/Math/MathML'
def make(path, kind):
    n=25 if kind=='lazy' else 2
    is2=kind=='epub2'; fixed=kind=='fixed'
    md='<dc:title>Compatibility</dc:title><dc:creator>Test</dc:creator>'+('<meta property="rendition:layout">pre-paginated</meta>' if fixed else '')
    items=''.join(f'<item id="c{i}" href="ch{i}.xhtml" media-type="application/xhtml+xml"'+(' properties="mathml"' if i==0 and not is2 else '')+'/>' for i in range(n))
    items+= '<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>' if is2 else '<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>'
    spine=''.join(f'<itemref idref="c{i}"/>' for i in range(n)); guide='<guide><reference type="text" title="正文" href="ch0.xhtml#start"/></guide>' if is2 else ''
    opf=f'<package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="{"2.0" if is2 else "3.0"}"><metadata>{md}</metadata><manifest>{items}</manifest><spine page-progression-direction="{"ltr" if kind=="lazy" else "rtl"}">{spine}</spine>{guide}</package>'
    with zipfile.ZipFile(path,'w') as z:
        z.writestr('META-INF/container.xml','<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="book.opf"/></rootfiles></container>');z.writestr('book.opf',opf)
        for i in range(n):z.writestr(f'ch{i}.xhtml',f'<html xmlns="{X}" xmlns:m="{M}"><head><title>C{i}</title><style>body {{writing-mode:vertical-rl}}</style></head><body><p id="start">段落 <m:math display="block"><m:mfrac><m:mi>x</m:mi><m:mn>2</m:mn></m:mfrac><m:annotation-xml><script xmlns="{X}">bad</script></m:annotation-xml></m:math> end</p><p id="p2">target</p></body></html>')
        if is2:z.writestr('toc.ncx','<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/"><navMap><navPoint><navLabel><text>Chapter</text></navLabel><content src="ch0.xhtml"/></navPoint></navMap><pageList><pageTarget value="12"><navLabel><text>12</text></navLabel><content src="ch0.xhtml#p2"/></pageTarget></pageList></ncx>')
        else:z.writestr('nav.xhtml',f'<html xmlns="{X}" xmlns:epub="{E}"><head/><body><nav epub:type="page-list"><ol><li><a href="ch0.xhtml#p2">12</a></li><li><a href="https://example.com/">bad</a></li><li><a href="nav.xhtml">not-spine</a></li></ol></nav><nav epub:type="landmarks"><ol><li><a epub:type="bodymatter" href="ch0.xhtml#start">正文</a></li></ol></nav><nav epub:type="toc"><ol><li><a href="ch0.xhtml">Chapter</a></li></ol></nav></body></html>')
with tempfile.TemporaryDirectory() as d:
    d=Path(d)
    for name,source in classes.items():f=d/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(source,encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(d),*[str(d/k) for k in classes],*[str(java/n) for n in ['EpubImporter.java','AdapterCache.java','ReadingStats.java','BookLimits.java','ReaderEnginePolicy.java']]],check=True)
    for kind in ['epub3','epub2','lazy','fixed']:
        path=d/(kind+'.epub');make(path,kind);out=d/kind;out.mkdir();cache=out/'cache';cache.mkdir()
        r=subprocess.run(['java','-cp',str(d),'org.calibreport.probe.Rc613Fixture',str(path),str(out),'lazy' if kind=='lazy' else 'full',str(cache)],capture_output=True,text=True)
        if kind=='fixed':assert r.returncode==7 and 'pre-paginated' in r.stdout,(r.stdout,r.stderr);continue
        assert r.returncode==0,(r.stdout,r.stderr)
        m=json.loads((out/'manifest.json').read_text())[0];c=json.loads((out/'chapter.json').read_text());
        assert m['page_list']==[{'title':'12','dest':'ch0.xhtml','frag':'p2'}],m['page_list'];assert m['landmarks'][0]['dest']=='ch0.xhtml' and m['landmarks'][0]['frag']=='start';assert m['toc']['children'][0]['title']=='Chapter';assert m['page_list_anchor_map']['ch0.xhtml'][0]['frag']=='p2'
        assert m['page_progression_direction']==('rtl' if kind!='lazy' else 'ltr')
        assert bool(m.get('sh_lazy_epub'))==(kind=='lazy')
        math=c['tree']['c'][1]['c'][0]['c'][0];assert math['m']==1 and math['n']=='math' and math['c'][0]['n']=='mfrac';assert 'bad' not in json.dumps(c)
        print('PASS actual Java EPUB conversion:',kind)
print('PASS declared fixed-layout rejection and native 12 MiB boundary')
