"""RTL / vertical pagination, native MathML namespace, page-list and landmark navigation."""
from pathlib import Path
import json, os, re
from playwright.sync_api import sync_playwright, expect
root=Path(__file__).resolve().parents[2];assets=root/'app/src/main/assets/reader';routes=json.loads((assets/'routes.json').read_text())
def asset(path):return (assets/routes[path]['file']).read_text()
spine=['first.xhtml','second.xhtml']
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.environ.get('SHUHENG_CHROMIUM','/usr/bin/chromium'),args=['--no-sandbox'])
    for kind in ['rtl','vertical-rl','vertical-lr']:
        rtl=kind!='vertical-lr';vertical=kind.startswith('vertical');direction='rtl' if kind=='rtl' else 'ltr'
        manifest=[dict(spine=spine,book_format='EPUB',page_progression_direction='rtl' if kind=='rtl' else None,has_maths=True,files={p:{'is_html':True} for p in spine},page_list=[{'title':'12','dest':spine[0],'frag':'p35'}],landmarks=[{'title':'正文','dest':spine[1],'frag':'p0'}]),{'title':'兼容性测试'}]
        paragraphs=[{'n':'p','a':[['id',f'p{j}']],'x':f'{j} '+('日本語の文章です。'*16 if vertical else 'مرحبا بكم في الكتاب العربي '*12)} for j in range(90)]
        paragraphs[0]['c']=[{'n':'math','m':1,'a':[['display','inline']],'c':[{'n':'mfrac','m':1,'c':[{'n':'mi','m':1,'x':'x'},{'n':'mn','m':1,'x':'2'}]}]}]
        chapters={'/book/'+name:{'version':1,'tree':{'n':'html','c':[{'n':'head','c':[{'n':'style','x':f'body{{writing-mode:{kind if vertical else "horizontal-tb"};direction:{direction}}}'}]},{'n':'body','c':paragraphs}]}} for name in spine}
        page=browser.new_page(viewport={'width':360,'height':700},has_touch=True);page.set_default_timeout(10000);errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
        page.set_content(re.sub(r'<script src="[^"]+"></script>','',asset('/continuous-reader')))
        page.evaluate('''([manifest,chapters])=>{const store=new Map([['shuheng.flow.crossMode.v1','paged']]);Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,String(v)),removeItem:k=>store.delete(k)}});window.nativeRecords=new Map();window.ShuhengRecords={read:(k,l)=>nativeRecords.get(k)??'',write:(k,l,v)=>{nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+'a'.repeat(64):q)}};window.fetch=async path=>new Response(JSON.stringify(path==='/manifest'?manifest:chapters[path]),{headers:{'Content-Type':'application/json'}});}''',[manifest,chapters])
        page.evaluate(asset('/reader-menu.js'));js=asset('/continuous-reader.js');page.evaluate(js[:js.rindex('})();')]+'''window.testPage={changeCrossMode,positionNow,locate,turnPage,readingEntry,pageNumber,pageCount,setPage,savePosition,setMenu,openNavigationPanel,openExtraNavigation,searchableText};})();''')
        page.wait_for_function('window.testPage?.readingEntry()');page.wait_for_timeout(400)
        state=lambda:page.evaluate('''()=>{const t=testPage,e=t.readingEntry(),d=e.frame.contentDocument;return {index:e.index,page:t.pageNumber(e),count:t.pageCount(e),x:d.defaultView.scrollX,w:d.documentElement.scrollWidth,wm:getComputedStyle(d.body).writingMode,dir:d.documentElement.dataset.flowRtl,position:t.positionNow(),math:d.querySelector('math')?.namespaceURI,formula:d.querySelector('mfrac')?.getBoundingClientRect().height}}''')
        print(kind,'initial',state());assert state()['count']>2 and state()['dir']==str(int(rtl));assert state()['wm']==(kind if vertical else 'horizontal-tb');assert state()['math']=='http://www.w3.org/1998/Math/MathML' and state()['formula']>0
        cdp=page.context.new_cdp_session(page)
        def swipe(x1,x2):
            cdp.send('Input.dispatchTouchEvent',{'type':'touchStart','touchPoints':[{'x':x1,'y':350}]})
            for i in range(1,9):
                cdp.send('Input.dispatchTouchEvent',{'type':'touchMove','touchPoints':[{'x':x1+(x2-x1)*i/8,'y':350}]});page.wait_for_timeout(10)
            cdp.send('Input.dispatchTouchEvent',{'type':'touchEnd','touchPoints':[]});page.wait_for_timeout(200)
        swipe(60,300) if rtl else swipe(300,60)
        print('next',state());assert state()['page']==1 and (state()['x']<0 if rtl else state()['x']>0),state()
        swipe(300,60) if rtl else swipe(60,300)
        assert state()['page']==0,state()
        page.evaluate('''()=>{const t=testPage,e=t.readingEntry();t.setPage(e,t.pageCount(e)-1)}''');assert state()['page']==state()['count']-1
        page.evaluate('testPage.turnPage(1)');page.wait_for_timeout(200);assert state()['index']==1 and state()['page']==0
        page.evaluate('testPage.turnPage(-1)');page.wait_for_timeout(200);assert state()['index']==0 and state()['page']==state()['count']-1
        # Actual navigation menu uses original labels, and target anchor reaches the current viewport.
        page.evaluate('testPage.setMenu(true);testPage.openNavigationPanel()');page.get_by_role('button',name='原书页码',exact=True).click();page.get_by_role('button',name='12',exact=True).click();page.wait_for_timeout(250)
        print('page-list target',state());assert page.evaluate('''()=>{const e=testPage.readingEntry(),r=e.frame.contentDocument.querySelector('#p35').getBoundingClientRect();return r.right>0&&r.left<360}''')
        page.evaluate('testPage.setMenu(true);testPage.openNavigationPanel()');page.get_by_role('button',name='地标导航',exact=True).click();page.get_by_role('button',name='正文',exact=True).click();page.wait_for_timeout(250);assert state()['index']==1
        page.evaluate('testPage.changeCrossMode("continuous")');page.wait_for_timeout(300);assert state()['wm']=='horizontal-tb'
        page.evaluate('testPage.changeCrossMode("paged")');page.wait_for_timeout(300);assert state()['wm']==(kind if vertical else 'horizontal-tb')
        assert not errors,errors;page.close();print('PASS',kind,'gesture, page edges, MathML, page-list and landmarks, mode switch')
    browser.close()
