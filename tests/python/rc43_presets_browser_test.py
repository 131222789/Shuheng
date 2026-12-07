"""Test packaged reader palette/preset UI, scope and responsive layout."""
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
    page.evaluate('''([manifest,chapter])=>{const store=new Map();Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>{if(window.rejectStyleWrite&&k==='shuheng.reader.selectionStyle')throw Error('fixture storage failure');store.set(k,String(v));},removeItem:k=>store.delete(k)}});window.nativeRecords=new Map();window.ShuhengRecords={read:(k,l)=>nativeRecords.get(k)??'',write:(k,l,v)=>{if(window.rejectRecordWrite)return false;nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+'a'.repeat(64)+'&appColors=%23101010%2C%23eeeeee%2C%23aaccff':q)}};window.fetch=async path=>new Response(JSON.stringify(path==='/manifest'?manifest:chapter),{headers:{'Content-Type':'application/json'}});}''',[manifest,chapter])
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
    assert page.evaluate("window.portReaderPalette.bg")=='#101010'
    entry('自定义配色管理')
    editor=page.locator('.sh-preset-editor');name=editor.get_by_role('textbox',name='方案名称')
    name.fill('自定义浅色')
    for i,value in enumerate(['#eeeeee','#202020','#225588']):
        editor.locator('input[type=color]').nth(i).evaluate('(e,v)=>{e.value=v;e.dispatchEvent(new Event("change",{bubbles:true}))}',value)
    editor.get_by_role('button',name='另存当前方案').click()
    expect(editor.get_by_role('button',name='自定义浅色',exact=True)).to_be_visible()
    editor.get_by_role('button',name='应用方案').click()
    assert page.evaluate("window.portReaderPalette.bg")=='#eeeeee'
    assert page.evaluate("window.portReaderPalette.link")=='#225588'
    entry('阅读配置方案')
    editor=page.locator('.sh-preset-editor');name=editor.get_by_role('textbox',name='方案名称');name.fill('论文排版');editor.get_by_role('button',name='另存当前方案').click()
    name.fill('文献阅读');editor.get_by_role('button',name='重命名').click();expect(editor.get_by_role('button',name='文献阅读',exact=True)).to_be_visible()
    # Check no horizontal overflow and all buttons reachable in narrow and landscape/tablet windows.
    for width,height in [(220,600),(360,700),(760,360),(1024,768)]:
        page.set_viewport_size({'width':width,'height':height})
        assert editor.evaluate('e=>e.scrollWidth<=e.clientWidth+1'),(width,height)
        assert editor.get_by_role('button',name='应用方案').is_visible()
    page.set_viewport_size({'width':360,'height':700})
    back();entry('配色方案');page.locator('#format-theme').tap();page.locator('.sh-choice-body').get_by_role('button',name='夜间').tap();page.locator('#format-save').tap();assert page.evaluate("window.portReaderPalette.bg")=='#242424'
    entry('阅读配置方案');editor=page.locator('.sh-preset-editor');editor.get_by_role('button',name='文献阅读',exact=True).click();editor.get_by_role('button',name='应用方案').click();assert page.evaluate("window.portReaderPalette.bg")=='#eeeeee'
    entry('自定义配色管理');editor=page.locator('.sh-preset-editor');editor.get_by_role('button',name='自定义浅色',exact=True).click();editor.get_by_role('button',name='删除',exact=True).click();assert page.evaluate("JSON.parse(localStorage.getItem('shuheng.reader.presets.v1')).palettes.length")==0
    assert page.evaluate("window.portReaderPalette.bg")=='#eeeeee'
    # Native palette updates affect follow-app snapshots, preserve independent ones, and refresh live.
    assert page.evaluate("window.portRefreshColorSettings('#ffffff,#222222,#335577')")
    assert page.evaluate("window.portReaderPalette.bg")=='#eeeeee'
    page.evaluate("""()=>{const k='shuheng.flow.appearance.v1',o=JSON.parse(localStorage.getItem(k));o.theme='shuheng-app';localStorage.setItem(k,JSON.stringify(o));}""")
    assert page.evaluate("window.portRefreshColorSettings('#ffffff,#222222,#335577')")
    assert page.evaluate("window.portReaderPalette.bg")=='#ffffff'
    assert page.evaluate("window.portRefreshColorSettings('#101010,#eeeeee,#aaccff')")
    assert page.evaluate("window.portReaderPalette.bg")=='#101010'
    back();page.locator('.sh-settings .sh-entry').filter(has_text='应用与全局阅读配色').tap();assert page.evaluate('window.testRoutes.at(-1)')=='/__color_management__'
    assert not errors,errors
    browser.close()
print('PASS real reader theme, named palette/profile CRUD, follow-app, responsive layout and snapshot persistence')
