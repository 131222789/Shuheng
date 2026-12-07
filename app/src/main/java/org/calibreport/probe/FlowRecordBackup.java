package org.calibreport.probe;

import java.io.IOException;
import java.util.*;
import org.json.JSONObject;
import org.json.JSONArray;

/** Validate independent experimental records before a library backup is written or merged. */
final class FlowRecordBackup {
    static final String PREFIX="shuheng.flow.records.v1.";
    static boolean isKey(String key){return key!=null&&key.startsWith(PREFIX)&&key.substring(PREFIX.length()).matches("[a-f0-9]{64}");}
    private static IOException invalid(){return new IOException("新版阅读记录格式无效");}
    private static String string(JSONObject o,String key,int max,boolean required)throws IOException{
        Object value=o.opt(key);if(value==null&&!required)return "";
        if(!(value instanceof String)||((String)value).length()>max)throw invalid();
        return (String)value;
    }
    private static long integer(Object value,long max)throws IOException{
        if(!(value instanceof Number))throw invalid();double d=((Number)value).doubleValue();if(!Double.isFinite(d)||d<0||d>max||d!=Math.floor(d))throw invalid();return (long)d;
    }
    private static String chapter(JSONObject o)throws IOException{
        String chapter=string(o,"chapter",65536,true);if(chapter.isEmpty())throw invalid();return chapter;
    }
    private static void position(JSONObject o)throws IOException{
        chapter(o);Object offset=o.opt("offset");if(offset!=JSONObject.NULL)integer(offset,Integer.MAX_VALUE);
        string(o,"quote",40,true);Object ratio=o.opt("ratio");if(!(ratio instanceof Number))throw invalid();double r=((Number)ratio).doubleValue();if(!Double.isFinite(r)||r<0||r>1)throw invalid();
    }
    static void validate(String raw,JSONObject record)throws IOException{
        if(raw.length()>1000000||integer(record.opt("version"),1)!=1)throw invalid();
        Object pos=record.opt("position");if(pos!=JSONObject.NULL){if(!(pos instanceof JSONObject))throw invalid();position((JSONObject)pos);}
        JSONArray items=record.optJSONArray("items");if(items==null||items.length()>500)throw invalid();
        int inkPoints=0;Set<String> ids=new HashSet<>(),summaries=new HashSet<>();Map<String,List<long[]>> ranges=new HashMap<>();
        for(int i=0;i<items.length();i++){
            JSONObject item=items.optJSONObject(i);if(item==null)throw invalid();
            String kind=string(item,"kind",16,true),id=string(item,"id",128,true),name=chapter(item);
            if(id.isEmpty()||!ids.add(id))throw invalid();integer(item.opt("created"),9007199254740991L);
            string(item,"note",8000,true);
            switch(kind){
                case "summary":if(!summaries.add(name))throw invalid();if(item.has("updated"))integer(item.opt("updated"),9007199254740991L);break;
                case "bookmark":position(item);break;
                case "ink":
                    position(item);if(item.opt("offset")!=JSONObject.NULL&&string(item,"quote",40,true).isEmpty())throw invalid();
                    JSONObject ink=item.optJSONObject("ink");if(ink==null||!Arrays.asList("pen","marker").contains(string(ink,"tool",8,true))||!Arrays.asList("#252525","#d23c36","#3189dc","#49a85b","#e5b900","#e56a9b").contains(string(ink,"color",7,true))||string(ink,"layout",4096,true).isEmpty())throw invalid();
                    JSONArray points=ink.optJSONArray("points");if(points==null||points.length()<1||points.length()>1500||(inkPoints+=points.length())>30000)throw invalid();
                    for(int j=0;j<points.length();j++){Object point=points.opt(j);if(!(point instanceof JSONArray)||((JSONArray)point).length()!=2)throw invalid();for(int k=0;k<2;k++){Object coord=((JSONArray)point).opt(k);if(!(coord instanceof Number)||!Double.isFinite(((Number)coord).doubleValue())||Math.abs(((Number)coord).doubleValue())>2000000)throw invalid();}}
                    break;
                case "highlight":case "note":
                    long start=integer(item.opt("start"),Integer.MAX_VALUE),end=integer(item.opt("end"),Integer.MAX_VALUE);
                    String quote=string(item,"quote",4000,true);if(!TextAnchor.validRange(start,end,quote))throw invalid();
                    String color=string(item,"color",16,false);if(!color.isEmpty()&&!Arrays.asList("yellow","green","blue","red","purple").contains(color))throw invalid();
                    List<long[]> prior=ranges.computeIfAbsent(name,k->new ArrayList<>());for(long[] r:prior)if(r[0]<end&&start<r[1])throw invalid();prior.add(new long[]{start,end});break;
                default:throw invalid();
            }
        }
    }
}
