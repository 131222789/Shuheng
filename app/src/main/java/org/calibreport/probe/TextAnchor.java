package org.calibreport.probe;
/** Canonical chapter UTF-16 range, shared by quotations, reader record validation and search projection. */
final class TextAnchor {
    private TextAnchor(){}
    static boolean validRange(long start,long end,String text){return text!=null&&start>=0&&end>start&&end<=Integer.MAX_VALUE&&end-start==text.length()&&wellFormed(text);}
    static boolean wellFormed(String s){for(int i=0;i<s.length();i++){char c=s.charAt(i);if(Character.isHighSurrogate(c)){if(++i>=s.length()||!Character.isLowSurrogate(s.charAt(i)))return false;}else if(Character.isLowSurrogate(c))return false;}return true;}
    static boolean boundary(String s,int n){return n>=0&&n<=s.length()&&(n==0||n==s.length()||!(Character.isHighSurrogate(s.charAt(n-1))&&Character.isLowSurrogate(s.charAt(n))));}
    static boolean matches(String raw,int start,String text){long end=(long)start+text.length();return validRange(start,end,text)&&end<=raw.length()&&boundary(raw,start)&&boundary(raw,(int)end)&&raw.regionMatches(start,text,0,text.length());}
}
