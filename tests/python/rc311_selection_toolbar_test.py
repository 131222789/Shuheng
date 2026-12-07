"""Exercise shipped reader toolbar, including narrow split panes, touch and range preservation."""
from pathlib import Path
import json, os, re
from playwright.sync_api import sync_playwright, expect
root=Path(__file__).resolve().parents[2]; assets=root/'app/src/main/assets/reader'
routes=json.loads((assets/'routes.json').read_text())
def asset(path):return (assets/routes[path]['file']).read_text()
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.environ.get('SHUHENG_CHROMIUM','/usr/bin/chromium'),args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':360,'height':700},has_touch=True);page.set_default_timeout(6000)
    errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
    page.set_content(re.sub(r'<script src="[^"]+"></script>','',asset('/continuous-reader')))
    chapter={'version':1,'tree':{'n':'html','c':[{'n':'body','c':[{'n':'p','x':f'第{j}段 Русский reading text. '+('文字语境 '*8)} for j in range(80)]}]}}
    manifest=[{'spine':['chapter.xhtml'],'book_format':'EPUB','files':{'chapter.xhtml':{'is_html':True}}},{'title':'Selection test'}]
    page.evaluate('''([manifest,chapter])=>{const store=new Map();Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,String(v)),removeItem:k=>store.delete(k)}});window.nativeRecords=new Map();window.ShuhengRecords={read:(k,l)=>nativeRecords.get(k)??'',write:(k,l,v)=>{if(window.rejectRecordWrite)return false;nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+'a'.repeat(64):q)}};window.fetch=async path=>new Response(JSON.stringify(path==='/manifest'?manifest:chapter),{headers:{'Content-Type':'application/json'}});}''',[manifest,chapter])
    page.evaluate(asset('/reader-menu.js'));page.evaluate(asset('/continuous-reader.js').replace('function nativeRoute(path){location.href=path;}','function nativeRoute(path){(window.testRoutes??=[]).push(path);}'))
    body=page.frame_locator('iframe').locator('body');expect(body.locator('p').nth(1)).to_contain_text('Русский');page.wait_for_timeout(650)
    tools=page.locator('#selection-tools'); actions=page.locator('#selection-actions');more=page.locator('#selection-more')
    def select():
        body.evaluate('''body=>{const d=body.ownerDocument,f=d.defaultView.frameElement.getBoundingClientRect();const p=[...body.querySelectorAll('p')].find(p=>{const r=p.getBoundingClientRect();return r.top+f.top>160&&r.bottom+f.top<innerHeight+500&&r.top+f.top<330});if(!p)throw Error('no visible paragraph');const n=p.firstChild,i=n.data.indexOf('Русский');d.getSelection().setBaseAndExtent(n,i,n,i+7);d.dispatchEvent(new Event('selectionchange'));}''')
        expect(tools).to_be_visible()
    def one_row():
        assert actions.evaluate('''e=>{const bs=[...e.children].filter(b=>getComputedStyle(b).display!=='none');const r=e.parentElement.getBoundingClientRect();return bs.length>0&&bs.every(b=>{const q=b.getBoundingClientRect();return q.top===bs[0].getBoundingClientRect().top&&q.width>=44&&q.height>=44&&q.left>=r.left&&q.right<=r.right})&&r.left>=0&&r.right<=innerWidth&&r.top>=0&&r.bottom<=innerHeight&&r.height<=52}''')
    select();one_row();expect(more).to_be_hidden();expect(page.locator('#collect-quote')).to_be_visible()
    page.locator('#collect-quote').tap();assert page.evaluate('window.portQuoteDraft.text')=='Русский';assert page.evaluate('window.testRoutes')==['/__collect_quote__']
    assert page.locator('#search-selection').count()==0
    page.locator('#lookup-selection').tap();assert page.evaluate('window.testRoutes.at(-1)')=='/__local_lookup__';assert page.evaluate('window.portLookupWord')=='Русский'
    expect(page.locator('#mark-color')).to_be_hidden();expect(page.locator('#add-note')).to_be_hidden()
    # Wide landscape/tablet and very narrow split panes use the same controls.
    for w,h in [(320,640),(220,600),(154,600),(760,360),(430,700)]:
        page.set_viewport_size({'width':w,'height':h});page.wait_for_timeout(650)
        if not tools.is_visible():select()
        one_row()
        if w>=220:expect(more).to_be_hidden();expect(page.locator('#lookup-selection')).to_be_visible()
        else:
            ids=set()
            for _ in range(10):
                ids.update(actions.evaluate('e=>[...e.children].filter(b=>getComputedStyle(b).display!=="none").map(b=>b.id)'))
                last=more.get_attribute('aria-label')=='返回常用操作';more.tap();page.wait_for_timeout(100);one_row()
                if last:break
            assert {'copy-selection','lookup-selection','add-highlight','collect-quote'}<=ids,ids
    # Selection handles preserve the visible toolbar during actual pointer drag.
    handle=page.locator('#flow-handle-end');expect(handle).to_be_visible();r=handle.bounding_box();page.mouse.move(r['x']+22,r['y']+15);page.mouse.down();expect(tools).to_be_visible();page.mouse.move(r['x']+42,r['y']+15,steps=4);page.mouse.up();expect(tools).to_be_visible();assert page.evaluate('window.portLookupSeed()')
    # Tap outside clears; long press selects but only shows toolbar after release.
    assert page.locator('#clear-selection').count()==0
    assert page.evaluate('window.portReaderBack()');expect(tools).to_be_hidden()
    point=body.evaluate('''body=>{const d=body.ownerDocument,f=d.defaultView.frameElement.getBoundingClientRect();const p=[...body.querySelectorAll('p')].find(p=>p.getBoundingClientRect().top+f.top>140&&p.getBoundingClientRect().top+f.top<260);const n=p.firstChild,i=n.data.indexOf('Русский'),r=d.createRange();r.setStart(n,i+2);r.setEnd(n,i+3);const b=r.getBoundingClientRect();return {x:f.left+b.left+b.width/2,y:f.top+b.top+b.height/2}}''')
    cdp=page.context.new_cdp_session(page);cdp.send('Input.dispatchTouchEvent',{'type':'touchStart','touchPoints':[point]});page.wait_for_timeout(560);expect(tools).to_be_hidden();cdp.send('Input.dispatchTouchEvent',{'type':'touchEnd','touchPoints':[]});expect(tools).to_be_visible();assert page.evaluate('window.portLookupSeed()')=='Русский'
    # Holding a toolbar button shows its hint without dispatching the action.
    copy=page.locator('#copy-selection');r=copy.bounding_box();cp={'x':r['x']+r['width']/2,'y':r['y']+r['height']/2};cdp.send('Input.dispatchTouchEvent',{'type':'touchStart','touchPoints':[cp]});page.wait_for_timeout(620);expect(page.locator('#control-tip')).to_contain_text('复制到剪贴板');cdp.send('Input.dispatchTouchEvent',{'type':'touchEnd','touchPoints':[]});page.wait_for_timeout(100);assert page.evaluate('window.testRoutes')==['/__collect_quote__','/__local_lookup__'];expect(tools).to_be_visible()
    page.locator('#copy-selection').tap();assert page.evaluate('window.testRoutes')==['/__collect_quote__','/__local_lookup__','/__copy_text__'];assert page.evaluate('window.portClipboardText')=='Русский'
    # An outside tap clears the selection without opening the reader menu.
    page.touchscreen.tap(8,350);expect(tools).to_be_hidden();expect(page.locator('#reader-menu')).to_be_hidden()
    # Fresh selection: one tap creates a highlight without opening the editor.
    select();original_toolbar=tools.bounding_box();page.locator('#add-highlight').tap();expect(tools).to_be_hidden();expect(body.locator('mark')).to_have_count(1)
    assert page.locator('#record-status').text_content()=='';assert page.locator('#menu-chrome').text_content()!='已保存'
    def marks():return page.evaluate("JSON.parse(nativeRecords.get('a'.repeat(64))).items")
    assert page.evaluate("localStorage.getItem('shuheng.flow.records.v1.'+'a'.repeat(64))===null")
    original=marks()[0];assert original['color']=='yellow' and original['quote']=='Русский'
    body.locator('mark').tap();expect(page.locator('#mark-color')).to_be_visible();expect(page.locator('#add-note')).to_be_visible();expect(page.locator('#copy-selection')).to_be_hidden();expect(page.locator('#flow-selection-layer')).to_be_hidden();one_row();edited_toolbar=tools.bounding_box();assert abs(original_toolbar['y']-edited_toolbar['y'])<=2,(original_toolbar,edited_toolbar)
    page.locator('#mark-color').tap();expect(page.locator('#color-palette')).to_be_visible();assert page.evaluate('window.portFlowCloseMenu()');expect(page.locator('#mark-color')).to_be_visible()
    page.locator('#mark-color').tap();page.locator('#color-palette').get_by_role('button',name='绿色').tap();expect(tools).to_be_hidden();assert marks()[0]['color']=='green' and marks()[0]['id']==original['id'];assert page.evaluate("localStorage.getItem('shuheng.reader.nextHighlightColor')")=='green'
    body.locator('mark').tap();page.locator('#add-note').tap();expect(page.locator('#record-editor')).to_be_visible();page.locator('#record-note').fill('测试批注');page.locator('#record-save').click();assert marks()[0]['note']=='测试批注' and marks()[0]['color']=='green';page.evaluate('window.portFlowCloseRecords()')
    # Select a different visible text range, retaining the color of the last edit.
    body.evaluate('''body=>{const d=body.ownerDocument,f=d.defaultView.frameElement.getBoundingClientRect(),p=[...body.querySelectorAll('p')].find(p=>p.getBoundingClientRect().top+f.top>150&&p.getBoundingClientRect().top+f.top<350&&!p.querySelector('mark'));const n=p.firstChild,i=n.data.indexOf('Русский');d.getSelection().setBaseAndExtent(n,i,n,i+7);d.dispatchEvent(new Event('selectionchange'));}''');expect(tools).to_be_visible();page.locator('#add-highlight').tap();expect(body.locator('mark')).to_have_count(2);assert all(x['color']=='green' for x in marks())
    # A failed native write must not mutate persisted data or create a false visual mark.
    page.evaluate('window.rejectRecordWrite=true');before=marks();body.locator('mark').nth(0).tap();page.locator('#mark-color').tap();page.locator('#color-palette').get_by_role('button',name='蓝色').tap();assert marks()==before;assert '保存失败' in page.locator('#record-status').text_content();expect(body.locator('mark')).to_have_count(2);page.evaluate('window.rejectRecordWrite=false');page.touchscreen.tap(8,350)
    # Delete the unannotated highlight; annotated highlight is protected by confirmation.
    new_id=next(x['id'] for x in marks() if x['id']!=original['id']);body.locator(f'mark[data-flow-mark="{new_id}"]').tap();page.locator('#remove-highlight').tap();expect(body.locator('mark')).to_have_count(1);assert marks()[0]['id']==original['id']
    body.locator('mark').tap();page.locator('#remove-highlight').tap();expect(page.locator('.sh-mark-confirm')).to_be_visible();assert page.evaluate('window.portReaderBack()');expect(page.locator('.sh-mark-confirm')).to_have_count(0);expect(body.locator('mark')).to_have_count(1);assert marks()[0]['note']=='测试批注';page.locator('#remove-highlight').tap();page.locator('.sh-mark-confirm').get_by_role('button',name='确定').tap();expect(body.locator('mark')).to_have_count(0);assert marks()==[]
    assert not errors,errors
    browser.close()
print('PASS merged selection actions, six widths, direct highlight, tap to edit, recolor/next color, note and removal, touch gestures')
