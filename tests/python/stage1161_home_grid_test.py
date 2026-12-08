"""Static scope/version checks and execution of the actual menu packing method against minimal view stubs (requires JDK). Not Android rendering."""
from pathlib import Path
import re, subprocess, tempfile
root=Path(__file__).resolve().parents[2]
java=root/'app/src/main/java/org/calibreport/probe'
main=(java/'MainActivity.java').read_text()
pdf=(java/'PdfReaderView.java').read_text()
assert set(re.findall(r'(\w+)=homeButton\(',main))=={'libraryImport','libraryMore','libraryCategory','librarySort','libraryMode','shelfBooksTab','shelfQuotesTab','shelfCorpusTab'}
assert 'librarySearchScope=shelfButton(' in main
assert 'searchBox.setBackground(shelfShape(shelfUi().field,UiStyle.CONTROL_RADIUS,SHELF_LINE))' in main
assert 'private Button shelfButton(' in main and 'primary?c.bg:c.fg,0' in (java/'QuotePages.java').read_text()
assert 'shelfShape(primary?SHELF_ACCENT:SHELF_BG,10,0)' in main
assert 'new android.graphics.drawable.InsetDrawable(ripple,dp(2),dp(5),dp(2),dp(5))' in main
assert 'appendThreeColumnMenu(panel,layout,marks,annotate,spreadRow,textRow);' in pdf
assert 'appendMenuButtons(' not in pdf
cmd=(root/'build_apk.cmd').read_bytes();cmd.decode('ascii');assert b'\n' not in cmd.replace(b'\r\n',b'')
assert b'Shuheng 1.1.2' in cmd
method=pdf.split('    private void appendThreeColumnMenu(',1)[1].split('\n    }',1)[0]+'\n    }'
method='private void appendThreeColumnMenu('+method
# Stub only Android's parent/child and layout-parameter contract. Preserve original method verbatim.
with tempfile.TemporaryDirectory() as tmp:
    tmp=Path(tmp);(tmp/'android/view').mkdir(parents=True)
    (tmp/'android/view/ViewGroup.java').write_text('package android.view; public class ViewGroup { public static class LayoutParams {} }')
    (tmp/'GridTest.java').write_text('''import java.util.*;
public class GridTest {
  static class View { static final int IMPORTANT_FOR_ACCESSIBILITY_NO=2; android.view.ViewGroup.LayoutParams p; LinearLayout parent; int a; int id=-1; View(Object context){} void setImportantForAccessibility(int v){a=v;} android.view.ViewGroup.LayoutParams getLayoutParams(){return p;} }
  static class LinearLayout extends View { static class LayoutParams extends android.view.ViewGroup.LayoutParams { int width,height; float weight; LayoutParams(int w,int h){this(w,h,0);} LayoutParams(int w,int h,float x){width=w;height=h;weight=x;} } ArrayList<View> c=new ArrayList<>(); LinearLayout(){super(null);} int getChildCount(){return c.size();} View getChildAt(int i){return c.get(i);} void removeViewAt(int i){c.remove(i).parent=null;} void addView(View v,android.view.ViewGroup.LayoutParams p){if(v.parent!=null)throw new AssertionError("already attached");v.parent=this;v.p=p;c.add(v);} }
  Object activity=new Object(); LinearLayout row(){return new LinearLayout();} int dp(int n){return n;}
'''+method+'''
  void check(int... sizes){LinearLayout panel=new LinearLayout();LinearLayout[] src=new LinearLayout[sizes.length];List<View> original=new ArrayList<>();List<android.view.ViewGroup.LayoutParams> originalParams=new ArrayList<>();for(int i=0;i<sizes.length;i++){src[i]=row();for(int j=0;j<sizes[i];j++){View v=new View(activity);v.id=original.size();LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,60,1);original.add(v);originalParams.add(p);src[i].addView(v,p);}}appendThreeColumnMenu(panel,src);int n=original.size();if(panel.getChildCount()!=(n+2)/3)throw new AssertionError("row count");int k=0;for(View r:panel.c){LinearLayout row=(LinearLayout)r;if(row.getChildCount()!=3)throw new AssertionError("column count");for(View v:row.c){LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)v.p;if(p.width!=0||p.height!=60||p.weight!=1)throw new AssertionError("weight");if(k<n){if(v!=original.get(k)||v.p!=originalParams.get(k))throw new AssertionError("identity/order/style");}else if(v.id!=-1||v.a!=View.IMPORTANT_FOR_ACCESSIBILITY_NO)throw new AssertionError("placeholder");k++;}}for(LinearLayout s:src)if(s.getChildCount()!=0)throw new AssertionError("reparent");}
  public static void main(String[] args){GridTest t=new GridTest();t.check(3,3,2,3,2);t.check(3,3,2,3,0);t.check(0);t.check(1);t.check(2);t.check(3);t.check(0,2,0,4,0);System.out.println("PASS 7 grid cases, including PDF 13 and fixed 11 actions; order, view identity, weight, placeholders");}
}
''')
    subprocess.run(['javac','GridTest.java','android/view/ViewGroup.java'],cwd=tmp,check=True)
    subprocess.run(['java','GridTest'],cwd=tmp,check=True)
print('PASS home-only style scope, bordered search, preserved shared style, CMD ASCII/CRLF')
