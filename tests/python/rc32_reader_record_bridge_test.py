"""Compile native record/backup adapters with Android-shaped signatures; exercise the real lease and record validator.
The JSON fixture supplies pre-parsed objects, not an Android JSON parser or an Android WebView.
"""
from pathlib import Path
import subprocess,tempfile
ROOT=Path(__file__).resolve().parents[2]; J=ROOT/'app/src/main/java/org/calibreport/probe'
SOURCES={
'android/webkit/JavascriptInterface.java':'''package android.webkit; public @interface JavascriptInterface {}''',
'android/content/Context.java':'''package android.content;public class Context {}''',
'org/json/JSONException.java':'''package org.json;public class JSONException extends Exception{public JSONException(String message){super(message);}}''',
'org/json/JSONArray.java':'''package org.json;import java.util.*;public class JSONArray{final java.util.List<Object> list=new ArrayList<>();public JSONArray(){}public JSONArray(String raw)throws JSONException{if(!raw.equals("[]"))throw new JSONException("fixture parse error");}public JSONArray put(Object o){list.add(o);return this;}public int length(){return list.size();}public Object opt(int i){return i>=0&&i<length()?list.get(i):null;}public JSONObject optJSONObject(int i){Object o=opt(i);return o instanceof JSONObject?(JSONObject)o:null;}}''',
'org/json/JSONObject.java':'''package org.json;import java.util.*;public class JSONObject{
 public static final Object NULL=new Object();private final Map<String,Object> m=new LinkedHashMap<>();private static final Map<String,JSONObject> fixtures=new HashMap<>();
 public JSONObject(){} public JSONObject(String raw)throws JSONException{if(raw.equals("{}"))return;JSONObject f=fixtures.get(raw);if(f==null)throw new JSONException("fixture parse error");m.putAll(f.m);}
 public static void register(String raw,JSONObject o){fixtures.put(raw,o);}
 public JSONObject put(String k,Object v)throws JSONException{m.put(k,v);return this;}public Object opt(String k){return m.get(k);}public boolean has(String k){return m.containsKey(k);}public int length(){return m.size();}public Iterator<String> keys(){return m.keySet().iterator();}public Object remove(String k){return m.remove(k);}public Object get(String k)throws JSONException{if(!m.containsKey(k))throw new JSONException(k);return m.get(k);}public String getString(String k)throws JSONException{return String.valueOf(get(k));}public long getLong(String k)throws JSONException{return ((Number)get(k)).longValue();}public double getDouble(String k)throws JSONException{return ((Number)get(k)).doubleValue();}public JSONObject getJSONObject(String k)throws JSONException{return (JSONObject)get(k);}public JSONObject optJSONObject(String k){Object v=opt(k);return v instanceof JSONObject?(JSONObject)v:null;}public JSONArray optJSONArray(String k){Object v=opt(k);return v instanceof JSONArray?(JSONArray)v:null;}public String toString(){return m.toString();}
}''',
'org/calibreport/probe/BookLibrary.java':'''package org.calibreport.probe;import java.util.*;class BookLibrary{static class Entry{String title,author,date,publisher,language,format,key,uri;long recent;List<String> tags=List.of();}}''',
'org/calibreport/probe/ResearchDatabase.java':'''package org.calibreport.probe;import android.content.Context;abstract class ResearchDatabase implements ResearchStorage{static ResearchDatabase get(Context c){throw new UnsupportedOperationException("not used in adapter compile probe");}}''',
'org/calibreport/probe/ReaderBridgeProbe.java':'''package org.calibreport.probe;
import java.io.*;import java.util.*;import org.json.*;
public class ReaderBridgeProbe {
 static int count;static void ck(boolean b){if(!b)throw new AssertionError("check "+(count+1));count++;}
 static class Store implements ReadingRecordStorage {
  final Map<String,String> rows=new HashMap<>();boolean failRead,failWrite;
  public String readRecord(String kind,String key)throws IOException{if(failRead)throw new IOException("read");return rows.get(kind+key);}
  public void writeRecord(String kind,String key,String raw)throws IOException{if(failWrite)throw new IOException("write");rows.put(kind+key,raw);}
  public Map<String,String> readRecords(String kind){throw new UnsupportedOperationException();}public void eraseRecords(String key){throw new UnsupportedOperationException();}
 }
 static JSONObject highlight(int end)throws JSONException{return new JSONObject().put("id","x").put("kind","highlight").put("chapter","ch.xhtml").put("start",1).put("end",end).put("quote","😀").put("created",1).put("note","").put("color","green");}
 static JSONObject record(JSONArray items)throws JSONException{return new JSONObject().put("version",1).put("position",JSONObject.NULL).put("items",items);}
 public static void main(String[] args)throws Exception{
  String a="a".repeat(64),b="b".repeat(64),empty="{empty fixture}",mark="{mark fixture}",invalid="{invalid range fixture}";
  JSONObject.register(empty,record(new JSONArray()));JSONObject.register(mark,record(new JSONArray().put(highlight(3))));JSONObject.register(invalid,record(new JSONArray().put(highlight(2))));
  Store s=new Store();ReaderRecordBridge left=new ReaderRecordBridge(s),right=new ReaderRecordBridge(s);String l=left.bind(a),r=right.bind(b);
  ck(left.read(a,l).equals(""));ck(left.read(b,l)==null);ck(left.read(a,r)==null);ck(left.write(a,l,empty));ck(left.write(a,l,mark));ck(left.read(a,l).equals(mark));ck(!left.write(a,l,invalid));ck(!left.write(a,l,"malformed"));ck(left.read(a,l).equals(mark));ck(!left.write(b,l,empty));ck(right.read(b,r).equals(""));ck(right.write(b,r,empty));ck(right.read(a,r)==null);
  s.failWrite=true;ck(!left.write(a,l,empty));s.failWrite=false;ck(left.read(a,l).equals(mark));s.failRead=true;ck(left.read(a,l)==null);s.failRead=false;
  String newLease=left.bind(a);ck(!left.write(a,l,empty));ck(left.read(a,newLease).equals(mark));left.revoke();ck(left.read(a,newLease)==null);ck(!left.write(a,newLease,empty));ck(right.read(b,r).equals(empty));
  s.rows.put(ReadingRecordStorage.REFLOW+b,invalid);ck(right.read(b,r)==null);
  BackupSettings.validate(BackupSettings.COLOR,"green");BackupSettings.validate(BackupSettings.GRID,"true");BackupSettings.validate(BackupSettings.ORIENTATION,"2");BackupSettings.validate(BackupSettings.SORT,"TITLE");BackupSettings.validate(BackupSettings.CROSS,"confirm");BackupSettings.validate(BackupSettings.SOURCES,"[]");
  BackupSettings.validate(BackupSettings.APP_COLORS,AppColors.DEFAULT);count++;
  String presets="{presets fixture}";JSONArray validPalette=new JSONArray().put("#ffffff").put("#202020").put("#225588");JSONObject paletteRow=new JSONObject().put("name","论文配色").put("value",validPalette);JSONObject.register(presets,new JSONObject().put("profiles",new JSONArray()).put("palettes",new JSONArray().put(paletteRow)));BackupSettings.validate(BackupSettings.PRESETS,presets);count++;
  for(JSONArray badPalette:new JSONArray[]{new JSONArray().put("#ffffff").put("#ffffff").put("#225588"),new JSONArray().put("#ffffff").put("#202020").put("invalid")}){try{FlowAppearanceBackup.validateColors(badPalette);throw new AssertionError("invalid palette accepted");}catch(IOException expected){count++;}}
  String duplicate="{duplicate preset fixture}";JSONObject.register(duplicate,new JSONObject().put("profiles",new JSONArray()).put("palettes",new JSONArray().put(paletteRow).put(paletteRow)));try{BackupSettings.validate(BackupSettings.PRESETS,duplicate);throw new AssertionError("duplicate preset accepted");}catch(IOException expected){count++;}
  String sel="{selection fixture}";JSONObject.register(sel,new JSONObject().put("bar",40).put("handle",80).put("size",28));BackupSettings.validate(BackupSettings.SELECTION,sel);count++;
  for(Object[] values:new Object[][]{{39,56,22},{100,29,22},{86,56,29},{86.5,56,22},{"86",56,22}}){String badSelection="{bad selection fixture}";JSONObject.register(badSelection,new JSONObject().put("bar",values[0]).put("handle",values[1]).put("size",values[2]));try{BackupSettings.validate(BackupSettings.SELECTION,badSelection);throw new AssertionError("accepted invalid selection style");}catch(IOException expected){count++;}}
  for(String[] bad:new String[][]{{BackupSettings.COLOR,"black"},{BackupSettings.ORIENTATION,"9"},{BackupSettings.GRID,"x"},{BackupSettings.SORT,"OTHER"},{BackupSettings.CROSS,"bad"},{"arbitrary-storage-key","x"}}){try{BackupSettings.validate(bad[0],bad[1]);throw new AssertionError("accepted invalid setting");}catch(IOException expected){count++;}}

  String raw="{backup fixture}";JSONObject backup=new JSONObject().put(FlowRecordBackup.PREFIX+b,mark).put(FlowRecordBackup.PREFIX+a,empty).put(BackupSettings.COLOR,"blue").put(BackupSettings.SELECTION,sel);JSONObject.register(raw,backup);
  ReadingStateBackup.Prepared prepared=new ReadingStateBackup(new android.content.Context()).prepare(raw);
  ck(prepared.records.size()==2);ck(prepared.settings.contains(BackupSettings.COLOR));ck(prepared.settings.contains(BackupSettings.SELECTION));ck(!prepared.settings.contains(FlowRecordBackup.PREFIX));
  CorpusCatalog catalog=new CorpusCatalog();String cid="00000000-0000-0000-0000-000000000001";catalog.corpora.add(new CorpusCatalog.Corpus(cid,"俄语语料库"));catalog.units.add(new CorpusCatalog.Unit(cid,a,"罪与罚","Автор","ru","EPUB"));String corpus=catalog.encode();JSONObject.register("{corpus backup}",new JSONObject().put(CorpusCatalog.BACKUP_KEY,corpus).put(BackupSettings.COLOR,"blue"));ReadingStateBackup.Prepared withCorpus=new ReadingStateBackup(new android.content.Context()).prepare("{corpus backup}");ck(withCorpus.corpus.equals(corpus));ck(!withCorpus.settings.contains(CorpusCatalog.BACKUP_KEY));ck(withCorpus.settings.contains(BackupSettings.COLOR));ck(prepared.corpus.isEmpty());
  JSONObject.register("{bad corpus backup}",new JSONObject().put(CorpusCatalog.BACKUP_KEY,"bad"));try{ReadingStateBackup.validateState("{bad corpus backup}");throw new AssertionError("accepted invalid corpus backup");}catch(IOException expected){count++;}
  Store target=new Store();target.writeRecord(ReadingRecordStorage.REFLOW,a,mark);prepared.merge(target);ck(target.readRecord(ReadingRecordStorage.REFLOW,a).equals(mark));ck(target.readRecord(ReadingRecordStorage.REFLOW,b).equals(mark));
  System.out.println("PASS real reader lease, anchor validation, failure handling and settings allowlist: "+count+" checks (JSON fixtures)");
 }
}'''
}
with tempfile.TemporaryDirectory(prefix='rc32-bridge-') as tmp:
    d=Path(tmp); paths=[]
    for name,code in SOURCES.items():
        p=d/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(code,encoding='utf-8');paths.append(p)
    names=['AppColors','ReaderRecordBridge','FlowRecordBackup','FlowAppearanceBackup','ReadingRecordStorage','TextAnchor','ReadingStateBackup','CorpusCatalog','CorpusRange','BackupSettings','BookQuery','LookupPolicy','ReadingStatsStore','ReadingStats','FixedReadingRecord','PdfViewState','PdfInk','PdfTextSelection','FixedTextSearch','ResearchStorage','QuoteStore','QuoteTemplateLibrary','QuoteTemplate','SessionPersistence','ReadingSessionStore','ReadingSessions','SplitSessionState']
    subprocess.run(['javac','-encoding','UTF-8','-d',str(d),*map(str,paths),*[str(J/(n+'.java')) for n in names]],check=True)
    subprocess.run(['java','-cp',str(d),'org.calibreport.probe.ReaderBridgeProbe'],check=True)
print('PASS native record, stats and backup adapters compile with checked-exception API signatures')
