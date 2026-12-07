package org.calibreport.probe;

import java.io.IOException;
import org.json.JSONObject;
import org.json.JSONArray;
import java.util.Arrays;

/** Validate serialized appearance snapshots. CSS is additionally parsed by the restricted renderer grammar on load. */
final class FlowAppearanceBackup {
    static final String KEY="shuheng.flow.appearance.v1";
    static boolean isKey(String k){return k!=null&&(k.equals(KEY)||k.startsWith(KEY+".")&&k.substring(KEY.length()+1).matches("[a-f0-9]{64}"));}
    private static IOException invalid(){return new IOException("新版排版配置格式无效");}
    private static String string(JSONObject o,String k,int cap)throws IOException{Object v=o.opt(k);if(!(v instanceof String)||((String)v).length()>cap)throw invalid();return (String)v;}
    private static void choice(JSONObject o,String k,String... allowed)throws IOException{if(!Arrays.asList(allowed).contains(string(o,k,160)))throw invalid();}
    private static void font(JSONObject o,String k,boolean direct)throws IOException{String v=string(o,k,160);if(v.chars().anyMatch(c->c<32||c==127)||direct&&v.isEmpty()||v.startsWith("@")&&(!direct||!Arrays.asList("@original","@system","@advanced").contains(v)))throw invalid();}
    private static void range(JSONObject o,String k,double min,double max,double special)throws IOException{Object v=o.opt(k);if(!(v instanceof Number))throw invalid();double n=((Number)v).doubleValue();if(!Double.isFinite(n)||n!=special&&(n<min||n>max))throw invalid();}
    static void validateColors(Object raw)throws IOException{if(!(raw instanceof JSONArray))throw invalid();JSONArray a=(JSONArray)raw;if(a.length()!=3)throw invalid();int[] v=new int[3];for(int i=0;i<3;i++){Object c=a.opt(i);if(!(c instanceof String)||!((String)c).matches("(?i)#[0-9a-f]{6}"))throw invalid();v[i]=0xff000000|Integer.parseInt(((String)c).substring(1),16);}if(AppColors.contrast(v[0],v[1])<4.5||AppColors.contrast(v[0],v[2])<3)throw invalid();}
    static void validate(String raw,JSONObject o)throws IOException{
        if(raw.length()>100000)throw invalid();
        choice(o,"theme","shuheng-paper","shuheng-white","shuheng-green","shuheng-night","shuheng-app","shuheng-custom");if("shuheng-custom".equals(o.opt("theme")))validateColors(o.opt("customColors"));choice(o,"override","never","dark","always","smart");choice(o,"color","yellow","green","blue","red","purple");choice(o,"standard","serif","sans","mono");
        for(String k:new String[]{"han","west"})if(o.has(k))font(o,k,false);
        font(o,"font",true);for(String k:new String[]{"serif","sans","mono"})font(o,k,false);
        range(o,"size",8,64,0);range(o,"line",1,2.4,0);range(o,"para",0,2,-1);for(String k:new String[]{"left","right","top","bottom"})range(o,k,0,128,0);
        string(o,"userCSS",12000);
        for(String k:new String[]{"portraitColumns","landscapeColumns"})if(o.has(k)){range(o,k,0,4,0);double n=((Number)o.opt(k)).doubleValue();if(n!=Math.rint(n))throw invalid();}
        for(String k:new String[]{"maxWidth","maxHeight"})if(o.has(k))range(o,k,0,2400,0);
        if(o.has("coverRatio"))choice(o,"coverRatio","preserve","original");
        for(String k:new String[]{"headerLeft","headerCenter","headerRight","footerLeft","footerCenter","footerRight"})if(o.has(k))choice(o,k,"none","title","author","series","chapter","topChapter","clock","progress","chapterProgress","page","chapterPage","remaining","chapterRemaining");
    }
}
