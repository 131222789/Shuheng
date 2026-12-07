package org.calibreport.probe;
/** Bounded, page-level embedded-text search; no OCR or content mutation. */
final class FixedTextSearch {
    static final int MAX_PAGE_CHARS=1000000;
    static final class Hit {final int page;final String snippet;Hit(int page,String snippet){this.page=page;this.snippet=snippet;}}
    static Hit find(int page,String text,String term){
        if(text==null||term==null||term.isEmpty()||term.length()>500||text.length()>MAX_PAGE_CHARS)return null;
        for(int i=0;i<=text.length()-term.length();i++)if(text.regionMatches(true,i,term,0,term.length())){
            int start=Math.max(0,i-48),end=Math.min(text.length(),i+term.length()+48);
            if(start>0&&Character.isLowSurrogate(text.charAt(start)))start--;
            if(end<text.length()&&Character.isLowSurrogate(text.charAt(end)))end++;
            return new Hit(page,(start>0?"…":"")+text.substring(start,end).replaceAll("\\s+"," ")+(end<text.length()?"…":""));
        }return null;
    }
}
