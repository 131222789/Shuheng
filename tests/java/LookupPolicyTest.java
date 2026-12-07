package org.calibreport.probe;
public class LookupPolicyTest {
    private static int n;
    private static void check(boolean actual,boolean expected,String name){if(actual!=expected)throw new AssertionError(name);System.out.println("PASS "+name);n++;}
    public static void main(String[] args){
        check(LookupPolicy.allowed("https://ru.wiktionary.org/wiki/%D1%81%D0%BB%D0%BE%D0%B2%D0%BE",true),true,"encoded Cyrillic HTTPS");
        check(LookupPolicy.allowed("https://www.google.com/search?q=%E4%B9%A6",true),true,"encoded Chinese HTTPS");
        check(LookupPolicy.allowed("http://example.com/",true),false,"HTTP blocked in panel");
        check(LookupPolicy.allowed("http://example.com/",false),true,"HTTP allowed only external path");
        for(String u:new String[]{"file:///data/local/tmp/x","content://example/x","javascript:alert(1)","intent://test","data:text/html,x","https://appassets.androidplatform.net/book/x","https://APPASSETS.androidplatform.net./book/x","https://x.appassets.androidplatform.net/book/x","https://user@example.com/","https://example.com\\@appassets.androidplatform.net/","https:///missing","https://exa mple.com/","https://example.com/"+"a".repeat(12000),null})check(LookupPolicy.allowed(u,false),false,"reject "+(u==null?"null":u.substring(0,Math.min(u.length(),70))));
        System.out.println(n+" tests passed");
    }
}
