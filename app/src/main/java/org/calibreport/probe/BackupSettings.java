package org.calibreport.probe;

import java.io.IOException;
import java.util.Arrays;
import org.json.*;

/** Only current application-owned preferences may enter a restored settings namespace. */
final class BackupSettings {
    static final String GRID="native.library_grid",SORT="native.library_sort",ORIENTATION="native.screen_orientation";
    static final String APP_COLORS="native.app_colors",PRESETS="shuheng.reader.presets.v1";
    static final String SELECTION="shuheng.reader.selectionStyle";
    static final String COLOR="shuheng.reader.nextHighlightColor",CROSS="shuheng.flow.crossMode.v1",AUTO="shuheng.flow.autoscroll.v1",REFERENCE="shuheng.flow.reference.v1",SOURCES="shuheng.flow.lookup.sources.v1";
    private BackupSettings(){}
    private static IOException invalid(){return new IOException("备份设置格式无效");}
    static void validate(String key,String value)throws Exception{
        if(FlowAppearanceBackup.isKey(key)){FlowAppearanceBackup.validate(value,new JSONObject(value));return;}
        switch(key){
            case APP_COLORS:if(!AppColors.valid(value))throw invalid();return;
            case PRESETS:{if(value.length()>1000000)throw invalid();JSONObject catalog=new JSONObject(value);if(catalog.length()!=2)throw invalid();for(String kind:new String[]{"profiles","palettes"}){Object raw=catalog.opt(kind);if(!(raw instanceof JSONArray))throw invalid();JSONArray rows=(JSONArray)raw;if(rows.length()>40)throw invalid();java.util.HashSet<String> seen=new java.util.HashSet<>();for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null||row.length()!=2||!(row.opt("name") instanceof String))throw invalid();String name=(String)row.opt("name");if(name.trim().isEmpty()||name.length()>60||name.chars().anyMatch(c->c<32||c==127)||!seen.add(name))throw invalid();Object v=row.opt("value");if(kind.equals("palettes"))FlowAppearanceBackup.validateColors(v);else{if(!(v instanceof JSONObject))throw invalid();FlowAppearanceBackup.validate(v.toString(),(JSONObject)v);}}}return;}
            case GRID:if(!Arrays.asList("true","false").contains(value))throw invalid();return;
            case SORT:try{BookQuery.Order.valueOf(value);}catch(IllegalArgumentException ex){throw invalid();}return;
            case ORIENTATION:if(!Arrays.asList("0","1","2").contains(value))throw invalid();return;
            case COLOR:if(!Arrays.asList("yellow","green","blue","red","purple").contains(value))throw invalid();return;
            case SELECTION:{if(value.length()>256)throw invalid();JSONObject a=new JSONObject(value);if(a.length()!=3)throw invalid();String[] keys={"bar","handle","size"};int[] mins={40,30,18},maxs={100,100,28};for(int i=0;i<keys.length;i++){Object n=a.opt(keys[i]);if(!(n instanceof Number))throw invalid();double v=((Number)n).doubleValue();if(!Double.isFinite(v)||v!=Math.rint(v)||v<mins[i]||v>maxs[i])throw invalid();}return;}
            case CROSS:if(!Arrays.asList("continuous","confirm","paged").contains(value))throw invalid();return;
            case REFERENCE:if(!Arrays.asList("true","false").contains(value))throw invalid();return;
            case AUTO:{JSONObject a=new JSONObject(value);Object s=a.opt("speed"),p=a.opt("pause");if(!(s instanceof Number)||!(p instanceof Number))throw invalid();if(a.has("stopAtChapterEnd")&&!(a.opt("stopAtChapterEnd") instanceof Boolean))throw invalid();double speed=((Number)s).doubleValue(),pause=((Number)p).doubleValue();if(!Double.isFinite(speed)||!Double.isFinite(pause)||speed<10||speed>120||pause<0||pause>10)throw invalid();return;}
            case SOURCES:{if(value.length()>48000)throw invalid();JSONArray sources=new JSONArray(value);if(sources.length()>30)throw invalid();for(int i=0;i<sources.length();i++){JSONObject x=sources.optJSONObject(i);if(x==null||!(x.opt("title") instanceof String)||!(x.opt("url") instanceof String))throw invalid();String title=(String)x.opt("title"),url=(String)x.opt("url");int start=url.indexOf("://")+3;int end=url.length();for(char c:new char[]{'/','?','#'}){int n=url.indexOf(c,start);if(n>=0)end=Math.min(end,n);}if(title.trim().isEmpty()||title.length()>100||url.length()>4000||!url.contains("{word}")||start<3||url.substring(start,end).contains("{word}")||!LookupPolicy.allowed(url.replace("{word}","test"),false))throw invalid();}return;}
            default:throw invalid();
        }
    }
}
