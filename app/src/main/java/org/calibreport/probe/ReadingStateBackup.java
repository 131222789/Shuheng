package org.calibreport.probe;
import android.content.Context;
import java.io.IOException;
import java.util.*;
import org.json.*;

/** Serialize database reading records together with current appearance for the complete archive. */
final class ReadingStateBackup {
    private final Context context;
    ReadingStateBackup(Context context){this.context=context;}
    private static final String FIXED_PREFIX="shuheng-fixed-v2:", INK_PREFIX="shuheng-ink-v2:";
    private static boolean keyed(String key,String prefix){return key.startsWith(prefix)&&key.substring(prefix.length()).matches("[a-f0-9]{64}");}
    private static String kind(String key){if(FlowRecordBackup.isKey(key))return ReadingRecordStorage.REFLOW;if(keyed(key,FIXED_PREFIX))return ReadingRecordStorage.FIXED;if(keyed(key,INK_PREFIX))return ReadingRecordStorage.INK;if(keyed(key,ReadingStatsStore.PREFIX))return ReadingRecordStorage.STATS;return null;}
    private static String prefix(String kind){switch(kind){case ReadingRecordStorage.REFLOW:return FlowRecordBackup.PREFIX;case ReadingRecordStorage.FIXED:return FIXED_PREFIX;case ReadingRecordStorage.INK:return INK_PREFIX;case ReadingRecordStorage.STATS:return ReadingStatsStore.PREFIX;default:throw new IllegalArgumentException();}}
    private static final String[] KINDS={ReadingRecordStorage.REFLOW,ReadingRecordStorage.FIXED,ReadingRecordStorage.INK,ReadingRecordStorage.STATS};
    String addRecords(String raw)throws Exception{
        JSONObject state=new JSONObject(raw);ResearchDatabase db=ResearchDatabase.get(context);
        Map<String,String> data=db.transaction(()->{Map<String,String> out=new LinkedHashMap<>();for(String kind:KINDS)for(Map.Entry<String,String> e:db.readRecords(kind).entrySet())out.put(prefix(kind)+e.getKey(),e.getValue());String corpus=db.readCorpusArchive();if(!corpus.isEmpty())out.put(CorpusCatalog.BACKUP_KEY,corpus);return out;});
        for(Map.Entry<String,String> e:data.entrySet())state.put(e.getKey(),e.getValue());return state.toString();
    }
    static final class Prepared {
        final Map<String,String> records;final String settings,corpus;
        Prepared(Map<String,String> records,String settings,String corpus){this.records=records;this.settings=settings;this.corpus=corpus;}
        Void merge(ReadingRecordStorage db)throws IOException{for(Map.Entry<String,String> e:records.entrySet()){String k=e.getKey(),kind=kind(k),book=k.substring(prefix(kind).length());if(db.readRecord(kind,book)==null)db.writeRecord(kind,book,e.getValue());}if(!corpus.isEmpty()){if(!(db instanceof ResearchStorage))throw new IOException("语料库恢复不可用");((ResearchStorage)db).mergeCorpusArchive(corpus);}return null;}
    }
    Prepared prepare(String raw)throws Exception{
        validateState(raw);JSONObject state=new JSONObject(raw);Map<String,String> data=new LinkedHashMap<>();Iterator<String> keys=state.keys();while(keys.hasNext()){String k=keys.next();if(kind(k)!=null)data.put(k,state.getString(k));}
        for(String k:data.keySet())state.remove(k);String corpus=state.has(CorpusCatalog.BACKUP_KEY)?state.getString(CorpusCatalog.BACKUP_KEY):"";state.remove(CorpusCatalog.BACKUP_KEY);return new Prepared(data,state.toString(),corpus);
    }
    static void validateState(String raw)throws Exception{
        JSONObject state=new JSONObject(raw);Iterator<String> keys=state.keys();int count=0;
        while(keys.hasNext()){String k=keys.next();if(++count>50016||!(state.get(k) instanceof String))throw new IOException("阅读记录格式无效");String value=state.getString(k),kind=kind(k);
            if(CorpusCatalog.BACKUP_KEY.equals(k)){CorpusCatalog.decode(value);continue;}
            if(kind==null){BackupSettings.validate(k,value);continue;}
            ReadingRecordStorage.payload(value);switch(kind){case ReadingRecordStorage.REFLOW:FlowRecordBackup.validate(value,new JSONObject(value));break;case ReadingRecordStorage.FIXED:FixedReadingRecord.decode(value);break;case ReadingRecordStorage.INK:PdfInk.decode(value);break;case ReadingRecordStorage.STATS:ReadingStatsStore.validate(value);break;default:throw new IOException("阅读记录类型无效");}
        }
    }
}
