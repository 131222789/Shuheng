"""Simultaneous offline flow readers, shared storage fixture, separate resource fixtures.
This validates the shipped JS in two actual DOM viewports, not Android WebView layout.
"""
from pathlib import Path
import json, os, re
from playwright.sync_api import sync_playwright, expect
root=Path(__file__).resolve().parents[2]; assets=root/'app/src/main/assets/reader'
routes=json.loads((assets/'routes.json').read_text())
def asset(path):return (assets/routes[path]['file']).read_text()
keys=['a'*64,'b'*64]; record='shuheng.flow.records.v1.'; appear='shuheng.flow.appearance.v1'
errors=[]
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.environ.get('SHUHENG_CHROMIUM','/usr/bin/chromium'),args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':1100,'height':800},has_touch=True);page.set_default_timeout(6000);page.on('pageerror',lambda e:errors.append(str(e)))
    page.set_content('<body style="margin:0;display:flex;align-items:flex-start"><iframe id="a" name="a" style="width:430px;height:700px;border:0"></iframe><iframe id="b" name="b" style="width:430px;height:700px;border:0"></iframe></body>')
    page.evaluate('window.sharedStore=new Map();window.nativeRecords=new Map()')
    def open_pane(i,ref):
        key=keys[i]; tag='Alpha' if i==0 else 'Beta';name='ab'[i];pane=page.frame(name=name);assert pane
        chapter={'version':1,'tree':{'n':'html','c':[{'n':'body','c':[{'n':'p','x':f'{tag} 第{j}段 Русский reading text. '+('文字语境 '*12)} for j in range(180)]}]}}
        manifest=[{'spine':['chapter.xhtml'],'book_format':'EPUB','files':{'chapter.xhtml':{'is_html':True}}},{'title':tag}]
        pane.set_content(re.sub(r'<script src="[^"]+"></script>','',asset('/continuous-reader')))
        pane.evaluate('''([key,ref,manifest,chapter])=>{const store=parent.sharedStore;Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,String(v)),removeItem:k=>store.delete(k)}});window.ShuhengRecords={read:(k,l)=>parent.nativeRecords.get(k)??'',write:(k,l,v)=>{if(k!==key||window.rejectRecordWrite)return false;parent.nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+key+(ref?'&splitReference=1':''):q)}};window.fetch=async path=>new Response(JSON.stringify(path==='/manifest'?manifest:chapter),{headers:{'Content-Type':'application/json'}});}''',[key,ref,manifest,chapter])
        pane.evaluate(asset('/reader-menu.js'));pane.evaluate(asset('/continuous-reader.js').replace('function nativeRoute(path){location.href=path;}','function nativeRoute(path){window.testRoute=path;}'))
        expect(pane.frame_locator('iframe').locator('p').nth(1)).to_contain_text(tag);page.wait_for_timeout(550)
        return pane
    a=open_pane(0,False);b=open_pane(1,True);a.evaluate('window.portSplitReading=true')
    def save(pane):
        page.wait_for_timeout(500)
        assert pane.evaluate('window.portBeginSessionSwitch(0)')=='ready'
    def stored(pane,k):return pane.evaluate("k=>JSON.parse(k.startsWith('shuheng.flow.records.v1.')?(parent.nativeRecords.get(k.slice('shuheng.flow.records.v1.'.length))??null):localStorage.getItem(k))",k)
    def scroll(pane,y):pane.evaluate('y=>scrollTo(0,y)',y);page.wait_for_timeout(650)
    scroll(a,1200);save(a);a_pos=stored(a,record+keys[0])['position'];a_y=a.evaluate('scrollY')
    scroll(b,2450);save(b);b_pos=stored(b,record+keys[1])['position'];b_y=b.evaluate('scrollY')
    assert abs(a.evaluate('scrollY')-a_y)<5 and a_y>900 and b_y>2000
    assert a_pos['offset']!=b_pos['offset']
    assert stored(b,record+keys[0])['position']==a_pos and stored(a,record+keys[1])['position']==b_pos
    print('PASS simultaneous A/B, identical resource paths resolve to different texts; records and scroll positions remain independent')
    b.frame_locator('iframe').locator('body').evaluate('''body=>{const d=body.ownerDocument,f=d.defaultView.frameElement.getBoundingClientRect();const p=[...body.querySelectorAll('p')].find(p=>{const r=p.getBoundingClientRect();return r.top+f.top>170&&r.bottom+f.top<470});if(!p)throw Error('no visible paragraph');d.getSelection().setBaseAndExtent(p.firstChild,0,p.firstChild,8)}''')
    expect(b.locator('#selection-tools')).to_be_visible();a.evaluate("localStorage.setItem('shuheng.reader.selectionStyle',JSON.stringify({bar:60,handle:90,size:24}))");b.evaluate("window.dispatchEvent(new StorageEvent('storage',{key:'shuheng.reader.selectionStyle'}))");expect(b.locator('#selection-tools')).to_have_css('background-color','rgba(245, 240, 230, 0.6)');expect(b.locator('#copy-selection svg')).to_have_css('width','24px');b.locator('#add-highlight').click();expect(b.locator('#selection-tools')).to_be_hidden();expect(b.frame_locator('iframe').locator('mark')).to_have_count(1);expect(a.frame_locator('iframe').locator('mark')).to_have_count(0)
    assert len(stored(a,record+keys[0])['items'])==0 and len(stored(a,record+keys[1])['items'])==1
    print('PASS reference highlight persisted only to the reference book')
    bb=page.locator('#b').bounding_box();page.touchscreen.tap(bb['x']+200,bb['y']+35);menu=b.locator('.sh-mobile-main');expect(menu).to_be_visible();expect(menu.get_by_role('button',name='关闭分屏')).to_be_visible();assert b.evaluate('window.portBeginSessionSwitch(0)')=='blocked';menu.get_by_role('button',name='排版',exact=True).click()
    expect(b.locator('.sh-mobile-format')).to_contain_text('仅本书');b.get_by_role('button',name='增大字号').click();b.get_by_role('button',name='完成',exact=True).click();save(b)
    b_style=stored(b,appear+'.'+keys[1]);assert b_style and b_style['size']>0;assert stored(a,appear+'.'+keys[0]) is None and stored(a,appear) is None
    print('PASS reference close label, save gate and book-scoped format changes')
    save(a);a_before=stored(a,record+keys[0])['position'];save(b);b_before=stored(b,record+keys[1])['position']
    page.locator('#a').evaluate("e=>{e.style.width='360px';e.style.height='450px'}");page.locator('#b').evaluate("e=>{e.style.width='560px';e.style.height='450px'}");page.wait_for_timeout(950)
    save(a);save(b);a_after=stored(a,record+keys[0])['position'];b_after=stored(b,record+keys[1])['position'];assert a_after['chapter']==a_before['chapter'] and b_after['chapter']==b_before['chapter'];assert abs(a_after['offset']-a_before['offset'])<350,(a_before,a_after);assert abs(b_after['offset']-b_before['offset'])<350,(b_before,b_after)
    page.locator('#b').evaluate("e=>{e.remove();const f=document.createElement('iframe');f.name=f.id='b';f.style.cssText='width:560px;height:450px;border:0';document.body.append(f)}");assert a.evaluate('window.portBook.key')==keys[0];assert a.frame_locator('iframe').locator('p').nth(1).inner_text().startswith('Alpha')
    b=open_pane(1,True);expect(b.frame_locator('iframe').locator('mark')).to_have_count(1);save(b);assert abs(stored(b,record+keys[1])['position']['offset']-b_after['offset'])<350
    print('PASS viewport resize, independent reflow and reopening reference with its saved mark and anchor')
    assert page.evaluate("[...sharedStore.keys()].every(k=>!k.startsWith('shuheng.flow.records.v1.'))")
    assert not errors,errors
    browser.close()
