"""Compile/run actual API-35 selection adapter using API-shaped fixtures (not Android/PDFium)."""
from pathlib import Path
import tempfile, subprocess
root=Path(__file__).resolve().parents[2]
j=root/'app/src/main/java/org/calibreport/probe'
source=(j/'PdfSession.java').read_text()
inner=source[source.index('    private static final class TextApi35'):source.index('    @Override public void close()')]
view=(j/'PdfReaderView.java').read_text();activity=(j/'MainActivity.java').read_text()
assert 'showPageText' not in view and '"本页文字"' not in view
assert 'page.selectContent(' in inner and 'getSelectedTextContents()' in inner
assert 'drawTextMarks(c,w,h,i)' in view and 'drawTextMarks(c,w,h,page)' in view
assert 'fixed.clearTextSelection()' in activity and 'openPdf(book,p)' in activity
sources={
'android/graphics/Point.java': 'package android.graphics; public class Point { public int x,y; public Point(int x,int y){this.x=x;this.y=y;} }',
'android/graphics/RectF.java': 'package android.graphics; public class RectF { public float left,top,right,bottom; public RectF(float a,float b,float c,float d){left=a;top=b;right=c;bottom=d;} }',
'android/graphics/pdf/content/PdfPageTextContent.java': 'package android.graphics.pdf.content; import android.graphics.RectF;import java.util.*; public class PdfPageTextContent { final String text; final List<RectF> boxes; public PdfPageTextContent(String t,List<RectF> b){text=t;boxes=b;}public String getText(){return text;}public List<RectF> getBounds(){return boxes;} }',
'android/graphics/pdf/models/selection/SelectionBoundary.java': 'package android.graphics.pdf.models.selection;import android.graphics.Point; public class SelectionBoundary{ final int i; final Point p;public SelectionBoundary(int i){this(i,null);}public SelectionBoundary(Point p){this(-1,p);}public SelectionBoundary(int i,Point p){this.i=i;this.p=p;} public int getIndex(){return i;}public Point getPoint(){return p;} }',
'android/graphics/pdf/models/selection/PageSelection.java': 'package android.graphics.pdf.models.selection;import java.util.*;import android.graphics.pdf.content.PdfPageTextContent;public class PageSelection {final SelectionBoundary a,b;final List<PdfPageTextContent> c;public PageSelection(SelectionBoundary a,SelectionBoundary b,List<PdfPageTextContent> c){this.a=a;this.b=b;this.c=c;}public SelectionBoundary getStart(){return a;}public SelectionBoundary getStop(){return b;}public List<PdfPageTextContent> getSelectedTextContents(){return c;} }',
 'android/graphics/pdf/models/PageMatchBounds.java': 'package android.graphics.pdf.models; import android.graphics.RectF; import java.util.*; public class PageMatchBounds {final int i; final List<RectF> b; public PageMatchBounds(List<RectF> b,int i){this.b=b;this.i=i;} public int getTextStartIndex(){return i;} public List<RectF> getBounds(){return b;} }',
'org/calibreport/probe/LibraryTextIndex.java': 'package org.calibreport.probe; final class LibraryTextIndex {static class Hit {int section,offset;String text;Hit(int o,String t){offset=o;text=t;}}}',
'android/graphics/pdf/PdfRenderer.java':  '''package android.graphics.pdf;import android.graphics.pdf.models.selection.*;import android.graphics.pdf.content.*;import java.util.*; public class PdfRenderer{public static class Page{public PageSelection answer;public java.util.List<android.graphics.pdf.models.PageMatchBounds> matches=java.util.Collections.emptyList();public java.util.List<android.graphics.pdf.models.PageMatchBounds> searchText(String term){return matches;}public boolean rejectIndex;public SelectionBoundary first,last;public int getWidth(){return 600;}public int getHeight(){return 800;}public PageSelection selectContent(SelectionBoundary a,SelectionBoundary b){first=a;last=b;if(rejectIndex&&(a.getIndex()>=0||b.getIndex()>=0))throw new IllegalArgumentException("index unsupported");return answer;}public List<PdfPageTextContent> getTextContents(){return answer.getSelectedTextContents();}}}''',
'org/calibreport/probe/ApiProbe.java': '''package org.calibreport.probe;import java.io.*;import java.util.*;import android.graphics.*;import android.graphics.pdf.PdfRenderer;import android.graphics.pdf.content.*;import android.graphics.pdf.models.selection.*;
class ApiProbe {'''+inner+'''
static void ok(boolean v){if(!v)throw new AssertionError();}
public static void main(String[] args)throws Exception{PdfRenderer.Page p=new PdfRenderer.Page();p.answer=new PageSelection(new SelectionBoundary(4,new Point(60,160)),new SelectionBoundary(9,new Point(240,200)),List.of(new PdfPageTextContent("hello",List.of(new RectF(60,160,240,200)))));PdfTextSelection s=TextApi35.select(p,7,.2f,.22f,null,false);ok(s.page==7&&s.start==4&&s.stop==9&&s.text.equals("hello"));ok(p.first==p.last&&p.first.getPoint().x==120);ok(s.boxes.get(0).contains(.2f,.22f));ok(TextApi35.select(p,7,.9f,.9f,null,false)==null);ok(TextApi35.select(p,7,.2f,.22f,s,true)!=null&&p.last.getIndex()==9);ok(TextApi35.select(p,7,.2f,.22f,s,false)!=null&&p.first.getIndex()==4);ok(TextApi35.read(p).equals("hello"));p.rejectIndex=true;ok(TextApi35.select(p,7,.2f,.22f,s,true)!=null&&p.last.getPoint()!=null);ok(TextApi35.select(p,7,.2f,.22f,s,false)!=null&&p.first.getPoint()!=null);p.rejectIndex=false;
p.answer=new PageSelection(new SelectionBoundary(new Point(60,160)),new SelectionBoundary(new Point(240,200)),List.of(new PdfPageTextContent("hello",List.of(new RectF(60,160,240,200)))));PdfTextSelection pointOnly=TextApi35.select(p,7,.2f,.22f,null,false);ok(pointOnly!=null&&pointOnly.start==-1&&pointOnly.stop==-1);ok(TextApi35.select(p,7,.3f,.24f,pointOnly,true)!=null&&p.last.getPoint().x==240);ok(TextApi35.select(p,7,.3f,.24f,pointOnly,false)!=null&&p.first.getPoint().x==60);
p.answer=new PageSelection(new SelectionBoundary(4,new Point(60,160)),new SelectionBoundary(4,new Point(240,200)),List.of(new PdfPageTextContent("a",List.of(new RectF(60,160,240,200)))));ok(TextApi35.select(p,7,.2f,.22f,null,false).start==-1);
p.answer=new PageSelection(null,null,List.of(new PdfPageTextContent("hello hello",List.of(new RectF(60,160,240,200)))));p.matches=List.of(new android.graphics.pdf.models.PageMatchBounds(List.of(new RectF(10,10,20,20)),0),new android.graphics.pdf.models.PageMatchBounds(List.of(new RectF(30,30,40,40)),6));ok(TextApi35.searchBoxes(p,new LibraryTextIndex.Hit(6,"hello")).size()==1);ok(TextApi35.searchBoxes(p,new LibraryTextIndex.Hit(3,"hello")).isEmpty());p.matches=List.of(new android.graphics.pdf.models.PageMatchBounds(List.of(new RectF(30,30,40,40)),6));ok(TextApi35.searchBoxes(p,new LibraryTextIndex.Hit(6,"hello")).isEmpty());
p.answer=null;ok(TextApi35.select(p,7,.2f,.22f,null,false)==null);System.out.println("PASS API-shaped selectContent adapter: word, margin, handles, index failure fallback, coordinate-only, zero-width native index, text, empty page");}}
'''
}
with tempfile.TemporaryDirectory() as d:
    d=Path(d);files=[]
    for name,s in sources.items():
        p=d/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(s,encoding='utf-8');files.append(p)
    subprocess.run(['javac','-encoding','UTF-8','-d',str(d),*map(str,files),*[str(j/(n+'.java')) for n in ['PdfTextSelection','FixedTextSearch','TextAnchor']]],check=True)
    subprocess.run(['java','-cp',str(d),'org.calibreport.probe.ApiProbe'],check=True)
