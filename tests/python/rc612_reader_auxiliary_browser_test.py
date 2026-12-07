"""RC6.1.2 restored reading navigation, reference mode, footnotes and auto-scroll controls."""
from pathlib import Path
import json, os, re
from playwright.sync_api import sync_playwright, expect
root=Path(__file__).resolve().parents[2]
assets=root/'app/src/main/assets/reader'
routes=json.loads((assets/'routes.json').read_text(encoding='utf-8'))
def asset(path): return (assets/routes[path]['file']).read_text(encoding='utf-8')
spine=['first.xhtml','second.xhtml']
manifest=[{
    'spine':spine,'book_format':'EPUB','link_uid':'shuhenglink',
    'files':{p:{'is_html':True} for p in spine+['notes.xhtml']},
    'toc':{'children':[{'dest':'first.xhtml','title':'第一章','children':[]},{'dest':'second.xhtml','title':'第二章','children':[]}]},
    'sh_stats_chars':10000,'sh_stats_words':2000
},{'title':'RC6.1.2 测试书','authors':['测试作者'],'publisher':'测试出版社','publication_date':'2026','languages':['ru']}]
def p(text): return {'n':'p','x':text}
first_nodes=[p(f'第一章第{i}段 TARGET alpha beta gamma') for i in range(1,16)]
first_nodes[0]['c']=[{'n':'a','a':[['role','doc-noteref'],['data-shuhenglink',json.dumps({'name':'notes.xhtml','frag':'note-1'},ensure_ascii=False)]],'x':'[1]'}]
second_nodes=[p(f'第二章第{i}段 TARGET delta epsilon') for i in range(1,16)]
chapters={
 '/book/first.xhtml':{'version':1,'tree':{'n':'html','c':[{'n':'body','c':first_nodes}]}},
 '/book/second.xhtml':{'version':1,'tree':{'n':'html','c':[{'n':'body','c':second_nodes}]}},
 '/book/notes.xhtml':{'version':1,'tree':{'n':'html','c':[{'n':'body','c':[{'n':'ol','c':[{'n':'li','a':[['id','note-1'],['data-epub-type','footnote']],'x':'脚注正文：这里是注释内容。'}]}]}]}}
}
with sync_playwright() as pwt:
    browser=pwt.chromium.launch(executable_path=os.environ.get('SHUHENG_CHROMIUM','/usr/bin/chromium'),args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':390,'height':640},has_touch=True);page.set_default_timeout(15000)
    errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
    page.set_content(re.sub(r'<script src="[^"]+"></script>','',asset('/continuous-reader')))
    page.evaluate('''([manifest,chapters])=>{const store=new Map();Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,String(v)),removeItem:k=>store.delete(k)}});window.nativeRecords=new Map();window.ShuhengRecords={read:(k,l)=>nativeRecords.get(k)??'',write:(k,l,v)=>{nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+'a'.repeat(64):q)}};window.fetch=async path=>new Response(JSON.stringify(path==='/manifest'?manifest:chapters[path]),{headers:{'Content-Type':'application/json'}});}''',[manifest,chapters])
    page.evaluate(asset('/reader-menu.js'))
    js=asset('/continuous-reader.js')
    js=js.replace('function nativeRoute(path){location.href=path;}','function nativeRoute(path){window.testRoute=path;}')
    js=js[:js.rindex('})();')]+'''window.testPage={openBookMetadata,openNavigationPanel,navigateChapter,navigateBookEdge,openReadingMode,openReferenceJump,jumpToReference,toggleReferenceMode,openSearch,jumpSearchResult,runSearch,showFootnote,closeFootnote,readingEntry,positionNow,framesRef:()=>frames,searchHits:()=>searchMatches,autoBounds,startAuto,stopAuto,autoStep,setAutoSpeed,get autoRunning(){return !!auto},get autoPrefs(){return autoPrefs},set autoPrefs(v){autoPrefs=v},get referenceMode(){return referenceMode}};})();'''
    page.evaluate(js)
    page.wait_for_function('window.testPage?.readingEntry()')
    page.wait_for_timeout(350)
    # Metadata panel is reachable from the unified main menu.
    page.touchscreen.tap(8,20);expect(page.locator('#reader-menu')).to_be_visible()
    page.get_by_role('button',name='书籍信息',exact=True).tap()
    expect(page.locator('#reader-menu')).to_contain_text('RC6.1.2 测试书')
    expect(page.locator('#reader-menu')).to_contain_text('测试作者')
    page.locator('#reader-menu button[aria-label="关闭"]').tap()
    # Chapter navigation and full-book edges.
    page.touchscreen.tap(8,20);expect(page.locator('#reader-menu')).to_be_visible()
    page.get_by_role('button',name='导航',exact=True).tap()
    page.get_by_role('button',name='下一章',exact=True).tap();page.wait_for_timeout(250)
    assert page.evaluate("testPage.positionNow()?.chapter")=='second.xhtml'
    page.evaluate('testPage.navigateBookEdge(false)');page.wait_for_timeout(250)
    assert page.evaluate("testPage.positionNow()?.chapter")=='first.xhtml'
    page.evaluate('testPage.navigateBookEdge(true)');page.wait_for_timeout(250)
    assert page.evaluate("testPage.positionNow()?.chapter")=='second.xhtml'
    # Reference mode and paragraph-number jump through the reader menu.
    page.touchscreen.tap(8,20);expect(page.locator('#reader-menu')).to_be_visible()
    page.get_by_role('button',name='阅读模式',exact=True).tap()
    page.get_by_role('button',name='开启参考模式',exact=True).tap();page.wait_for_timeout(150)
    expect(page.frame_locator('iframe[data-index="1"]').locator('p[data-calibre-ref-num="1.3"]')).to_have_count(1)
    assert page.evaluate('testPage.referenceMode') is True
    page.get_by_role('button',name='按段落编号跳转',exact=True).tap()
    page.get_by_role('textbox',name='参考编号').fill('0.4')
    page.get_by_role('button',name='跳转',exact=True).click();page.wait_for_timeout(250)
    assert page.evaluate("testPage.positionNow()?.chapter")=='first.xhtml'
    assert page.evaluate("testPage.readingEntry().frame.contentDocument.querySelector('p[data-calibre-ref-num=\\\"0.4\\\"]')!==null")
    # Footnote link in the source chapter opens a semantic footnote popup.
    page.frame_locator('iframe[data-index="0"]').locator('a[role="doc-noteref"]').click()
    expect(page.locator('#flow-footnote-overlay')).to_be_visible()
    page.wait_for_function("document.querySelector('#flow-footnote-frame')?.contentDocument?.body?.innerText.includes('脚注正文')")
    expect(page.locator('#flow-footnote-status')).to_have_text('')
    page.get_by_role('button',name='关闭',exact=True).last.tap()
    expect(page.locator('#flow-footnote-overlay')).to_have_count(0)
    # Search previous/next result navigation and retained current-hit index.
    page.evaluate('testPage.openSearch()')
    page.locator('#search-query').fill('TARGET')
    page.locator('#search-run').click()
    expect(page.locator('#search-status')).to_have_text('30 条结果')
    expect(page.locator('#search-next')).to_be_enabled()
    page.locator('#search-next').click();page.wait_for_timeout(250)
    page.evaluate('testPage.openSearch()')
    expect(page.locator('#search-current')).to_have_text('第 1 条 / 共 30 条')
    page.locator('#search-next').click();page.wait_for_timeout(250)
    page.evaluate('testPage.openSearch()')
    expect(page.locator('#search-current')).to_have_text('第 2 条 / 共 30 条')
    page.locator('#search-prev').click();page.wait_for_timeout(250)
    page.evaluate('testPage.openSearch()')
    expect(page.locator('#search-current')).to_have_text('第 1 条 / 共 30 条')
    page.locator('#search-close').click()
    # Quick speed slider, persistent stop-at-chapter-end preference and chapter-end spacing.
    page.touchscreen.tap(8,20);expect(page.locator('#reader-menu')).to_be_visible();page.get_by_role('button',name='阅读模式',exact=True).tap()
    speed=page.get_by_role('slider',name='自动滚动速度')
    expect(speed).to_be_visible();speed.evaluate('(el)=>{el.value=88;el.dispatchEvent(new Event("change",{bubbles:true}))}')
    assert page.evaluate('testPage.autoPrefs.speed')==88
    page.locator('#reader-menu button[aria-label="关闭"]').click()
    page.evaluate('testPage.navigateBookEdge(false);testPage.autoPrefs={...testPage.autoPrefs,stopAtChapterEnd:true};testPage.startAuto();')
    page.evaluate('''()=>{const b=testPage.autoBounds(0);window.scrollTo(0,b.hi);testPage.autoStep(performance.now()+10)}''')
    assert page.evaluate('testPage.autoRunning') is False
    assert '已到达本章末尾' in page.locator('#record-status').inner_text() or page.locator('#status').inner_text()=='已到达本章末尾'
    assert abs(float(page.evaluate('''()=>parseFloat(getComputedStyle(testPage.readingEntry().frame.contentDocument.body).paddingBottom)'''))-224)<2
    assert not errors,errors
    browser.close()
print('PASS metadata, chapter/book navigation, reference mode/jump, semantic footnote popup, search hit navigation, auto-scroll slider and chapter-end stop/spacing')
