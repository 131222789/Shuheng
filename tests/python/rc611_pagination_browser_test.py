"""Unified pagination and continuous mode share the same text anchors and marks."""
from pathlib import Path
import json, os, re
from playwright.sync_api import sync_playwright, expect
root=Path(__file__).resolve().parents[2];assets=root/'app/src/main/assets/reader';routes=json.loads((assets/'routes.json').read_text())
def asset(path):return (assets/routes[path]['file']).read_text()
spine=['first.xhtml','second.xhtml','third.xhtml']
manifest=[dict(spine=spine,book_format='EPUB',files={p:{'is_html':True} for p in spine}),{'title':'分页测试','authors':['作者']}]
chapters={'/book/'+p:{'version':1,'tree':{'n':'html','c':[{'n':'body','c':[{'n':'p','x':f'第{i}章 第{j}段 Русский reading text. '+('文字语境 '*12)} for j in range(90)]}]}} for i,p in enumerate(spine)}
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.environ.get('SHUHENG_CHROMIUM','/usr/bin/chromium'),args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':360,'height':700},has_touch=True);page.set_default_timeout(10000);errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
    page.set_content(re.sub(r'<script src="[^"]+"></script>','',asset('/continuous-reader')))
    page.evaluate('''([manifest,chapters])=>{const store=new Map();Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,String(v)),removeItem:k=>store.delete(k)}});window.nativeRecords=new Map();window.ShuhengRecords={read:(k,l)=>nativeRecords.get(k)??'',write:(k,l,v)=>{nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+'a'.repeat(64):q)}};window.fetch=async path=>new Response(JSON.stringify(path==='/manifest'?manifest:chapters[path]),{headers:{'Content-Type':'application/json'}});}''',[manifest,chapters])
    page.evaluate(asset('/reader-menu.js'));js=asset('/continuous-reader.js');page.evaluate(js[:js.rindex('})();')]+'''window.testPage={changeCrossMode,positionNow,locate,turnPage,readingEntry,pageNumber,pageCount,persistAppearance,refreshAppearance,setPage,savePosition,get appearance(){return appearance}};})();''')
    page.wait_for_function('window.testPage?.readingEntry()');page.wait_for_timeout(500)
    state=lambda:page.evaluate('''()=>{const t=testPage,e=t.readingEntry(),d=e.frame.contentDocument;return {index:e.index,page:t.pageNumber(e),count:t.pageCount(e),x:d.defaultView.scrollX,w:d.documentElement.scrollWidth,h:e.frame.clientHeight,position:t.positionNow(),columns:getComputedStyle(d.body).columnCount}}''')
    page.evaluate('testPage.changeCrossMode("paged")');page.wait_for_timeout(300);print('initial',state());assert state()['count']>2 and state()['h']==700
    page.evaluate('testPage.turnPage(1)');page.wait_for_timeout(200);print('next',state());assert state()['page']==1
    page.evaluate('testPage.turnPage(-1)');assert state()['page']==0
    # Actual touch dispatch, not a direct call of the page-turn method.
    cdp=page.context.new_cdp_session(page)
    def swipe(x1,x2):
        cdp.send('Input.dispatchTouchEvent',{'type':'touchStart','touchPoints':[{'x':x1,'y':350}]})
        for i in range(1,9):
            cdp.send('Input.dispatchTouchEvent',{'type':'touchMove','touchPoints':[{'x':x1+(x2-x1)*i/8,'y':350}]})
            page.wait_for_timeout(12)
        cdp.send('Input.dispatchTouchEvent',{'type':'touchEnd','touchPoints':[]});page.wait_for_timeout(200)
    swipe(300,60);assert state()['page']==1,state()
    swipe(60,300);assert state()['page']==0,state()
    # Same selection toolbar and exact text offset across mode transitions.
    page.frame_locator('iframe[data-index="0"]').locator('body').evaluate('''body=>{const d=body.ownerDocument,n=body.querySelector('p').firstChild,i=n.data.indexOf('Русский');d.getSelection().setBaseAndExtent(n,i,n,i+7);d.dispatchEvent(new Event('selectionchange'));}''')
    expect(page.locator('#selection-tools')).to_be_visible();page.locator('#add-highlight').tap()
    expect(page.frame_locator('iframe[data-index="0"]').locator('mark')).to_have_text('Русский')
    page.evaluate('testPage.changeCrossMode("continuous")');expect(page.frame_locator('iframe[data-index="0"]').locator('mark')).to_have_text('Русский')
    page.evaluate('testPage.changeCrossMode("paged")');expect(page.frame_locator('iframe[data-index="0"]').locator('mark')).to_have_text('Русский')

    page.evaluate('''()=>{const t=testPage,e=t.readingEntry();t.setPage(e,t.pageCount(e)-1)}''');print('end',state());assert state()['page']==state()['count']-1
    page.evaluate('testPage.turnPage(1)');page.wait_for_timeout(200);assert state()['index']==1 and state()['page']==0
    page.evaluate('testPage.turnPage(-1)');page.wait_for_timeout(200);assert state()['index']==0 and state()['page']==state()['count']-1
    page.evaluate('''()=>{const t=testPage,e=t.readingEntry(),d=e.frame.contentDocument,p=d.body.querySelectorAll('p')[35],all=d.body.textContent,offset=all.indexOf(p.textContent);window.target={chapter:'first.xhtml',offset,quote:all.slice(offset,offset+40),ratio:0};return t.locate(target)}''');page.wait_for_timeout(250);print('locate',state())
    assert page.evaluate('''()=>{const e=testPage.readingEntry(),r=e.frame.contentDocument.body.querySelectorAll('p')[35].getBoundingClientRect();return r.left<360&&r.right>0}''')
    page.evaluate('testPage.changeCrossMode("continuous")');page.wait_for_timeout(300);print('continuous',state())
    assert page.evaluate('''()=>{const e=testPage.readingEntry(),r=e.frame.contentDocument.body.querySelectorAll('p')[35].getBoundingClientRect();return Math.abs(e.frame.getBoundingClientRect().top+r.top)<700}''')
    page.evaluate('testPage.changeCrossMode("paged")');page.wait_for_timeout(250);page.evaluate('''()=>{testPage.persistAppearance({...testPage.appearance,landscapeColumns:2,maxWidth:800,maxHeight:500,headerLeft:'title',footerCenter:'chapterPage'});testPage.refreshAppearance()}''');page.set_viewport_size({'width':900,'height':600});page.wait_for_timeout(900);print('landscape',state());assert state()['columns']=='2'
    expect(page.locator('#flow-header')).to_have_text('分页测试');assert page.locator('#flow-footer').inner_text().strip()
    assert not errors,errors
    browser.close()
print('PASS shared page mode, next/previous, chapter crossing, text location, continuous toggle, landscape columns, header/footer')
