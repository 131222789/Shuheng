package org.calibreport.probe;

/** Holds one inactive reader resource lease, not a WebView. UI thread owns the slot. */
final class WarmTabCache<T extends AutoCloseable> {
    private String key;
    private T value;
    void put(String k,T v){clear();key=k;value=v;}
    T take(String k){if(value==null||!key.equals(k))return null;T result=value;value=null;key=null;return result;}
    void remove(String k){if(value!=null&&key.equals(k))clear();}
    void clear(){T old=value;key=null;value=null;dispose(old);}
    static void dispose(AutoCloseable old){if(old!=null)try{old.close();}catch(Exception ignored){}}
}
