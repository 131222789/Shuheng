package org.calibreport.probe;
import java.io.IOException;
import java.util.Map;
/** Per-book reading records. Records survive removal from the catalogue unless explicitly erased. */
interface ReadingRecordStorage {
    String REFLOW="reflow", FIXED="fixed", INK="ink", STATS="stats";
    int MAX_CHARS=1000000;
    String readRecord(String kind,String key)throws IOException;
    void writeRecord(String kind,String key,String payload)throws IOException;
    Map<String,String> readRecords(String kind)throws IOException;
    void eraseRecords(String key)throws IOException;
    static void key(String key){if(key==null||!key.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("无效书籍标识");}
    static void kind(String kind){if(!REFLOW.equals(kind)&&!FIXED.equals(kind)&&!INK.equals(kind)&&!STATS.equals(kind))throw new IllegalArgumentException("无效记录类型");}
    static void payload(String payload)throws IOException{if(payload==null||payload.isEmpty()||payload.length()>MAX_CHARS||payload.indexOf(0)>=0)throw new IOException("阅读记录大小或格式无效");}
}
