from pathlib import Path
import subprocess,tempfile,xml.etree.ElementTree as ET
r=Path(__file__).resolve().parents[2];j=r/'app/src/main/java/org/calibreport/probe';s=(j/'MainActivity.java').read_text();method=s[s.index('    @Override public void onBackPressed()'):s.index('    @Override protected void onDestroy()')];ui=(j/'UiStyle.java').read_text()
assert 'button(b,id==AlertDialog.BUTTON_POSITIVE?surface:Color.TRANSPARENT,fg,0)' in ui
assert 'new InsetDrawable(background,densityPad,densityPad,densityPad,densityPad)' in ui
assert 'setLayerGravity(1,Gravity.CENTER)' in ui
assert 'SHELF_BG=0xfff5f0e6,SHELF_FG=0xff302c27' in ui
for p in (r/'app/src/main/res').rglob('*.xml'):ET.parse(p)
stub='''import java.util.function.*;
class Host {int system=0;public void onBackPressed(){system++;}boolean moveTaskToBack(boolean nonRoot){if(!nonRoot)throw new AssertionError();system++;return true;}}
class Probe extends Host {
 boolean sessionSwitchPending,splitClosing,imageActionBusy,dictionaryImporting,importing,exportReading,readerBackPending,reading,splitLastReference;
 int readerBackSerial,closedLookup,books,exits;Object referenceKey,shelfQuoteContent,shelfCorpusContent,managementPage;String activeCorpusId;int corpusBacks;void loadCorpusPage(String id){if(id!=null)throw new AssertionError();corpusBacks++;}int managementBacks;void backManagement(){managementBacks++;}BooleanSupplier quoteHomeBack;
 static class Lookup{boolean can;boolean back(){return can;}}Lookup lookupPanel;
 static class PdfReaderView{boolean menu,ink;boolean clearTextSelection(){return false;}boolean dismissMenu(){return menu;}boolean finishInk(){return ink;}}PdfReaderView referencePdf,pdfView;
 static class EpubImporter{static class Result{}}EpubImporter.Result referenceBook,imported;
 static class WebView{Consumer<String> cb;int calls;void evaluateJavascript(String s,Consumer<String> f){if(!s.contains("portReaderBack"))throw new AssertionError(s);cb=f;calls++;}}
 WebView referenceWeb,web;
 static class Handler{Runnable timeout;void postDelayed(Runnable r,long delay){timeout=r;}}Handler statsHandler=new Handler();
 void imageToast(String s){} void closeLookup(){closedLookup++;lookupPanel=null;}void showBooksHome(){books++;}void backFromReader(){exits++;}
 boolean paneCurrent(WebView p,EpubImporter.Result b){return (web==p&&imported==b)||(referenceWeb==p&&referenceBook==b);}
 static void check(boolean b){if(!b)throw new AssertionError();}
'''
checks='''public static void main(String[] a){Probe p=new Probe();p.onBackPressed();check(p.system==1);p.managementPage=new Object();p.onBackPressed();check(p.managementBacks==1&&p.system==1);p.importing=true;p.onBackPressed();check(p.managementBacks==1);p.importing=false;p.managementPage=null;p.shelfQuoteContent=new Object();p.quoteHomeBack=()->true;p.onBackPressed();check(p.books==0&&p.system==1);p.quoteHomeBack=()->false;p.onBackPressed();check(p.books==0&&p.system==2);p.shelfQuoteContent=null;p.shelfCorpusContent=new Object();p.activeCorpusId="corpus";p.onBackPressed();check(p.corpusBacks==1&&p.system==2);p.activeCorpusId=null;p.onBackPressed();check(p.system==3);p.reading=true;p.lookupPanel=new Lookup();p.lookupPanel.can=true;p.onBackPressed();check(p.closedLookup==0);p.lookupPanel.can=false;p.onBackPressed();check(p.closedLookup==1);p.web=new WebView();p.imported=new EpubImporter.Result();p.onBackPressed();p.onBackPressed();check(p.web.calls==1);p.web.cb.accept("true");check(p.exits==0&&!p.readerBackPending);p.onBackPressed();p.web.cb.accept("false");check(p.exits==1);p.referenceKey=new Object();p.splitLastReference=true;p.referenceWeb=new WebView();p.referenceBook=new EpubImporter.Result();p.onBackPressed();check(p.referenceWeb.calls==1);p.splitLastReference=false;p.referenceWeb.cb.accept("false");check(p.exits==1);p.onBackPressed();Consumer<String> late=p.web.cb;p.statsHandler.timeout.run();check(!p.readerBackPending);late.accept("false");check(p.exits==1);p.pdfView=new PdfReaderView();p.pdfView.menu=true;p.onBackPressed();check(p.exits==1);p.pdfView.menu=false;p.pdfView.ink=true;p.onBackPressed();check(p.exits==1);p.pdfView.ink=false;p.onBackPressed();check(p.exits==2);System.out.println("PASS native back priority, pending guard, active pane, stale callback, timeout and fixed reader (typed fixture)");}}
'''
with tempfile.TemporaryDirectory() as tmp:
 p=Path(tmp)/'Probe.java';p.write_text(stub+method+checks,encoding='utf-8');subprocess.run(['javac','-encoding','UTF-8',str(p)],check=True);subprocess.run(['java','-cp',tmp,'Probe'],check=True)
print('PASS native skin configuration and XML syntax (not Android resource linking)')
