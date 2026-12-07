"""Test actual settings menu reachability, selection preview and persistent appearance."""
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
    page.evaluate('''([manifest,chapter])=>{const store=new Map();Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>{if(window.rejectStyleWrite&&k==='shuheng.reader.selectionStyle')throw Error('fixture storage failure');store.set(k,String(v));},removeItem:k=>store.delete(k)}});window.nativeRecords=new Map();window.ShuhengRecords={read:(k,l)=>nativeRecords.get(k)??'',write:(k,l,v)=>{if(window.rejectRecordWrite)return false;nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+'a'.repeat(64):q)}};window.fetch=async path=>new Response(JSON.stringify(path==='/manifest'?manifest:chapter),{headers:{'Content-Type':'application/json'}});}''',[manifest,chapter])
    page.evaluate(asset('/reader-menu.js'));page.evaluate(asset('/continuous-reader.js').replace('function nativeRoute(path){location.href=path;}','function nativeRoute(path){(window.testRoutes??=[]).push(path);}'))
    body=page.frame_locator('iframe').locator('body');expect(body.locator('p').nth(1)).to_contain_text('Русский');page.wait_for_timeout(650)
    tools=page.locator('#selection-tools'); actions=page.locator('#selection-actions');more=page.locator('#selection-more')
    def open_settings():
        page.touchscreen.tap(8,20)
        expect(page.locator('#reader-menu')).to_be_visible()
        page.get_by_role('button',name='设置',exact=True).tap()
        expect(page.locator('.sh-head h2')).to_have_text('阅读设置')
    def entry(name):
        page.locator('.sh-settings .sh-entry').filter(has_text=name).tap()
        expect(page.locator('.sh-head h2')).to_have_text(name)
    def back():
        assert page.evaluate('window.portReaderBack()')
    open_settings()
    # Every active non-native settings entry resolves to a real page with its fields.
    for name,selector in [('高级字体设置','#format-standard'),('段落与页面布局','#format-size'),('配色方案','#format-theme'),('自定义 CSS','#format-userCSS'),('滚动行为','#auto-speed'),('恢复默认排版','#format-reset')]:
        entry(name);expect(page.locator(selector)).to_be_visible();back();expect(page.locator('.sh-head h2')).to_have_text('阅读设置')
    entry('文字选择')
    for k,v in [('bar','86'),('handle','56'),('size','22')]:expect(page.locator('#selection-setting-'+k)).to_have_value(v)
    def change(k,v):page.locator('#selection-setting-'+k).evaluate('(e,v)=>{e.value=v;e.dispatchEvent(new Event("input",{bubbles:true}))}',str(v))
    change('bar',40);change('handle',80);change('size',28)
    assert page.locator('.sh-selection-preview-bar').evaluate('e=>getComputedStyle(e).backgroundColor')=='rgba(245, 240, 230, 0.4)'
    assert page.locator('.sh-selection-preview-bar svg').first.evaluate('e=>getComputedStyle(e).width')=='28px'
    assert page.locator('.sh-selection-preview-handle').evaluate('e=>getComputedStyle(e).opacity')=='0.8'
    assert page.evaluate("localStorage.getItem('shuheng.reader.selectionStyle')") is None
    back();entry('文字选择');expect(page.locator('#selection-setting-bar')).to_have_value('86')
    change('bar',40);change('handle',80);change('size',28)
    page.locator('.sh-selection-settings').get_by_role('button',name='保存',exact=True).tap()
    assert page.evaluate("JSON.parse(localStorage.getItem('shuheng.reader.selectionStyle'))")=={'bar':40,'handle':80,'size':28}
    entry('文字选择');expect(page.locator('#selection-setting-bar')).to_have_value('40');page.locator('.sh-selection-settings').get_by_role('button',name='恢复默认').tap();expect(page.locator('#selection-setting-bar')).to_have_value('86');page.locator('.sh-selection-settings').get_by_role('button',name='取消',exact=True).tap();entry('文字选择');expect(page.locator('#selection-setting-bar')).to_have_value('40')
    back();back();back();expect(page.locator('#reader-menu')).to_be_hidden()
    body.evaluate('body=>{const d=body.ownerDocument,n=body.querySelectorAll("p")[3].firstChild,i=n.data.indexOf("Русский");d.getSelection().setBaseAndExtent(n,i,n,i+7);d.dispatchEvent(new Event("selectionchange"));}')
    expect(tools).to_be_visible()
    assert tools.evaluate('e=>getComputedStyle(e).backgroundColor')=='rgba(245, 240, 230, 0.4)'
    assert tools.evaluate('e=>getComputedStyle(e).opacity')=='1'
    assert page.locator('#copy-selection svg').evaluate('e=>getComputedStyle(e).width')=='28px'
    assert page.locator('#flow-handle-end').evaluate('e=>getComputedStyle(e).opacity')=='0.8'
    page.locator('#add-highlight').tap();body.locator('mark').tap();expect(tools).to_be_visible();assert tools.evaluate('e=>getComputedStyle(e).backgroundColor')=='rgba(245, 240, 230, 0.4)'
    back();expect(tools).to_be_hidden();open_settings();entry('配色方案');page.locator('#format-theme').tap();page.locator('.sh-choice-body').get_by_role('button',name='夜间').tap();page.locator('#format-save').tap();entry('文字选择');assert page.locator('.sh-selection-preview-bar').evaluate('e=>getComputedStyle(e).backgroundColor')=='rgba(36, 36, 36, 0.4)'
    change('bar',100);page.evaluate('window.rejectStyleWrite=true');page.locator('.sh-selection-settings').get_by_role('button',name='保存',exact=True).tap();expect(page.locator('.sh-selection-settings .sh-error')).to_have_text('保存失败，原设置未改变');assert page.evaluate("JSON.parse(localStorage.getItem('shuheng.reader.selectionStyle')).bar")==40;page.evaluate('window.rejectStyleWrite=false')
    back();page.locator('.sh-settings .sh-entry').filter(has_text='屏幕方向').tap();expect(page.locator('#reader-menu')).to_be_hidden();assert page.evaluate('window.testRoutes.at(-1)').startswith('/__screen_direction__?')
    open_settings();page.locator('.sh-settings .sh-entry').filter(has_text='查询源管理').tap();expect(page.locator('#reader-menu')).to_be_hidden();assert page.evaluate('window.testRoutes.at(-1)')=='/__manage_lookup__'
    assert not errors,errors
    browser.close()
print('PASS live settings navigation, preview, cancel/reset/save, selection and highlight style, night theme')
