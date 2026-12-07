"""Compile the actual backup UI methods with checked-exception, Android-shaped signatures.
This is a call-site check, not Android or WebView execution.
"""
from pathlib import Path
import tempfile,subprocess
root=Path(__file__).resolve().parents[2]
s=(root/'app/src/main/java/org/calibreport/probe/MainActivity.java').read_text()
methods=s[s.index('    private void exportBackup(Uri uri)'):s.index('    private String sizeText')]
assert 'UnifiedBackup.merge(library,db,staged,()->prepared.merge(db))' in methods
assert methods.index('readingStateBackup.prepare(staged.state)')<methods.index('UnifiedBackup.merge(')<methods.index('restoreNativeSettings(settings)')
assert 'p.contains("library_grid")' in methods and 'p.contains("library_sort")' in methods and 'p.contains("screen_orientation")' in methods
assert 'localStorage.getItem(k)!==null' in methods and '部分恢复' in methods
stub=r'''import java.io.*;import java.util.function.*;import java.util.concurrent.*;
class BackupUiProbe {
 static class UiStyle {static class TaskProgress{}}
 static class android {static class content {static class SharedPreferences {
 boolean contains(String k){return false;}boolean getBoolean(String k,boolean v){return v;}String getString(String k,String v){return v;}int getInt(String k,int v){return v;}Editor edit(){return new Editor();}static class Editor {Editor putBoolean(String k,boolean v){return this;}Editor putString(String k,String v){return this;}Editor putInt(String k,int v){return this;}boolean commit(){return true;}}}}}
 static class Uri{} static class Resolver{OutputStream openOutputStream(Uri uri,String mode)throws FileNotFoundException{return null;}InputStream openInputStream(Uri uri)throws FileNotFoundException{return null;}}
 static class org {static class json {static class JSONTokener{JSONTokener(String s){}Object nextValue()throws Exception{return null;}}}}
 static class JSONObject {JSONObject(String raw)throws Exception{}void put(String key,String value)throws Exception{}boolean has(String key){return false;}String getString(String key)throws Exception{return "";}Object remove(String key){return null;}static String quote(String x){return x;}}
 static class BackupSettings {static final String GRID="grid",SORT="sort",ORIENTATION="orientation",APP_COLORS="app_colors";}
 static class AppColors {static final String KEY="app_colors",DEFAULT="#f5f0e6,#302c27,#435d51";}
 static class BookQuery {enum Order {RECENT}enum Category{ALL}}
 static class ResearchDatabase {static ResearchDatabase get(BackupUiProbe context){return null;}}
 static class ReadingStateBackup {String addRecords(String raw)throws Exception{return raw;}static void validateState(String state)throws Exception{}Prepared prepare(String raw)throws Exception{return null;}static class Prepared {String settings;Void merge(ResearchDatabase db)throws IOException{return null;}}}
 interface Work {Void run()throws IOException;}
 static class LibraryBackup {static final long STATE=16000000;static class Staged implements Closeable{String state;public void close(){}}static Staged stage(Object lib,InputStream in)throws IOException{return null;}}
 static class UnifiedBackup {static void exportTo(Object lib,ResearchDatabase db,String state,File cache,OutputStream out)throws IOException{}static Result merge(Object lib,ResearchDatabase db,LibraryBackup.Staged staged,Work records)throws IOException{return null;}static class Result{int books,skipped,quotes,templates;}}
 static class Web {void evaluateJavascript(String s,Consumer<String> cb){}}static class Widget{void setText(String s){}void setContentDescription(String s){}}
 Web web;Executor worker;Object library;ReadingStateBackup readingStateBackup;Widget libraryMode,librarySearch;BookQuery.Category category;String categoryValue;BookQuery.Order sortOrder;boolean gridMode;int MODE_PRIVATE=0;
 void busy(boolean b){}boolean alive(){return true;}UiStyle.TaskProgress progress(String s){return null;}void backupPage(Runnable ready,Runnable failed){}void backupFinished(UiStyle.TaskProgress d,String title,String text){}Resolver getContentResolver(){return null;}android.content.SharedPreferences getPreferences(int mode){return null;}File getCacheDir(){return null;}void runOnUiThread(Runnable task){}
'''
with tempfile.TemporaryDirectory() as tmp:
 p=Path(tmp)/'BackupUiProbe.java';p.write_text(stub+methods+'}\n',encoding='utf-8');subprocess.run(['javac','-encoding','UTF-8','-d',tmp,str(p)],check=True)
print('PASS actual unified backup UI call sites, validation order and non-overwrite guards (API-shaped stubs)')
