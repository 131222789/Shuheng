"""Computed chrome style, no book DOM pollution, and shipped assets integrity."""
from pathlib import Path
import hashlib,json,os
from playwright.sync_api import sync_playwright
root=Path(__file__).resolve().parents[2]
assets=root/'app/src/main/assets/reader';routes=json.loads((assets/'routes.json').read_text())
for route,v in routes.items():
    assert hashlib.sha256((assets/v['file']).read_bytes()).hexdigest()+'.bin'==v['file'],route
assert len(routes)==3
with sync_playwright() as p:
    b=p.chromium.launch(executable_path=os.environ.get('SHUHENG_CHROMIUM','/usr/bin/chromium'),args=['--no-sandbox'])
    page=b.new_page(viewport={'width':360,'height':720},has_touch=True)
    page.set_content('''<style>button{border-radius:2px;min-height:20px}</style><button id="book">Book control</button><div class="sh-secondary"><button id="action">Action</button><button id="disabled" disabled>Disabled</button><button id="selected" aria-pressed="true">Selected</button></div><div id="search-panel"><button id="search-run">Search</button><input id="search-query"><label>范围<select id="choice"><option value="all">全部</option><option value="book">本书</option><option disabled>不可选</option></select></label><input type="color" id="color" value="#ffffff" aria-label="背景颜色"></div><iframe srcdoc="<button id='bookframe'>Text</button>"></iframe>''')
    page.evaluate((assets/routes['/reader-menu.js']['file']).read_text())
    page.evaluate("PortReaderPalette.apply({background:'#f5f0e6',foreground:'#302c27'})")
    css=lambda selector,key:page.locator(selector).evaluate('(e,k)=>getComputedStyle(e)[k]',key)
    assert css('#action','borderRadius')=='8px';assert css('#action','minHeight')=='44px';assert css('#disabled','opacity')=='0.4'
    assert css('#book','borderRadius')=='2px';assert css('#book','minHeight')=='20px';assert page.frame_locator('iframe').locator('#bookframe').evaluate("e=>e.ownerDocument.querySelector('#sh-unified-chrome')===null")
    assert css('#action','borderTopWidth')=='0px';assert css('#search-query','borderTopWidth')=='1px'
    page.locator('#choice').tap();assert page.locator('.sh-choice-layer').is_visible();assert page.locator('#sh-choice-title').inner_text()=='范围';assert page.locator('.sh-choice-body').get_by_role('button',name='不可选').is_disabled();page.locator('.sh-choice-body').get_by_role('button',name='本书').click();assert page.locator('#choice').input_value()=='book';assert page.locator('.sh-choice-layer').count()==0
    page.locator('#color').tap();assert page.locator('.sh-choice-layer').is_visible();page.locator('.sh-choice-body input[type=text]').fill('#abcdef');page.locator('.sh-choice-footer').get_by_role('button',name='确定').click();assert page.locator('#color').input_value()=='#abcdef'
    page.locator('#choice').tap();assert page.evaluate('PortReaderPalette.closeChoice()');assert page.locator('#choice').input_value()=='book'
    assert css('#selected','backgroundColor')=='rgb(221, 216, 207)';assert css('#search-run','backgroundColor')=='rgb(48, 44, 39)'
    page.evaluate("PortReaderPalette.apply({background:'#101010',foreground:'#eeeeee'})")
    assert css('#search-run','backgroundColor')=='rgb(238, 238, 238)';assert css('#search-run','color')=='rgb(16, 16, 16)'
    assert page.evaluate("PortReaderPalette.nativeRoute('/__screen_direction__')")=='/__screen_direction__?bg=%23101010&fg=%23eeeeee'
    assert page.locator('#sh-unified-chrome').count()==1
    b.close()
print('PASS 3 routes, control radius/height, disabled and selected states, palette switching, native direction palette, isolated book DOM')
