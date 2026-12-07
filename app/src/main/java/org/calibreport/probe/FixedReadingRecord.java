package org.calibreport.probe;
/** Fixed layout uses a page anchor rather than a fictional text offset. Page and viewport are atomic. */
final class FixedReadingRecord {
    final int page;final PdfViewState view;
    FixedReadingRecord(int page,PdfViewState view){if(page<0||view==null)throw new IllegalArgumentException("页码或视图无效");this.page=page;this.view=view;}
    String encode(){return page+"\n"+view.encode();}
    static FixedReadingRecord decode(String raw){if(raw==null)return new FixedReadingRecord(0,new PdfViewState());int split=raw.indexOf('\n');if(split<1||split>10)throw new IllegalArgumentException("固定版式记录无效");String view=raw.substring(split+1);if(!view.startsWith("3;"))throw new IllegalArgumentException("固定版式视图版本无效");return new FixedReadingRecord(Integer.parseInt(raw.substring(0,split)),PdfViewState.decode(view));}
}
