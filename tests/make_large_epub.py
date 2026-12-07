#!/usr/bin/env python3
"""Generate an original synthetic EPUB3 for manual device stress testing. No external texts."""
import argparse
from pathlib import Path
import random
from xml.sax.saxutils import escape
import zipfile
import xml.etree.ElementTree as ET

COUNT=240
PARAGRAPHS=80
PHRASES=(
    '这是一段用于验证章节布局、滚动和文本定位的合成文字。',
    '电子书中的书签和批注应当关联到独立的原文位置。',
    '这一行仅供软件测试，不代表任何真实出版物的内容。',
    'Текст предназначен для проверки поиска и сохранения позиции чтения. ',
    'При смене размера шрифта положение в книге должно сохраняться. ',
    'Проверяется независимость двух окон чтения и точность контекста. ',
    'The generated paragraph tests text rendering, navigation, and storage. ',
    'Each synthetic chapter has a separate identifier and a distinct position. ',
)

def generate(path):
    rng=random.Random(506)
    def put(z,name,body,compress=True):
        info=zipfile.ZipInfo(name,(2026,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED if compress else zipfile.ZIP_STORED
        z.writestr(info,body.encode('utf-8'))
    def xhtml(title,body,lang='zh-CN'):
        return f'<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="{lang}"><head><title>{escape(title)}</title></head><body>{body}</body></html>'
    with zipfile.ZipFile(path,'w',allowZip64=True) as z:
        put(z,'mimetype','application/epub+zip',False)
        put(z,'META-INF/container.xml','<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/package.opf" media-type="application/oebps-package+xml"/></rootfiles></container>')
        items=['<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>'];spine=[];toc=[]
        for i in range(1,COUNT+1):
            filename=f'chapter-{i:03d}.xhtml';title=f'第{i}篇 合成测试文本'
            items.append(f'<item id="c{i}" href="{filename}" media-type="application/xhtml+xml"/>');spine.append(f'<itemref idref="c{i}"/>');toc.append(f'<li><a href="{filename}">{title}</a></li>')
            paragraphs=[f'<h1 id="title">{title}</h1>',f'<p id="marker">检索标记 RC5-COMMON。章节标识 {i:03d}。</p>']
            if i==1: paragraphs.append('<p>RC5-START-001</p>')
            for k in range(1,PARAGRAPHS+1):
                text=f'篇{i:03d} 段{k:03d}：'+''.join(rng.choices(PHRASES,k=6))
                paragraphs.append(f'<p id="p{k}">{escape(text)}</p>')
            if i==COUNT:paragraphs.append('<p id="end">末篇终点 RC5-END-240</p>')
            put(z,'OEBPS/'+filename,xhtml(title,''.join(paragraphs)))
        put(z,'OEBPS/nav.xhtml',xhtml('目录','<nav epub:type="toc" id="toc"><h1>目录</h1><ol>'+''.join(toc)+'</ol></nav>'))
        opf='<?xml version="1.0" encoding="UTF-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="book-id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="book-id">urn:uuid:574fc0a8-d7dc-4a33-b129-728de3ed0506</dc:identifier><dc:title>书衡 RC5 合成压力测试：240篇</dc:title><dc:creator>书衡测试夹具</dc:creator><dc:language>zh-CN</dc:language><meta property="dcterms:modified">2026-01-01T00:00:00Z</meta></metadata><manifest>'+''.join(items)+'</manifest><spine>'+''.join(spine)+'</spine></package>'
        put(z,'OEBPS/package.opf',opf)
    with zipfile.ZipFile(path) as z:
        assert z.testzip() is None
        assert z.infolist()[0].filename=='mimetype' and z.infolist()[0].compress_type==zipfile.ZIP_STORED
        for n in z.namelist():
            if n.endswith(('.xml','.opf','.xhtml')):ET.fromstring(z.read(n))
        chapters=[z.read(f'OEBPS/chapter-{i:03d}.xhtml') for i in range(1,COUNT+1)]
        assert sum(t.count(b'RC5-COMMON') for t in chapters)==COUNT
        assert sum(t.count(b'RC5-END-240') for t in chapters)==1 and b'RC5-END-240' in chapters[-1]
        assert sum(t.count(b'RC5-START-001') for t in chapters)==1 and b'RC5-START-001' in chapters[0]
        print(f'PASS {COUNT} XHTML chapters, {COUNT*PARAGRAPHS} generated body paragraphs, {sum(len(t) for t in chapters)/1048576:.2f} MiB XHTML, {path.stat().st_size/1048576:.2f} MiB EPUB')
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('output',type=Path);a=p.parse_args();generate(a.output)
