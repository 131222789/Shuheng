"""Exercise real search on a >4 MiB chapter and a >100k result scroll track, using packaged assets."""
from pathlib import Path
import json, os, re
from playwright.sync_api import sync_playwright, expect
root=Path(__file__).resolve().parents[2]; assets=root/'app/src/main/assets/reader'; routes=json.loads((assets/'routes.json').read_text())
def asset(path):return (assets/routes[path]['file']).read_text()
spine=['small.xhtml','large.xhtml']; manifest=[{'spine':spine,'book_format':'EPUB','files':{p:{'is_html':True} for p in spine},'toc':{'children':[{'dest':p,'title':p,'children':[]} for p in spine]}},{'title':'RC6'}]
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.environ.get('SHUHENG_CHROMIUM','/usr/bin/chromium'),args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':800,'height':760},has_touch=True);page.set_default_timeout(20000);errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
    page.set_content(re.sub(r'<script src="[^"]+"></script>','',asset('/continuous-reader')))
    page.evaluate('''manifest=>{const store=new Map();Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,String(v)),removeItem:k=>store.delete(k)}});window.nativeRecords=new Map();window.ShuhengRecords={read:(k,l)=>nativeRecords.get(k)??'',write:(k,l,v)=>{nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+'a'.repeat(64):q)}};const tree=c=>({version:1,tree:{n:'html',c:[{n:'body',c}]}});const large=tree(Array.from({length:5000},(_,i)=>({n:'p',x:(i<1000?'MATCH '.repeat(100):'')+'长章正文'.repeat(80)+(i===4999?'ENDMATCH':'')})));const raw=JSON.stringify(large);window.largeBytes=new TextEncoder().encode(raw).length;window.fetch=async path=>new Response(path==='/manifest'?JSON.stringify(manifest):path==='/book/large.xhtml'?raw:JSON.stringify(tree([{n:'p',x:'small chapter'}])),{headers:{'Content-Type':'application/json'}});}''',manifest)
    page.evaluate(asset('/reader-menu.js'));page.evaluate(asset('/continuous-reader.js').replace('function nativeRoute(path){location.href=path;}','function nativeRoute(path){window.testRoute=path;}'))
    expect(page.frame_locator('iframe[data-index="0"]').locator('p')).to_have_text('small chapter');page.wait_for_timeout(300)
    assert 4*1024*1024<page.evaluate('largeBytes')<12*1024*1024
    page.touchscreen.tap(8,20);expect(page.locator('#reader-menu')).to_be_visible();page.get_by_role('button',name='搜索',exact=True).tap();page.locator('#search-query').fill('MATCH');page.locator('#search-run').click();expect(page.locator('#search-run')).to_be_enabled(timeout=45000);expect(page.locator('#search-status')).to_have_text('100001 条结果');scroll=page.locator('#search-panel .sh-sec-body')
    maximum=0
    for f in [0,0.01,.25,.5,.9,1,.3,0]:
        scroll.evaluate('(el,f)=>el.scrollTop=(el.scrollHeight-el.clientHeight)*f',f);page.wait_for_timeout(100)
        ids=[int(v) for v in page.locator('.search-result').evaluate_all('(els)=>els.map(el=>el.dataset.resultIndex)')];maximum=max(maximum,len(ids));assert 0<len(ids)<40
        target=min(100000,int(100001*f));assert min(abs(i-target) for i in ids)<25,(f,ids)
    scroll.evaluate('(el)=>el.scrollTop=el.scrollHeight');expect(page.locator('.search-result[data-result-index="100000"]')).to_be_visible()
    assert page.locator('.search-result[data-result-index="100000"]').inner_text().find('MATCH')>=0
    # Return to the start and issue new query; no stale DOM or scroll position.
    scroll.evaluate('(el)=>el.scrollTop=0');page.wait_for_timeout(100);page.locator('#search-query').fill('small chapter');page.locator('#search-run').click();expect(page.locator('#search-run')).to_be_enabled();expect(page.locator('#search-status')).to_have_text('1 条结果');expect(page.locator('.search-result')).to_have_count(1);assert scroll.evaluate('(el)=>el.scrollTop')==0
    assert not errors,errors;print(f'PASS real 100001 hits, {page.evaluate("largeBytes")} byte chapter, at most {maximum} DOM rows, beginning/middle/end and reset')
    browser.close()
