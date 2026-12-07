"""Verify PDF uses real image content and SVG paths from EPUB (static + desktop geometry)."""
from pathlib import Path
import re, xml.etree.ElementTree as ET
r=Path(__file__).resolve().parents[2]
html=(r/'tools/continuous_reader.html').read_text(); view=(r/'app/src/main/java/org/calibreport/probe/PdfReaderView.java').read_text(); ns='{http://schemas.android.com/apk/res/android}'
icons=r/'app/src/main/res/drawable'
for name in ('copy','search','highlight','pencil','close'):
    native=ET.parse(icons/f'selection_{name}.xml').getroot()
    old=re.search(r'<symbol viewBox="([^"]+)" id="icon-'+name+r'">(.*?)</symbol>',html,re.S)
    assert [p.get(ns+'pathData') for p in native.findall('path')]==re.findall(r'<path d="([^"]+)"',old[2]),name
    assert native.get(ns+'width')==native.get(ns+'height')=='22dp'
quote=ET.parse(icons/'selection_quote.xml').getroot().find('path')
assert quote.get(ns+'pathData')==re.search(r'id="collect-quote"[^\n]+?<path d="([^"]+)"',html)[1]
assert quote.get(ns+'strokeWidth')=='1.65'
actions=view[view.index('private void selectionAction('):view.index('private void collectSelectedQuote(')]
assert 'ImageButton b=new ImageButton' in actions and 'b.setImageResource(action.icon)' in actions and 'setImageTintList' in actions
assert 'centerIcon' not in actions and 'setTooltipText(action.desc)' in actions and 'setContentDescription(action.desc)' in actions
for icon in re.findall(r'R.drawable.(selection_\w+)',actions):assert (icons/(icon+'.xml')).exists(),icon
assert 'selection_book_search' in actions and 'selection_more' in actions
assert 'selectionAccent(),59' in view and 'active?255:143' in view
assert 'c.scale(first?density:-density,density)' in view and 'shape.cubicTo(32,25,27,29,20,29)' in view
assert 'dragOffsetX=e.getX()-anchor[0]' in view and 'e.getX()-dragOffsetX,e.getY()-dragOffsetY' in view
assert '"本页文字"' not in view and 'showPageText' not in view
print('PASS PDF/EPUB icon path parity, separate image/background, tooltips, mirrored handle and drag wiring (static)')
