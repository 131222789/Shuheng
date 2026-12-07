package org.calibreport.probe;
/** Exact per-book appearance deletion; reading records are erased via the database. */
final class BookRecordDeletion {
    static String webScript(String key){
        ReadingRecordStorage.key(key);
        return "(function(){try{if(location.pathname!=='/__library_backup__')return false;const k='shuheng.flow.appearance.v1."+key+"';localStorage.removeItem(k);return localStorage.getItem(k)===null;}catch(e){return false;}})()";
    }
}
