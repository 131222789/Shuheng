"""Shipped reader: uncapped search, continuous incremental rendering, hierarchical navigation."""
from pathlib import Path
import json, os, re
from playwright.sync_api import sync_playwright, expect
root=Path(__file__).resolve().parents[2];assets=root/'app/src/main/assets/reader';routes=json.loads((assets/'routes.json').read_text())
def asset(path):return (assets/routes[path]['file']).read_text()
spine=['first.xhtml','second.xhtml','third.xhtml']
def node(title,dest=None,frag=None,children=()):return dict(title=title,dest=dest,frag=frag,children=list(children))
toc=node(None,children=[node('卷一',children=[node('篇一','first.xhtml','a',children=[node('节一','first.xhtml','a'),node('节二','first.xhtml','b')]),node('篇二','second.xhtml','a')]),node('卷二',children=[node('篇三','third.xhtml','b')])])
manifest=[dict(spine=spine,book_format='EPUB',files={p:{'is_html':True} for p in spine},toc=toc),{'title':'多层目录测试'}]
chapters={}
for i,p in enumerate(spine):
    children=[{'n':'h2','a':[['id','a']],'x':f'开始 {i}'},{'n':'p','x':'检索标记 中文 русский. '*210},{'n':'h2','a':[['id','b']],'x':f'内部标题 {i}'},{'n':'p','x':'检索标记 中文 русский. '*210},{'n':'p','x':f'末尾 {i}'}]
    chapters['/book/'+p]={'version':1,'tree':{'n':'html','c':[{'n':'body','c':children}]}}
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.environ.get('SHUHENG_CHROMIUM','/usr/bin/chromium'),args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':360,'height':700},has_touch=True);page.set_default_timeout(12000);errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
    page.set_content(re.sub(r'<script src="[^"]+"></script>','',asset('/continuous-reader')))
    page.evaluate('''([manifest,chapters])=>{const store=new Map();Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,String(v)),removeItem:k=>store.delete(k)}});window.nativeRecords=new Map();window.ShuhengRecords={read:(k,l)=>nativeRecords.get(k)??'',write:(k,l,v)=>{nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+'a'.repeat(64):q)}};window.fetch=async path=>new Response(JSON.stringify(path==='/manifest'?manifest:chapters[path]),{headers:{'Content-Type':'application/json'}});}''',[manifest,chapters])
    page.evaluate(asset('/reader-menu.js'));page.evaluate(asset('/continuous-reader.js').replace('function nativeRoute(path){location.href=path;}','function nativeRoute(path){window.testRoute=path;}'))
    expect(page.frame_locator('iframe[data-index="0"]').locator('#a')).to_have_text('开始 0');page.wait_for_timeout(700)
    def menu(name):
        # use iframe header tap when it occupies top of screen
        page.touchscreen.tap(8,20);expect(page.locator('#reader-menu')).to_be_visible();page.get_by_role('button',name=name,exact=True).tap()
    menu('目录');tree=page.locator('.toc-tree');expect(tree.get_by_role('button',name='卷一',exact=True)).to_be_visible();expect(tree.get_by_role('button',name='卷二',exact=True)).to_be_visible()
    page.get_by_role('button',name='收起全部',exact=True).click();assert tree.locator('.toc-node').count()==2
    tree.get_by_role('button',name='展开卷一',exact=True).click();tree.get_by_role('button',name='展开篇一',exact=True).click();expect(tree.get_by_role('button',name='节二',exact=True)).to_be_visible()
    page.get_by_role('searchbox',name='搜索目录').fill('节二');assert tree.locator('.reader-chapter').all_text_contents()==['卷一','篇一','节二']
    page.get_by_role('searchbox',name='搜索目录').fill('卷二');assert tree.locator('.reader-chapter').all_text_contents()==['卷二','篇三']
    page.get_by_role('searchbox',name='搜索目录').fill('节二');tree.get_by_role('button',name='节二',exact=True).click();page.wait_for_timeout(450)
    assert page.evaluate('''()=>{const f=document.querySelector('iframe[data-index="0"]');return Math.abs(f.getBoundingClientRect().top+f.contentDocument.getElementById('b').getBoundingClientRect().top)<100}''')
    menu('目录');expect(tree.locator('[aria-current=true]')).to_have_text('节二');page.evaluate('window.portReaderBack()');page.evaluate('window.portReaderBack()');
    menu('搜索');page.locator('#search-query').fill('检索标记');page.locator('#search-run').click();expect(page.locator('#search-run')).to_be_enabled(timeout=20000);expect(page.locator('#search-status')).to_have_text('1260 条结果');assert 0<page.locator('.search-result').count()<1260
    assert page.locator('#search-page-bar,#search-page-prev,#search-page-next').count()==0
    scroll=page.locator('#search-panel .sh-sec-body')
    for fraction in [0.25,0.5,0.75,1]:
        scroll.evaluate('(el,f)=>el.scrollTop=(el.scrollHeight-el.clientHeight)*f',fraction)
        page.wait_for_timeout(120)
        assert 0<page.locator('.search-result').count()<40
        expected=1259 if fraction==1 else int(1260*fraction)
        indexes=[int(v) for v in page.locator('.search-result').evaluate_all('(els)=>els.map(el=>el.dataset.resultIndex)')]
        assert abs(indexes[-1]-expected)<30,(fraction,indexes)
    last=page.locator('.search-result[data-result-index="1259"]')
    expect(last).to_be_visible()
    last.scroll_into_view_if_needed();saved=scroll.evaluate('(el)=>el.scrollTop')
    last.click();page.wait_for_timeout(650)
    assert page.evaluate('window.portBeginSessionSwitch(0)')=='ready';assert page.evaluate('JSON.parse(nativeRecords.get("a".repeat(64))).position.chapter')=='third.xhtml'
    menu('搜索');expect(page.locator('#search-status')).to_have_text('1260 条结果');assert abs(scroll.evaluate('(el)=>el.scrollTop')-saved)<5
    page.locator('#search-query').fill('末尾 0');page.locator('#search-run').click();expect(page.locator('#search-run')).to_be_enabled();expect(page.locator('#search-status')).to_have_text('1 条结果');expect(page.locator('.search-result')).to_have_count(1);assert scroll.evaluate('(el)=>el.scrollTop')==0
    assert not errors,errors
    browser.close()
print('PASS 1260 full-book hits, continuous virtual list and scroll restoration, last hit navigation, nested headings, ancestor search and fragment selection')
