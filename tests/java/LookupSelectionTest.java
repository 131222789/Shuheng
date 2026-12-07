package org.calibreport.probe;
public class LookupSelectionTest {
    static int count;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);count++;System.out.println("PASS "+label);}
    public static void main(String[] args){
        LookupSelection s=new LookupSelection();String t="https://example.com/?q={word}";
        s.start("old",t);check(s.hasTemplate()&&s.enabled,"explicit lookup enables follow");
        check(s.observe("old")==null,"initial selection not reloaded");
        check(s.observe("")==null,"clearing selection does not navigate");
        check("https://example.com/?q=%D1%81%D0%BB%D0%BE%D0%B2%D0%BE%20%26%20%E4%B8%AD".equals(s.observe("слово & 中")),"multilingual URL encoding");
        check(s.observe("слово & 中")==null,"duplicate suppressed");
        check("https://dict.example/%D1%81%D0%BB%D0%BE%D0%B2%D0%BE%20%26%20%E4%B8%AD".equals(s.switchTemplate("https://dict.example/{word}")),"switch source uses current word");
        s.enabled=false;check(s.observe("private")==null,"pause blocks automatic navigation");s.enabled=true;check(s.observe("private")==null,"paused term not replayed");
        check("https://dict.example/new".equals(s.observe("n\u00adew")),"new selection after pause and soft hyphen removal");
        check(s.observe("a".repeat(501))==null,"long selection ignored");
        s.start("","");check(s.observe("secret")==null&&!s.hasTemplate(),"ordinary link never follows selection");
        s.start("x","https://appassets.androidplatform.net/{word}");check(!s.hasTemplate()&&s.observe("y")==null,"local resource template rejected");
        s.start("x","https://{word}.example/");check(!s.hasTemplate(),"dynamic host rejected");
        s.start("x","https://example.com/{word}?again={word}");check("https://example.com/a%2Fb?again=a%2Fb".equals(s.observe("a/b")),"all placeholders encoded");
        System.out.println(count+" selection tests passed");
    }
}
