"""Extract and exercise the exact Java grouping/scope helpers without Android SDK."""
from pathlib import Path
import subprocess, tempfile
root=Path(__file__).resolve().parents[2]
s=(root/'app/src/main/java/org/calibreport/probe/MainActivity.java').read_text()
def region(start,end): return s[s.index(start):s.index(end,s.index(start))]
scope=(root/'app/src/main/java/org/calibreport/probe/CrossSearchScope.java').read_text()
classes=scope[scope.index('    static final class CrossRow {'):scope.index('    static List<CrossGroup> buildCrossGroups')]
helpers=scope[scope.index('    static List<CrossGroup> buildCrossGroups'):scope.index('    static String crossSelectedBooksSummary')]
java='''import java.util.*;
class CrossScopeTest {
 static class BookLibrary {static class Entry {String key,title,format; Entry(String k,String t,String f){key=k;title=t;format=f;}}}
 static class NativeFormats {static boolean fixed(String f){return f.equals("PDF")||f.equals("DJVU")||f.equals("CBZ");}}
 static class LibraryTextIndex {static class Hit {}}
'''+classes+helpers+'''
 static int n=0;
 static void check(boolean b){if(!b)throw new AssertionError("assertion "+(n+1)); n++;}
 public static void main(String[] args){
  var a=new BookLibrary.Entry("a","罪与罚","EPUB"); var b=new BookLibrary.Entry("b","罪与罚","TXT"); var c=new BookLibrary.Entry("c","死魂灵","EPUB"); var d=new BookLibrary.Entry("d","PDF","PDF"); var all=List.of(a,b,c,d); var filtered=List.of(c,a);
  check(resolveCrossScope(all,filtered,Set.of("a"),0).equals(all));
  check(resolveCrossScope(all,filtered,Set.of("b"),1).equals(filtered));
  check(resolveCrossScope(all,filtered,Set.of("b","c"),2).equals(List.of(b,c)));
  check(resolveCrossScope(all,filtered,Set.of(),2).isEmpty());
  check(resolveCrossScope(all,filtered,Set.of("missing","d"),2).equals(List.of(d)));
  check(resolveCrossScope(all,filtered,Set.of("a","d"),2).equals(List.of(a,d)));
  check(searchableBooks(all).equals(List.of(a,b,c,d)));
  check(searchableBooks(List.of(a)).equals(List.of(a)));
  check(resolveCrossScope(searchableBooks(all),searchableBooks(all),Set.of("a"),2).equals(List.of(a)));
  check(resolveCrossScope(searchableBooks(all),searchableBooks(all),Set.of("b"),2).equals(List.of(b)));
  check(resolveCrossScope(searchableBooks(all),searchableBooks(all),Set.of("a","b"),2).equals(List.of(a,b)));
  check(resolveCrossScope(searchableBooks(all),searchableBooks(all),Set.of(),2).isEmpty());
  check(!searchableFormat("DJVU"));check(!searchableFormat("CBZ"));check(searchableFormat("PDF"));
  var freshA=new BookLibrary.Entry("a","新书名","EPUB");
  check(freshFilteredBooks(List.of(freshA,b),List.of(c,a,b,a)).equals(List.of(freshA,b)));
  check(freshFilteredBooks(List.of(freshA,b),List.of(b,a)).equals(List.of(b,freshA)));
  check(freshFilteredBooks(all,List.of()).isEmpty());
  var r1=new CrossRow(a,new LibraryTextIndex.Hit());var r2=new CrossRow(b,new LibraryTextIndex.Hit());var r3=new CrossRow(a,new LibraryTextIndex.Hit());var r4=new CrossRow(a,new LibraryTextIndex.Hit());
  var groups=buildCrossGroups(List.of(r1,r2,r3,r4));
  check(groups.size()==2);check(groups.get(0).book==a);check(groups.get(0).hits.equals(List.of(r1,r3,r4)));check(groups.get(1).hits.equals(List.of(r2)));
  var collapsed=flattenCrossGroups(groups,Set.of());check(collapsed.size()==2);check(collapsed.get(0) instanceof CrossGroupItem);
  var expanded=flattenCrossGroups(groups,Set.of("a"));check(expanded.size()==5);check(((CrossHitItem)expanded.get(1)).row==r1);check(((CrossHitItem)expanded.get(3)).row==r4);check(expanded.get(4) instanceof CrossGroupItem);
  check(flattenCrossGroups(groups,Set.of("a","b")).size()==6);check(flattenCrossGroups(groups,Set.of("unknown")).size()==2);check(buildCrossGroups(List.of()).isEmpty());
  System.out.println(n+" grouping/scope assertions passed");
 }
}'''
with tempfile.TemporaryDirectory() as d:
 p=Path(d)/'CrossScopeTest.java';p.write_text(java);subprocess.run(['javac','-encoding','UTF-8',str(p)],check=True);subprocess.run(['java','-cp',d,'CrossScopeTest'],check=True)
ui=region('    private void showLibraryTextSearch(','    private void openStored(BookLibrary.Entry entry)')
assert 'if(initialTerm!=null&&!initialTerm.trim().isEmpty())run.run()' not in ui
assert 'for(BookLibrary.Entry e:selected)' in ui and 'searchService.queryAll(e,force,term,caseSensitive,cancelled::get,cancelled::get)' in ui
assert 'resolveCrossScope(all,filtered,selectedKeys,scopeMode[0])' in ui
assert 'openStored(current,r.hit,origin,false,null)' in ui
assert 'expanded.clear();refreshList[0].run()' in ui
print('5 source integration checks passed')
