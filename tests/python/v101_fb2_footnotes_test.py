"""Actual FB2 Java conversion and two browser panes; Android WebView not emulated."""
from pathlib import Path
import ast, json, os, re, subprocess, tempfile
from playwright.sync_api import sync_playwright, expect
root=Path(__file__).resolve().parents[2]; java=root/'app/src/main/java/org/calibreport/probe'
# Reuse the small JSON writer fixtures from the EPUB converter test without executing it.
module=ast.parse((Path(__file__).with_name('rc613_epub_compatibility_test.py')).read_text())
classes=next(ast.literal_eval(n.value) for n in module.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='classes' for t in n.targets))
classes={k:v for k,v in classes.items() if k.startswith('org/json/')}
classes['org/calibreport/probe/BookLibrary.java']='package org.calibreport.probe; final class BookLibrary{static long fileLimit(String f){return 128L*1024*1024;}}'
classes['org/calibreport/probe/Fb2NoteFixture.java']='''package org.calibreport.probe;
import java.io.*;import java.nio.file.*;import java.util.*;import java.security.*;
public class Fb2NoteFixture {
 static void dump(EpubImporter.Result b,Path out)throws Exception{Files.createDirectories(out);Files.write(out.resolve("manifest.json"),b.routes.get("/manifest").read());for(var e:b.routes.entrySet())if(e.getKey().startsWith("/book/chapter-"))Files.write(out.resolve(e.getKey().substring(6)+".json"),e.getValue().read());}
 public static void main(String[] args)throws Exception{Path src=Path.of(args[0]),out=Path.of(args[1]);File cache=out.toFile();Files.createDirectories(out);byte[] bytes=Files.readAllBytes(src);String key=Fb2Importer.key(bytes);ReaderDiskCache disk=new ReaderDiskCache(cache,64L*1024*1024,32L*1024*1024,0,8);int[] count={0};ReaderDiskCache.Parser parser=in->{count[0]++;return Fb2Importer.parseCached(in,"notes.fb2",cache);};
 try(EpubImporter.Result b=disk.open(key,"FB2","notes.fb2",()->new ByteArrayInputStream(bytes),parser,System.out::println)){if(!key.equals(b.key))throw new AssertionError("identity");dump(b,out.resolve("normal"));}
 try(EpubImporter.Result b=disk.open(key,"FB2","notes.fb2",()->new ByteArrayInputStream(bytes),parser,System.out::println)){if(count[0]!=1)throw new AssertionError("cache reuse");}
 // Emulate a valid old cache header without changing any other bytes.
 Path dir=out.resolve("reader-cache-v1").resolve(key),idx=dir.resolve("index.bin");byte[] old=Files.readAllBytes(idx);ByteArrayInputStream bin=new ByteArrayInputStream(old);DataInputStream in=new DataInputStream(bin);String magic=in.readUTF();if(!magic.equals("shuheng-reader-fb2-cache-v3"))throw new AssertionError(magic);ByteArrayOutputStream replacement=new ByteArrayOutputStream();DataOutputStream w=new DataOutputStream(replacement);w.writeUTF("shuheng-reader-cache-v2");w.write(bin.readAllBytes());w.close();byte[] legacy=replacement.toByteArray();Files.write(idx,legacy);Files.write(dir.resolve("index.sha256"),MessageDigest.getInstance("SHA-256").digest(legacy));
 try(EpubImporter.Result b=disk.open(key,"FB2","notes.fb2",()->new ByteArrayInputStream(bytes),parser,System.out::println)){if(count[0]!=2||!key.equals(b.key))throw new AssertionError("old cache not replaced");}
 try(AdapterCache work=new AdapterCache(cache)){AdapterCache.Source source=work.source(new ByteArrayInputStream(bytes),"FB2.ZIP",Fb2Importer.MAX);try(EpubImporter.Result b=Fb2Importer.parseSource(work,source,"notes.fb2",cache,"FB2.ZIP")){dump(b,out.resolve("zip-adapter"));}}
 // Exercise the same spooling path as oversized FB2s without allocating a huge book.
 try(AdapterCache work=new AdapterCache(cache)){AdapterCache.Source source=work.source(new ByteArrayInputStream(bytes),"FB2",Fb2Importer.MAX);Fb2Importer f=new Fb2Importer(work);f.large=true;var xml=f.parseXml(source.file);f.split(xml);File zip=f.packageBook(xml,"Notes",List.of(),"ru",null);try(EpubImporter.Result b=work.finish(zip,cache,"FB2",source,"","")){dump(b,out.resolve("spooled"));}}
 }}'''
