package org.calibreport.probe;

import android.webkit.JavascriptInterface;
import java.util.UUID;
import org.json.JSONObject;

/** Only a current reader lease can access its own record. No arbitrary SQL or file access. */
public final class ReaderRecordBridge {
    private final ReadingRecordStorage storage;
    private String book="",token="";
    ReaderRecordBridge(ReadingRecordStorage storage){this.storage=storage;}
    synchronized String bind(String key){ReadingRecordStorage.key(key);book=key;token=UUID.randomUUID().toString();return token;}
    synchronized void revoke(){book="";token="";}
    private boolean allowed(String key,String lease){return !token.isEmpty()&&token.equals(lease)&&book.equals(key);}
    /** Empty means no record; null means denied or storage failure. */
    @JavascriptInterface public synchronized String read(String key,String lease){
        if(!allowed(key,lease))return null;
        try{String raw=storage.readRecord(ReadingRecordStorage.REFLOW,key);if(raw==null)return "";FlowRecordBackup.validate(raw,new JSONObject(raw));return raw;}catch(Exception e){return null;}
    }
    @JavascriptInterface public synchronized boolean write(String key,String lease,String raw){
        if(!allowed(key,lease))return false;
        try{ReadingRecordStorage.payload(raw);FlowRecordBackup.validate(raw,new JSONObject(raw));storage.writeRecord(ReadingRecordStorage.REFLOW,key,raw);return true;}catch(Exception e){return false;}
    }
}
