package org.calibreport.probe;

import java.net.URLEncoder;

/** Pure selection state; only explicit lookup sessions may follow reader selections. */
final class LookupSelection {
    boolean enabled=true;
    private String term="", template="", observed="";
    private static String normalize(String text){if(text==null)return "";String s=text.replace("\u00ad", "").trim();return s.length()>500?"":s;}
    private static String resolve(String template,String text){
        if(template==null||template.length()>4000||!template.contains("{word}")||text.isEmpty())return null;
        int start=template.indexOf("://");if(start<0)return null;int end=template.length();
        for(char ch:new char[]{'/', '?', '#'}){int n=template.indexOf(ch,start+3);if(n>=0)end=Math.min(end,n);}
        if(template.substring(0,end).contains("{word}"))return null;
        try {String encoded=URLEncoder.encode(text,"UTF-8").replace("+","%20");String url=template.replace("{word}",encoded);return LookupPolicy.allowed(url,false)?url:null;}catch(Exception e){return null;}
    }
    static String validTemplate(String template){return resolve(template,"test")!=null?template:"";}
    void start(String word,String template){term=normalize(word);observed=term;this.template=validTemplate(template);enabled=true;}
    boolean hasTemplate(){return !template.isEmpty();}
    String observe(String text){String next=normalize(text);if(next.isEmpty()||next.equals(observed))return null;observed=next;if(!enabled||!hasTemplate()||next.equals(term))return null;String url=resolve(template,next);if(url!=null)term=next;return url;}
    String switchTemplate(String value){template=validTemplate(value);return resolve(template,term);}
}
