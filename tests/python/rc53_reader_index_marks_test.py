"""Compare actual optimized chapter lookup and mark application against the prior algorithm."""
from pathlib import Path
from playwright.sync_api import sync_playwright
import os
root=Path(__file__).resolve().parents[2]
s=(root/'tools/continuous_reader.js').read_text()
idx=s[s.index('function spineIndex('):s.index('function buildToc()')]
mark=s[s.index('function applyMarks('):s.index('\n',s.index('function applyMarks('))]
nodes=s[s.index('function textNodes('):s.index('\n',s.index('function textNodes('))]
# Independent RC5.2-style full node scan, with the same descending range application.
old='''function oldMarks(doc,items){const all=doc.body.textContent;const list=textNodes(doc);for(const x of items.slice().sort((a,b)=>b.start-a.start)){for(let i=list.length-1;i>=0;i--){const {n,start,end}=list[i];const a=Math.max(start,x.start),b=Math.min(end,x.end);if(b<=a||!n.parentNode)continue;const part=n.splitText(a-start);part.splitText(b-a);const m=doc.createElement('mark');m.dataset.flowMark=x.id;m.style.cssText='background:'+markShade(x.color)+'!important;color:inherit!important;';part.replaceWith(m);m.append(part);}}}'''
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.environ.get('SHUHENG_CHROMIUM','/usr/bin/chromium'),args=['--no-sandbox'])
    page=browser.new_page();page.set_content('<body></body>')
    result=page.evaluate('''()=>{let spine=Array.from({length:20000},(_,i)=>'c'+i),spinePositions=new Map();spine.push('c10');let selected=null,statsAnchor=null,records={items:[]};const resetStatsAnchor=()=>{},readableMarks=()=>{},markShade=()=> '#ffff00';'''+idx+nodes+mark+old+'''
      indexSpine();let matches=spine.every(x=>spineIndex(x)===spine.indexOf(x)&&spineContains(x));if(!matches||spineIndex('missing')!==-1||spineContains('missing'))throw Error('chapter index mismatch');
      const a=document.implementation.createHTMLDocument('A'),b=document.implementation.createHTMLDocument('B');let content='';for(let i=0;i<10000;i++)content+='<p>正文'+i+' <b>俄语</b> текст.</p>';a.body.innerHTML=b.body.innerHTML=content;a.body.normalize();b.body.normalize();const all=a.body.textContent;const terms=[];let off=0;for(let i=0;i<500;i++){const start=all.indexOf('俄语 текст.',off);if(start<0)throw Error('fixture');terms.push({chapter:'c0',kind:i%2?'note':'highlight',id:'m'+i,start,end:start+9,quote:all.slice(start,start+9),color:'yellow'});off=start+10;}
      records.items=terms;let t=performance.now();oldMarks(a,terms);let oldMs=performance.now()-t;t=performance.now();applyMarks({index:0,frame:{contentDocument:b}});let newMs=performance.now()-t;
      if(a.body.innerHTML!==b.body.innerHTML||b.body.textContent!==all)throw Error('mark output mismatch');const count=b.querySelectorAll('mark').length;applyMarks({index:0,frame:{contentDocument:b}});if(a.body.innerHTML!==b.body.innerHTML)throw Error('reapply mismatch');records.items=[];applyMarks({index:0,frame:{contentDocument:b}});if(b.querySelector('mark')||b.body.textContent!==all)throw Error('clear mismatch');return {count,oldMs,newMs};}''')
    browser.close()
print('PASS 20,000 chapter index lookups including duplicate/missing, 10,000 paragraphs, 500 mark ranges, reapply/clear; rendered fragments',result['count'],'desktop timing (ms, illustrative):',round(result['oldMs'],1),'->',round(result['newMs'],1))
