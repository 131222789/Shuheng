"""Test platform-independent registry and integration contracts; not Android UI rendering."""
from pathlib import Path
import subprocess,tempfile,json,hashlib
root=Path(__file__).resolve().parents[2];java=root/'app/src/main/java/org/calibreport/probe'
with tempfile.TemporaryDirectory() as d:
    d=Path(d);test=d/'SessionTest.java'
    test.write_text('''package org.calibreport.probe;
import java.util.*;
class SessionTest {
 static int n; static void check(boolean b){if(!b)throw new AssertionError("assertion "+n);n++;}
 public static void main(String[] x){
  ReadingSessions s=new ReadingSessions();check(s.active()==null&&s.size()==0);
  s.activate("a","同名",false);check(s.active().equals("a"));
  s.activate("b","同名",true);s.activate("c","第三本",false);check(s.size()==3);check(s.get("b").legacy);
  s.activate("a","同名",false);check(s.size()==3&&s.active().equals("a"));check(s.list().get(1).key.equals("b"));
  s.rename("b","新标题");check(s.get("b").title.equals("新标题")&&s.get("b").legacy);
  s.remove("c");check(s.size()==2&&s.active().equals("a"));s.remove("a");check(s.active().equals("b"));
  s.activate("c","C",false);s.remove("c");check(s.active().equals("b"));s.retain(Collections.emptySet());check(s.active()==null&&s.size()==0);
  s.activate("a","A",false);s.activate("b","B",false);s.activate("c","C",false);s.activate("b","B",false);s.remove("b");check(s.active().equals("c"));
  s.retain(Set.of("a"));check(s.active().equals("a")&&s.size()==1);s.remove("nonexistent");check(s.active().equals("a"));
  ReadingStats.Session a=new ReadingStats.Session(false,1000,2000,0),b=new ReadingStats.Session(false,1000,2000,0);a.sample(0,true,0,0,false);a.sample(2000,true,0,0,false);a.reset();b.sample(5000,true,0,0,false);check(a.total.millis==2000&&b.total.millis==0);a.touch(100000);a.sample(100000,true,0,0,false);check(a.total.millis==2000);a.sample(102000,true,0,0,false);check(a.total.millis==4000&&b.total.millis==0);
  System.out.println("PASS "+n+" registry and independent session sampling assertions");
 }
}''')
    subprocess.run(['javac','-d',str(d),str(java/'ReadingSessions.java'),str(java/'ReadingStats.java'),str(test)],check=True)
    subprocess.run(['java','-cp',str(d),'org.calibreport.probe.SessionTest'],check=True)
main=(java/'MainActivity.java').read_text();pdf=(java/'PdfReaderView.java').read_text();assets=root/'app/src/main/assets/reader';r=json.loads((assets/'routes.json').read_text())
assert 'activateReadingSession(book.key,book.title' in main and 'activateReadingSession(entry.key,entry.title,false)' in main
assert 'withSavedReader(()->openReadingTab(key))' in main and 'readingSessions.retain(keys)' in main
assert 'appendThreeColumnMenu(panel,layout,marks,annotate,spreadRow,textRow);' in pdf
assert 'if(closed||loading||inkMode!=0)return false;clearTextSelection();stopFling();dismissMenu();return saveState();' in pdf
for route in ['/continuous-reader.js','/reader-menu.js']:
    raw=(assets/r[route]['file']).read_bytes();assert hashlib.sha256(raw).hexdigest()+'.bin'==r[route]['file']
    assert b'/* SIGNAL_LIST */[]' not in raw
    if route in ['/continuous-reader.js']:assert b'portBeginSessionSwitch' in raw and b'/__reading_tabs__' in raw
print('PASS renderer routes, tab gates, fixed-grid preservation, current resource hashes')
