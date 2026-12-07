from pathlib import Path
from playwright.sync_api import sync_playwright
import os
root=Path(__file__).resolve().parents[2]; source=(root/'tools/continuous_reader.js').read_text()
helpers=source[source.index('function textNodes('):source.index('function chapterEntry(')]+source[source.index('function quoteContext('):source.index('window.portQuoteDraft=null;')]
helpers="(()=>{\n"+helpers+"\nwindow.quoteRanges=quoteRanges;window.quoteContext=quoteContext;})()"
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.environ.get('SHUHENG_CHROMIUM','/usr/bin/chromium'),args=['--no-sandbox'])
    page=browser.new_page();page.set_content('<body><p>第一句。第二句含有<strong>关键词</strong>。第三句！第四句？</p><p>Первое предложение. Второе содержит <em>слово</em>. Третье предложение! Четвёртое.</p><p>😀ABC😀DEF</p><p>短段落。</p></body>')
    page.evaluate(helpers)
    result=page.evaluate('''()=>{const all=document.body.textContent;const cap=(term,offset=0)=>{const start=all.indexOf(term,offset);if(start<0)throw Error(term);return quoteRanges(document,{start,end:start+term.length},all)};return {all,chinese:cap('关键词'),russian:cap('слово'),emoji:cap('ABC'),mixed:cap('第四句？Первое'),first:cap('第一句'),last:cap('短段落')};}''')
    def get(rows,label):return next(x for x in rows if x['label']==label)
    assert get(result['chinese'],'完整句子')['text']=='第二句含有关键词。'
    assert get(result['chinese'],'完整段落')['text']=='第一句。第二句含有关键词。第三句！第四句？'
    assert get(result['chinese'],'段内前后各一句')['text']=='第一句。第二句含有关键词。第三句！'
    assert get(result['chinese'],'段内前后各三句')['text']==get(result['chinese'],'完整段落')['text']
    assert get(result['russian'],'完整句子')['text']=='Второе содержит слово.'
    assert get(result['russian'],'完整段落')['text']=='Первое предложение. Второе содержит слово. Третье предложение! Четвёртое.'
    assert get(result['russian'],'段内前后各一句')['text']=='Первое предложение. Второе содержит слово. Третье предложение!'
    assert get(result['emoji'],'完整段落')['text']=='😀ABC😀DEF'
    assert get(result['mixed'],'完整句子')['text']=='第四句？Первое предложение.'
    assert get(result['first'],'前后各 500 字符')['start']==0
    assert get(result['last'],'前后各 500 字符')['text'].endswith('短段落。')
    # Use JS UTF-16 positions when verifying Unicode, exactly as the reader's anchor logic does.
    assert page.evaluate('''data=>Object.entries(data).filter(([k])=>k!=='all').every(([k,rows])=>rows.every(r=>data.all.slice(r.start,r.start+r.text.length)===r.text && JSON.stringify(quoteContext(data.all,r.start,r.start+r.text.length))===JSON.stringify({before:r.before,after:r.after})))''',result)
    page.set_content('<body><p>'+('文'*4100)+'。关键词。</p><p>另一个段落。</p></body>');page.evaluate(helpers)
    assert page.evaluate('''()=>{const all=document.body.textContent,start=all.indexOf('关键词');const choices=quoteRanges(document,{start,end:start+3},all);return !choices.some(r=>r.label==='完整段落')&&choices.every(r=>r.text.length<=4000)&&choices.some(r=>r.label==='完整句子');}''')
    page.set_content('<body><p>One. Two contains <b>word</b>. Three!</p></body>');page.evaluate(helpers)
    assert page.evaluate('''()=>{Intl.Segmenter=undefined;const all=document.body.textContent,start=all.indexOf('word');return quoteRanges(document,{start,end:start+4},all).find(r=>r.label==='完整句子').text==='Two contains word.';}''')
    page.set_content('<body><p>'+('字'*50)+'😀关键词'+('文'*50)+'😀</p></body>');page.evaluate(helpers)
    assert page.evaluate('''()=>{const all=document.body.textContent,start=all.indexOf('关键词');return quoteRanges(document,{start,end:start+3},all).every(r=>!(/[\\ud800-\\udbff]$/u.test(r.text)||/^[\\udc00-\\udfff]/u.test(r.text)));}''')
    browser.close()
print('PASS 15 quotation range assertions: Chinese, Russian, inline tags, multi-block, context bounds, UTF-16, size limit and fallback')
