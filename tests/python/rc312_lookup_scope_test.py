"""Exercise the real source chooser and current-book selector with desktop UI stubs."""
from pathlib import Path
import subprocess, tempfile
root=Path(__file__).resolve().parents[2]/'app/src/main/java/org/calibreport/probe'
a=(root/'MainActivity.java').read_text();p=(root/'LookupPanel.java').read_text()
method=a[a.index('    private void selectCurrentBookScope('):a.index('    private void activateLiveBookScope(')]
chooser=p[p.index('    private void chooseSource(){'):p.index('    private void load(String url)')]
assert 'panel.setCurrentBookSource(()->selectCurrentBookScope(panel,pane,book));' in a
assert 'if(startLocal){if(chooseCurrentBook!=null||chooseBooks!=null' in p
assert 'bookSearch.accept(term)' in p
fixture='''import java.util.*;import java.io.*;import java.util.function.*;
public class ScopeTest {
 static class WebView {} static class EpubImporter {static class Result {String key;Result(String k){key=k;}}}
 static class BookLibrary {static class Entry{String key;Entry(String k){key=k;}} List<Entry> list(){return Arrays.asList(new Entry("a"),new Entry("b"));}}
 static class DictionaryStore {static class Source {String title="dictionary";} List<Source> sources(){return Arrays.asList(new Source());}}
 static class LookupUi {static int selected;LookupUi(Object a,int b,int c){}void choose(String title,List<String> titles,Consumer<Integer> fn){if(!titles.contains("本书联动搜索"))throw new AssertionError(titles);fn.accept(selected);}}
 static class Selection {boolean enabled=true;void start(String a,String b){}String switchTemplate(String s){return s;}}
 static class LookupPanel {
  boolean disposed;Runnable chooseCurrentBook,chooseBooks,manageSources;Object activity;int chromeBg,chromeFg;DictionaryStore dictionaries=new DictionaryStore();
  static class Source{String title="network",template="https://example.org",url="https://example.org";}
  List<Source> sources=Arrays.asList(new Source());Selection selection=new Selection();String lastTerm="word";String called="";
  void selectDictionary(DictionaryStore.Source s){called="dictionary";}void load(String url){called="network";}void refreshFollow(){}
  void useBooks(String scope,Consumer<String> f){called="empty";f.accept("word");}void bookMessage(String s){}
  CHOOSER
 }
 LookupPanel lookupPanel=new LookupPanel();BookLibrary library=new BookLibrary();Set<String> selected;boolean cancelled;boolean current=true;
 List<BookLibrary.Entry> eligibleTextBooks(List<BookLibrary.Entry> a){return a;}boolean paneCurrent(WebView p,EpubImporter.Result b){return current;}void record(String s){}void imageToast(String s){}void cancelLiveBookQuery(){cancelled=true;}
 void activateLiveBookScope(LookupPanel panel,WebView pane,EpubImporter.Result source,List<BookLibrary.Entry> eligible,Set<String> keys){selected=keys;}
 METHOD
 public static void main(String[] args){ScopeTest t=new ScopeTest();LookupPanel p=t.lookupPanel;WebView w=new WebView();p.chooseCurrentBook=()->t.selectCurrentBookScope(p,w,new EpubImporter.Result("b"));p.chooseBooks=()->p.called="books";p.manageSources=()->p.called="manage";String[] expected={"dictionary","network","","books","manage"};for(int i=0;i<5;i++){LookupUi.selected=i;p.called="";p.chooseSource();if(!p.called.equals(expected[i]))throw new AssertionError(i+":"+p.called);if(i==2&&!Collections.singleton("b").equals(t.selected))throw new AssertionError(t.selected);}
 t.selectCurrentBookScope(p,w,new EpubImporter.Result("missing"));if(!t.cancelled||!p.called.equals("empty"))throw new AssertionError("missing current book");t.selected=null;t.current=false;t.selectCurrentBookScope(p,w,new EpubImporter.Result("a"));if(t.selected!=null)throw new AssertionError("stale pane");System.out.println("PASS source chooser routing, source-only scope, missing book and stale pane guards");}
}
'''.replace('CHOOSER',chooser).replace('METHOD',method)
with tempfile.TemporaryDirectory() as d:
 f=Path(d)/'ScopeTest.java';f.write_text(fixture,encoding='utf-8');subprocess.run(['javac','-encoding','UTF-8',str(f)],check=True);subprocess.run(['java','-cp',d,'ScopeTest'],check=True)