fb2='''<?xml version="1.0" encoding="UTF-8"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink"><description><title-info><book-title>Notes test</book-title><lang>ru</lang></title-info></description><body><section id="main"><title><p>Text</p></title><p>First <a l:href="#note1" type="note">[1]</a> and <a l:href="#note2">[2]</a> and <a l:href="#inline-note" type="note">[3]</a> and <a l:href="#other">普通链接</a>.</p></section><section id="other"><title><p>Other</p></title><p>ORDINARY DESTINATION</p><p id="inline-note">INLINE NOTE ONLY.</p></section></body><body name="notes"><section id="note1"><title><p>1</p></title><p>NOTE ONE ONLY. <a l:href="#main">返回</a></p><p>'''+('Long note paragraph. '*100)+'''</p></section><section id="note2"><title><p>2</p></title><p>NOTE TWO ONLY.</p></section></body></FictionBook>'''
def nodes(n):
 yield n
 for c in n.get('c',[]):yield from nodes(c)
def attrs(n):return dict((a[0],a[1]) for a in n.get('a',[]))
def text(n):return n.get('x','')+''.join(text(c)+c.get('l','') for c in n.get('c',[]))
with tempfile.TemporaryDirectory() as temp:
 d=Path(temp);src=d/'notes.fb2';src.write_text(fb2,encoding='utf-8')
 for k,v in classes.items():p=d/k;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(v,encoding='utf-8')
 subprocess.run(['javac','-encoding','UTF-8','-d',str(d),*[str(d/k) for k in classes],*[str(java/n) for n in ['EpubImporter.java','AdapterCache.java','Fb2Importer.java','ReadingStats.java','BookLimits.java','ReaderDiskCache.java']]],check=True)
 out=d/'out';subprocess.run(['java','-cp',str(d),'org.calibreport.probe.Fb2NoteFixture',str(src),str(out)],check=True)
 def converted(kind):
  sub=out/kind; m=json.loads((sub/'manifest.json').read_text());cs={'/book/'+p.name[:-5]:json.loads(p.read_text()) for p in sub.glob('chapter-*.json')};return m,cs
 for kind in ['normal','zip-adapter','spooled']:
  m,cs=converted(kind); ns=list(nodes(cs['/book/chapter-1.xhtml']['tree']));links={text(n):attrs(n) for n in ns if n['n']=='a'}
  assert links['[1]']['role']==links['[2]']['role']==links['[3]']['role']=='doc-noteref';assert 'role' not in links['普通链接'];
  note=next(n for n in nodes(cs['/book/chapter-3.xhtml']['tree']) if n['n']=='section');assert attrs(note)['role']=='doc-footnote';assert 'role' not in next(attrs(n) for n in nodes(note) if n['n']=='a');print('PASS FB2 conversion:',kind)
 m,cs=converted('normal');assets=root/'app/src/main/assets/reader';routes=json.loads((assets/'routes.json').read_text());asset=lambda p:(assets/routes[p]['file']).read_text()
 with sync_playwright() as pw:
  browser=pw.chromium.launch(executable_path=os.environ.get('SHUHENG_CHROMIUM','/usr/bin/chromium'),args=['--no-sandbox']);page=browser.new_page(viewport={'width':1100,'height':800},has_touch=True);page.set_default_timeout(8000);errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
  page.set_content('<body style="margin:0;display:flex"><iframe name="a" style="width:520px;height:680px;border:0"></iframe><iframe name="b" style="width:340px;height:360px;border:0"></iframe></body>');page.evaluate('window.sharedStore=new Map();window.nativeRecords=new Map()')
  for i in range(2):
   pane=page.frame(name='ab'[i]);key='ab'[i]*64;pane.set_content(re.sub(r'<script src="[^"]+"></script>','',asset('/continuous-reader')))
   pane.evaluate('''([key,ref,m,c])=>{const store=parent.sharedStore;Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,String(v)),removeItem:k=>store.delete(k)}});window.ShuhengRecords={read:(k,l)=>parent.nativeRecords.get(k)??'',write:(k,l,v)=>{parent.nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+key+(ref?'&splitReference=1':''):q)}};window.fetch=async path=>new Response(JSON.stringify(path==='/manifest'?m:c[path]),{headers:{'Content-Type':'application/json'}});}''',[key,bool(i),m,cs]);pane.evaluate(asset('/reader-menu.js'));js=asset('/continuous-reader.js');js=js[:js.rindex('})();')]+'''window.noteTest={positionNow,readingEntry,changeCrossMode};})();''';pane.evaluate(js);pane.wait_for_function('window.noteTest?.readingEntry()');page.wait_for_timeout(300)
  a,b=page.frame(name='a'),page.frame(name='b')
  for pane,other in [(a,b),(b,a)]:
   before=pane.evaluate('noteTest.positionNow().chapter');other_before=other.evaluate('noteTest.positionNow().chapter');
   for label,expected,excluded in [('[1]','NOTE ONE ONLY','NOTE TWO ONLY'),('[2]','NOTE TWO ONLY','NOTE ONE ONLY'),('[3]','INLINE NOTE ONLY','ORDINARY DESTINATION')]:
    pane.frame_locator('iframe[data-index="0"]').get_by_text(label,exact=True).click();expect(pane.locator('#flow-footnote-overlay')).to_be_visible();expect(pane.frame_locator('#flow-footnote-frame').locator('body')).to_contain_text(expected);expect(pane.frame_locator('#flow-footnote-frame').locator('body')).not_to_contain_text(excluded);assert pane.evaluate('noteTest.positionNow().chapter')==before;assert other.evaluate('noteTest.positionNow().chapter')==other_before;expect(other.locator('#flow-footnote-overlay')).to_have_count(0);pane.locator('#flow-footnote-head').get_by_role('button',name='关闭').click()
   print('PASS main/reference note popups, correct note and isolated navigation',pane.name)
  b.evaluate('noteTest.changeCrossMode("paged")');page.wait_for_timeout(300)
  b.frame_locator('iframe[data-index="0"]').get_by_text('[1]',exact=True).click();expect(b.locator('#flow-footnote-overlay')).to_be_visible();expect(b.frame_locator('#flow-footnote-frame').locator('body')).to_contain_text('NOTE ONE ONLY');assert b.frame_locator('#flow-footnote-frame').locator('body').evaluate("el=>getComputedStyle(el).columnCount")== 'auto';assert b.frame_locator('#flow-footnote-frame').locator('html').evaluate('el=>el.scrollHeight>el.clientHeight');b.locator('#flow-footnote-head').get_by_role('button',name='关闭').click();b.evaluate('noteTest.changeCrossMode("continuous")');page.wait_for_timeout(300);print('PASS narrow paged reference pane: independently scrolling footnote')
  b.frame_locator('iframe[data-index="0"]').get_by_text('普通链接',exact=True).click();b.wait_for_function("noteTest.positionNow()?.chapter==='chapter-2.xhtml'");expect(b.locator('#flow-footnote-overlay')).to_have_count(0);assert a.evaluate('noteTest.positionNow().chapter')=='chapter-1.xhtml';assert not errors,errors;browser.close()
 print('PASS ordinary link navigates normally; main book remains unchanged')
