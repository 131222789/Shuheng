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
    def open_pane(i,ref,preface=False):
        key=keys[i]; tag='Alpha' if i==0 else 'Beta';name='ab'[i];pane=page.frame(name=name);assert pane
        chapters={'/book/'+name:{'version':1,'tree':{'n':'html','c':[{'n':'body','c':[{'n':'p','x':f'{tag} {name} 第{j}段 Русский reading text. '+('文字语境 '*(12 if i==0 else 4))} for j in range(180 if i==0 else 90)]}]}} for name in ['chapter.xhtml','second.xhtml']}
        manifest=[{'spine':['chapter.xhtml','second.xhtml'],'book_format':'EPUB','files':{x:{'is_html':True} for x in ['chapter.xhtml','second.xhtml']}},{'title':tag}]
        if preface:
            names=['preface1.xhtml','preface2.xhtml','chapter.xhtml','second.xhtml','afterword.xhtml']
            titles=['译者序','创作论述','第一章','第二章','后记']
            for extra in [names[0],names[1],names[-1]]:
                chapters['/book/'+extra]={'version':1,'tree':{'n':'html','c':[{'n':'body','c':[{'n':'p','x':tag+' '+extra+' '+('长篇介绍文字 ' * 25)} for j in range(200)]}]}}
            manifest[0].update(spine=names,files={x:{'is_html':True} for x in names},toc={'children':[{'title':t,'dest':n} for t,n in zip(titles,names)]})
        pane.set_content(re.sub(r'<script src="[^"]+"></script>','',asset('/continuous-reader')))
        pane.evaluate('''([key,ref,manifest,chapters])=>{const store=parent.sharedStore;Object.defineProperty(window,'localStorage',{value:{getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,String(v)),removeItem:k=>store.delete(k)}});window.ShuhengRecords={read:(k,l)=>parent.nativeRecords.get(k)??'',write:(k,l,v)=>{if(k!==key||window.rejectRecordWrite)return false;parent.nativeRecords.set(k,String(v));return true;}};const P=window.URLSearchParams;window.URLSearchParams=class extends P{constructor(q){super(q===''?'?book='+key+(ref?'&splitReference=1':''):q)}};window.fetch=async path=>new Response(JSON.stringify(path==='/manifest'?manifest:chapters[path]),{headers:{'Content-Type':'application/json'}});}''',[key,ref,manifest,chapters])
        pane.evaluate(asset('/reader-menu.js'));js=asset('/continuous-reader.js').replace('function nativeRoute(path){location.href=path;}','function nativeRoute(path){window.testRoute=path;}');pane.evaluate(js[:js.rindex('})();')]+'''window.testSync={changeCrossMode,readingEntry,pageNumber,pageCount,persistAppearance,refreshAppearance,collectFonts,get appearance(){return appearance}};})();''')
        expect(pane.frame_locator('iframe[data-index="0"]').locator('p').nth(1)).to_contain_text(tag);page.wait_for_timeout(550)
        return pane
    a=open_pane(0,False);b=open_pane(1,True);a.evaluate('window.portSplitReading=true')
    # Default font is available before asynchronous system font catalog; a removed
    # built-in sans preference falls back, but a user-imported same-name face works.
    assert a.evaluate('testSync.appearance.font')=='思源宋体 CN VF'
    def face_css(pane):return pane.evaluate("testSync.readingEntry().frame.contentDocument.getElementById('shuheng-flow-fonts').textContent")
    assert '/__system_font__/900001' in face_css(a)
    a.evaluate("testSync.persistAppearance({...testSync.appearance,font:'思源黑体 CN VF'},'book');testSync.refreshAppearance()")
    assert '/__system_font__/900001' in face_css(a)
    a.evaluate("window.portSystemFonts=[{name:'思源黑体 CN VF',faces:[{id:'12',version:'a'.repeat(64),weight:400,italic:false}]}];testSync.collectFonts();testSync.refreshAppearance()")
    assert '/__system_font__/12/'+'a'*64 in face_css(a)
    a.evaluate("testSync.persistAppearance({...testSync.appearance,font:'思源宋体 CN VF'},'book');testSync.refreshAppearance()")
    assert '/__system_font__/900001' in face_css(a)
    page.wait_for_timeout(400)
    print('PASS default serif, retired sans fallback, imported replacement and versioned face URL')
    # Select a position on either side; structural coordinate is paragraph fraction,
    # independent of different text lengths or screen dimensions.
    assert a.evaluate('window.portSplitSyncTo(0.42)')
    page.wait_for_timeout(700)
    pa=a.evaluate('window.portSplitSyncState()');assert pa and pa['group']==0,pa
    assert abs(pa['progress']-.42)<.045,pa
    assert b.evaluate('window.portSplitSyncTo(0.42)')
    page.wait_for_timeout(700)
    pb=b.evaluate('window.portSplitSyncState()');assert pb and abs(pb['progress']-.42)<.055,pb
    assert pa['offset']>pb['offset']*1.5,(pa,pb)
    # Independent layouts and inverse mapping; the other view remains unchanged.
    b.evaluate("window.portSplitSyncTo(.7)");page.wait_for_timeout(500)
    assert abs(b.evaluate('window.portSplitSyncState().progress')-.7)<.055
    assert abs(a.evaluate('window.portSplitSyncState().progress')-pa['progress'])<.03
    assert a.evaluate('window.portSplitSyncTo(1.35)');page.wait_for_timeout(700);assert a.evaluate('window.portSplitSyncState().group')==1
    assert b.evaluate('window.portSplitSyncTo(1.35)');page.wait_for_timeout(700);assert b.evaluate('window.portSplitSyncState().group')==1
    a.evaluate('testSync.changeCrossMode("paged")');page.wait_for_timeout(500)
    assert a.evaluate('window.portSplitSyncTo(0.6)');page.wait_for_timeout(550)
    pos=a.evaluate('window.portSplitSyncState()');assert pos and pos['group']==0 and abs(pos['progress']-.6)<.10,pos
    assert a.evaluate('testSync.pageNumber(testSync.readingEntry())')>0
    assert b.evaluate('window.portSplitSyncState().group')==1
    print('PASS unequal paragraph counts and lengths, cross-chapter sync, paged and continuous structural positioning, independent pane navigation')
    # Capture deliberately non-line-aligned viewports. The old proportional
    # restore can land on a different line or page; use exact paired snapshots.
    a.evaluate('testSync.changeCrossMode("continuous")');page.wait_for_timeout(500)
    def state(pane): return pane.evaluate('window.portSplitSyncState()')
    def coord(st):return st['group']+st['progress']
    def apply(pane,serial,coordinate,snapshot=None):
        assert pane.evaluate('([id,c,s])=>window.portSplitSyncApply(id,c,s)',[serial,coordinate,snapshot])
        page.wait_for_function('()=>true')
        for _ in range(100):
            result=pane.evaluate('id=>window.portSplitSyncResult(id)',serial)
            if result and not result['pending']:
                assert result['state'],result
                return result['state']
            page.wait_for_timeout(50)
        raise AssertionError('no landing acknowledgement')
    for pane,offset in [(a,.38),(b,.26)]:
        assert pane.evaluate('c=>window.portSplitSyncTo(c)',offset)
        page.wait_for_timeout(500)
        pane.evaluate('window.scrollBy(0,13)');page.wait_for_timeout(200)
    anchor_a,anchor_b=state(a),state(b)
    assert anchor_a and anchor_b and anchor_a['group']==anchor_b['group']==0,(anchor_a,anchor_b)
    def same(actual,want):
        assert actual['chapter']==want['chapter'],(actual,want)
        if want['page']>=0:assert actual['page']==want['page'],(actual,want)
        else:assert abs(actual['localY']-want['localY'])<=2,(actual,want)
    serial=100
    for source,target,src0,dst0 in [(a,b,anchor_a,anchor_b),(b,a,anchor_b,anchor_a)]*3:
        # Simulate moving the active pane forward and back. Destination
        # receives an independently computed coordinate, then anchor snapshot.
        serial+=1;apply(source,serial,coord(src0)+.13)
        serial+=1;apply(target,serial,coord(dst0)+.13)
        serial+=1;same(apply(source,serial,coord(src0),src0),src0)
        serial+=1;same(apply(target,serial,coord(dst0),dst0),dst0)
    print('PASS 6 bidirectional continuous round trips, exact viewport restoration')
    a.evaluate('testSync.changeCrossMode("paged")');b.evaluate('testSync.changeCrossMode("paged")');page.wait_for_timeout(650)
    serial+=1;anchor_a=apply(a,serial,.33);serial+=1;anchor_b=apply(b,serial,.25)
    for source,target,src0,dst0 in [(a,b,anchor_a,anchor_b),(b,a,anchor_b,anchor_a)]*2:
        serial+=1;apply(source,serial,.72);serial+=1;apply(target,serial,.63)
        serial+=1;same(apply(source,serial,coord(src0),src0),src0)
        serial+=1;same(apply(target,serial,coord(dst0),dst0),dst0)
    print('PASS 4 bidirectional paged round trips, exact page restoration')
    # A canceled operation must not publish a stale landing record.
    serial+=1;a.evaluate('id=>{window.portSplitSyncApply(id,.7,null);window.portSplitSyncCancel()}',serial);page.wait_for_timeout(250)
    assert a.evaluate('id=>window.portSplitSyncResult(id)',serial) is None
    serial+=1;same(apply(a,serial,coord(anchor_a),anchor_a),anchor_a)
    print('PASS canceled request invalidation and new request acknowledgement')
    # A translated volume contains extra front and back matter. A range menu
    # must get the actual ordered logical groups, not the current loaded window.
    page.evaluate("parent.nativeRecords.delete('b'.repeat(64))")
    b=open_pane(1,True,True)
    b.evaluate('testSync.changeCrossMode("continuous")');page.wait_for_timeout(600)
    catalog=b.evaluate('window.portSplitSyncCatalog()');assert catalog,catalog
    assert [c['title'] for c in catalog['chapters']]==['译者序','创作论述','第一章','第二章','后记'],catalog
    assert catalog['state']['count']==5,catalog
    assert catalog['state']['group']==0,catalog
    serial+=1;body=apply(b,serial,2.4);assert body['group']==2 and body['chapter']=='chapter.xhtml',body
    serial+=1;body=apply(b,serial,3.5);assert body['group']==3 and body['chapter']=='second.xhtml',body
    serial+=1;apply(b,serial,1.1)
    catalog=b.evaluate('window.portSplitSyncCatalog()');assert catalog['state']['group']==1 and len(catalog['chapters'])==5,catalog
    print('PASS translated book catalog with two introductions and afterword, body-only target positioning')
    assert not errors,errors
    browser.close()
