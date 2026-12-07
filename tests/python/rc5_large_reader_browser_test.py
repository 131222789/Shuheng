"""Exercise the shipped reader with a synthetic 240-chapter resource manifest, not EPUB parsing."""
from pathlib import Path
import json, os, re
from playwright.sync_api import sync_playwright, expect
root=Path(__file__).resolve().parents[2];assets=root/'app/src/main/assets/reader';routes=json.loads((assets/'routes.json').read_text())
def asset(path):return (assets/routes[path]['file']).read_text()
spine=[f'chapter-{i}.xhtml' for i in range(240)]
manifest=[{'spine':spine,'book_format':'EPUB','files':{p:{'is_html':True,'mimetype':'application/xhtml+xml'} for p in spine},'toc':{'children':[{'dest':p,'title':f'作品 {i+1}','children':[]} for i,p in enumerate(spine)]}},{'title':'240篇合集模拟'}]
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.environ.get('SHUHENG_CHROMIUM','/usr/bin/chromium'),args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':420,'height':720},has_touch=True);page.set_default_timeout(12000);errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
    page.set_content(re.sub(r'<script src="[^"]+"></script>','',asset('/continuous-reader')))
    page.evaluate('''manifest=>{const store=new Map();Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,String(v)),removeItem:k=>store.delete(k)}});window.nativeRecords=new Map();window.ShuhengRecords={read:(k,l)=>nativeRecords.get(k)??'',write:(k,l,v)=>{nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+'a'.repeat(64):q)}};window.requests=[];window.chapterText=i=>`章节 ${i} 独有目标。`+('中文语境 и русский текст. '.repeat(180));window.fetch=async path=>{requests.push(path);if(path==='/manifest')return new Response(JSON.stringify(manifest));const i=Number(path.match(/chapter-(\\d+)\\.xhtml/)[1]);const chapter={version:1,tree:{n:'html',c:[{n:'body',c:[{n:'p',x:chapterText(i)}]}]}};return new Response(JSON.stringify(chapter),{headers:{'Content-Type':'application/json'}});};}''',manifest)
    page.evaluate(asset('/reader-menu.js'));page.evaluate(asset('/continuous-reader.js').replace('function nativeRoute(path){location.href=path;}','function nativeRoute(path){window.testRoute=path;}'))
    expect(page.frame_locator('iframe[data-index="0"]').locator('p')).to_contain_text('章节 0 独有目标')
    page.wait_for_timeout(700)
    assert page.evaluate('requests.filter(x=>x.startsWith("/book/")).length')<20
    max_frames=page.locator('iframe[data-index]').count()
    for i in [239,119,0,205,32,239]:
        page.evaluate('''i=>{let text=chapterText(i),q='独有目标',offset=text.indexOf(q);window.portCrossJump({path:`chapter-${i}.xhtml`,offset,text:q,before:text.slice(Math.max(0,offset-75),offset),after:text.slice(offset+q.length,offset+q.length+75)});}''',i)
        expect(page.frame_locator(f'iframe[data-index="{i}"]').locator('p')).to_contain_text(f'章节 {i} 独有目标')
        page.wait_for_timeout(650)
        assert page.evaluate('window.portBeginSessionSwitch(0)')=='ready'
        saved=page.evaluate('JSON.parse(nativeRecords.get("a".repeat(64))).position')
        assert saved['chapter']==spine[i],(i,saved)
        frames=page.locator('iframe[data-index]').count();max_frames=max(max_frames,frames);assert frames<=32,frames
        assert page.evaluate('Array.from(document.querySelectorAll("iframe[data-index]")).reduce((a,f)=>a+Number(f.dataset.resourceBytes),0)')<=12*1024*1024
    assert not errors,errors
    browser.close()
print(f'PASS packaged reader: 240-chapter fixture, six distant jumps and saved chapter anchors; max observed {max_frames} chapter frames (settled samples)')
