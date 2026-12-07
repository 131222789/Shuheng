"""Stage 13 quotation capture and exact return in two offline flow readers.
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
    def open_pane(i,ref,anchor=None):
        key=keys[i]; tag='Alpha' if i==0 else 'Beta';name='ab'[i];pane=page.frame(name=name);assert pane
        chapter={'version':1,'tree':{'n':'html','c':[{'n':'body','c':[{'n':'p','x':f'{tag} 第{j}段 Русский reading text 😀. '+('文字语境 '*12)} for j in range(180)]}]}}
        manifest=[{'spine':['chapter.xhtml'],'book_format':'EPUB','files':{'chapter.xhtml':{'is_html':True}}},{'title':tag}]
        pane.set_content(re.sub(r'<script src="[^"]+"></script>','',asset('/continuous-reader')))
        pane.evaluate('''([key,ref,manifest,chapter,anchor])=>{const store=parent.sharedStore;Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,String(v)),removeItem:k=>store.delete(k)}});window.ShuhengRecords={read:(k,l)=>parent.nativeRecords.get(k)??'',write:(k,l,v)=>{if(k!==key)return false;parent.nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+key+(ref?'&splitReference=1':'')+(anchor?'&flowReturn='+encodeURIComponent(JSON.stringify(anchor)):''):q)}};window.fetch=async path=>new Response(JSON.stringify(path==='/manifest'?manifest:chapter),{headers:{'Content-Type':'application/json'}});}''',[key,ref,manifest,chapter,anchor])
        pane.evaluate(asset('/reader-menu.js'));pane.evaluate(asset('/continuous-reader.js').replace('function nativeRoute(path){location.href=path;}','function nativeRoute(path){window.testRoute=path;}'))
        expect(pane.frame_locator('iframe').locator('p').nth(1)).to_contain_text(tag);page.wait_for_timeout(550)
        return pane
    a=open_pane(0,False);b=open_pane(1,True);a.evaluate('window.portSplitReading=true')
    def capture(pane,index):
        p=pane.frame_locator('iframe').locator('p').nth(index)
        p.scroll_into_view_if_needed()
        page.wait_for_timeout(450)
        p.evaluate("""p=>{const d=p.ownerDocument,n=p.firstChild,i=n.data.indexOf('Русский'),r=d.createRange();r.setStart(n,i);r.setEnd(n,i+'Русский'.length);const sel=d.getSelection();sel.removeAllRanges();sel.addRange(r);d.dispatchEvent(new Event('selectionchange'));}""")
        expect(pane.locator('#collect-quote')).to_be_enabled()
        pane.locator('#collect-quote').click()
        assert pane.evaluate('window.testRoute')=='/__collect_quote__'
        q=pane.evaluate('window.portQuoteDraft');assert q['text']=='Русский';assert q['chapter']=='chapter.xhtml';assert q['chapterTitle']=='第 1 节';assert len(q['before'])<=150 and len(q['after'])<=150
        return q
    qa=capture(a,0);qb=capture(b,65);assert 'Alpha' in qa['before'];assert 'Beta' in qb['before'];assert qb['start']>qa['start'];assert a.evaluate('window.portQuoteDraft.start')==qa['start'];assert b.evaluate('window.portQuoteDraft.start')==qb['start']
    assert a.frame_locator('iframe').locator('mark').count()==0 and b.frame_locator('iframe').locator('mark').count()==0
    print('PASS capture source-specific raw text, UTF-16 offset, chapter, context and independent quotes; no permanent highlight')
    paragraph=next(x for x in qb['ranges'] if x['label']=='完整段落')
    assert paragraph['text'].startswith('Beta 第65段 Русский') and paragraph['start']<qb['start']
    assert next(x for x in qa['ranges'] if x['label']=='完整段落')['text'].startswith('Alpha 第0段 Русский')
    anchor={'kind':'quotation','chapter':qb['chapter'],'offset':paragraph['start'],'quote':paragraph['text'],'before':paragraph['before'],'after':paragraph['after']}
    print('PASS expanded paragraph drafts keep the source reader and raw anchor')
    # Simulate reopening with the Android flowReturn parameter and a fresh frame.
    page.locator('#b').evaluate("e=>{e.remove();const f=document.createElement('iframe');f.name=f.id='b';f.style.cssText='width:430px;height:700px;border:0';document.body.append(f)}")
    b=open_pane(1,True,anchor);page.wait_for_timeout(900)
    pos=b.frame_locator('iframe').locator('p').nth(65).evaluate('p=>p.getBoundingClientRect().top+p.ownerDocument.defaultView.frameElement.getBoundingClientRect().top');assert -25<=pos<=160,pos
    assert b.evaluate('scrollY')>500
    print('PASS source reopening locates the correct repeated quotation, not first identical match')
    page.locator('#b').evaluate("e=>{e.remove();const f=document.createElement('iframe');f.name=f.id='b';f.style.cssText='width:430px;height:700px;border:0';document.body.append(f)}")
    b=open_pane(1,True,{**anchor,'before':'invalid context'});expect(b.locator('#menu-chrome')).to_contain_text('原文位置无法核实');assert b.evaluate('scrollY')<1000
    print('PASS incorrect surrounding context rejected rather than jumping to a false match')
    assert not errors,errors
    browser.close()
