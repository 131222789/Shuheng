package org.calibreport.probe;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.graphics.Color;
import android.webkit.*;
import android.widget.*;
import android.view.ViewGroup;
import android.util.Log;
import org.json.JSONObject;
import org.json.JSONArray;
import android.view.View;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.calibreport.probe.CrossSearchScope.*;
import org.calibreport.probe.QuoteService.PreparedSearchQuotes;
import org.calibreport.probe.QuoteService.FullQuoteSearch;

public class MainActivity extends Activity {
    private static final String HOST = ReaderResources.HOST;
    private static final String HOME = "https://" + HOST + "/";
    private final ArrayDeque<String> logs = new ArrayDeque<>();
    private WebView web;
    private boolean rendererFailed;
    private ReaderRecordBridge primaryRecords, referenceRecords;
    private final ReadingStateBackup readingStateBackup=new ReadingStateBackup(this);
    private final BookAccess bookAccess=new BookAccess(this,this::record);
    private final ReaderFonts readerFonts=new ReaderFonts(this,this::record);
    private final ReaderResources readerResources=new ReaderResources(this,readerFonts,this::record);
    private final android.os.Handler statsHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private ReadingStats.Session statsSession;
    private String statsKey;
    private boolean statsForeground,statsReady,statsSingle,statsMoved;
    private float statsX,statsY;
    private int statsGeneration;
    private ReadingStatsStore statsStore(){return new ReadingStatsStore(ResearchDatabase.get(this));}
    private long statsNow(){return android.os.SystemClock.elapsedRealtime();}
    private void statsReset(){statsReady=false;statsSingle=false;statsMoved=false;statsGeneration++;if(statsSession!=null)statsSession.reset();}
    private void statsStart(String key,boolean pdf,double chars,double words){statsReset();statsKey=key;ReadingStats.Session old=tabStats.get(key);if(old==null||old.pdf!=pdf){old=new ReadingStats.Session(pdf,chars,words,statsNow());tabStats.put(key,old);}statsSession=old;statsSession.reset();statsSession.touch(statsNow());}
    private void statsStart(EpubImporter.Result book){ReadingStats.Session cached=tabStats.get(book.key);if(cached!=null&&!cached.pdf){statsStart(book.key,false,cached.chars,cached.words);return;}try{JSONObject m=new JSONArray(new String(book.routes.get("/manifest").read(),StandardCharsets.UTF_8)).getJSONObject(0);statsStart(book.key,false,m.optDouble("sh_stats_chars",0),m.optDouble("sh_stats_words",0));}catch(Exception e){statsStart(book.key,false,0,0);record("Reading amount metadata: "+e);}}
    private void statsStop(){statsReset();statsSession=null;statsKey=null;}
    private boolean statsEligible(){return managementPage==null&&!splitDragging&&!splitClosing&&!sessionSwitchPending&&statsForeground&&hasWindowFocus()&&reading&&!importing&&!exportReading&&!imageActionBusy&&!dictionaryImporting&&!managingLookupSources&&!crossDialogOpen&&!crossRequestBusy&&lookupPanel==null;}
    private void saveStatsSample(boolean visible,ReadingStats.Amount amount){
        statsReady=visible;
        if(!amount.empty())try{statsStore().add(statsKey,java.time.LocalDate.now(),amount);}
        catch(Exception e){record("Reading statistics save: "+e);}
    }
    private final Runnable statsTick=new Runnable(){
        public void run(){
            if(!statsForeground)return;
            try{
                if(statsSession==null)return;
                if(!statsEligible()){statsReset();return;}
                if(referenceKey!=null){if(pdfView!=null)refreshTabPalette(pdfView.ui().bg,pdfView.ui().fg);else refreshWebTabPalette();publishSessionReadingSummary();}
                final boolean ref=referenceKey!=null&&splitLastReference;
                final PdfReaderView statsFixed=ref?referencePdf:pdfView;
                final WebView statsPane=ref?referenceWeb:web;
                if(statsFixed!=null){
                    if(sessionBarOpen&&!ref)refreshTabPalette(statsFixed.ui().bg,statsFixed.ui().fg);
                    boolean visible=statsFixed.statsVisible();
                    saveStatsSample(visible,statsSession.sampleFixed(statsNow(),visible,statsFixed.statsPage(),visible?statsFixed.statsPageAmount():null));
                }else if(statsPane!=null&&(ref?referenceBook!=null:imported!=null)){
                    final ReadingStats.Session session=statsSession;
                    final int generation=statsGeneration;
                    statsPane.evaluateJavascript("window.portStatsSnapshot ? window.portStatsSnapshot("+generation+") : null",value->{
                        if(session!=statsSession||generation!=statsGeneration||!statsEligible())return;
                        try{
                            JSONObject snapshot=new JSONObject(value);
                            if(!statsKey.equals(snapshot.optString("key")))return;
                            boolean visible=snapshot.optBoolean("visible"),auto=snapshot.optBoolean("auto");
                            int nav=snapshot.optInt("nav");
                            long now=statsNow();
                            ReadingStats.Amount amount=snapshot.optBoolean("flow")
                                ?session.sampleText(now,visible,nav,auto,snapshot.optString("text",""),snapshot.optInt("preceding",-1))
                                :session.sample(now,visible,snapshot.optDouble("pos",Double.NaN),nav,auto);
                            saveStatsSample(visible,amount);
                            publishSessionReadingSummary();
                            if(sessionBarOpen&&!ref)refreshWebTabPalette();
                            if(snapshot.optBoolean("pausedAfter"))statsReset();
                        }catch(Exception e){statsReset();}
                    });
                }
            }finally{
                if(statsForeground)statsHandler.postDelayed(this,2000);
            }
        }
    };
    @Override protected void onResume(){super.onResume();statsForeground=true;statsReset();if(statsSession!=null)statsSession.touch(statsNow());statsHandler.removeCallbacks(statsTick);statsHandler.post(statsTick);}
    @Override protected void onPause(){
        cancelSplitGesture();flushReferencePosition();
        if(pdfView!=null)pdfView.saveState();
        if(reading&&imported!=null&&web!=null)web.evaluateJavascript("window.portFlowFlushPosition && window.portFlowFlushPosition()",null);
        if(sessionPersistenceReady)persistReadingSessions(sessionResumeEnabled);
        statsForeground=false;statsHandler.removeCallbacks(statsTick);statsReset();super.onPause();
    }
    @Override protected void onSaveInstanceState(Bundle state){
        if(!reading&&managementPage!=null)state.putString("management_page",managementPageName);
        flushReferencePosition();
        if(pdfView!=null)pdfView.saveState();
        if(reading&&imported!=null&&web!=null)web.evaluateJavascript("window.portFlowFlushPosition && window.portFlowFlushPosition()",null);
        if(sessionPersistenceReady)persistReadingSessions(sessionResumeEnabled);
        super.onSaveInstanceState(state);
    }
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e){if(sessionSwitchPending||splitClosing)return true;if(managementPage!=null)return super.dispatchTouchEvent(e);if(pendingSplit!=null&&!importing&&e.getActionMasked()==android.view.MotionEvent.ACTION_DOWN){pendingSplit=null;persistReadingSessions(sessionResumeEnabled);}if(referenceKey!=null&&referencePane!=null){int action=e.getActionMasked();if(action==android.view.MotionEvent.ACTION_DOWN){cancelSplitGesture();boolean ref=inside(referencePane,e),main=inside(primaryPane,e);if((ref||main)&&lookupPanel==null){setSplitActive(ref);beginSplitGesture(e,ref);}}else if(action==android.view.MotionEvent.ACTION_POINTER_DOWN||action==android.view.MotionEvent.ACTION_CANCEL)cancelSplitGesture();else if(action==android.view.MotionEvent.ACTION_UP)finishSplitGesture(e);}if(statsSession!=null&&statsEligible()){int a=e.getActionMasked();if(a==android.view.MotionEvent.ACTION_DOWN){boolean inReader=referenceKey==null||inside(splitLastReference?referencePane:primaryPane,e);if(inReader)statsSession.touch(statsNow());statsSingle=statsReady&&inReader;statsMoved=false;statsX=e.getX();statsY=e.getY();}else if(a==android.view.MotionEvent.ACTION_POINTER_DOWN||a==android.view.MotionEvent.ACTION_CANCEL){statsSingle=false;statsSession.swipe=-1;}else if(a==android.view.MotionEvent.ACTION_MOVE){if(statsSession.flowText&&statsSingle&&statsReady&&!statsMoved&&Math.abs(e.getY()-statsY)>=dp(24)&&Math.abs(e.getY()-statsY)>Math.abs(e.getX()-statsX)){statsMoved=true;statsSession.swipe(statsNow());}}else if(a==android.view.MotionEvent.ACTION_UP){statsSession.touch(statsNow());if(statsSingle&&statsReady&&(statsMoved||Math.hypot(e.getX()-statsX,e.getY()-statsY)>=dp(32)))statsSession.swipe(statsNow());statsSingle=false;statsMoved=false;}}return super.dispatchTouchEvent(e);}
    private static String statsDuration(long ms){long seconds=ms/1000;return seconds>=3600?(seconds/3600)+" 小时 "+(seconds/60%60)+" 分钟":seconds>=60?(seconds/60)+" 分钟 "+(seconds%60)+" 秒":seconds+" 秒";}
    private static String statsAmount(ReadingStats.Amount a){return ReadingStats.amountText(a);}
    String sessionReadingSummary(String key){ReadingStats.Session session=tabStats.get(key);return session!=null?session.summary():"本次阅读 0秒";}
    private void publishPaneSummary(WebView pane,EpubImporter.Result book){if(pane!=null&&book!=null){ReadingStats.Session session=tabStats.get(book.key);String rate=session==null?"":";window.portSetRunningRate && window.portSetRunningRate("+JSONObject.quote(book.key)+","+session.total.millis+","+(session.total.chars+session.total.words)+")";pane.evaluateJavascript("window.PortMobileMenu && window.PortMobileMenu.setSessionStats("+JSONObject.quote(book.key)+","+JSONObject.quote(sessionReadingSummary(book.key))+")"+rate,null);}}
    private void publishSessionReadingSummary(){publishPaneSummary(web,imported);publishPaneSummary(referenceWeb,referenceBook);}
    private void setSplitActive(boolean ref){
        if(referenceKey==null)ref=false;
        String next=ref?referenceKey:readingSessions.active();
        if(next==null)return;
        boolean changed=splitLastReference!=ref;
        splitLastReference=ref;
        if(!Objects.equals(statsKey,next)||statsSession==null){
            if(ref){if(referencePdf!=null)statsStart(next,true,0,0);else if(referenceBook!=null){statsStart(referenceBook);statsSession.flowText=true;}}
            else if(pdfView!=null)statsStart(next,true,0,0);else if(imported!=null){statsStart(imported);statsSession.flowText=true;}
        }
        if(changed){renderSplitHeader();persistReadingSessions(sessionResumeEnabled);publishSessionReadingSummary();}
    }
    private void showReadingStats(){
        if(importing||reading)return;android.app.Dialog dialog=new android.app.Dialog(this);dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(16),dp(12),dp(16),dp(12));panel.setBackground(shelfShape(SHELF_BG,14,SHELF_LINE));
        LinearLayout header=new LinearLayout(this);header.setGravity(android.view.Gravity.CENTER_VERTICAL);TextView heading=shelfText("阅读统计",17,SHELF_INK);heading.setTypeface(null,android.graphics.Typeface.BOLD);header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));Button close=shelfButton("",false);close.setContentDescription("关闭");close.setTooltipText("关闭");UiStyle.centerIcon(close,new LookupIcon("close",dp(22),SHELF_INK));close.setOnClickListener(v->dialog.dismiss());header.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));panel.addView(header);
        LinearLayout filters=new LinearLayout(this);panel.addView(filters);ScrollView scroll=new ScrollView(this);LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);scroll.addView(body);panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        final Button[] buttons=new Button[3];String[] labels={"今天","近7天","累计"};java.time.LocalDate today=java.time.LocalDate.now();
        java.util.function.IntConsumer render=mode->{body.removeAllViews();for(int j=0;j<3;j++){styleShelfButton(buttons[j],j==mode?SHELF_INK:shelfUi().field,j==mode?SHELF_BG:SHELF_INK,SHELF_LINE);buttons[j].setSelected(j==mode);}java.time.LocalDate start=mode==2?null:today.minusDays(mode==1?6:0);ReadingStatsStore store=statsStore();ReadingStats.Amount total=new ReadingStats.Amount();Map<String,ReadingStats.Amount> byBook=new HashMap<>();int invalid=0;Map<String,String> statRows;try{statRows=store.all();}catch(IOException ex){body.addView(shelfText("阅读统计读取失败",14,SHELF_MUTED));return;}for(Map.Entry<String,String> e:statRows.entrySet()){if(!e.getKey().matches("[a-f0-9]{64}")||!(e.getValue() instanceof String))continue;try{ReadingStats.Amount a=store.range(ReadingStatsStore.validate((String)e.getValue()),start,today);total.add(a);byBook.put(e.getKey(),a);}catch(Exception ex){invalid++;}}
            TextView time=shelfText(statsDuration(total.millis),26,SHELF_ACCENT);time.setPadding(0,dp(14),0,dp(4));body.addView(time);TextView amount=shelfText(statsAmount(total),15,SHELF_INK);amount.setPadding(0,0,0,dp(12));body.addView(amount);
            List<BookLibrary.Entry> sorted=new ArrayList<>(allEntries);sorted.sort((a,b)->Long.compare(byBook.getOrDefault(b.key,new ReadingStats.Amount()).millis,byBook.getOrDefault(a.key,new ReadingStats.Amount()).millis));int count=0;for(BookLibrary.Entry e:sorted){ReadingStats.Amount a=byBook.get(e.key);if(a==null||a.empty())continue;count++;View line=new View(this);line.setBackgroundColor(SHELF_LINE);body.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));TextView title=shelfText(e.title,16,SHELF_INK);title.setPadding(0,dp(10),0,dp(3));body.addView(title);TextView value=shelfText(statsDuration(a.millis)+"，"+statsAmount(a),13,SHELF_MUTED);value.setPadding(0,0,0,dp(10));body.addView(value);}if(count==0)body.addView(shelfText("暂无书籍统计",14,SHELF_MUTED));if(invalid>0)body.addView(shelfText("部分统计记录无法读取",12,SHELF_MUTED));};
        for(int j=0;j<3;j++){final int mode=j;buttons[j]=shelfButton(labels[j],true);buttons[j].setOnClickListener(v->render.accept(mode));filters.addView(buttons[j],new LinearLayout.LayoutParams(0,dp(44),1));}render.accept(0);dialog.setContentView(panel);dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels-dp(24),dp(520)),Math.min(getResources().getDisplayMetrics().heightPixels-dp(80),dp(600)));}
    }
    private LookupPanel lookupPanel;
    private DictionaryStore dictionaryStore;
    private DictionaryStore dictionaries(){if(dictionaryStore==null)dictionaryStore=new DictionaryStore(this);return dictionaryStore;}
    private static final int DICTIONARY_OPEN=310, FONT_OPEN=311;
    private ImportedFonts importedFonts(){return new ImportedFonts(new File(getFilesDir(),"imported-fonts"));}
    private void pickFont(){if(reading||importing)return;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");try{startActivityForResult(i,FONT_OPEN);}catch(Exception e){imageToast("无法打开文件选择器");}}
    private void manageFonts(){if(reading||importing)return;List<File> files=importedFonts().files();String[] labels=new String[files.size()+1];labels[0]="导入字体（TTF / OTF / TTC / OTC）";for(int k=0;k<files.size();k++){File f=files.get(k);String name=String.join("、",SystemFontCatalog.read(Collections.singletonList(f)).families.keySet());labels[k+1]=(name.isEmpty()?"无法识别的字体":name)+"（"+String.format(Locale.ROOT,"%.1f MiB",f.length()/1048576.0)+"）";}
        shelfUi().dialog().setTitle("本地字体").setItems(labels,(d,w)->{if(w==0){pickFont();return;}File file=files.get(w-1);shelfUi().dialog().setTitle("移除导入字体？").setMessage("只删除书衡保存的字体副本；原文件不受影响。使用该字体的书籍将回退至系统字体。").setNegativeButton("取消",null).setPositiveButton("移除",(x,y)->{boolean ok=importedFonts().remove(file.getName());readerFonts.invalidate();if(!ok)imageToast("移除失败");}).show();}).setNegativeButton("关闭",null).show();}
    private void importFont(Uri uri){if(reading||importing)return;busy(true);worker.execute(()->{String message;try(InputStream in=getContentResolver().openInputStream(uri)){importedFonts().add(in);readerFonts.invalidate();message=null;}catch(Exception e){message="导入失败："+e.getMessage();}final String result=message;runOnUiThread(()->{if(alive()){busy(false);if(result!=null)imageToast(result);}});});}
    private boolean dictionaryImporting;
    private void pickDictionary(){if(dictionaryImporting)return;closeLookup();Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);try{startActivityForResult(i,DICTIONARY_OPEN);}catch(Exception ex){imageToast("无法打开文件选择器");}}
    private void importDictionary(Intent data){if(dictionaryImporting)return;List<Uri> uris=new ArrayList<>();if(data.getClipData()!=null){for(int j=0;j<data.getClipData().getItemCount();j++){Uri u=data.getClipData().getItemAt(j).getUri();if(u!=null&&!uris.contains(u))uris.add(u);}}else if(data.getData()!=null)uris.add(data.getData());if(uris.isEmpty()||uris.size()>17){imageToast("请选择一份 MDX 和最多16份配套 MDD");return;}
        dictionaryImporting=true;final DictionaryStore store=dictionaries();UiStyle.TaskProgress wait=progress("正在复制词典并建立索引…");wait.setCancelable(false);
        worker.execute(()->{List<DictionaryStore.Input> inputs=new ArrayList<>();String message;try{for(Uri u:uris){InputStream in=getContentResolver().openInputStream(u);if(in==null)throw new IOException("无法读取词典");inputs.add(new DictionaryStore.Input(bookAccess.displayName(u),in));}store.install(inputs);message=null;}catch(Exception|OutOfMemoryError ex){message="导入失败："+(ex.getMessage()==null?ex.getClass().getSimpleName():ex.getMessage());}finally{for(DictionaryStore.Input i:inputs)try{i.stream.close();}catch(IOException ignored){}}final String result=message;runOnUiThread(()->{dictionaryImporting=false;if(!alive())return;wait.dismiss();if(result!=null)imageToast(result);if(reading){if(splitLastReference&&referenceBook!=null)manageLookupSources(referenceWeb,referenceBook);else if(imported!=null)manageLookupSources();}});});
    }

    private Runnable lookupPoll;
    private PdfReaderView pdfView;
    private BookLibrary library;
    private LinearLayout libraryView, readerView, shelfBookContent, shelfQuoteContent;
    private FrameLayout appRoot;
    private LinearLayout managementPage;
    private Runnable managementBack;
    private String managementPageName="";
    private WebView colorPane;
    private boolean colorBusy, shelfThemeDirty;
    private int colorOperation;
    private java.util.function.BooleanSupplier quoteHomeBack;
    private Runnable saveQuoteHomeState;
    private String quoteHomeQuery="",quoteHomeGroup;
    private int quoteHomeFirst,quoteHomeTop;
    private ListView corpusHomeList;
    private final Map<String,int[]> corpusScroll=new HashMap<>();
    private boolean readerBackPending;
    private int readerBackSerial;
    private Button shelfBooksTab, shelfQuotesTab, shelfCorpusTab;
    private LinearLayout shelfCorpusContent;
    private String activeCorpusId;
    private LinearLayout readerContent, primaryPane, referencePane, splitHeader;
    private View splitDivider;
    private WebView referenceWeb;
    private PdfReaderView referencePdf;
    private EpubImporter.Result referenceBook;
    private String referenceKey, referenceTitle;
    private boolean splitSideBySide, splitSwapped, splitClosing, splitLastReference;
    private float splitFraction=.5f;
    private int splitResizeSerial;
    private android.graphics.drawable.ColorDrawable splitDragGuide;
    private int splitCloseSerial;
    private boolean splitDragging,splitSync,splitSyncPaused;
    private SplitSessionState pendingSplit;
    private int splitGestureSerial;
    private WebView syncSource,syncTarget;
    private float syncStartX,syncStartY;
    private JSONObject syncStart;
    private boolean inside(View pane,android.view.MotionEvent e){if(pane==null||!pane.isShown())return false;int[] xy=new int[2];pane.getLocationOnScreen(xy);return e.getRawX()>=xy[0]&&e.getRawX()<xy[0]+pane.getWidth()&&e.getRawY()>=xy[1]&&e.getRawY()<xy[1]+pane.getHeight();}
    private TextSyncMap textSync;
    private final TextSyncHistory<JSONObject> syncHistory=new TextSyncHistory<>();
    private boolean canSync(){return referenceKey!=null&&referenceWeb!=null&&imported!=null&&web!=null;}
    private void cancelSplitGesture(){splitGestureSerial++;if(syncTarget!=null)syncTarget.evaluateJavascript("window.portSplitSyncCancel && window.portSplitSyncCancel()",null);syncSource=null;syncTarget=null;syncStart=null;}
    private static double syncCoordinate(JSONObject state)throws Exception{return state.getInt("group")+state.getDouble("progress");}
    private static TextSyncHistory.Position<JSONObject> syncPosition(JSONObject state){return state==null?null:new TextSyncHistory.Position<>(state.optString("chapter"),state.optString("layout"),state.optInt("page",-1),state.optInt("offset",-1),state.optDouble("localY",Double.NaN),state);}
    private static boolean sameSyncPosition(JSONObject a,JSONObject b){return a!=null&&b!=null&&syncPosition(a).settled(syncPosition(b));}
    private String syncPair(){return "text-sync-v2:"+readingSessions.active()+":"+referenceKey;}
    private static TextSyncRange parseSyncRange(JSONObject o)throws Exception{return new TextSyncRange(o.getDouble("a0"),o.getDouble("a1"),o.getInt("ac"),o.getDouble("b0"),o.getDouble("b1"),o.getInt("bc"));}
    private TextSyncMap readSyncAnchor(){syncHistory.reset(null,null);try{JSONObject o=new JSONObject(getPreferences(MODE_PRIVATE).getString(syncPair(),""));TextSyncMap map=parseSyncRange(o).align(o.getDouble("a"),o.getDouble("b"));syncHistory.reset(syncPosition(o.optJSONObject("aView")),syncPosition(o.optJSONObject("bView")));return map;}catch(Exception e){return null;}}
    private void toggleTextSync(){
        if(!tabsAvailable()||!canSync())return;cancelSplitGesture();
        if(!splitSync){openSyncRanges();return;}
        final String pair=syncPair();final WebView main=web,ref=referenceWeb;
        final boolean paused=splitSyncPaused;
        UiStyle ui=new UiStyle(this,sessionBg,sessionFg);
        AlertDialog menu=ui.dialog().setTitle(paused?"同步阅读（已暂停）":"同步阅读")
            .setItems(new String[]{paused?"恢复同步":"暂停同步","划定范围","取消同步"},(d,which)->{
                // List callbacks can run before the dialog releases window focus.
                // Resume sampling only after the actual reader window is focused.
                d.dismiss();final int serial=splitGestureSerial;
                statsHandler.post(()->runSyncMenuAction(serial,main,ref,pair,paused,which,0));
            }).create();menu.show();ui.styleDialog(menu);
    }
    private void runSyncMenuAction(int serial,WebView main,WebView ref,String pair,boolean paused,int which,int attempt){
        if(serial!=splitGestureSerial||!tabsAvailable()||!canSync()||!splitSync||splitSyncPaused!=paused||main!=web||ref!=referenceWeb||!pair.equals(syncPair()))return;
        if(!hasWindowFocus()){
            if(attempt<30)statsHandler.postDelayed(()->runSyncMenuAction(serial,main,ref,pair,paused,which,attempt+1),60);
            return;
        }
        if(which==0)toggleSyncPause();
        else if(which==1)openSyncRanges();
        else if(which==2)cancelTextSync();
    }
    private void cancelTextSync(){
        if(!canSync()||!tabsAvailable())return;
        cancelSplitGesture();splitSync=false;splitSyncPaused=false;textSync=null;syncHistory.reset(null,null);
        // Keep the last range as a convenience; starting again requires a new anchor.
        getPreferences(MODE_PRIVATE).edit().remove(syncPair()).apply();
        renderSplitHeader();persistReadingSessions(sessionResumeEnabled);
    }
    private void openSyncRanges(){
        if(!tabsAvailable()||!canSync())return;cancelSplitGesture();
        final int serial=splitGestureSerial;final WebView main=web,ref=referenceWeb;final String pair=syncPair();
        main.evaluateJavascript("window.portSplitSyncCatalog && window.portSplitSyncCatalog()",a->{
            if(serial!=splitGestureSerial||main!=web||ref!=referenceWeb)return;
            ref.evaluateJavascript("window.portSplitSyncCatalog && window.portSplitSyncCatalog()",b->{
                if(serial!=splitGestureSerial||main!=web||ref!=referenceWeb)return;
                try{showSyncRanges(pair,main,ref,new JSONObject(a),new JSONObject(b));}
                catch(Exception e){imageToast("请先关闭阅读菜单，将两本书定位到正文");}
            });
        });
    }
    // Pause retains the pair's range and map; resume samples both actual
    // viewports and atomically replaces the anchor without moving either pane.
    private void toggleSyncPause(){
        if(!splitSync||textSync==null||!canSync()||!tabsAvailable())return;
        cancelSplitGesture();
        if(!splitSyncPaused){splitSyncPaused=true;renderSplitHeader();persistReadingSessions(sessionResumeEnabled);return;}
        final int serial=splitGestureSerial;final WebView main=web,ref=referenceWeb;final String pair=syncPair();
        sampleSyncResume(serial,main,ref,pair,null,null,0,0);
    }
    private boolean resumeSyncCurrent(int serial,WebView main,WebView ref,String pair){
        return serial==splitGestureSerial&&splitSync&&splitSyncPaused&&textSync!=null&&canSync()&&tabsAvailable()&&hasWindowFocus()&&main==web&&ref==referenceWeb&&pair.equals(syncPair());
    }
    private void sampleSyncResume(int serial,WebView main,WebView ref,String pair,JSONObject prevA,JSONObject prevB,int stable,int attempt){
        if(!resumeSyncCurrent(serial,main,ref,pair))return;
        main.evaluateJavascript("window.portSplitSyncState && window.portSplitSyncState()",av->{
            if(!resumeSyncCurrent(serial,main,ref,pair))return;
            ref.evaluateJavascript("window.portSplitSyncState && window.portSplitSyncState()",bv->{
                if(!resumeSyncCurrent(serial,main,ref,pair))return;
                JSONObject a=null,b=null;
                try{a=new JSONObject(av);b=new JSONObject(bv);}catch(Exception ignored){}
                int next=sameSyncPosition(prevA,a)&&sameSyncPosition(prevB,b)?stable+1:0;
                if(next<2){
                    if(attempt>=24){imageToast("请先关闭阅读菜单，待两侧正文稳定后恢复同步");return;}
                    final JSONObject aa=a,bb=b;statsHandler.postDelayed(()->sampleSyncResume(serial,main,ref,pair,aa,bb,next,attempt+1),120);return;
                }
                try{
                    TextSyncRange range=textSync.range;
                    TextSyncMap map=textSync.realign(syncCoordinate(a),a.getInt("count"),syncCoordinate(b),b.getInt("count"));
                    JSONObject saved=new JSONObject();saved.put("a0",range.a0);saved.put("a1",range.a1);saved.put("ac",range.ac);saved.put("b0",range.b0);saved.put("b1",range.b1);saved.put("bc",range.bc);
                    saved.put("a",map.primary);saved.put("b",map.reference);saved.put("aView",a);saved.put("bView",b);
                    getPreferences(MODE_PRIVATE).edit().putString(pair+":range",saved.toString()).putString(pair,saved.toString()).apply();
                    textSync=map;syncHistory.reset(syncPosition(a),syncPosition(b));splitSyncPaused=false;renderSplitHeader();persistReadingSessions(sessionResumeEnabled);
                }catch(Exception e){imageToast("无法恢复同步，请确认两书当前位置均在原同步范围内；若章节已变化，请重新设置范围");}
            });
        });
    }
    private String syncRangeLabel(double p,boolean end,JSONArray chapters){
        if(p==0&&!end)return "全书开头";if(p==chapters.length()&&end)return "全书末尾";
        int n=end&&p==Math.floor(p)?(int)p-1:(int)p;JSONObject row=chapters.optJSONObject(n);
        String name=(n+1)+". "+(row==null?"正文":row.optString("title","正文"));
        return name+(p==Math.floor(p)?(end?"  章末":"  章首"):"  "+Math.round((p-n)*100)+"%");
    }
    private void selectSyncBoundary(UiStyle ui,JSONArray chapters,JSONObject state,boolean end,java.util.function.DoubleConsumer done){
        final double current;try{current=syncCoordinate(state);}catch(Exception e){return;}
        ui.dialog().setTitle(end?"同步终点":"同步起点").setItems(new String[]{end?"全书末尾":"全书开头","当前阅读位置","选择章节"},(d,i)->{
            if(i==0)done.accept(end?chapters.length():0);
            else if(i==1)done.accept(current);
            else {String[] labels=new String[chapters.length()];for(int n=0;n<labels.length;n++){JSONObject c=chapters.optJSONObject(n);labels[n]=(n+1)+". "+(c==null?"正文":c.optString("title","正文"));}ui.dialog().setTitle(end?"选择终止章节（含）":"选择起始章节").setItems(labels,(c,k)->done.accept(k+(end?1:0))).setNegativeButton("取消",null).show();}
        }).setNegativeButton("取消",null).show();
    }
    private void showSyncRanges(String pair,WebView main,WebView ref,JSONObject ca,JSONObject cb)throws Exception{
        JSONObject a=ca.getJSONObject("state"),b=cb.getJSONObject("state");JSONArray aa=ca.getJSONArray("chapters"),bb=cb.getJSONArray("chapters");int ac=a.getInt("count"),bc=b.getInt("count");
        if(ac!=aa.length()||bc!=bb.length()||ac<1||bc<1)throw new IllegalArgumentException();
        double[] bounds={0,ac,0,bc};
        try{TextSyncRange old=parseSyncRange(new JSONObject(getPreferences(MODE_PRIVATE).getString(pair+":range","")));if(old.ac==ac&&old.bc==bc){bounds[0]=old.a0;bounds[1]=old.a1;bounds[2]=old.b0;bounds[3]=old.b1;}}catch(Exception ignored){}
        UiStyle ui=new UiStyle(this,sessionBg,sessionFg);LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(8),dp(16),dp(8));
        TextView hint=new TextView(this);hint.setTextColor(ui.fg);hint.setText("分别限定两本书的正文范围。可先保存范围，返回正文调整位置，再开启同步。");body.addView(hint);
        for(int i=0;i<4;i++){final int k=i;boolean end=i%2==1;JSONArray chapters=i<2?aa:bb;JSONObject state=i<2?a:b;
            if(i%2==0){TextView title=new TextView(this);title.setText(i==0?"主书":"副书");title.setTextColor(ui.fg);title.setPadding(0,dp(14),0,dp(4));body.addView(title);}
            TextView row=new TextView(this);row.setTextColor(ui.fg);row.setTextSize(15);row.setPadding(dp(8),dp(12),dp(8),dp(12));row.setBackground(UiStyle.ripple(this,ui.field,ui.fg,0));
            java.util.function.DoubleConsumer update=value->{bounds[k]=value;row.setText((end?"终点：":"起点：")+syncRangeLabel(value,end,chapters));};update.accept(bounds[k]);row.setOnClickListener(v->selectSyncBoundary(ui,chapters,state,end,update));body.addView(row);
        }
        android.widget.ScrollView scroll=new android.widget.ScrollView(this);scroll.addView(body);
        AlertDialog d=ui.dialog().setTitle("同步阅读范围").setView(scroll).setNegativeButton("取消",null).setNeutralButton("保存范围",null).setPositiveButton("开始同步",null).create();d.show();ui.styleDialog(d);
        java.util.function.Consumer<Boolean> commit=start->{
            if(main!=web||ref!=referenceWeb||!canSync()||!pair.equals(syncPair())){d.dismiss();return;}
            try{TextSyncRange range=new TextSyncRange(bounds[0],bounds[1],ac,bounds[2],bounds[3],bc);JSONObject saved=new JSONObject();saved.put("a0",range.a0);saved.put("a1",range.a1);saved.put("ac",ac);saved.put("b0",range.b0);saved.put("b1",range.b1);saved.put("bc",bc);
                if(start){TextSyncMap map=range.align(syncCoordinate(a),syncCoordinate(b));saved.put("a",map.primary);saved.put("b",map.reference);saved.put("aView",a);saved.put("bView",b);getPreferences(MODE_PRIVATE).edit().putString(pair+":range",saved.toString()).putString(pair,saved.toString()).apply();textSync=map;syncHistory.reset(syncPosition(a),syncPosition(b));splitSync=true;splitSyncPaused=false;}
                else {getPreferences(MODE_PRIVATE).edit().putString(pair+":range",saved.toString()).remove(pair).apply();textSync=null;syncHistory.reset(null,null);splitSync=false;splitSyncPaused=false;}
                d.dismiss();renderSplitHeader();persistReadingSessions(sessionResumeEnabled);
            }catch(Exception e){imageToast(start?"请确认起点早于终点，两书当前位置均在同步范围内":"请确认两书起点均早于终点");}
        };d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->commit.accept(false));d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->commit.accept(true));
    }
    private void beginSplitGesture(android.view.MotionEvent e,boolean ref){
        if(!splitSync||splitSyncPaused||textSync==null||!canSync()||!tabsAvailable()||splitDragging)return;
        syncSource=ref?referenceWeb:web;syncTarget=ref?web:referenceWeb;syncStartX=e.getRawX();syncStartY=e.getRawY();
        final int serial=splitGestureSerial;final WebView source=syncSource;
        source.evaluateJavascript("window.portSplitSyncState && window.portSplitSyncState()",value->{if(serial!=splitGestureSerial||source!=syncSource)return;try{syncStart=new JSONObject(value);}catch(Exception ignored){syncStart=null;}});
    }
    private void finishSplitGesture(android.view.MotionEvent e){
        if(syncSource==null)return;
        if(Math.hypot(e.getRawX()-syncStartX,e.getRawY()-syncStartY)<dp(8)){cancelSplitGesture();return;}
        pollSplitGesture(splitGestureSerial,syncSource,syncTarget,null,0,0);
    }
    private boolean syncCurrent(int serial,WebView source,WebView target){return serial==splitGestureSerial&&splitSync&&!splitSyncPaused&&textSync!=null&&canSync()&&tabsAvailable()&&hasWindowFocus()&&source==syncSource&&target==syncTarget;}
    // Wait for three stable physical viewport samples. Missing ACTION_DOWN
    // samples no longer drop a completed swipe. Scope all callbacks to gesture.
    private void pollSplitGesture(int serial,WebView source,WebView target,JSONObject previous,int stable,int attempt){
        statsHandler.postDelayed(()->{
            if(!syncCurrent(serial,source,target))return;
            source.evaluateJavascript("window.portSplitSyncState && window.portSplitSyncState()",value->{
                if(!syncCurrent(serial,source,target))return;
                try{JSONObject end=new JSONObject(value);double pos=syncCoordinate(end);
                    if(syncStart!=null&&(end.getInt("width")!=syncStart.getInt("width")||end.getInt("height")!=syncStart.getInt("height"))){cancelSplitGesture();return;}
                    int nextStable=sameSyncPosition(previous,end)?stable+1:0;
                    if(nextStable<2&&attempt<40){pollSplitGesture(serial,source,target,end,nextStable,attempt+1);return;}
                    if(nextStable<2){cancelSplitGesture();return;}
                    final boolean ref=source==referenceWeb;
                    if(end.getInt("count")!=(ref?textSync.referenceCount:textSync.primaryCount)){splitSync=false;splitSyncPaused=false;renderSplitHeader();persistReadingSessions(sessionResumeEnabled);imageToast("章节结构已变化，请重新设置同步范围");cancelSplitGesture();return;}
                    if(textSync.range!=null&&!textSync.range.contains(pos,ref)){cancelSplitGesture();return;}
                    double mapped=textSync.map(pos,ref,end.getInt("count"));
                    TextSyncHistory.Position<JSONObject> saved=end.getInt("count")== (ref?textSync.referenceCount:textSync.primaryCount)?syncHistory.match(syncPosition(end),ref):null;
                    if(saved!=null&&textSync.range!=null&&!textSync.range.contains(syncCoordinate(saved.payload),!ref))saved=null;
                    if(saved!=null)mapped=syncCoordinate(saved.payload);
                    if(!Double.isFinite(mapped)){cancelSplitGesture();return;}
                    applySplitTarget(serial,source,target,end,mapped,saved==null?null:saved.payload,0);
                }catch(Exception ignored){if(attempt<40)pollSplitGesture(serial,source,target,null,0,attempt+1);else cancelSplitGesture();}
            });
        },attempt==0?180:120);
    }
    private void applySplitTarget(int serial,WebView source,WebView target,JSONObject end,double mapped,JSONObject snapshot,int attempt){
        if(!syncCurrent(serial,source,target))return;
        target.evaluateJavascript("window.portSplitSyncState && window.portSplitSyncState()",result->{
            if(!syncCurrent(serial,source,target))return;
            try{JSONObject state=new JSONObject(result);final int expectedCount=source==referenceWeb?textSync.primaryCount:textSync.referenceCount;
                if(state.getInt("count")!=expectedCount){splitSync=false;splitSyncPaused=false;renderSplitHeader();persistReadingSessions(sessionResumeEnabled);imageToast("章节结构已变化，请重新设置同步起点");cancelSplitGesture();return;}
                target.evaluateJavascript("window.portSplitSyncApply && window.portSplitSyncApply("+serial+","+mapped+","+(snapshot==null?"null":snapshot.toString())+")",v->{if(syncCurrent(serial,source,target))pollSplitLanding(serial,source,target,end,mapped,snapshot,attempt,0);});
            }catch(Exception ignored){if(attempt<25)statsHandler.postDelayed(()->applySplitTarget(serial,source,target,end,mapped,snapshot,attempt+1),120);else cancelSplitGesture();}
        });
    }
    private void pollSplitLanding(int serial,WebView source,WebView target,JSONObject end,double mapped,JSONObject snapshot,int attempt,int poll){
        statsHandler.postDelayed(()->{
            if(!syncCurrent(serial,source,target))return;
            target.evaluateJavascript("window.portSplitSyncResult && window.portSplitSyncResult("+serial+")",value->{
                if(!syncCurrent(serial,source,target))return;
                try{JSONObject result=new JSONObject(value);if(result.getInt("id")==serial&&!result.optBoolean("pending",true)){
                    JSONObject landing=result.optJSONObject("state");if(landing!=null){if(textSync.range!=null&&!textSync.range.contains(syncCoordinate(landing),source!=referenceWeb)){cancelSplitGesture();return;}if(source==referenceWeb)syncHistory.remember(syncPosition(landing),syncPosition(end));else syncHistory.remember(syncPosition(end),syncPosition(landing));cancelSplitGesture();return;}
                    if(attempt<25){applySplitTarget(serial,source,target,end,mapped,snapshot,attempt+1);return;}cancelSplitGesture();return;
                }}catch(Exception ignored){}
                if(poll<150)pollSplitLanding(serial,source,target,end,mapped,snapshot,attempt,poll+1);else cancelSplitGesture();
            });
        },120);
    }
    private ListView libraryList;
    private GridView libraryGrid;
    private boolean gridMode;
    private TextView libraryStatus;
    private Button libraryImport, libraryCategory, librarySort, libraryMore, libraryMode, librarySearchScope;
    private boolean libraryBodyMode;
    private LibraryTextIndex.Hit pendingCrossHit;
    private String pendingCrossKey;
    private static final class CrossOrigin {
        final String key,flowPosition;
        CrossOrigin(String key,String flowPosition){this.key=key;this.flowPosition=flowPosition;}
    }
    private final ArrayDeque<CrossOrigin> crossOrigins=new ArrayDeque<>();
    private boolean crossRequestBusy,crossDialogOpen;
    private String crossQuery="",crossSummary="";
    private boolean crossCase;
    private int crossScopeMode;
    private final LinkedHashSet<String> crossSelectedKeys=new LinkedHashSet<>();
    private final List<CrossRow> crossRows=new ArrayList<>();
    private EditText librarySearch;
    private List<BookLibrary.Entry> allEntries=Collections.emptyList();
    private BookQuery.Category category=BookQuery.Category.ALL;
    private String categoryValue="";
    private BookQuery.Order sortOrder=BookQuery.Order.RECENT;
    private boolean reading=false;
    private final ReadingSessions readingSessions=new ReadingSessions();
    private final WarmTabCache<EpubImporter.Result> warmTabs=new WarmTabCache<>();
    private final Map<String,ReadingStats.Session> tabStats=new HashMap<>();
    private LinearLayout sessionBar,sessionStrip;
    private HorizontalScrollView sessionScroll;
    private TextView librarySessions;
    private boolean sessionBarOpen,sessionSwitchPending;
    private boolean sessionPersistenceReady,sessionResumeEnabled;
    private int sessionSwitchSerial;
    private int sessionBg=0xfff5f0e6,sessionFg=0xff302c27;

    private List<BookLibrary.Entry> entries=Collections.emptyList();
    private volatile EpubImporter.Result imported;
    private boolean importing=false;
    private static final int OPEN_EPUB=301, OPEN_COPY=302, OPEN_FOLDER=303, RELINK=304, TO_REFERENCE=305, BACKUP_SAVE=306, BACKUP_OPEN=307, HIGHLIGHTS_SAVE=308, IMAGE_SAVE=309, QUOTES_SAVE=312, QUOTE_BACKUP_SAVE=313, QUOTE_BACKUP_OPEN=314;
    private File pendingImageSave;
    private boolean imageActionBusy;
    private boolean exportReading=false;
    private String pendingHighlightExport;
    private static final String BACKUP_PAGE=ReaderResources.BACKUP_PAGE;
    private Runnable backupPageReady;
    private String backupPageUrl;
    private String relinkKey;
    private final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final QuotePages quotePages=new QuotePages(this);
    private final QuoteExportController quoteExport=new QuoteExportController(this,quotePages,worker,this::quotes,QUOTES_SAVE);
    private final QuoteDetailController quoteDetail=new QuoteDetailController(this,quotePages,worker,this::quotes,quoteExport,this::openQuoteSource,(q,ui,reload)->editQuoteDialog(q,false,ui,reload),this::deleteQuoteFromDetail);
    private synchronized void record(String s) {
        if (s.length()>12000) s=s.substring(0,12000);
        while (logs.size()>=350) logs.removeFirst();
        logs.addLast(s); Log.i("CalibrePortProbe",s);
    }
    private String logText() { synchronized(this) { String all=String.join("\n", logs); return all.length()>100000?all.substring(all.length()-100000):all; } }
    private void loadRoutes()throws Exception{readerResources.loadRoutes();}
    private boolean local(Uri uri){return ReaderResources.local(uri);}
    private void configureReaderWeb(WebView view){ReaderResources.configureReaderWeb(view);}
    private WebResourceResponse readerResponse(WebResourceRequest r,EpubImporter.Result current){return readerResources.readerResponse(r,current);}
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        loadAppColors();
        getWindow().setStatusBarColor(SHELF_BG);getWindow().setNavigationBarColor(SHELF_BG);
        View decor=getWindow().getDecorView();int lightFlags=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        decor.setSystemUiVisibility((decor.getSystemUiVisibility()&~lightFlags)|(AppColors.contrast(SHELF_BG,0xff000000)>=AppColors.contrast(SHELF_BG,0xffffffff)?lightFlags:0));
        applyScreenOrientation();
        try { loadRoutes(); library=new BookLibrary(getFilesDir(),ResearchDatabase.get(this));library.listChecked(); } catch(Exception e) { shelfUi().dialog().setMessage("无法初始化阅读器或书库："+e).setPositiveButton("关闭",(d,w)->finish()).show(); return; }
        if(CacheMaintenance.beginProcessSweep())worker.execute(()->{try{CacheMaintenance.sweepTemporary(getCacheDir(),System.currentTimeMillis());EpubImporter.sweepOldCaches(getCacheDir());Set<String> keys=new HashSet<>();for(BookLibrary.Entry entry:library.listChecked())keys.add(entry.key);new ReaderDiskCache(getCacheDir()).prune(keys);new LibraryTextIndex(getCacheDir()).prune(keys);new LibraryTextIndex(getCacheDir()).trim(null);}catch(Exception e){record("Cache maintenance: "+e);}});
        Thread fontWarmup=new Thread(()->{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);readerFonts.warm();},"shuheng-font-warmup");fontWarmup.setDaemon(true);fontWarmup.start();
        android.widget.FrameLayout root=new android.widget.FrameLayout(this);appRoot=root;
        readerView=new LinearLayout(this); LinearLayout layout=readerView; layout.setOrientation(LinearLayout.VERTICAL); layout.setBackgroundColor(SHELF_BG);
        libraryView=new LinearLayout(this);libraryView.setOrientation(LinearLayout.VERTICAL);libraryView.setBackgroundColor(SHELF_BG);
        libraryView.setPadding(dp(16),dp(12),dp(16),dp(8));
        gridMode=getPreferences(MODE_PRIVATE).getBoolean("library_grid",false);
        LinearLayout header=new LinearLayout(this);header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView heading=shelfText("书衡",26,SHELF_INK);heading.setTypeface(null,android.graphics.Typeface.BOLD);header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        libraryImport=homeButton("导入",true);libraryImport.setOnClickListener(v->pickBook());header.addView(libraryImport,new LinearLayout.LayoutParams(dp(64),dp(44)));
        libraryMore=homeButton("管理",false);libraryMore.setOnClickListener(v->showManagement());header.addView(libraryMore,new LinearLayout.LayoutParams(dp(60),dp(44)));libraryView.addView(header);
        LinearLayout homeTabs=new LinearLayout(this);
        shelfBooksTab=homeButton("书库",true);shelfBooksTab.setSelected(true);shelfBooksTab.setOnClickListener(v->{if(!importing&&!reading)showBooksHome();});
        shelfQuotesTab=homeButton("引文",false);shelfQuotesTab.setOnClickListener(v->showQuotes());
        shelfCorpusTab=homeButton("语料库",false);shelfCorpusTab.setOnClickListener(v->showCorpusHome());
        homeTabs.addView(shelfBooksTab,new LinearLayout.LayoutParams(0,dp(44),1));homeTabs.addView(shelfQuotesTab,new LinearLayout.LayoutParams(0,dp(44),1));homeTabs.addView(shelfCorpusTab,new LinearLayout.LayoutParams(0,dp(44),1));libraryView.addView(homeTabs);
        shelfBookContent=new LinearLayout(this);shelfBookContent.setOrientation(LinearLayout.VERTICAL);libraryView.addView(shelfBookContent,new LinearLayout.LayoutParams(-1,0,1));
        try{sortOrder=BookQuery.Order.valueOf(getPreferences(MODE_PRIVATE).getString("library_sort","RECENT"));}catch(IllegalArgumentException ignored){}
        librarySearch=new EditText(this);librarySearch.setSingleLine(true);librarySearch.setHint("书名、作者、出版社、标签");librarySearch.setTextSize(15);librarySearch.setTextColor(SHELF_INK);librarySearch.setHintTextColor(SHELF_MUTED);librarySearch.setInputType(android.text.InputType.TYPE_CLASS_TEXT);librarySearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);librarySearch.setPadding(dp(14),0,dp(14),0);librarySearch.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout libraryToolbar=new LinearLayout(this);
        libraryToolbar.setOrientation(LinearLayout.VERTICAL);
        shelfBookContent.addView(libraryToolbar);
        LinearLayout searchBox=new LinearLayout(this);searchBox.setGravity(android.view.Gravity.CENTER_VERTICAL);searchBox.setBackground(shelfShape(shelfUi().field,UiStyle.CONTROL_RADIUS,SHELF_LINE));
        librarySearchScope=shelfButton("书目 ⇄",false);librarySearchScope.setTextColor(SHELF_ACCENT);librarySearchScope.setTextSize(13);librarySearchScope.setContentDescription("搜索范围：书目，点击切换为正文");librarySearchScope.setBackgroundColor(Color.TRANSPARENT);searchBox.addView(librarySearchScope,new LinearLayout.LayoutParams(dp(70),-1));
        View searchDivider=new View(this);searchDivider.setBackgroundColor(SHELF_LINE);searchBox.addView(searchDivider,new LinearLayout.LayoutParams(dp(1),dp(26)));
        searchBox.addView(librarySearch,new LinearLayout.LayoutParams(0,-1,1));libraryToolbar.addView(searchBox,librarySearchParams(false));
        librarySearchScope.setOnClickListener(v->{if(importing||reading)return;libraryBodyMode=!libraryBodyMode;librarySearchScope.setText(libraryBodyMode?"正文 ⇄":"书目 ⇄");librarySearchScope.setContentDescription(libraryBodyMode?"搜索范围：正文，点击切换为书目":"搜索范围：书目，点击切换为正文");librarySearch.setHint(libraryBodyMode?"搜索正文":"书名、作者、出版社、标签");renderLibrary();if(libraryBodyMode){if(!librarySearch.getText().toString().trim().isEmpty())submitLibraryBodySearch();else{librarySearch.requestFocus();((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(librarySearch,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);}}});
        librarySearch.setOnEditorActionListener((v,action,event)->{if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)return false;if(libraryBodyMode){submitLibraryBodySearch();return true;}((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(librarySearch.getWindowToken(),0);return true;});
        librarySearch.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){if(libraryList!=null&&libraryGrid!=null&&!importing&&!libraryBodyMode)renderLibrary();}public void afterTextChanged(android.text.Editable e){}});
        LinearLayout filters=new LinearLayout(this);filters.setOrientation(LinearLayout.HORIZONTAL);
        libraryCategory=homeButton("全部书籍",false);libraryCategory.setSingleLine(true);libraryCategory.setEllipsize(android.text.TextUtils.TruncateAt.END);libraryCategory.setOnClickListener(v->chooseCategory());filters.addView(libraryCategory,new LinearLayout.LayoutParams(0,dp(44),1));
        librarySort=homeButton(sortOrder.label,false);librarySort.setSingleLine(true);librarySort.setEllipsize(android.text.TextUtils.TruncateAt.END);librarySort.setOnClickListener(v->chooseSort());filters.addView(librarySort,new LinearLayout.LayoutParams(0,dp(44),1));
        libraryMode=homeButton(gridMode?"列表":"网格",false);libraryMode.setContentDescription(gridMode?"切换为列表视图":"切换为网格视图");libraryMode.setOnClickListener(v->{if(importing)return;gridMode=!gridMode;getPreferences(MODE_PRIVATE).edit().putBoolean("library_grid",gridMode).apply();renderLibrary();});filters.addView(libraryMode,new LinearLayout.LayoutParams(dp(60),dp(44)));libraryToolbar.addView(filters,new LinearLayout.LayoutParams(-1,dp(44)));
        libraryView.setFocusableInTouchMode(true);libraryView.requestFocus();
        libraryStatus=shelfText("",12,SHELF_MUTED);libraryStatus.setPadding(dp(2),dp(8),dp(2),dp(8));LinearLayout statusRow=new LinearLayout(this);statusRow.setGravity(android.view.Gravity.CENTER_VERTICAL);statusRow.addView(libraryStatus,new LinearLayout.LayoutParams(0,-2,1));
        librarySessions=shelfText("",13,SHELF_ACCENT);librarySessions.setGravity(android.view.Gravity.CENTER);librarySessions.setMinHeight(dp(44));librarySessions.setPadding(dp(8),0,dp(8),0);librarySessions.setBackground(UiStyle.ripple(this,Color.TRANSPARENT,SHELF_INK,0));librarySessions.setOnClickListener(v->showShelfSessions());statusRow.addView(librarySessions,new LinearLayout.LayoutParams(-2,-2));shelfBookContent.addView(statusRow);
        FrameLayout books=new FrameLayout(this);shelfBookContent.addView(books,new LinearLayout.LayoutParams(-1,0,1));
        libraryList=new ListView(this);libraryList.setDivider(new android.graphics.drawable.ColorDrawable(SHELF_LINE));libraryList.setDividerHeight(dp(1));books.addView(libraryList,new FrameLayout.LayoutParams(-1,-1));
        libraryGrid=new GridView(this);libraryGrid.setNumColumns(GridView.AUTO_FIT);libraryGrid.setColumnWidth(dp(106));libraryGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);libraryGrid.setHorizontalSpacing(dp(10));libraryGrid.setVerticalSpacing(dp(12));books.addView(libraryGrid,new FrameLayout.LayoutParams(-1,-1));
        for(AbsListView view:new AbsListView[]{libraryList,libraryGrid}){
            view.setOnItemClickListener((parent,v,pos,id)->{if(!importing&&pos<entries.size())openStored(entries.get(pos));});
            view.setOnItemLongClickListener((parent,v,pos,id)->{if(!importing&&pos<entries.size())entryActions(entries.get(pos));return true;});
        }
        root.addOnLayoutChangeListener((view,left,top,right,bottom,oldLeft,oldTop,oldRight,oldBottom)->{
            int width=right-left;
            if(width<=0||width==oldRight-oldLeft)return;
            updateLibraryWidth(width,libraryToolbar,searchBox,filters);
        });
        root.addView(libraryView,new FrameLayout.LayoutParams(-1,-1));root.addView(readerView,new FrameLayout.LayoutParams(-1,-1));readerView.setVisibility(View.GONE);setContentView(root);
        // The tab strip is on demand; single-book reading remains immersive.
        sessionBar=new LinearLayout(this);sessionBar.setGravity(android.view.Gravity.CENTER_VERTICAL);sessionBar.setVisibility(View.GONE);layout.addView(sessionBar,new LinearLayout.LayoutParams(-1,dp(48)));
        splitHeader=new LinearLayout(this);splitHeader.setGravity(android.view.Gravity.CENTER_VERTICAL);splitHeader.setVisibility(View.GONE);
        layout.addView(splitHeader,new LinearLayout.LayoutParams(-1,dp(44)));
        readerContent=new LinearLayout(this);readerContent.setOrientation(LinearLayout.HORIZONTAL);layout.addView(readerContent,new LinearLayout.LayoutParams(-1,0,1));
        primaryPane=new LinearLayout(this);primaryPane.setOrientation(LinearLayout.VERTICAL);readerContent.addView(primaryPane,new LinearLayout.LayoutParams(-1,-1));
        readerContent.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(referenceKey!=null&&(r-l!=or-ol||b-t!=ob-ot))updateSplitWeights();});
        // Reading chrome is provided by Calibre's on-demand menu.
        web=new WebView(this); web.setBackgroundColor(SHELF_BG);
        primaryPane.addView(web,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1));
        configureReaderWeb(web);primaryRecords=new ReaderRecordBridge(ResearchDatabase.get(this));web.addJavascriptInterface(primaryRecords,"ShuhengRecords");
        web.setWebChromeClient(new WebChromeClient(){
            @Override public boolean onConsoleMessage(ConsoleMessage m){record(m.messageLevel()+" "+m.message()+" @"+m.lineNumber());return true;}
        });
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){Uri u=r.getUrl();if(!r.isForMainFrame())return !ReaderResources.allowedReaderSubframe(u);if(local(u)){
                if(sessionSwitchPending)return true;
                if("/__reading_tabs__".equals(u.getPath())){if(reading&&imported!=null&&!importing&&!sessionSwitchPending)showReadingTabs(readerUi(u));return true;}
                if("/__cross_search__".equals(u.getPath())){requestReaderCrossSearch();return true;}
                if("/__cross_return__".equals(u.getPath())){if(reading&&!importing&&!exportReading)backFromReader();return true;}
                if("/".equals(u.getPath()))return true;
                if("/__color_management__".equals(u.getPath())){if(reading&&imported!=null&&!importing&&!exportReading)showColorManagement(v);return true;}
                if("/__screen_direction__".equals(u.getPath())){if(reading&&imported!=null&&!importing&&!exportReading)chooseScreenOrientation(readerUi(u));return true;}
                if("/__library__".equals(u.getPath())){if(reading&&imported!=null&&!importing&&!exportReading)showLibrary(true);return true;}
                if("/__image_action__".equals(u.getPath())){if(reading&&imported!=null)imageAction(u.getQueryParameter("action"),u.getQueryParameter("path"));return true;}
                if("/__collect_quote__".equals(u.getPath())){collectQuote(v,imported);return true;}
                if("/__copy_text__".equals(u.getPath())){if(reading&&imported!=null)copyReaderText();return true;}
                if("/__open__".equals(u.getPath())){pickBook();return true;}
                if("/__local_lookup__".equals(u.getPath())){if(reading&&imported!=null)openLookup(null);return true;}
                if("/__lookup__".equals(u.getPath())){if(reading&&imported!=null)openLookup(u.getQueryParameter("url"));return true;}
                if("/__manage_lookup__".equals(u.getPath())){if(reading&&imported!=null)manageLookupSources();return true;}
                if("/__export_highlights__".equals(u.getPath())){if(reading&&imported!=null)beginHighlightExport();return true;}
            }return !local(u)&&!"about:blank".equals(u.toString());}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                return readerResponse(r,imported);
            }
            @Override public void onPageFinished(WebView v,String url){if(backupPageReady!=null&&url.equals(backupPageUrl)){Runnable r=backupPageReady;backupPageReady=null;r.run();}if(pendingCrossHit!=null&&imported!=null&&imported.key.equals(pendingCrossKey)&&(url.equals(HOME+"continuous-reader?book="+pendingCrossKey)||url.startsWith(HOME+"continuous-reader?book="+pendingCrossKey+"&"))){LibraryTextIndex.Hit hit=pendingCrossHit;pendingCrossHit=null;pendingCrossKey=null;try{v.evaluateJavascript("window.portCrossJump && window.portCrossJump("+hit.json().toString()+")",null);}catch(Exception e){record("Cross-search target: "+e);}}}
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){record("WebView error "+r.getUrl()+" "+e.getDescription());}
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                if(web==v){if(primaryRecords!=null)primaryRecords.revoke();web=null;if(v.getParent() instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);v.destroy();rendererFailed=true;backupPageReady=null;record("Main reader renderer exited");AlertDialog failed=shelfUi().dialog().setTitle("阅读器已退出").setMessage("阅读器渲染进程已退出，请重新启动书衡").setPositiveButton("关闭",null).create();failed.setOnDismissListener(d->finish());failed.show();shelfUi().styleDialog(failed);}
                return true;
            }
        });
        if(android.os.Build.VERSION.SDK_INT>=26) { android.content.pm.PackageInfo p=WebView.getCurrentWebViewPackage(); record("Android SDK "+android.os.Build.VERSION.SDK_INT+", WebView "+(p==null?"unknown":p.versionName)); }
        record("Routes: "+readerResources.size());
        showLibrary();
        sessionPersistenceReady=true;
        String page=state==null?"":state.getString("management_page", "");
        if(!page.isEmpty()){restoreReadingSessions();persistReadingSessions(false);if("colors".equals(page))showColorManagement(null);else showManagement();}
        else restoreStartupSession();
    }
    private void imageToast(String text){if(alive())(reading?new UiStyle(this,sessionBg,sessionFg):shelfUi()).notice(text);}
    private static void copyImageStream(InputStream in,OutputStream out)throws IOException{
        byte[] buffer=new byte[65536];long total=0;int n;while((n=in.read(buffer))!=-1){total+=n;if(total>64L*1024*1024)throw new IOException("图片超过64 MiB");out.write(buffer,0,n);}
    }
    private void imageAction(String action,String path){imageAction(action,path,web,imported);}
    private void imageAction(String action,String path,WebView pane,EpubImporter.Result book){
        if(!paneCurrent(pane,book)||splitClosing||sessionSwitchPending||imageActionBusy||pendingImageSave!=null||!("copy".equals(action)||"save".equals(action)||"share".equals(action))||path==null||path.length()>8192||!path.startsWith("/book/"))return;
        // Only exact paths in the originating book's resource table are allowed.
        String decoded=Uri.decode(path);EpubImporter.Resource resource=book.routes.get(decoded);
        if(resource==null||ImageShareProvider.extension(resource.mime)==null||resource.size<=0||resource.size>64L*1024*1024){imageToast("无法读取原始图片");return;}
        final String ext=ImageShareProvider.extension(resource.mime),mime=resource.mime;
        String leaf=decoded.substring(decoded.lastIndexOf('/')+1).replaceAll("[\\/:*?\"<>|\\p{Cntrl}]","_");
        if(leaf.length()>120||leaf.isEmpty())leaf="书衡图片."+ext;
        final String filename=leaf;
        imageActionBusy=true;
        worker.execute(()->{File snapshot=null;try{
            File dir=new File(getCacheDir(),"image-shares");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("无法创建缓存");
            File[] files=dir.listFiles();long now=System.currentTimeMillis();if(files!=null)for(File f:files)if(f.isFile()&&now-f.lastModified()>24L*60*60*1000)f.delete();
            snapshot=new File(dir,UUID.randomUUID().toString().replace("-","")+"."+ext);
            try(InputStream in=resource.open();OutputStream out=new FileOutputStream(snapshot)){copyImageStream(in,out);}
            final File ready=snapshot;runOnUiThread(()->{
                imageActionBusy=false;if(!paneCurrent(pane,book)){ready.delete();return;}
                try{
                    Uri uri=Uri.parse("content://"+getPackageName()+".images/"+ready.getName());
                    if("save".equals(action)){pendingImageSave=ready;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(mime);i.putExtra(Intent.EXTRA_TITLE,filename);startActivityForResult(i,IMAGE_SAVE);}
                    else if("copy".equals(action)){android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);c.setPrimaryClip(android.content.ClipData.newUri(getContentResolver(),filename,uri));}
                    else {Intent i=new Intent(Intent.ACTION_SEND);i.setType(mime);i.putExtra(Intent.EXTRA_STREAM,uri);i.setClipData(android.content.ClipData.newUri(getContentResolver(),filename,uri));i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"分享图片"));}
                }catch(Exception ex){if(pendingImageSave==ready)pendingImageSave=null;ready.delete();imageToast("图片操作失败："+ex.getMessage());}
            });
        }catch(Exception ex){if(snapshot!=null)snapshot.delete();runOnUiThread(()->{imageActionBusy=false;imageToast("图片读取失败："+ex.getMessage());});}});
    }
    private boolean paneCurrent(WebView pane,EpubImporter.Result book){return alive()&&reading&&pane!=null&&book!=null&&((web==pane&&imported==book)||(referenceWeb==pane&&referenceBook==book));}
    private WebView lookupReader;
    private PdfReaderView fixedLookupOwner;
    private boolean fixedPaneCurrent(PdfReaderView pane){return alive()&&reading&&pane!=null&&(pane==pdfView||pane==referencePdf)&&!splitClosing&&!sessionSwitchPending;}
    void closeFixedLookup(PdfReaderView pane){if(fixedLookupOwner==pane)closeLookup();}
    void lookupFixedText(PdfReaderView pane,String selected){
        if(!fixedPaneCurrent(pane)||importing)return;String term=selected.replace("\u00ad","").trim();if(term.isEmpty()||term.length()>500){pane.ui().notice("请选择不超过500字符的查询内容");return;}
        closeLookup();LookupPanel panel=new LookupPanel(this,null,this::closeLookup,(width,height)->{if(readerView!=null)readerView.setPadding(0,0,width,height);},dictionaries());
        lookupPanel=panel;fixedLookupOwner=pane;panel.setCurrentBookSource(()->chooseFixedLiveScope(panel,pane,true));panel.setBookSource(()->chooseFixedLiveScope(panel,pane,false),this::cancelLiveBookQuery);panel.setReaderColors(pane.ui().bg,pane.ui().fg);((FrameLayout)readerView.getParent()).addView(panel,new FrameLayout.LayoutParams(-1,-1));
        // Read the same origin's existing source list without exposing the book bridge to network pages.
        java.util.function.Consumer<String> finish=value->{if(lookupPanel!=panel||!fixedPaneCurrent(pane))return;List<LookupPanel.Source> sources=new ArrayList<>();try{Object decoded=new org.json.JSONTokener(value).nextValue();if(decoded instanceof String){JSONArray items=new JSONArray((String)decoded);for(int i=0;i<items.length()&&sources.size()<30;i++){JSONObject item=items.optJSONObject(i);if(item==null)continue;String name=item.optString("title", ""),template=LookupSelection.validTemplate(item.optString("url", ""));if(name.isEmpty()||name.length()>100||template.isEmpty())continue;LookupSelection selection=new LookupSelection();selection.start(term,template);String url=selection.switchTemplate(template);if(url!=null)sources.add(new LookupPanel.Source(name,url,template));}}}catch(Exception ignored){}panel.setSources(sources,term,"");};
        String script="(function(){try{return localStorage.getItem('shuheng.flow.lookup.sources.v1')||JSON.stringify(JSON.parse(localStorage.getItem('calibre-port-stage1.1-settings')||'{}').prefs?.word_actions||[])}catch(e){return '[]'}})()";
        WebView source=imported!=null?web:referenceBook!=null?referenceWeb:null;
        if(source!=null){source.evaluateJavascript(script,finish::accept);}else if(web!=null){WebView hidden=web;backupPage(()->{if(lookupPanel==panel&&fixedPaneCurrent(pane))hidden.evaluateJavascript(script,value->{if(lookupPanel==panel&&fixedPaneCurrent(pane)&&imported==null)hidden.loadUrl("about:blank");finish.accept(value);});},()->finish.accept("null"));}else finish.accept("null");
    }
    void collectFixedQuote(PdfReaderView pane,String key,PdfTextSelection selected,String raw){
        if(!fixedPaneCurrent(pane)||importing)return;try{BookLibrary.Entry entry=library.get(key);int offset=PdfTextSelection.exactOffset(raw,selected.text,selected.start);boolean verified=offset>=0;String before="",after="";if(offset>=0){int end=offset+selected.text.length(),a=Math.max(0,offset-QuoteStore.MAX_CONTEXT),b=Math.min(raw.length(),end+QuoteStore.MAX_CONTEXT);if(!TextAnchor.boundary(raw,a))a++;if(!TextAnchor.boundary(raw,b))b--;before=raw.substring(a,offset);after=raw.substring(end,b);}else{offset=Math.max(0,selected.start);pane.ui().notice("已保留原页定位；当前文字投影无法核验扩展上下文");}
            QuoteStore.Quote q=new QuoteStore.Quote(UUID.randomUUID().toString(),key,entry.title,entry.author,entry.publisher,entry.date,entry.language,entry.format,PdfTextSelection.chapter(selected.page,verified),"第 "+(selected.page+1)+" 页",offset,selected.text,before,after,QuoteStore.DEFAULT_COLLECTION,"",System.currentTimeMillis());if(verified){Map<String,QuoteStore.Quote> ranges=new LinkedHashMap<>();ranges.put("当前选区",q);for(Map.Entry<String,SearchQuoteExtractor.Slice> item:PdfQuoteRanges.extract(raw,offset,selected.text,before,after).entrySet()){SearchQuoteExtractor.Slice a=item.getValue();ranges.put(item.getKey(),new QuoteStore.Quote(q.id,q.book,q.title,q.author,q.publisher,q.date,q.language,q.format,q.chapter,q.chapterTitle,a.start,a.text,a.before,a.after,q.collections,q.note,q.created));}editQuoteDialog(q,true,pane.ui(),()->{},ranges);}else editQuoteDialog(q,true,pane.ui(),()->{});
        }catch(Exception e){pane.ui().notice("无法收集引文："+String.valueOf(e.getMessage()));}
    }
    void observeFixedSelection(PdfReaderView pane,String text){if(fixedLookupOwner==pane&&lookupPanel!=null&&fixedPaneCurrent(pane))lookupPanel.observeSelection(text);}
    private boolean livePaneCurrent(WebView pane,EpubImporter.Result source){return pane==null&&source==null?fixedPaneCurrent(fixedLookupOwner):paneCurrent(pane,source);}
    private void chooseFixedLiveScope(LookupPanel panel,PdfReaderView pane,boolean current){if(lookupPanel!=panel||fixedLookupOwner!=pane||!fixedPaneCurrent(pane))return;try{List<BookLibrary.Entry> eligible=eligibleTextBooks(library.list());java.util.function.Consumer<Set<String>> activate=keys->{if(lookupPanel==panel&&fixedLookupOwner==pane&&fixedPaneCurrent(pane))activateLiveBookScope(panel,null,null,eligible,keys);};if(current){activate.accept(Collections.singleton(pane.bookKey()));return;}UiStyle ui=pane.ui();chooseCrossSearchBooks(eligible,liveBookKeys,ui.bg,ui.fg,ui.line,ui.muted,ui.field,keys->activate.accept(keys));}catch(Exception e){pane.ui().notice("无法读取检索范围");}}
    private EpubImporter.Result lookupBook;
    private LiveBookQuery liveBookQuery;
    private Runnable liveBookPending;
    private final LinkedHashSet<String> liveBookKeys=new LinkedHashSet<>();
    private void cancelLiveBookQuery(){if(liveBookPending!=null)statsHandler.removeCallbacks(liveBookPending);liveBookPending=null;if(liveBookQuery!=null)liveBookQuery.close();liveBookQuery=null;}
    private void openSplitBookLookup(){
        if(!tabsAvailable())return;
        WebView pane=splitLastReference?referenceWeb:web;EpubImporter.Result book=splitLastReference?referenceBook:imported;
        if(!paneCurrent(pane,book)){imageToast("请先在可重排正文的一侧操作");return;}
        openLookup(null,pane,book,true);
    }
    private void selectLiveBookScope(LookupPanel panel,WebView pane,EpubImporter.Result source,boolean preferPartner){
        if(lookupPanel!=panel||!paneCurrent(pane,source))return;
        List<BookLibrary.Entry> eligible;try{eligible=eligibleTextBooks(library.list());}catch(UncheckedIOException ex){record("Library search scope unavailable: "+ex);imageToast("无法读取书库");return;}
        if(eligible.isEmpty()){cancelLiveBookQuery();liveBookKeys.clear();panel.useBooks("未选择书籍",term->panel.bookMessage("没有可检索正文的书籍"));return;}
        String partner=pane==referenceWeb?(imported==null?null:imported.key):referenceKey;
        LinkedHashSet<String> initial=new LinkedHashSet<>();for(BookLibrary.Entry e:eligible)if(liveBookKeys.contains(e.key))initial.add(e.key);
        if(preferPartner&&partner!=null){for(BookLibrary.Entry e:eligible)if(partner.equals(e.key)){LinkedHashSet<String> only=new LinkedHashSet<>();only.add(partner);activateLiveBookScope(panel,pane,source,eligible,only);return;}}
        if(initial.isEmpty()&&partner!=null)for(BookLibrary.Entry e:eligible)if(partner.equals(e.key))initial.add(partner);
        UiStyle ui=new UiStyle(this,panel.readerBg(),panel.readerFg());
        chooseCrossSearchBooks(eligible,initial,ui.bg,ui.fg,ui.line,ui.muted,ui.field,keys->{if(lookupPanel==panel&&paneCurrent(pane,source))activateLiveBookScope(panel,pane,source,eligible,keys);});
    }
    private void selectCurrentBookScope(LookupPanel panel,WebView pane,EpubImporter.Result source){
        if(lookupPanel!=panel||!paneCurrent(pane,source))return;
        List<BookLibrary.Entry> eligible;try{eligible=eligibleTextBooks(library.list());}catch(UncheckedIOException ex){record("Library search scope unavailable: "+ex);imageToast("无法读取书库");return;}
        for(BookLibrary.Entry e:eligible)if(source.key.equals(e.key)){activateLiveBookScope(panel,pane,source,eligible,Collections.singleton(e.key));return;}
        cancelLiveBookQuery();panel.useBooks("本书联动搜索",term->panel.bookMessage("当前书籍没有可检索正文"));
    }
    private void activateLiveBookScope(LookupPanel panel,WebView pane,EpubImporter.Result source,List<BookLibrary.Entry> eligible,Set<String> keys){
        cancelLiveBookQuery();liveBookKeys.clear();liveBookKeys.addAll(keys);
        List<BookLibrary.Entry> selected=resolveCrossScope(eligible,eligible,keys,2);LiveBookQuery gate=new LiveBookQuery();liveBookQuery=gate;
        panel.useBooks(crossSelectedBooksSummary(eligible,keys),term->queueLiveBookSearch(panel,pane,source,selected,gate,term));
    }
    private void queueLiveBookSearch(LookupPanel panel,WebView pane,EpubImporter.Result source,List<BookLibrary.Entry> selected,LiveBookQuery gate,String text){
        if(lookupPanel!=panel||liveBookQuery!=gate||!livePaneCurrent(pane,source))return;
        if(liveBookPending!=null)statsHandler.removeCallbacks(liveBookPending);liveBookPending=null;
        final long token=gate.next();final String term=LiveBookQuery.term(text);
        if(selected.isEmpty()){panel.bookMessage("请先选择检索书籍");return;}
        if(term.isEmpty()){panel.bookMessage("");return;}
        panel.bookMessage("正在检索："+term);
        liveBookPending=()->{liveBookPending=null;if(!gate.current(token))return;worker.execute(()->runLiveBookSearch(panel,pane,source,selected,gate,token,term));};
        statsHandler.postDelayed(liveBookPending,180);
    }
    private void runLiveBookSearch(LookupPanel panel,WebView pane,EpubImporter.Result source,List<BookLibrary.Entry> selected,LiveBookQuery gate,long token,String term){
        if(!gate.current(token))return;List<CrossRow> found=new ArrayList<>();int failed=0,checked=0;String error="";
        try{BookSearchService search=bookSearch();for(BookLibrary.Entry e:selected){LibraryTextIndex.check(()->!gate.current(token));checked++;
            try{List<LibraryTextIndex.Hit> hits;
                hits=search.queryAll(e,false,term,false,()->!gate.isOpen(),()->!gate.current(token));
                for(LibraryTextIndex.Hit h:hits)found.add(new CrossRow(e,h));
            }catch(InterruptedIOException ex){throw ex;}catch(Exception|OutOfMemoryError ex){failed++;record("Live book search: "+e.key+" "+ex.getClass().getSimpleName());}}
        }catch(InterruptedIOException ex){return;}catch(Exception|OutOfMemoryError ex){error="；索引读取失败";}
        final String summary=found.size()+" 条结果 / "+buildCrossGroups(found).size()+" 本"+(failed>0?"；失败 "+failed+" 本":"")+error;
        runOnUiThread(()->{if(lookupPanel!=panel||liveBookQuery!=gate||!gate.current(token)||!livePaneCurrent(pane,source)||!panel.isBookMode())return;
            UiStyle quoteUi=new UiStyle(this,panel.readerBg(),panel.readerFg());java.util.function.Consumer<List<CrossRow>> collect=rows->{if(lookupPanel==panel&&liveBookQuery==gate&&gate.current(token)&&livePaneCurrent(pane,source)){if(rows.size()==1)collectSearchHit(rows.get(0),quoteUi);else chooseSearchQuoteResults(rows,quoteUi);}};
            List<BookLookupResults.Hit> hits=new ArrayList<>();for(CrossRow row:found)hits.add(new BookLookupResults.Hit(row.book.key,row.book.title,row.hit,()->jumpLiveBookHit(panel,pane,source,gate,token,row),()->collect.accept(Collections.singletonList(row))));panel.bookHits(summary,hits,()->collect.accept(new ArrayList<>(found)),keys->{List<CrossRow> groupRows=new ArrayList<>();for(CrossRow row:found)if(keys.equals(row.book.key))groupRows.add(row);collect.accept(groupRows);},()->{if(lookupPanel==panel&&liveBookQuery==gate&&gate.current(token)&&livePaneCurrent(pane,source)&&panel.isBookMode())showFullQuoteRange(new FullQuoteSearch(selected,term,false),quoteUi,0);});});
    }
    private void jumpLiveBookHit(LookupPanel panel,WebView pane,EpubImporter.Result source,LiveBookQuery gate,long token,CrossRow row){
        if(lookupPanel!=panel||liveBookQuery!=gate||!gate.current(token)||!livePaneCurrent(pane,source))return;
        try{BookLibrary.Entry entry=library.get(row.book.key);if(fixedKeyCurrent(entry.key)){closeLookup();jumpFixedHit(entry,row.hit);return;}WebView target=referenceBook!=null&&entry.key.equals(referenceBook.key)?referenceWeb:imported!=null&&entry.key.equals(imported.key)?web:null;
            if(target!=null){final String payload=row.hit.json().toString();if(target==pane||pane==null){closeLookup();}target.evaluateJavascript("(function(){if(!window.portCrossJump)return false;window.portCrossJump("+payload+");return true;})()",v->{if(alive()&&reading&&!"true".equals(v))imageToast("目标书需使用连续阅读器定位");});return;}
            if(pane==null){PdfReaderView owner=fixedLookupOwner;if(!fixedPaneCurrent(owner)||!owner.saveState())return;CrossOrigin origin=new CrossOrigin(owner.bookKey(),null);closeLookup();openStored(entry,row.hit,origin,false,null);return;}
            // Opening an unopened target is explicit. Preserve the origin in the normal tab records.
            pane.evaluateJavascript("window.portFlowFlushPosition ? window.portFlowFlushPosition() : true",v->{if(lookupPanel!=panel||!gate.current(token)||!livePaneCurrent(pane,source))return;if(!"true".equals(v)){imageToast("来源书位置尚未就绪，请重试");return;}closeLookup();openStored(entry,row.hit);});
        }catch(Exception ex){imageToast("书籍已移除或无法读取");}
    }
    private void openLookup(String raw){openLookup(raw,web,imported);}
    private void openLookup(String raw,WebView pane,EpubImporter.Result book){openLookup(raw,pane,book,false);}
    private void openLookup(String raw,WebView pane,EpubImporter.Result book,boolean directBooks){
        if(!paneCurrent(pane,book)||splitClosing||sessionSwitchPending||importing||crossDialogOpen)return;
        if(raw!=null&&!LookupPolicy.allowed(raw,false)){imageToast("查询网址无效");return;}
        closeLookup();
        LookupPanel panel=new LookupPanel(this,raw,this::closeLookup, (width,height)->{
            if(readerView!=null&&(readerView.getPaddingRight()!=width||readerView.getPaddingBottom()!=height))readerView.setPadding(0,0,width,height);
        },dictionaries());
        lookupPanel=panel;lookupReader=pane;lookupBook=book;
        panel.setManageSources(()->manageLookupSources(pane,book));
        panel.setCurrentBookSource(()->selectCurrentBookScope(panel,pane,book));
        final boolean[] first={directBooks};panel.setBookSource(()->{boolean partner=first[0];first[0]=false;selectLiveBookScope(panel,pane,book,partner);},this::cancelLiveBookQuery);
        ((FrameLayout)readerView.getParent()).addView(panel,new FrameLayout.LayoutParams(-1,-1));
        pane.evaluateJavascript("JSON.stringify([window.portLookupSources||[],"+(directBooks?"(window.portLookupSeed ? window.portLookupSeed() : window.portLookupSelection)||''":"window.portLookupWord||''")+",window.portLookupTemplate||'',window.portReaderPalette||null])",value->{
            if(lookupPanel!=panel||!paneCurrent(pane,book))return;
            List<LookupPanel.Source> sources=new ArrayList<>();String word="",template="";
            try{
                Object decoded=new org.json.JSONTokener(value).nextValue();
                if(decoded instanceof String&&((String)decoded).length()<=100000){JSONArray payload=new JSONArray((String)decoded);JSONArray items=payload.getJSONArray(0);word=payload.optString(1, "");template=payload.optString(2, "");applyLookupPalette(panel,payload.optJSONObject(3));
                    for(int i=0;i<items.length()&&sources.size()<30;i++){JSONObject item=items.optJSONObject(i);if(item==null)continue;String title=item.optString("title", ""), url=item.optString("url", "");if(!title.isEmpty()&&LookupPolicy.allowed(url,false))sources.add(new LookupPanel.Source(title.length()>100?title.substring(0,100):title,url,item.optString("template", "")));}
                }
            }catch(Exception ignored){}
            if(directBooks)panel.beginBookLookup(sources,word,template);else panel.setSources(sources,word,template);
            scheduleLookupPoll(panel);
        });
    }
    private boolean managingLookupSources;
    private void manageLookupSources(){manageLookupSources(web,imported);}
    private void manageLookupSources(WebView pane,EpubImporter.Result book){
        if(managingLookupSources||!paneCurrent(pane,book)||splitClosing||sessionSwitchPending)return;
        managingLookupSources=true;
        pane.evaluateJavascript("JSON.stringify([window.portGetCustomLookupSources ? window.portGetCustomLookupSources() : null,window.portReaderPalette||null])", value->{
            if(!paneCurrent(pane,book)){managingLookupSources=false;return;}
            try{
                Object decoded=new org.json.JSONTokener(value).nextValue();
                if(!(decoded instanceof String))throw new IOException("source data unavailable");
                JSONArray payload=new JSONArray((String)decoded);JSONArray items=payload.getJSONArray(0);JSONObject palette=payload.optJSONObject(1);int bg=SHELF_BG,fg=SHELF_INK;if(palette!=null){try{bg=Color.parseColor(palette.optString("bg"));fg=Color.parseColor(palette.optString("fg"));}catch(Exception ignored){}}
                new LookupSourceEditor(this,items,(next,done)->{
                    if(!paneCurrent(pane,book)){done.accept(false);return;}
                    String quoted=JSONObject.quote(next.toString());
                    pane.evaluateJavascript("window.portSetCustomLookupSources && window.portSetCustomLookupSources(JSON.parse("+quoted+"))", result->{
                        boolean ok="true".equals(result)&&paneCurrent(pane,book);
                        // Do not keep a deleted or changed template active in the query panel.
                        if(ok&&lookupPanel!=null)closeLookup();
                        done.accept(ok);
                    });
                },()->{managingLookupSources=false;if(reading&&alive())updateReadingSystemBars(true);},dictionaries(),this::pickDictionary,bg,fg).show();
            }catch(Exception e){managingLookupSources=false;imageToast("无法读取查询源，请重新打开书籍后重试");}
        });
    }
    private void applyLookupPalette(LookupPanel panel,JSONObject palette){
        if(palette==null||lookupPanel!=panel)return;
        String bg=palette.optString("bg"),fg=palette.optString("fg");
        if(bg.matches("#[0-9a-fA-F]{6}")&&fg.matches("#[0-9a-fA-F]{6}"))panel.setReaderColors(android.graphics.Color.parseColor(bg),android.graphics.Color.parseColor(fg));
    }
    private void scheduleLookupPoll(LookupPanel panel){
        if(!paneCurrent(lookupReader,lookupBook)||lookupPanel!=panel)return;
        lookupPoll=()->{
            if(!paneCurrent(lookupReader,lookupBook)||lookupPanel!=panel)return;
            if(!hasWindowFocus()){scheduleLookupPoll(panel);return;}
            lookupReader.evaluateJavascript("JSON.stringify([window.portLookupSelection||'',window.portReaderPalette||null])",value->{
                if(lookupPanel!=panel||!paneCurrent(lookupReader,lookupBook))return;
                try{Object selected=new org.json.JSONTokener(value).nextValue();if(selected instanceof String){JSONArray payload=new JSONArray((String)selected);applyLookupPalette(panel,payload.optJSONObject(1));panel.observeSelection(payload.optString(0,""));}}catch(Exception ignored){}
                scheduleLookupPoll(panel);
            });
        };
        lookupReader.postDelayed(lookupPoll,250);
    }
    private void closeLookup(){
        cancelLiveBookQuery();
        WebView owner=lookupReader;if(owner!=null&&lookupPoll!=null)owner.removeCallbacks(lookupPoll);lookupPoll=null;lookupReader=null;lookupBook=null;fixedLookupOwner=null;
        LookupPanel panel=lookupPanel;lookupPanel=null;
        if(panel!=null){if(panel.getParent() instanceof ViewGroup)((ViewGroup)panel.getParent()).removeView(panel);panel.dispose();if(readerView!=null)readerView.setPadding(0,0,0,0);if(owner!=null&&reading)owner.requestFocus();}
    }
    private void copyReaderText(){
        copyPaneText(web,imported,false);
    }
    private void copyPaneText(WebView pane,EpubImporter.Result book,boolean reference){
        if(pane==null||book==null)return;
        pane.evaluateJavascript("(function(){const t=window.portClipboardText||'';window.portClipboardText='';return t;})()",value->{
            if(!alive()||!reading||(reference?(referenceWeb!=pane||referenceBook!=book):(web!=pane||imported!=book)))return;
            try{Object obj=new org.json.JSONTokener(value).nextValue();if(!(obj instanceof String))return;String text=(String)obj;if(text.isEmpty()||text.length()>100000)return;
                android.content.ClipboardManager clip=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(clip==null)throw new IOException("剪贴板不可用");clip.setPrimaryClip(android.content.ClipData.newPlainText("书衡",text));
            }catch(Exception e){imageToast("复制失败");}
        });
    }
    // Quotations are independent of highlighter state and retain a bibliographic snapshot.
    private boolean collectingQuote=false;
    private PdfSession openPdfTextDocument(BookLibrary.Entry entry)throws Exception{if(android.os.Build.VERSION.SDK_INT<35)throw new IOException("PDF 文字检索需要 Android 15 或更新版本");PdfSession s=entry.uri.isEmpty()?PdfSession.open(entry.epub):PdfSession.open(getContentResolver(),Uri.parse(entry.uri),getCacheDir());if(!entry.key.equals(s.bookKey())){s.close();throw new IOException("PDF 文件内容已变化");}return s;}
    private BookSearchService bookSearch()throws IOException{return new BookSearchService(new LibraryTextIndex(getCacheDir()),bookAccess::open,this::openPdfTextDocument);}
    private List<BookLibrary.Entry> eligibleTextBooks(List<BookLibrary.Entry> books){List<BookLibrary.Entry> result=searchableBooks(books);if(android.os.Build.VERSION.SDK_INT<35)result.removeIf(e->"PDF".equals(e.format));return result;}
    List<LibraryTextIndex.Hit> searchFixedBook(String key,String term,boolean exact,java.util.function.BooleanSupplier cancelled)throws Exception{return bookSearch().queryAll(library.get(key),false,term,exact,cancelled,cancelled);}
    void exportFixedNotes(PdfReaderView pane,String text){if(!fixedPaneCurrent(pane)||pendingHighlightExport!=null||exportReading)return;pendingHighlightExport=text;try{Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain").putExtra(Intent.EXTRA_TITLE,"PDF-notes.txt");startActivityForResult(i,HIGHLIGHTS_SAVE);}catch(Exception ex){pendingHighlightExport=null;pane.ui().notice("导出失败");}}
    void collectFixedResults(PdfReaderView pane,List<LibraryTextIndex.Hit> hits){if(!fixedPaneCurrent(pane)||importing)return;try{BookLibrary.Entry e=library.get(pane.bookKey());List<CrossRow> rows=new ArrayList<>();for(LibraryTextIndex.Hit hit:hits)rows.add(new CrossRow(e,hit));chooseSearchQuoteResults(rows,pane.ui());}catch(Exception ex){pane.ui().notice("无法读取书籍");}}
    void exportFixedSearch(PdfReaderView pane,String term,boolean exact){if(!fixedPaneCurrent(pane)||importing)return;try{showFullQuoteRange(new FullQuoteSearch(Collections.singletonList(library.get(pane.bookKey())),term,exact),pane.ui(),0);}catch(Exception ex){pane.ui().notice("无法读取书籍");}}
    void collectFixedHit(PdfReaderView pane,LibraryTextIndex.Hit hit){if(!fixedPaneCurrent(pane)||importing)return;try{collectSearchHit(new CrossRow(library.get(pane.bookKey()),hit),pane.ui());}catch(Exception e){pane.ui().notice("书籍已移除或无法读取");}}
    void showFixedBookInfo(PdfReaderView pane){if(!fixedPaneCurrent(pane))return;try{BookLibrary.Entry e=library.get(pane.bookKey());pane.ui().dialog().setTitle("书籍信息").setMessage(e.title+"\n"+e.author+"\n"+e.publisher+" "+e.date+"\n"+e.language+"  "+e.format).setPositiveButton("关闭",null).show();}catch(Exception e){pane.ui().notice("书籍信息读取失败");}}
    void requestFixedCrossSearch(PdfReaderView pane,String term){if(!fixedPaneCurrent(pane)||importing||crossDialogOpen||!pane.saveState())return;UiStyle ui=pane.ui();try{JSONObject palette=new JSONObject().put("bg",String.format(Locale.ROOT,"#%06x",ui.bg&0xffffff)).put("fg",String.format(Locale.ROOT,"#%06x",ui.fg&0xffffff)).put("line",String.format(Locale.ROOT,"#%06x",ui.line&0xffffff)).put("muted",String.format(Locale.ROOT,"#%06x",ui.muted&0xffffff)).put("field",String.format(Locale.ROOT,"#%06x",ui.field&0xffffff));showLibraryTextSearch(term,new CrossOrigin(pane.bookKey(),null),palette,null);}catch(Exception e){pane.ui().notice("无法打开跨书检索");}}
    private boolean fixedKeyCurrent(String key){return pdfView!=null&&key.equals(pdfView.bookKey())||referencePdf!=null&&key.equals(referencePdf.bookKey());}
    private boolean jumpFixedHit(BookLibrary.Entry entry,LibraryTextIndex.Hit hit){PdfReaderView target=pdfView!=null&&entry.key.equals(pdfView.bookKey())?pdfView:referencePdf!=null&&entry.key.equals(referencePdf.bookKey())?referencePdf:null;if(target==null)return false;if(referenceKey!=null)setSplitActive(target==referencePdf);target.jumpSearchHit(hit);return true;}
    private QuoteService quotes(){return new QuoteService(ResearchDatabase.get(this),library,bookAccess::open,this::readPdfQuoteText,this::openPdfTextDocument);}
    private QuoteStore quoteStore()throws IOException{return quotes().quoteStore();}
    private QuoteStore.Snapshot quoteSnapshot()throws IOException{return quotes().quoteSnapshot();}
    private PreparedSearchQuotes prepareSearchQuotes(List<CrossRow> rows,String range,java.util.function.BooleanSupplier cancelled)throws Exception{return quotes().prepareSearchQuotes(rows,range,cancelled);}
    private void collectSearchHit(CrossRow row,UiStyle ui){prepareSearchQuoteDialog(Collections.singletonList(row),null,ui);}
    private void chooseSearchQuoteResults(List<CrossRow> rows,UiStyle ui){
        if(rows.isEmpty()){imageToast("没有可收集的检索结果");return;}
        final List<CrossRow> captured=new ArrayList<>(rows);BitSet checked=new BitSet(captured.size());checked.set(0,captured.size());
        showSearchQuoteSelection(captured,checked,ui,0);
    }
    // A real full-page submenu: only the list occupies the remaining height.
    // The header, selection count and footer never scroll with the result rows.
    private void showSearchQuoteSelection(List<CrossRow> captured,BitSet checked,UiStyle ui,int firstVisible){
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        TextView summary=shelfText("",14,ui.muted);summary.setPadding(dp(4),dp(6),dp(4),dp(8));body.addView(summary,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout tools=new LinearLayout(this);Button all=quoteMenuButton("全选",ui,false),clear=quoteMenuButton("清空",ui,false);addQuoteFooterButton(tools,all);addQuoteFooterButton(tools,clear);body.addView(tools,new LinearLayout.LayoutParams(-1,-2));
        ListView list=new ListView(this);list.setDivider(new android.graphics.drawable.ColorDrawable(ui.line));list.setDividerHeight(dp(1));list.setSelector(UiStyle.ripple(this,Color.TRANSPARENT,ui.fg,0));body.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        BaseAdapter adapter=new BaseAdapter(){
            @Override public int getCount(){return captured.size();}
            @Override public Object getItem(int i){return captured.get(i);}
            @Override public long getItemId(int i){return i;}
            @Override public View getView(int i,View convertView,ViewGroup parent){
                CrossRow item=captured.get(i);
                LinearLayout row=new LinearLayout(MainActivity.this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(android.view.Gravity.CENTER_VERTICAL);row.setPadding(dp(4),dp(8),dp(4),dp(8));
                CheckBox box=new CheckBox(MainActivity.this);box.setChecked(checked.get(i));box.setClickable(false);box.setFocusable(false);box.setButtonTintList(android.content.res.ColorStateList.valueOf(ui.fg));row.addView(box,new LinearLayout.LayoutParams(dp(44),dp(44)));
                LinearLayout text=new LinearLayout(MainActivity.this);text.setOrientation(LinearLayout.VERTICAL);
                TextView title=shelfText("《"+item.book.title+"》",14,ui.fg);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);text.addView(title);
                TextView chapter=shelfText(item.hit.chapter,12,ui.muted);chapter.setMaxLines(1);chapter.setEllipsize(android.text.TextUtils.TruncateAt.END);text.addView(chapter);
                String before=item.hit.before,after=item.hit.after,match=item.hit.text;
                // Display a short preview only. The stored hit and extraction input are untouched.
                String prefix=before.length()>36?"…"+before.substring(before.offsetByCodePoints(before.length(),-Math.min(32,before.codePointCount(0,before.length())))):before;
                String suffix=after.length()>48?after.substring(0,after.offsetByCodePoints(0,Math.min(44,after.codePointCount(0,after.length()))))+"…":after;
                android.text.SpannableString snippet=new android.text.SpannableString(prefix+match+suffix);
                if(!match.isEmpty())snippet.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),prefix.length(),prefix.length()+match.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                TextView excerpt=shelfText("",14,ui.fg);excerpt.setText(snippet);excerpt.setMaxLines(3);excerpt.setEllipsize(android.text.TextUtils.TruncateAt.END);text.addView(excerpt);
                row.addView(text,new LinearLayout.LayoutParams(0,-2,1));return row;
            }
        };list.setAdapter(adapter);
        LinearLayout footer=new LinearLayout(this);Button cancel=quoteMenuButton("取消",ui,false),next=quoteMenuButton("下一步",ui,true);addQuoteFooterButton(footer,cancel);addQuoteFooterButton(footer,next);
        android.app.Dialog dialog=quotePage(ui,"选择检索结果",body,footer,null);
        Runnable update=()->{summary.setText("已选 "+checked.cardinality()+" / "+captured.size()+" 条结果");next.setEnabled(!checked.isEmpty());clear.setEnabled(!checked.isEmpty());all.setEnabled(checked.cardinality()!=captured.size());adapter.notifyDataSetChanged();};
        list.setOnItemClickListener((parent,view,position,id)->{checked.flip(position);update.run();});
        all.setOnClickListener(v->{checked.set(0,captured.size());update.run();});clear.setOnClickListener(v->{checked.clear();update.run();});
        cancel.setOnClickListener(v->dialog.dismiss());next.setOnClickListener(v->{if(checked.isEmpty())return;List<CrossRow> chosen=new ArrayList<>();for(int i=checked.nextSetBit(0);i>=0&&i<captured.size();i=checked.nextSetBit(i+1))chosen.add(captured.get(i));int first=list.getFirstVisiblePosition();dialog.dismiss();showSearchQuoteRange(chosen,ui,()->showSearchQuoteSelection(captured,checked,ui,first),0);});
        update.run();showQuoteSubmenu(dialog);list.setSelection(Math.max(0,Math.min(firstVisible,captured.size()-1)));
    }
    private void showSearchQuoteRange(List<CrossRow> chosen,UiStyle ui,Runnable back,int initial){
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        TextView summary=shelfText("已选 "+chosen.size()+" 条检索结果",14,ui.muted);summary.setPadding(dp(4),dp(6),dp(4),dp(8));body.addView(summary);
        RadioGroup group=new RadioGroup(this);group.setOrientation(LinearLayout.VERTICAL);
        boolean includesPdf=false;for(CrossRow row:chosen)if("PDF".equals(row.book.format))includesPdf=true;final int[] selected={includesPdf&&!PdfQuoteRanges.supports(initial)?0:initial};if(includesPdf)body.addView(shelfText("PDF 不提供可靠段落结构；句子及字符范围限于原页。",13,ui.muted));for(int i=0;i<SearchQuoteExtractor.LABELS.length;i++){if(includesPdf&&!PdfQuoteRanges.supports(i))continue;final int index=i;RadioButton button=new RadioButton(this);button.setId(View.generateViewId());button.setText(SearchQuoteExtractor.LABELS[i]);button.setTextSize(15);button.setTextColor(ui.fg);button.setButtonTintList(android.content.res.ColorStateList.valueOf(ui.fg));button.setMinHeight(dp(44));group.addView(button,new RadioGroup.LayoutParams(-1,-2));if(i==selected[0])group.check(button.getId());button.setOnClickListener(v->selected[0]=index);}
        body.addView(group);
        LinearLayout footer=new LinearLayout(this);Button cancel=quoteMenuButton("返回",ui,false),next=quoteMenuButton("核验并提取",ui,true);addQuoteFooterButton(footer,cancel);addQuoteFooterButton(footer,next);
        android.app.Dialog dialog=quotePage(ui,"批量提取范围",quoteScroll(body),footer,back);
        cancel.setOnClickListener(v->{dialog.dismiss();back.run();});next.setOnClickListener(v->{int index=selected[0];dialog.dismiss();prepareSearchQuoteDialog(chosen,SearchQuoteExtractor.LABELS[index],ui,()->showSearchQuoteRange(chosen,ui,back,index));});showQuoteSubmenu(dialog);
    }
    private void prepareSearchQuoteDialog(List<CrossRow> rows,String range,UiStyle ui){prepareSearchQuoteDialog(rows,range,ui,null);}
    private void prepareSearchQuoteDialog(List<CrossRow> rows,String range,UiStyle ui,Runnable back){
        final java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean();
        AlertDialog progress=ui.dialog().setTitle("核验引文出处").setMessage("正在读取原书章节并提取选定的检索结果…").setNegativeButton("取消",(a,b)->{cancelled.set(true);if(back!=null)back.run();}).create();
        progress.setOnCancelListener(d->{cancelled.set(true);if(back!=null)back.run();});progress.show();ui.styleDialog(progress);
        worker.execute(()->{try{PreparedSearchQuotes prepared=prepareSearchQuotes(rows,range,cancelled::get);List<String> names=quoteStore().snapshot().groups;
            runOnUiThread(()->{if(!alive()||cancelled.get()||!progress.isShowing())return;progress.dismiss();
                if(range==null&&!prepared.ranges.isEmpty()){QuoteStore.Quote first=prepared.ranges.get(SearchQuoteExtractor.LABELS[0]);renderQuoteEditor(first,true,ui,()->{},names,prepared.ranges);return;}
                if(prepared.quotes.isEmpty()){AlertDialog empty=ui.dialog().setTitle("未能提取引文").setMessage("没有可保存的引文。\n"+String.join("\n",prepared.errors)).setPositiveButton("关闭",(a,b)->{if(back!=null)back.run();}).show();empty.setOnCancelListener(d->{if(back!=null)back.run();});return;}
                String summary="已选 "+rows.size()+" 条命中；可保存 "+prepared.quotes.size()+" 条引文；合并本批重复范围 "+prepared.duplicates+" 条；无法提取 "+prepared.failed+" 条。\n范围："+range+(prepared.errors.isEmpty()?"":"\n"+String.join("\n",prepared.errors));
                showExtractedQuoteMenu(prepared,summary,names,ui,back);
            });
        }catch(Exception|OutOfMemoryError ex){runOnUiThread(()->{if(!alive()||cancelled.get()||!progress.isShowing())return;progress.dismiss();imageToast("引文提取失败："+String.valueOf(ex.getMessage()));if(back!=null)back.run();});}});
    }
    private void addQuoteFooterButton(LinearLayout footer,Button button){quotePages.addQuoteFooterButton(footer,button);}
    private ScrollView quoteScroll(LinearLayout body){return quotePages.quoteScroll(body);}
    private android.app.Dialog quotePage(UiStyle ui,String title,View body,LinearLayout footer,Runnable back){return quotePages.quotePage(ui,title,body,footer,back);}
    private void showQuoteSubmenu(android.app.Dialog dialog){quotePages.showQuoteSubmenu(dialog);}
    private Button quoteMenuButton(String label,UiStyle ui,boolean primary){return quotePages.quoteMenuButton(label,ui,primary);}
    private void showExtractedQuoteMenu(PreparedSearchQuotes prepared,String summary,List<String> names,UiStyle ui,Runnable back){
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        TextView info=shelfText(summary,13,ui.muted);info.setPadding(dp(4),dp(6),dp(4),dp(8));body.addView(info);
        TextView example=shelfText(prepared.quotes.get(0).text,15,ui.fg);example.setMaxLines(8);example.setEllipsize(android.text.TextUtils.TruncateAt.END);example.setPadding(dp(8),dp(10),dp(8),dp(10));example.setBackground(shelfShape(ui.field,UiStyle.CONTROL_RADIUS,ui.line));body.addView(example);
        LinearLayout footer=new LinearLayout(this);Button save=quoteMenuButton("加入引文集",ui,true),export=quoteMenuButton("导出引文",ui,false);addQuoteFooterButton(footer,export);addQuoteFooterButton(footer,save);
        android.app.Dialog dialog=quotePage(ui,"批量提取结果",quoteScroll(body),footer,back);
        save.setOnClickListener(v->{dialog.dismiss();chooseQuoteCollections(ui,names,Collections.emptyList(),true,groups->confirmSearchQuoteBatch(prepared,groups,ui));});
        export.setOnClickListener(v->{dialog.dismiss();showQuoteExportMenu(prepared.quotes,ui,()->showExtractedQuoteMenu(prepared,summary,names,ui,back));});showQuoteSubmenu(dialog);
    }
    private void showQuoteExportMenu(List<QuoteStore.Quote> quotes,UiStyle ui,Runnable back){quoteExport.showQuoteExportMenu(quotes,ui,back);}
    private void showFullQuoteRange(FullQuoteSearch request,UiStyle ui,int initial){quoteExport.showFullQuoteRange(request,ui,initial);}
    private QuoteTemplateLibrary templateLibrary()throws IOException{return quoteExport.templateLibrary();}
    private void confirmSearchQuoteBatch(PreparedSearchQuotes prepared,List<String> groups,UiStyle ui){
        AlertDialog d=ui.dialog().setTitle("保存 "+prepared.quotes.size()+" 条引文？").setMessage("引文集："+(groups.isEmpty()?QuoteStore.DEFAULT_COLLECTION:String.join("、",groups))+"\n不会修改原书、高亮或阅读位置。").setNegativeButton("取消",null).setPositiveButton("保存",null).create();d.show();ui.styleDialog(d);
        Button save=d.getButton(AlertDialog.BUTTON_POSITIVE);save.setOnClickListener(v->{save.setEnabled(false);d.setCancelable(false);d.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            quoteTask(()->{List<QuoteStore.Quote> batch=new ArrayList<>();for(QuoteStore.Quote q:prepared.quotes)batch.add(q.edited(groups,""));return quoteStore().addBatch(batch);},n->{d.dismiss();},()->{d.dismiss();});});
    }
    private void collectQuote(WebView pane,EpubImporter.Result book){
        if(collectingQuote||!paneCurrent(pane,book)||importing||splitClosing||sessionSwitchPending||exportReading)return;
        collectingQuote=true;
        pane.evaluateJavascript("(function(){const q=window.portQuoteDraft;window.portQuoteDraft=null;return JSON.stringify(q||null);})()",value->{
            collectingQuote=false;if(!paneCurrent(pane,book)||importing||splitClosing||sessionSwitchPending)return;
            try{
                Object decoded=new org.json.JSONTokener(value).nextValue();if(!(decoded instanceof String))return;
                JSONObject data=new JSONObject((String)decoded);BookLibrary.Entry e=library.get(book.key);
                QuoteStore.Quote q=new QuoteStore.Quote(UUID.randomUUID().toString(),book.key,e.title,e.author,e.publisher,e.date,e.language,e.format,
                    data.getString("chapter"),data.getString("chapterTitle"),data.getInt("start"),data.getString("text"),data.getString("before"),data.getString("after"),QuoteStore.DEFAULT_COLLECTION,"",System.currentTimeMillis());
                UiStyle ui=new UiStyle(this,sessionBg,sessionFg);JSONObject palette=data.optJSONObject("palette");
                if(palette!=null)try{ui=new UiStyle(this,Color.parseColor(palette.getString("bg")),Color.parseColor(palette.getString("fg")));}catch(Exception ignored){}
                LinkedHashMap<String,QuoteStore.Quote> ranges=new LinkedHashMap<>();ranges.put("当前选区",q);
                JSONArray candidates=data.optJSONArray("ranges");
                if(candidates!=null)for(int i=0;i<Math.min(8,candidates.length());i++){
                    JSONObject r=candidates.getJSONObject(i);String label=r.getString("label"),text=r.getString("text");int start=r.getInt("start");
                    if(label.isEmpty()||label.length()>40||ranges.containsKey(label)||start<0||start>q.start)continue;
                    int relative=q.start-start;if(relative>text.length()||!text.startsWith(q.text,relative))continue;
                    try{ranges.put(label,new QuoteStore.Quote(q.id,q.book,q.title,q.author,q.publisher,q.date,q.language,q.format,q.chapter,q.chapterTitle,start,text,r.getString("before"),r.getString("after"),q.collections,q.note,q.created));}
                    catch(IllegalArgumentException ignored){} // Never substitute or silently truncate an oversized excerpt.
                }
                editQuoteDialog(q,true,ui,()->{},ranges);
            }catch(Exception ex){imageToast("无法收集引文："+ex.getMessage());}
        });
    }
    // All quotation directory I/O is serialized with the existing library worker.
    private <T> void quoteTask(java.util.concurrent.Callable<T> task,java.util.function.Consumer<T> done,Runnable failed){
        worker.execute(()->{try{T result=task.call();runOnUiThread(()->{if(alive())done.accept(result);});}
            catch(Exception e){runOnUiThread(()->{if(!alive())return;failed.run();imageToast("引文操作失败："+String.valueOf(e.getMessage()));});}});
    }
    private void quoteNameDialog(UiStyle ui,String title,String initial,Collection<String> existing,java.util.function.Consumer<String> done){quotePages.quoteNameDialog(ui,title,initial,existing,done);}
    private void chooseQuoteCollections(UiStyle ui,Collection<String> available,Collection<String> initial,boolean allowCreate,java.util.function.Consumer<List<String>> done){
        TreeSet<String> names=new TreeSet<>(available);names.addAll(initial);names.remove(QuoteStore.DEFAULT_COLLECTION);String[] labels=names.toArray(new String[0]);
        LinkedHashSet<String> draft=new LinkedHashSet<>(initial);draft.remove(QuoteStore.DEFAULT_COLLECTION);boolean[] checks=new boolean[labels.length];for(int i=0;i<labels.length;i++)checks[i]=draft.contains(labels[i]);
        AlertDialog.Builder b=ui.dialog().setTitle("选择引文集").setMultiChoiceItems(labels,checks,(d,i,checked)->{if(checked)draft.add(labels[i]);else draft.remove(labels[i]);}).setNegativeButton("取消",null).setPositiveButton("完成",null);
        if(allowCreate)b.setNeutralButton("新建",null);
        AlertDialog d=b.create();d.show();ui.styleDialog(d);
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{if(draft.size()>QuoteStore.MAX_PER_QUOTE){imageToast("每条引文最多归入32个引文集");return;}d.dismiss();done.accept(new ArrayList<>(draft));});
        if(allowCreate)d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{quoteNameDialog(ui,"新建引文集","",names,name->{names.add(name);draft.add(name);d.dismiss();chooseQuoteCollections(ui,names,draft,true,done);});});
    }
    private void editQuoteDialog(QuoteStore.Quote q,boolean fresh,UiStyle ui,Runnable after){
        editQuoteDialog(q,fresh,ui,after,Collections.emptyMap());
    }
    private void editQuoteDialog(QuoteStore.Quote q,boolean fresh,UiStyle ui,Runnable after,Map<String,QuoteStore.Quote> ranges){
        quoteTask(()->quoteStore().snapshot(),snapshot->renderQuoteEditor(q,fresh,ui,after,snapshot.groups,ranges),()->{});
    }
    private void renderQuoteEditor(QuoteStore.Quote q,boolean fresh,UiStyle ui,Runnable after,List<String> names,Map<String,QuoteStore.Quote> ranges){
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(dp(16),dp(6),dp(16),dp(10));
        TextView source=shelfText("《"+q.title+"》\n"+q.chapterTitle,13,ui.muted);form.addView(source);
        final QuoteStore.Quote[] draft={q};
        Button rangeButton=shelfButton(ranges.isEmpty()?"当前选区":ranges.keySet().iterator().next(),false);
        if(fresh){
            form.addView(shelfText("引文范围",13,ui.fg));UiStyle.button(rangeButton,ui.field,ui.fg,ui.line);
            form.addView(rangeButton,new LinearLayout.LayoutParams(-1,-2));rangeButton.setEnabled(ranges.size()>1);
        }
        TextView excerpt=shelfText(q.text,15,ui.fg);excerpt.setMaxLines(8);excerpt.setEllipsize(android.text.TextUtils.TruncateAt.END);excerpt.setPadding(0,dp(8),0,dp(8));form.addView(excerpt);
        if(fresh){
            Button preview=shelfButton("查看完整引文",false);UiStyle.button(preview,ui.field,ui.fg,ui.line);form.addView(preview,new LinearLayout.LayoutParams(-1,-2));
            preview.setOnClickListener(v->ui.dialog().setTitle("引文预览").setMessage(draft[0].text).setPositiveButton("关闭",null).show());
            rangeButton.setOnClickListener(v->{String[] labels=ranges.keySet().toArray(new String[0]);int checked=Arrays.asList(labels).indexOf(rangeButton.getText().toString());
                ui.dialog().setTitle("选择引文范围").setSingleChoiceItems(labels,checked,(d,i)->{draft[0]=ranges.get(labels[i]);rangeButton.setText(labels[i]);excerpt.setText(draft[0].text);d.dismiss();}).setNegativeButton("取消",null).show();});
        }
        form.addView(shelfText("引文集（可多选）",13,ui.fg));
        List<String> selected=new ArrayList<>(q.collections);TreeSet<String> available=new TreeSet<>(names);
        Button collection=shelfButton(q.groupLabel(),false);collection.setMaxLines(2);collection.setEllipsize(android.text.TextUtils.TruncateAt.END);UiStyle.button(collection,ui.field,ui.fg,ui.line);form.addView(collection,new LinearLayout.LayoutParams(-1,-2));
        collection.setOnClickListener(v->chooseQuoteCollections(ui,available,selected,true,groups->{selected.clear();selected.addAll(groups);available.addAll(groups);collection.setText(groups.isEmpty()?QuoteStore.DEFAULT_COLLECTION:String.join("、",groups));}));
        TextView noteLabel=shelfText("备注（选填）",13,ui.fg);noteLabel.setPadding(0,dp(8),0,0);form.addView(noteLabel);
        EditText note=new EditText(this);note.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);note.setMinLines(2);note.setMaxLines(6);note.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(QuoteStore.MAX_NOTE)});note.setText(q.note);ui.input(note);form.addView(note);
        ScrollView scroll=new ScrollView(this);scroll.addView(form);form.setFocusableInTouchMode(true);form.requestFocus();
        AlertDialog dialog=ui.dialog().setTitle(fresh?"收集引文":"编辑引文").setView(scroll).setNegativeButton("取消",null).setPositiveButton("保存",null).create();
        dialog.show();ui.styleDialog(dialog);if(dialog.getWindow()!=null)dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        Button save=dialog.getButton(AlertDialog.BUTTON_POSITIVE);save.setOnClickListener(v->{
            List<String> groups=new ArrayList<>(selected);String memo=note.getText().toString();save.setEnabled(false);dialog.setCancelable(false);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);collection.setEnabled(false);note.setEnabled(false);rangeButton.setEnabled(false);
            quoteTask(()->{QuoteStore store=quoteStore();if(fresh)store.add(draft[0].edited(groups,memo));else store.edit(q.id,groups,memo);return null;},ignored->{dialog.dismiss();after.run();},()->{save.setEnabled(true);dialog.setCancelable(true);dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);collection.setEnabled(true);note.setEnabled(true);rangeButton.setEnabled(ranges.size()>1);});
        });
    }
    // The three home destinations are peers. Keep the outgoing view visible until
    // its replacement is ready; removing a panel must not select the book tab.
    private enum ShelfTab { BOOKS, QUOTES, CORPUS }
    private void selectShelfTab(ShelfTab tab){
        boolean books=tab==ShelfTab.BOOKS,quotes=tab==ShelfTab.QUOTES,corpus=tab==ShelfTab.CORPUS;
        shelfBooksTab.setSelected(books);shelfQuotesTab.setSelected(quotes);shelfCorpusTab.setSelected(corpus);
        styleHomeButton(shelfBooksTab,books);styleHomeButton(shelfQuotesTab,quotes);styleHomeButton(shelfCorpusTab,corpus);
        shelfBookContent.setVisibility(books?View.VISIBLE:View.GONE);
        libraryImport.setVisibility(books?View.VISIBLE:View.INVISIBLE);libraryMore.setVisibility(books?View.VISIBLE:View.INVISIBLE);
    }
    private void rememberCorpusScroll(){
        if(corpusHomeList!=null){View child=corpusHomeList.getChildAt(0);corpusScroll.put(activeCorpusId==null?"":activeCorpusId,new int[]{corpusHomeList.getFirstVisiblePosition(),child==null?0:child.getTop()});}
    }
    private void detachResearchHome(){
        if(shelfCorpusContent!=null){rememberCorpusScroll();libraryView.removeView(shelfCorpusContent);shelfCorpusContent=null;activeCorpusId=null;corpusHomeList=null;}
        if(shelfQuoteContent!=null){
            if(saveQuoteHomeState!=null)saveQuoteHomeState.run();
            ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(shelfQuoteContent.getWindowToken(),0);
            libraryView.removeView(shelfQuoteContent);shelfQuoteContent=null;quoteHomeBack=null;saveQuoteHomeState=null;
        }
    }
    private void showBooksHome(){detachResearchHome();selectShelfTab(ShelfTab.BOOKS);libraryView.requestFocus();}
    private boolean quoteHomeCurrent(LinearLayout panel){return !reading&&shelfQuoteContent==panel&&libraryView.getVisibility()==View.VISIBLE;}
    private void showQuotes(){
        if(importing||reading||!alive()||shelfQuoteContent!=null)return;
        ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(librarySearch.getWindowToken(),0);
        busy(true);quoteTask(()->quoteSnapshot(),snapshot->{busy(false);if(!reading)renderQuotes(snapshot);},()->busy(false));
    }
    private void showCorpusHome(){if(importing||reading||!alive())return;if(shelfCorpusContent!=null&&activeCorpusId==null)return;loadCorpusPage(null);}
    private void loadCorpusPage(String id){corpusAction(()->id);}
    private void corpusAction(java.util.concurrent.Callable<String> operation){
        if(importing||reading||!alive())return;busy(true);
        worker.execute(()->{try{String id=operation.call();CorpusCatalog catalog=ResearchDatabase.get(this).readCorpora();List<BookLibrary.Entry> books=library.listChecked();runOnUiThread(()->{if(!alive())return;busy(false);if(!reading)renderCorpusPage(catalog,books,id);});}catch(Exception e){runOnUiThread(()->{if(!alive())return;busy(false);imageToast("语料库操作失败："+e.getMessage());});}});
    }
    private void corpusName(String id,String current){
        if(importing)return;UiStyle ui=shelfUi();EditText input=new EditText(this);input.setSingleLine(true);input.setText(current);input.setHint("语料库名称");ui.input(input);
        AlertDialog dialog=ui.dialog().setTitle(id==null?"新建语料库":"重命名").setView(input).setNegativeButton("取消",null).setPositiveButton("保存",null).create();dialog.show();ui.styleDialog(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String name;try{name=CorpusCatalog.name(input.getText().toString());}catch(IOException e){ui.inputError(input,e.getMessage());return;}dialog.dismiss();corpusAction(()->{ResearchDatabase db=ResearchDatabase.get(this);if(id==null)return db.createCorpus(name);db.renameCorpus(id,name);return id;});});
    }
    private void renderCorpusPage(CorpusCatalog catalog,List<BookLibrary.Entry> books,String requested){
        CorpusCatalog.Corpus found=null;for(CorpusCatalog.Corpus c:catalog.corpora)if(c.id.equals(requested)){found=c;break;}final CorpusCatalog.Corpus current=found;
        detachResearchHome();UiStyle ui=shelfUi();LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setBackgroundColor(ui.bg);panel.setFocusableInTouchMode(true);
        shelfCorpusContent=panel;activeCorpusId=current==null?null:current.id;libraryView.addView(panel,new LinearLayout.LayoutParams(-1,0,1));selectShelfTab(ShelfTab.CORPUS);
        LinearLayout bar=new LinearLayout(this);bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        // Equal side slots keep the title on the screen centre, regardless of button count.
        int side=dp(current==null?64:120);
        LinearLayout left=new LinearLayout(this);left.setGravity(android.view.Gravity.LEFT|android.view.Gravity.CENTER_VERTICAL);bar.addView(left,new LinearLayout.LayoutParams(side,dp(44)));
        if(current!=null){Button back=shelfButton("返回",false);back.setOnClickListener(v->loadCorpusPage(null));left.addView(back,new LinearLayout.LayoutParams(dp(56),dp(44)));}
        TextView title=shelfText(current==null?"个人语料库":current.name,17,ui.fg);title.setGravity(android.view.Gravity.CENTER);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);bar.addView(title,new LinearLayout.LayoutParams(0,dp(44),1));
        LinearLayout right=new LinearLayout(this);right.setGravity(android.view.Gravity.RIGHT|android.view.Gravity.CENTER_VERTICAL);bar.addView(right,new LinearLayout.LayoutParams(side,dp(44)));
        Button add=shelfButton(current==null?"新建":"添加语料",false);right.addView(add,new LinearLayout.LayoutParams(dp(64),dp(44)));panel.addView(bar);
        Map<String,BookLibrary.Entry> available=new HashMap<>();for(BookLibrary.Entry b:books)available.put(b.key,b);List<String> labels=new ArrayList<>();List<CorpusCatalog.Unit> units=new ArrayList<>();Set<String> memberKeys=new HashSet<>();
        if(current==null){Map<String,Integer> counts=new HashMap<>();for(CorpusCatalog.Unit u:catalog.units)counts.put(u.corpus,counts.getOrDefault(u.corpus,0)+1);for(CorpusCatalog.Corpus c:catalog.corpora)labels.add(c.name+"\n"+counts.getOrDefault(c.id,0)+" 项语料");add.setOnClickListener(v->corpusName(null,""));}
        else{Button manage=shelfButton("管理",false);right.addView(manage,new LinearLayout.LayoutParams(dp(56),dp(44)));manage.setOnClickListener(v->{if(importing)return;ui.dialog().setTitle(current.name).setItems(new String[]{"重命名","删除语料库"},(d,i)->{if(i==0)corpusName(current.id,current.name);else ui.dialog().setTitle("删除语料库？").setMessage("仅删除此语料库及成员关系，不删除原书、引文或其他语料库。").setNegativeButton("取消",null).setPositiveButton("删除",(a,b)->corpusAction(()->{ResearchDatabase.get(this).deleteCorpus(current.id);return null;})).show();}).setNegativeButton("取消",null).show();});
            for(CorpusCatalog.Unit u:catalog.units)if(u.corpus.equals(current.id)){units.add(u);if("book".equals(u.kind))memberKeys.add(u.book);BookLibrary.Entry b=available.get(u.book);String label="book".equals(u.kind)&&b!=null?b.title:u.title;String detail=corpusKind(u);if(!"text".equals(u.kind)){detail+="  "+(b==null?"原书已移出书库":b.format);if(!"book".equals(u.kind))try{int n=CorpusRange.decode(u.selector).excluded.size();if(n>0)detail+="  排除 "+n+" 处";}catch(IOException ignored){}}labels.add(label+"\n"+detail);}
            add.setOnClickListener(v->{if(!importing)corpusAdd(current.id,books,memberKeys);});
        }
        if(labels.isEmpty()){TextView empty=shelfText(current==null?"尚未创建语料库":"尚未添加语料",14,ui.muted);empty.setPadding(0,dp(12),0,0);panel.addView(empty);}
        ListView list=new ListView(this);list.setDivider(new android.graphics.drawable.ColorDrawable(ui.line));list.setDividerHeight(dp(1));list.setSelector(UiStyle.ripple(this,Color.TRANSPARENT,ui.fg,0));panel.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        list.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,labels){@Override public View getView(int pos,View convert,ViewGroup parent){TextView row=convert instanceof TextView?(TextView)convert:shelfText("",15,ui.fg);row.setText(getItem(pos));row.setTextColor(ui.fg);row.setPadding(dp(10),dp(12),dp(10),dp(12));row.setMinHeight(dp(64));return row;}});
        list.setOnItemClickListener((p,v,pos,id)->{if(importing)return;if(current==null){loadCorpusPage(catalog.corpora.get(pos).id);return;}CorpusCatalog.Unit u=units.get(pos);corpusUnitMenu(u,available.get(u.book));});corpusHomeList=list;int[] saved=corpusScroll.get(activeCorpusId==null?"":activeCorpusId);if(saved!=null&&!labels.isEmpty())list.setSelectionFromTop(Math.max(0,Math.min(saved[0],labels.size()-1)),saved[1]);panel.requestFocus();
    }
    private interface CorpusJob<T>{T run()throws Exception;}
    private <T> void corpusRead(String message,CorpusJob<T> task,java.util.function.Consumer<T> done){
        if(importing||reading||!alive())return;busy(true);UiStyle.TaskProgress progress=progress(message);worker.execute(()->{try{T value=task.run();runOnUiThread(()->{if(!alive())return;progress.dismiss();busy(false);if(!reading)done.accept(value);});}catch(Exception|OutOfMemoryError e){runOnUiThread(()->{if(!alive())return;progress.dismiss();busy(false);imageToast("语料读取失败："+e.getMessage());});}});
    }
    private String corpusKind(CorpusCatalog.Unit u){switch(u.kind){case "chapter":return "章节范围";case "range":return "正文范围";case "page":return "页面范围";case "text":return "独立文本";default:return "整书";}}
    private void corpusAdd(String id,List<BookLibrary.Entry> books,Set<String> wholeKeys){
        UiStyle ui=shelfUi();ui.dialog().setTitle("添加语料").setItems(new String[]{"整书","章节范围","正文范围","PDF 页面范围","独立文本"},(d,i)->{
            if(i==4){corpusIndependent(id);return;}
            List<BookLibrary.Entry> eligible=eligibleTextBooks(books);if(i==0){eligible.removeIf(b->wholeKeys.contains(b.key));if(eligible.isEmpty()){ui.notice("没有可添加的书籍");return;}chooseBookReferences("添加整书",eligible,Collections.emptySet(),ui.bg,ui.fg,ui.line,ui.muted,ui.field,keys->{if(keys.isEmpty())return;List<BookLibrary.Entry> chosen=new ArrayList<>();for(BookLibrary.Entry b:eligible)if(keys.contains(b.key))chosen.add(b);corpusAction(()->{ResearchDatabase.get(this).addCorpusBooks(id,chosen);return id;});});return;}
            if(i==3)eligible.removeIf(b->!"PDF".equals(b.format));else if(i==1)eligible.removeIf(b->"PDF".equals(b.format));
            if(eligible.isEmpty()){ui.notice("没有可用的文字来源");return;}String kind=i==1?"chapter":i==2?"range":"page";
            String[] labels=new String[eligible.size()];for(int n=0;n<labels.length;n++){BookLibrary.Entry b=eligible.get(n);labels[n]=b.title+"  "+b.format;}
            ui.dialog().setTitle("选择来源书籍").setItems(labels,(a,n)->{BookLibrary.Entry source=eligible.get(n);corpusSections(source,sections->{try{CorpusRange full=CorpusSource.full(sections);corpusSpanDialog(source,sections,full.base,kind.equals("range"),"选取语料范围",span->{try{CorpusRange range=new CorpusRange(span,Collections.emptyList());corpusRangeName(id,source,kind,sections,range);}catch(IOException e){ui.notice(e.getMessage());}});}catch(IOException e){ui.notice(e.getMessage());}});}).setNegativeButton("取消",null).show();
        }).setNegativeButton("取消",null).show();
    }
    private void corpusSections(BookLibrary.Entry source,java.util.function.Consumer<List<CorpusSource.Section>> done){corpusRead("正在读取正文结构…",()->bookSearch().corpus(source,()->!alive(),f->CorpusSource.sections(f,()->!alive())),done);}
    private String corpusPointLabel(List<CorpusSource.Section> sections,CorpusRange.Point p){CorpusSource.Section s=sections.get(p.section);return (p.section+1)+". "+s.title+(p.offset==0?"  开头":p.offset==s.length?"  末尾":"  字符 "+p.offset);}
    private void corpusSpanDialog(BookLibrary.Entry source,List<CorpusSource.Section> sections,CorpusRange.Span initial,boolean precise,String heading,java.util.function.Consumer<CorpusRange.Span> done){
        UiStyle ui=shelfUi();LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(16),dp(8),dp(16),dp(8));CorpusRange.Point[] points={initial.start,initial.end};
        for(int i=0;i<2;i++){final int k=i;boolean end=i==1;TextView row=shelfText("",15,ui.fg);row.setPadding(dp(10),dp(14),dp(10),dp(14));row.setBackground(UiStyle.ripple(this,ui.field,ui.fg,0));java.util.function.Consumer<CorpusRange.Point> update=p->{points[k]=p;row.setText((end?"终点：":"起点：")+corpusPointLabel(sections,p));};update.accept(points[k]);row.setOnClickListener(v->corpusPickPoint(source,sections,end,precise,update));body.addView(row);}
        AlertDialog dialog=ui.dialog().setTitle(heading).setView(body).setNegativeButton("取消",null).setPositiveButton("确定",null).create();dialog.show();ui.styleDialog(dialog);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{CorpusRange.Span span=new CorpusRange.Span(points[0],points[1]);dialog.dismiss();done.accept(span);}catch(IOException e){ui.notice(e.getMessage());}});
    }
    private void corpusPickPoint(BookLibrary.Entry source,List<CorpusSource.Section> sections,boolean end,boolean precise,java.util.function.Consumer<CorpusRange.Point> done){
        UiStyle ui=shelfUi();String[] labels=new String[sections.size()];for(int i=0;i<labels.length;i++)labels[i]=(i+1)+". "+sections.get(i).title;
        ui.dialog().setTitle(end?"选择终止节（含）":"选择起始节").setItems(labels,(d,n)->{try{if(!precise){done.accept(new CorpusRange.Point(n,end?sections.get(n).length:0));return;}corpusRead("正在读取正文…",()->bookSearch().corpus(source,()->!alive(),f->CorpusSource.section(f,n,()->!alive())),text->corpusExactPoint(n,text,end,done));}catch(IOException e){ui.notice(e.getMessage());}}).setNegativeButton("取消",null).show();
    }
    private void corpusExactPoint(int section,String text,boolean end,java.util.function.Consumer<CorpusRange.Point> done){
        UiStyle ui=shelfUi();LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(14),dp(8),dp(14),dp(8));TextView hint=shelfText("长按正文选字后设置边界，也可输入字符位置（0–"+text.length()+"）。",13,ui.muted);body.addView(hint);
        EditText offset=new EditText(this);offset.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);offset.setSingleLine(true);offset.setText(String.valueOf(end?text.length():0));ui.input(offset);body.addView(offset);
        LinearLayout navigation=new LinearLayout(this);Button previous=shelfButton("上一段",false),near=shelfButton("查看附近",false),next=shelfButton("下一段",false);for(Button button:new Button[]{previous,near,next})navigation.addView(button,new LinearLayout.LayoutParams(0,dp(44),1));body.addView(navigation);
        TextView preview=shelfText("",15,ui.fg);preview.setTextIsSelectable(true);preview.setGravity(android.view.Gravity.TOP);preview.setPadding(dp(8),dp(8),dp(8),dp(8));android.widget.ScrollView content=new android.widget.ScrollView(this);content.addView(preview);body.addView(content,new LinearLayout.LayoutParams(-1,dp(200)));TextView window=shelfText("",12,ui.muted);body.addView(window);
        int[] base={0},finish={0};java.util.function.IntConsumer showWindow=start->{int a=Math.max(0,Math.min(start,text.length())),b=Math.min(text.length(),a+6000);if(!TextAnchor.boundary(text,a))a--;if(!TextAnchor.boundary(text,b))b++;base[0]=a;finish[0]=b;preview.setText(text.substring(a,b));content.scrollTo(0,0);window.setText("显示字符 "+a+"–"+b);previous.setEnabled(a>0);next.setEnabled(b<text.length());};Runnable refresh=()->{try{int pos=Integer.parseInt(offset.getText().toString());if(!TextAnchor.boundary(text,pos))throw new IOException("字符位置无效");showWindow.accept(Math.max(0,pos-3000));}catch(Exception e){ui.inputError(offset,"字符位置无效");}};near.setOnClickListener(v->refresh.run());previous.setOnClickListener(v->showWindow.accept(Math.max(0,base[0]-5500)));next.setOnClickListener(v->showWindow.accept(Math.max(base[0]+1,finish[0]-500)));refresh.run();
        EditText query=new EditText(this);query.setSingleLine(true);query.setHint("在本节查找文字");ui.input(query);LinearLayout findRow=new LinearLayout(this);findRow.addView(query,new LinearLayout.LayoutParams(0,-2,1));Button find=shelfButton("查找",false);findRow.addView(find,new LinearLayout.LayoutParams(-2,dp(44)));body.addView(findRow);int[] last={-1};String[] lastQuery={""};find.setOnClickListener(v->{String q=query.getText().toString();if(q.isEmpty())return;int p=text.indexOf(q,q.equals(lastQuery[0])?last[0]+1:0);if(p<0)p=text.indexOf(q);if(p<0){ui.notice("未找到文字");return;}last[0]=p;lastQuery[0]=q;offset.setText(String.valueOf(end?p+q.length():p));showWindow.accept(Math.max(0,p-200));});
        android.widget.ScrollView outer=new android.widget.ScrollView(this);outer.addView(body);
        AlertDialog dialog=ui.dialog().setTitle(end?"精确终点（不含）":"精确起点").setView(outer).setNegativeButton("取消",null).setPositiveButton("确定",null).create();dialog.show();ui.styleDialog(dialog);
        java.util.function.IntConsumer commit=p->{try{if(!TextAnchor.boundary(text,p))throw new IOException("字符位置无效");CorpusRange.Point point=new CorpusRange.Point(section,p);dialog.dismiss();done.accept(point);}catch(IOException e){ui.inputError(offset,e.getMessage());}};
        preview.setCustomSelectionActionModeCallback(new android.view.ActionMode.Callback(){public boolean onCreateActionMode(android.view.ActionMode mode,android.view.Menu menu){menu.add(0,0x534801,0,end?"设为终点":"设为起点").setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);return true;}public boolean onPrepareActionMode(android.view.ActionMode mode,android.view.Menu menu){return false;}public boolean onActionItemClicked(android.view.ActionMode mode,android.view.MenuItem item){if(item.getItemId()!=0x534801)return false;int a=preview.getSelectionStart(),b=preview.getSelectionEnd();if(a<0||b<0||a==b)return true;int p=base[0]+(end?Math.max(a,b):Math.min(a,b));mode.finish();commit.accept(p);return true;}public void onDestroyActionMode(android.view.ActionMode mode){}});
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{commit.accept(Integer.parseInt(offset.getText().toString()));}catch(NumberFormatException e){ui.inputError(offset,"字符位置无效");}});
    }
    private void corpusRangeName(String id,BookLibrary.Entry source,String kind,List<CorpusSource.Section> sections,CorpusRange range){
        UiStyle ui=shelfUi();EditText name=new EditText(this);name.setSingleLine(true);name.setText(source.title+"  "+sections.get(range.base.start.section).title);ui.input(name);AlertDialog dialog=ui.dialog().setTitle("语料名称").setView(name).setNegativeButton("取消",null).setPositiveButton("添加",null).create();dialog.show();ui.styleDialog(dialog);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{String title=CorpusCatalog.name(name.getText().toString());CorpusCatalog.Unit unit=new CorpusCatalog.Unit(id,source.key,title,source.author,source.language,source.format,kind,range.encode());dialog.dismiss();corpusAction(()->{bookSearch().corpus(source,()->!alive(),f->CorpusSource.preview(f,range,0,()->!alive()));ResearchDatabase.get(this).addCorpusUnit(unit);return id;});}catch(IOException e){ui.inputError(name,e.getMessage());}});
    }
    private void corpusIndependent(String id){
        UiStyle ui=shelfUi();LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(14),dp(8),dp(14),dp(8));EditText name=new EditText(this),text=new EditText(this);name.setSingleLine(true);name.setHint("语料名称");text.setHint("输入或粘贴正文");text.setGravity(android.view.Gravity.TOP);text.setMinLines(6);text.setMaxLines(12);ui.input(name);ui.input(text);body.addView(name);body.addView(text);AlertDialog dialog=ui.dialog().setTitle("独立文本").setView(body).setNegativeButton("取消",null).setPositiveButton("添加",null).create();dialog.show();ui.styleDialog(dialog);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{CorpusCatalog.Unit unit=CorpusCatalog.independent(id,name.getText().toString(),text.getText().toString());dialog.dismiss();corpusAction(()->{ResearchDatabase.get(this).addCorpusUnit(unit);return id;});}catch(IOException e){ui.notice(e.getMessage());}});
    }
    private void corpusUnitMenu(CorpusCatalog.Unit unit,BookLibrary.Entry source){
        UiStyle ui=shelfUi();List<String> labels=new ArrayList<>();List<Runnable> actions=new ArrayList<>();
        if("text".equals(unit.kind)){labels.add("查看正文");actions.add(()->corpusPreviewDialog(unit.title,unit.selector,unit.selector.length()));}
        else if(source!=null){labels.add("打开原文");actions.add(()->{if("book".equals(unit.kind)){openStored(source);return;}corpusUnitPreview(unit,source,true);});labels.add("预览语料");actions.add(()->corpusUnitPreview(unit,source,false));labels.add("排除文本范围");actions.add(()->corpusEditExclusion(unit,source,false));if(!"book".equals(unit.kind)){try{if(!CorpusRange.decode(unit.selector).excluded.isEmpty()){labels.add("清除排除范围");actions.add(()->corpusEditExclusion(unit,source,true));}}catch(IOException ignored){}}}
        labels.add("移出语料库");actions.add(()->ui.dialog().setTitle("移出语料库？").setMessage("原书与其他研究记录不受影响。").setNegativeButton("取消",null).setPositiveButton("移出",(a,b)->corpusAction(()->{ResearchDatabase.get(this).removeCorpusUnit(unit);return unit.corpus;})).show());ui.dialog().setTitle(unit.title).setItems(labels.toArray(new String[0]),(d,i)->actions.get(i).run()).setNegativeButton("关闭",null).show();
    }
    private void corpusPreviewDialog(String title,String text,long length){UiStyle ui=shelfUi();TextView view=shelfText(text,15,ui.fg);view.setTextIsSelectable(true);view.setPadding(dp(14),dp(8),dp(14),dp(8));android.widget.ScrollView scroll=new android.widget.ScrollView(this);scroll.addView(view);ui.dialog().setTitle(title+"  "+length+" UTF-16 字符"+(length>text.length()?"（预览）":"")).setView(scroll).setPositiveButton("关闭",null).show();}
    private void corpusUnitPreview(CorpusCatalog.Unit unit,BookLibrary.Entry source,boolean open){
        corpusRead("正在读取语料…",()->bookSearch().corpus(source,()->!alive(),f->{CorpusRange range="book".equals(unit.kind)?CorpusSource.full(CorpusSource.sections(f,()->!alive())):CorpusRange.decode(unit.selector);return CorpusSource.preview(f,range,open?0:12000,()->!alive());}),preview->{if(open){openStored(source,preview.first);return;}corpusPreviewDialog(unit.title,preview.text,preview.length);});
    }
    private void corpusEditExclusion(CorpusCatalog.Unit unit,BookLibrary.Entry source,boolean clear){
        UiStyle ui=shelfUi();corpusSections(source,sections->{try{CorpusRange range="book".equals(unit.kind)?CorpusSource.full(sections):CorpusRange.decode(unit.selector);java.util.function.Consumer<CorpusRange> save=next->{try{CorpusCatalog.Unit replacement=new CorpusCatalog.Unit(unit.corpus,unit.book,unit.title,unit.author,unit.language,unit.format,"book".equals(unit.kind)?"range":unit.kind,next.encode());corpusAction(()->{bookSearch().corpus(source,()->!alive(),f->CorpusSource.preview(f,next,0,()->!alive()));ResearchDatabase.get(this).replaceCorpusUnit(unit,replacement);return unit.corpus;});}catch(IOException e){ui.notice(e.getMessage());}};if(clear){save.accept(range.restore());return;}corpusSpanDialog(source,sections,range.base,true,"选取排除范围",span->{try{save.accept(range.exclude(span));}catch(IOException e){ui.notice(e.getMessage());}});}catch(IOException e){ui.notice(e.getMessage());}});
    }

    private void manageQuoteCollections(QuoteStore.Snapshot snapshot,Runnable reload){
        UiStyle ui=shelfUi();List<String> names=snapshot.groups;List<String> rows=new ArrayList<>();rows.add("新建引文集");for(String g:names)rows.add(g+"（"+snapshot.count(g)+"）");
        ui.dialog().setTitle("管理引文集").setItems(rows.toArray(new String[0]),(d,i)->{
            if(i==0)quoteNameDialog(ui,"新建引文集","",names,name->quoteTask(()->{quoteStore().createCollection(name);return null;},x->reload.run(),reload));
            else{String g=names.get(i-1);ui.dialog().setTitle(g).setItems(new String[]{"重命名","删除引文集"},(a,j)->{
                if(j==0)quoteNameDialog(ui,"重命名引文集",g,names,name->quoteTask(()->{quoteStore().renameCollection(g,name);return null;},x->reload.run(),reload));
                else ui.dialog().setTitle("删除引文集？").setMessage("仅取消此引文集的归属关系，保留其中全部引文和其他归属。没有其他归属的引文将进入未分类。").setNegativeButton("取消",null).setPositiveButton("删除",(z,w)->quoteTask(()->{quoteStore().deleteCollection(g);return null;},x->reload.run(),reload)).show();
            }).setNegativeButton("取消",null).show();}
        }).setNegativeButton("关闭",null).show();
    }
    private void batchQuoteCollections(QuoteStore.Snapshot snapshot,Collection<String> ids,Runnable reload){
        UiStyle ui=shelfUi();List<String> targetIds=new ArrayList<>(ids);
        ui.dialog().setTitle("批量归类（"+targetIds.size()+" 条）").setItems(new String[]{"加入引文集","移出引文集","替换全部归属"},(d,i)->{
            QuoteStore.BatchMode mode=QuoteStore.BatchMode.values()[i];chooseQuoteCollections(ui,snapshot.groups,Collections.emptyList(),mode!=QuoteStore.BatchMode.REMOVE,groups->{
                if(groups.isEmpty()&&mode!=QuoteStore.BatchMode.REPLACE){imageToast("未选择引文集");return;}
                Runnable apply=()->quoteTask(()->{quoteStore().batch(targetIds,groups,mode);return null;},x->{reload.run();},reload);
                if(mode==QuoteStore.BatchMode.REPLACE)ui.dialog().setTitle("替换原有归属？").setMessage(groups.isEmpty()?"选中的引文将移入未分类。原文及备注不会改变。":"选中的引文将仅归入："+String.join("、",groups)+"。原文及备注不会改变。").setNegativeButton("取消",null).setPositiveButton("确定",(a,b)->apply.run()).show();else apply.run();
            });
        }).setNegativeButton("取消",null).show();
    }
    private void renderQuotes(QuoteStore.Snapshot initial){
        detachResearchHome();
        UiStyle ui=shelfUi();
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(0,dp(4),0,0);panel.setBackgroundColor(ui.bg);
        final QuoteStore.Snapshot[] state={initial};final String[] chosen={QuoteStore.DEFAULT_COLLECTION.equals(quoteHomeGroup)||(quoteHomeGroup!=null&&initial.groups.contains(quoteHomeGroup))?quoteHomeGroup:null};final boolean[] selecting={false},loading={false};final Set<String> selected=new LinkedHashSet<>();
        LinearLayout controls=new LinearLayout(this);Button scope=shelfButton("全部引文",false),manage=shelfButton("管理",false),select=shelfButton("多选",false);scope.setSingleLine(true);scope.setEllipsize(android.text.TextUtils.TruncateAt.END);controls.addView(scope,new LinearLayout.LayoutParams(0,dp(44),1));controls.addView(manage,new LinearLayout.LayoutParams(dp(68),dp(44)));controls.addView(select,new LinearLayout.LayoutParams(dp(68),dp(44)));panel.addView(controls);
        EditText query=new EditText(this);query.setSingleLine(true);query.setHint("检索正文、书名、作者、备注");query.setText(quoteHomeQuery);ui.input(query);panel.addView(query,new LinearLayout.LayoutParams(-1,dp(48)));
        TextView count=shelfText("",13,ui.muted);count.setPadding(0,dp(8),0,dp(6));LinearLayout countRow=new LinearLayout(this);countRow.setGravity(android.view.Gravity.CENTER_VERTICAL);countRow.addView(count,new LinearLayout.LayoutParams(0,-2,1));Button exportQuotes=shelfButton("导出",false);countRow.addView(exportQuotes,new LinearLayout.LayoutParams(dp(76),dp(44)));panel.addView(countRow);
        LinearLayout batchBar=new LinearLayout(this);Button allButton=shelfButton("全选当前",false),clearButton=shelfButton("清空",false),batchButton=shelfButton("批量归类",true);for(Button b:new Button[]{allButton,clearButton,batchButton})batchBar.addView(b,new LinearLayout.LayoutParams(0,dp(44),1));panel.addView(batchBar);
        ListView list=new ListView(this);list.setDivider(new android.graphics.drawable.ColorDrawable(ui.line));list.setDividerHeight(dp(1));panel.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        class QuoteRow extends LinearLayout {
            final CheckBox check;final TextView body,from;
            QuoteRow(){super(MainActivity.this);setGravity(android.view.Gravity.CENTER_VERTICAL);setPadding(dp(4),dp(9),dp(4),dp(9));
                check=new CheckBox(MainActivity.this);check.setButtonTintList(android.content.res.ColorStateList.valueOf(ui.fg));check.setClickable(false);check.setFocusable(false);check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);addView(check,new LinearLayout.LayoutParams(dp(44),dp(44)));
                LinearLayout row=new LinearLayout(MainActivity.this);row.setOrientation(LinearLayout.VERTICAL);body=shelfText("",15,ui.fg);body.setMaxLines(3);body.setEllipsize(android.text.TextUtils.TruncateAt.END);row.addView(body);from=shelfText("",12,ui.muted);from.setMaxLines(3);row.addView(from);addView(row,new LinearLayout.LayoutParams(0,-2,1));}
            void bind(QuoteStore.Quote q){boolean checked=selected.contains(q.id);check.setVisibility(selecting[0]?View.VISIBLE:View.GONE);check.setChecked(checked);setContentDescription(selecting[0]?(checked?"已选中，":"未选中，")+q.text:null);body.setText(q.text);from.setText("《"+q.title+"》"+(q.author.isEmpty()?"":"，"+q.author)+"\n"+q.groupLabel()+"（"+q.chapterTitle+"）");}
        }
        List<QuoteStore.Quote> visible=new ArrayList<>();android.widget.BaseAdapter adapter=new android.widget.BaseAdapter(){
            public int getCount(){return visible.size();}public Object getItem(int pos){return visible.get(pos);}public long getItemId(int pos){return pos;}
            public View getView(int pos,View convert,ViewGroup parent){QuoteRow row=convert instanceof QuoteRow?(QuoteRow)convert:new QuoteRow();row.bind(visible.get(pos));return row;}
        };list.setAdapter(adapter);
        Runnable updateSelection=()->{count.setText(visible.size()+" 条引文"+(selecting[0]?"，已选 "+selected.size()+" 条":state[0].quotes.isEmpty()?"，请在正文选词后收集":""));select.setText(selecting[0]?"取消多选":"多选");batchBar.setVisibility(selecting[0]?View.VISIBLE:View.GONE);allButton.setEnabled(!loading[0]&&!visible.isEmpty());clearButton.setEnabled(!loading[0]&&!selected.isEmpty());batchButton.setEnabled(!loading[0]&&!selected.isEmpty());exportQuotes.setEnabled(!loading[0]&&(selecting[0]?!selected.isEmpty():!visible.isEmpty()));adapter.notifyDataSetChanged();};
        Runnable refresh=()->{visible.clear();visible.addAll(QuoteStore.filter(state[0].quotes,chosen[0],query.getText().toString()));if(!selected.isEmpty()){Set<String> visibleIds=new HashSet<>();for(QuoteStore.Quote q:visible)visibleIds.add(q.id);selected.retainAll(visibleIds);}scope.setText(chosen[0]==null?"全部引文":chosen[0]);updateSelection.run();};
        Runnable reload=()->{if(!quoteHomeCurrent(panel))return;loading[0]=true;manage.setEnabled(false);scope.setEnabled(false);select.setEnabled(false);query.setEnabled(false);list.setEnabled(false);updateSelection.run();Runnable unlock=()->{loading[0]=false;manage.setEnabled(true);scope.setEnabled(true);select.setEnabled(true);query.setEnabled(true);list.setEnabled(true);};quoteTask(()->quoteSnapshot(),snapshot->{if(!quoteHomeCurrent(panel))return;state[0]=snapshot;if(chosen[0]!=null&&!QuoteStore.DEFAULT_COLLECTION.equals(chosen[0])&&!snapshot.groups.contains(chosen[0]))chosen[0]=null;selected.clear();selecting[0]=false;unlock.run();refresh.run();},()->{if(quoteHomeCurrent(panel)){unlock.run();updateSelection.run();}});};
        scope.setOnClickListener(v->{if(importing||loading[0])return;QuoteStore.Snapshot s=state[0];List<String> groups=new ArrayList<>();groups.add(QuoteStore.DEFAULT_COLLECTION);groups.addAll(s.groups);List<String> labels=new ArrayList<>();labels.add("全部引文（"+s.quotes.size()+"）");for(String g:groups)labels.add(g+"（"+s.count(g)+"）");ui.dialog().setTitle("选择引文集").setItems(labels.toArray(new String[0]),(d,w)->{chosen[0]=w==0?null:groups.get(w-1);selected.clear();refresh.run();}).setNegativeButton("取消",null).show();});
        manage.setOnClickListener(v->{if(!importing&&!loading[0])manageQuoteCollections(state[0],reload);});select.setOnClickListener(v->{if(importing||loading[0])return;selecting[0]=!selecting[0];selected.clear();updateSelection.run();});
        query.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){selected.clear();refresh.run();}public void afterTextChanged(android.text.Editable e){}});
        allButton.setOnClickListener(v->{if(importing||loading[0])return;for(QuoteStore.Quote q:visible)selected.add(q.id);updateSelection.run();});clearButton.setOnClickListener(v->{if(importing||loading[0])return;selected.clear();updateSelection.run();});batchButton.setOnClickListener(v->{if(!importing&&!loading[0])batchQuoteCollections(state[0],selected,reload);});exportQuotes.setOnClickListener(v->{if(importing||loading[0])return;List<QuoteStore.Quote> chosenQuotes=new ArrayList<>();for(QuoteStore.Quote quote:visible)if(!selecting[0]||selected.contains(quote.id))chosenQuotes.add(quote);showQuoteExportMenu(chosenQuotes,ui,null);});
        list.setOnItemClickListener((p,v,pos,id)->{if(importing||loading[0]||pos>=visible.size())return;QuoteStore.Quote q=visible.get(pos);if(selecting[0]){if(!selected.add(q.id))selected.remove(q.id);updateSelection.run();}else showQuoteDetail(q,reload);});
        list.setOnItemLongClickListener((p,v,pos,id)->{if(importing||loading[0]||pos>=visible.size())return false;selecting[0]=true;selected.add(visible.get(pos).id);updateSelection.run();return true;});
        quoteHomeBack=()->{if(!selecting[0])return false;selecting[0]=false;selected.clear();updateSelection.run();return true;};
        saveQuoteHomeState=()->{quoteHomeQuery=query.getText().toString();quoteHomeGroup=chosen[0];quoteHomeFirst=list.getFirstVisiblePosition();View child=list.getChildAt(0);quoteHomeTop=child==null?0:child.getTop();};
        refresh.run();panel.setFocusableInTouchMode(true);shelfQuoteContent=panel;libraryView.addView(panel,new LinearLayout.LayoutParams(-1,0,1));selectShelfTab(ShelfTab.QUOTES);if(!visible.isEmpty())list.setSelectionFromTop(Math.max(0,Math.min(quoteHomeFirst,visible.size()-1)),quoteHomeTop);panel.requestFocus();
    }
    private void showQuoteDetail(QuoteStore.Quote original,Runnable reload){quoteDetail.showQuoteDetail(original,reload);}
    private void deleteQuoteFromDetail(QuoteStore.Quote q,Runnable done){quoteTask(()->{quoteStore().delete(q.id);return null;},ignored->done.run(),()->{});}
    private String readPdfQuoteText(BookLibrary.Entry entry,int page)throws Exception{
        if(!"PDF".equals(entry.format))throw new IOException("原书不是 PDF");try(PdfSession session=entry.uri.isEmpty()?PdfSession.open(entry.epub):PdfSession.open(getContentResolver(),Uri.parse(entry.uri),getCacheDir())){if(!entry.key.equals(session.bookKey())||page<0||page>=session.count())throw new IOException("原书版本或页码不匹配");return session.pageText(page);}
    }
    private void openQuoteSource(QuoteStore.Quote q){
        if(importing||reading)return;
        try{BookLibrary.Entry book=library.get(q.book);if("PDF".equals(book.format)){int p=PdfTextSelection.page(q.chapter);openPdf(book,p);return;}String anchor=new JSONObject().put("kind","quotation").put("chapter",q.chapter).put("offset",q.start).put("quote",q.text).put("before",q.before).put("after",q.after).toString();openStored(book,null,null,false,anchor);}
        catch(Exception e){shelfUi().dialog().setTitle("原书不可用").setMessage("引文仍然保留。重新导入同一版本后可尝试定位。\n"+e.getMessage()).setPositiveButton("关闭",null).show();}
    }

    private void beginHighlightExport(){beginHighlightExport(web,imported);}
    private void beginHighlightExport(WebView pane,EpubImporter.Result book){
        if(exportReading||pendingHighlightExport!=null||!paneCurrent(pane,book)||splitClosing||sessionSwitchPending)return;
        exportReading=true;
        pane.evaluateJavascript("JSON.stringify([window.portExportText?.length||0,window.portExportName||'',window.portExportMime||'text/plain'])",v->{
            try{if(!paneCurrent(pane,book))throw new IOException("书籍已切换");Object obj=new org.json.JSONTokener(v).nextValue();JSONArray a=new JSONArray((String)obj);int total=a.getInt(0);if(total<=0||total>2000000)throw new IOException("没有可导出的文本或文本过大");String name=a.getString(1).replaceAll("[\\/:*?\"<>|\\p{Cntrl}]","_");name=name.replace('\\','_');if(name.length()>150){int dot=name.lastIndexOf('.');String ext=dot>=0&&name.length()-dot<=10?name.substring(dot):"";name=name.substring(0,140)+ext;}String mime=a.getString(2);if(!Arrays.asList("text/plain","text/markdown","application/json").contains(mime))mime="text/plain";final String filename=name.isEmpty()?"高亮摘录.txt":name;final String type=mime;
                readHighlightChunks(pane,book,total,0,new StringBuilder(),filename,type);
            }catch(Exception ex){highlightExportError(pane,ex);}
        });
    }
    private void highlightExportError(WebView pane,Exception e){exportReading=false;pendingHighlightExport=null;if(pane!=null&&(pane==web||pane==referenceWeb)&&reading)pane.evaluateJavascript("window.portExportText='';",null);imageToast("阅读记录导出失败："+e.getMessage());}
    private void readHighlightChunks(WebView pane,EpubImporter.Result book,int total,int offset,StringBuilder out,String filename,String mime){
        if(!paneCurrent(pane,book)){exportReading=false;return;}
        if(offset==total){exportReading=false;pendingHighlightExport=out.toString();pane.evaluateJavascript("window.portExportText='';",null);Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE,filename);try{startActivityForResult(i,HIGHLIGHTS_SAVE);}catch(Exception e){highlightExportError(pane,e);}return;}
        int end=Math.min(total,offset+16384);pane.evaluateJavascript("JSON.stringify(window.portExportText.slice("+offset+","+end+")).replace(/[^\\x00-\\x7e]/g,c=>String.fromCharCode(92)+'u'+c.charCodeAt(0).toString(16).padStart(4,'0'))",v->{try{Object encoded=new org.json.JSONTokener(v).nextValue();Object decoded=new org.json.JSONTokener((String)encoded).nextValue();if(!(decoded instanceof String)||((String)decoded).length()!=end-offset)throw new IOException("读取高亮失败");out.append((String)decoded);readHighlightChunks(pane,book,total,end,out,filename,mime);}catch(Exception e){highlightExportError(pane,e);}});
    }
    private void pickBook(){if(importing)return;shelfUi().dialog().setTitle("导入电子书").setItems(new String[]{"引用原始文件（推荐）","复制到书库","引用整个文件夹"},(d,w)->pick(w==0?OPEN_EPUB:w==1?OPEN_COPY:OPEN_FOLDER)).show();}
    private void pick(int request){
        if(importing)return;
        Intent i=new Intent(request==OPEN_FOLDER?Intent.ACTION_OPEN_DOCUMENT_TREE:Intent.ACTION_OPEN_DOCUMENT);
        if(request!=OPEN_FOLDER){i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");}
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try{startActivityForResult(i,request);}catch(Exception e){shelfUi().dialog().setMessage("无法打开文件选择器："+e.getMessage()).setPositiveButton("关闭",null).show();}
    }
    private void entryActions(BookLibrary.Entry e){
        String[] actions=e.uri.isEmpty()?new String[]{"编辑书籍信息","补全原书信息与封面","转为引用","移除书籍"}:new String[]{"编辑书籍信息","补全原书信息与封面","重新定位原始文件","转为托管","移除书籍"};
        shelfUi().dialog().setTitle(e.title).setItems(actions,(d,w)->{if(w==0)editDetails(e);else if(w==1)fetchDetails(e);else if(e.uri.isEmpty()&&w==2)confirmReference(e);else if(!e.uri.isEmpty()&&w==2){relinkKey=e.key;pick(RELINK);}else if(!e.uri.isEmpty()&&w==3)confirmManaged(e);else confirmDelete(e);}).show();
    }

    private void backupMenu(){if(importing||reading)return;
        shelfUi().dialog().setTitle("备份与恢复").setItems(new String[]{"导出完整备份（ZIP）","从完整备份合并恢复","导出引文及模板备份（ZIP）","从引文备份合并恢复"},(d,w)->{
            if(w==0)shelfUi().dialog().setTitle("导出备份").setMessage("备份包含书库、阅读记录、引文、引文集、模板、设置及托管文件。引用书籍仅保存地址；字体及本地词典需另行导入。请妥善保管个人数据。").setNegativeButton("取消",null).setPositiveButton("选择保存位置",(a,b)->chooseBackup(true)).show();
            else if(w==1)shelfUi().dialog().setTitle("合并恢复").setMessage("合并恢复不覆盖已有记录或设置。引用书籍的原文件和授权不随备份恢复；需要额外临时空间。").setNegativeButton("取消",null).setPositiveButton("选择备份",(a,b)->chooseBackup(false)).show();
            else if(w==2)shelfUi().dialog().setTitle("导出引文备份").setMessage("保存全部引文、出处、定位、备注、引文集和模板。原书文件请另外备份。").setNegativeButton("取消",null).setPositiveButton("选择保存位置",(a,b)->chooseQuoteBackup(true)).show();
            else shelfUi().dialog().setTitle("合并引文备份").setMessage("保留已有引文与同名模板，仅新增缺失记录。原书仍需另行导入或重新定位。").setNegativeButton("取消",null).setPositiveButton("选择备份",(a,b)->chooseQuoteBackup(false)).show();
        }).show();
    }
    private void chooseQuoteBackup(boolean save){
        Intent i=new Intent(save?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(save?"application/zip":"*/*");
        if(save){i.putExtra(Intent.EXTRA_TITLE,"Shuheng-quotes-"+new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",Locale.ROOT).format(new Date())+".zip");i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}else i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{startActivityForResult(i,save?QUOTE_BACKUP_SAVE:QUOTE_BACKUP_OPEN);}catch(Exception e){imageToast("无法打开文件选择器");}
    }
    private void runQuoteBackup(Uri uri,boolean save){
        if(importing||reading)return;busy(true);UiStyle.TaskProgress d=progress(save?"正在备份引文…":"正在校验并恢复引文…");
        worker.execute(()->{String message;boolean ok=false;
            try{QuoteStore store=quoteStore();QuoteTemplateLibrary templates=templateLibrary();
                if(save){QuoteArchiveService.exportTo(getCacheDir(),this::quoteSnapshot,templates,()->getContentResolver().openOutputStream(uri,"wt"));message="引文、引文集及自定义模板已导出。原书文件不包含在此备份中。";}
                else{QuoteArchiveService.Restore restored=QuoteArchiveService.merge(getCacheDir(),store,templates,getContentResolver().openInputStream(uri));message="新增 "+restored.quotes+" 条引文、"+restored.templates+" 份模板。已有引文与同名模板未覆盖。";}ok=true;
            }
            catch(Exception|OutOfMemoryError ex){message=(save?"备份失败，请勿使用可能不完整的目标文件。\n":"恢复失败，请检查引文列表。\n")+String.valueOf(ex.getMessage());}
            final String result=message;final boolean success=ok;runOnUiThread(()->{if(!alive())return;d.dismiss();busy(false);refreshLibrary();if(success&&save)return;shelfUi().dialog().setTitle(success?"引文恢复完成":"引文备份或恢复未完成").setMessage(result).setPositiveButton("关闭",null).show();});
        });
    }
    private void chooseBackup(boolean save){Intent i=new Intent(save?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType(save?"application/zip":"*/*");if(save){i.putExtra(Intent.EXTRA_TITLE,"Shuheng-"+new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",Locale.ROOT).format(new Date())+".zip");i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}else i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);try{startActivityForResult(i,save?BACKUP_SAVE:BACKUP_OPEN);}catch(Exception e){imageToast("无法打开文件选择器："+e.getMessage());}}
    // Blank, same-origin document: never run book scripts while reading or restoring storage.
    private void backupPage(Runnable ready,Runnable failed){String url=HOME.substring(0,HOME.length()-1)+BACKUP_PAGE+"?token="+UUID.randomUUID();backupPageUrl=url;backupPageReady=ready;web.stopLoading();web.loadUrl(url);new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->{if(backupPageReady!=null&&url.equals(backupPageUrl)){backupPageReady=null;failed.run();}},10000);}
    private void backupFinished(UiStyle.TaskProgress d,String title,String text){if(!alive())return;backupPageReady=null;web.stopLoading();web.loadUrl("about:blank");busy(false);d.dismiss();refreshLibrary();if(title!=null)shelfUi().dialog().setTitle(title).setMessage(text).setPositiveButton("关闭",null).show();}
    private void exportBackup(Uri uri){busy(true);UiStyle.TaskProgress d=progress("正在导出完整备份…");backupPage(()->web.evaluateJavascript("(function(){try{const o=Object.create(null);for(let i=0;i<localStorage.length;i++){const k=localStorage.key(i);if(/^shuheng[.]flow[.]appearance[.]v1(?:[.][a-f0-9]{64})?$/.test(k)||['shuheng.reader.nextHighlightColor','shuheng.reader.selectionStyle','shuheng.reader.presets.v1','shuheng.flow.crossMode.v1','shuheng.flow.autoscroll.v1','shuheng.flow.reference.v1','shuheng.flow.lookup.sources.v1'].includes(k))o[k]=localStorage.getItem(k);}window.backupText=JSON.stringify(o).replace(/[^\\x00-\\x7e]/g,c=>String.fromCharCode(92)+'u'+c.charCodeAt(0).toString(16).padStart(4,'0'));return window.backupText.length;}catch(e){return -1;}})()",v->{try{int length=Integer.parseInt(v);if(length<0||length>LibraryBackup.STATE)throw new IOException("无法读取阅读记录或记录过大");readBackupChunks(uri,d,length,0,new StringBuilder());}catch(Exception e){backupFinished(d,"备份失败",String.valueOf(e.getMessage()));}}),()->backupFinished(d,"备份失败","无法访问阅读记录"));}
    private void readBackupChunks(Uri uri,UiStyle.TaskProgress d,int total,int offset,StringBuilder text){if(!alive())return;if(offset==total){final String base;try{JSONObject settings=new JSONObject(text.toString());android.content.SharedPreferences p=getPreferences(MODE_PRIVATE);settings.put(BackupSettings.GRID,Boolean.toString(p.getBoolean("library_grid",false)));settings.put(BackupSettings.SORT,p.getString("library_sort","RECENT"));settings.put(BackupSettings.ORIENTATION,Integer.toString(p.getInt("screen_orientation",0)));settings.put(BackupSettings.APP_COLORS,p.getString(AppColors.KEY,AppColors.DEFAULT));base=settings.toString();}catch(Exception e){backupFinished(d,"备份失败",String.valueOf(e.getMessage()));return;}worker.execute(()->{try{String state=readingStateBackup.addRecords(base);ReadingStateBackup.validateState(state);try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){UnifiedBackup.exportTo(library,ResearchDatabase.get(this),state,getCacheDir(),out);}runOnUiThread(()->backupFinished(d,null,null));}catch(Exception e){runOnUiThread(()->backupFinished(d,"备份失败",String.valueOf(e.getMessage())+"\n目标文件可能不完整，请勿用于恢复。"));}});return;}
        int end=Math.min(total,offset+32768);web.evaluateJavascript("window.backupText.slice("+offset+","+end+")",v->{try{Object part=new org.json.JSONTokener(v).nextValue();if(!(part instanceof String)||((String)part).length()!=end-offset)throw new IOException("读取记录失败");text.append((String)part);readBackupChunks(uri,d,total,end,text);}catch(Exception e){backupFinished(d,"备份失败",String.valueOf(e.getMessage()));}});
    }
    private void restoreBackup(Uri uri){busy(true);UiStyle.TaskProgress d=progress("正在校验并恢复完整备份…");worker.execute(()->{try(LibraryBackup.Staged staged=LibraryBackup.stage(library,getContentResolver().openInputStream(uri))){
        ReadingStateBackup.Prepared prepared=readingStateBackup.prepare(staged.state);ResearchDatabase db=ResearchDatabase.get(this);UnifiedBackup.Result counts=UnifiedBackup.merge(library,db,staged,()->prepared.merge(db));
        runOnUiThread(()->{if(!alive())return;String summary="新增 "+counts.books+" 本，跳过已有 "+counts.skipped+" 本；新增 "+counts.quotes+" 条引文、"+counts.templates+" 份模板。";try{JSONObject settings=new JSONObject(prepared.settings);restoreNativeSettings(settings);String raw=settings.toString();backupPage(()->web.evaluateJavascript("window.backupText='';true",v->writeBackupChunks(d,raw,0,summary)),()->backupFinished(d,"部分恢复",summary+"\n数据库已恢复；排版及查询设置未恢复，可再次导入。"));}catch(Exception e){backupFinished(d,"部分恢复",summary+"\n设置恢复失败："+e.getMessage()+"。可再次导入。");}});
        }catch(Exception e){runOnUiThread(()->backupFinished(d,"恢复失败",String.valueOf(e.getMessage())));}});}
    private void restoreNativeSettings(JSONObject settings)throws Exception{
        android.content.SharedPreferences p=getPreferences(MODE_PRIVATE);android.content.SharedPreferences.Editor e=p.edit();
        if(settings.has(BackupSettings.GRID)&&!p.contains("library_grid"))e.putBoolean("library_grid",Boolean.parseBoolean(settings.getString(BackupSettings.GRID)));
        if(settings.has(BackupSettings.SORT)&&!p.contains("library_sort"))e.putString("library_sort",settings.getString(BackupSettings.SORT));
        if(settings.has(BackupSettings.ORIENTATION)&&!p.contains("screen_orientation"))e.putInt("screen_orientation",Integer.parseInt(settings.getString(BackupSettings.ORIENTATION)));
        if(settings.has(BackupSettings.APP_COLORS)&&!p.contains(AppColors.KEY))e.putString(AppColors.KEY,settings.getString(BackupSettings.APP_COLORS));
        if(!e.commit())throw new IOException("原生设置保存失败");
        settings.remove(BackupSettings.GRID);settings.remove(BackupSettings.SORT);settings.remove(BackupSettings.ORIENTATION);settings.remove(BackupSettings.APP_COLORS);
        gridMode=p.getBoolean("library_grid",false);sortOrder=BookQuery.Order.valueOf(p.getString("library_sort","RECENT"));libraryMode.setText(gridMode?"列表":"网格");libraryMode.setContentDescription(gridMode?"切换为列表视图":"切换为网格视图");
    }
    private void writeBackupChunks(UiStyle.TaskProgress d,String raw,int offset,String summary){if(!alive())return;if(offset==raw.length()){
        String script="(function(){const added=[];try{const o=JSON.parse(window.backupText);for(const k of Object.keys(o)){if(localStorage.getItem(k)!==null)continue;localStorage.setItem(k,o[k]);added.push(k);}return added.length;}catch(e){for(const k of added){try{localStorage.removeItem(k);}catch(_) {}}return -1;}})()";
        web.evaluateJavascript(script,v->{try{int n=Integer.parseInt(v);if(n<0)throw new IOException("浏览器存储不足或不可用");category=BookQuery.Category.ALL;categoryValue="";librarySearch.setText("");backupFinished(d,"恢复完成",summary+"\n新增 "+n+" 项阅读设置；已有记录未覆盖。\n屏幕方向将在重启后生效。引用书籍可能需要重新定位。");}catch(Exception e){backupFinished(d,"部分恢复",summary+"\n阅读设置恢复失败："+e.getMessage()+"。可再次导入备份。" );}});return;
        }int boundary=Math.min(raw.length(),offset+32768);if(boundary<raw.length()&&Character.isHighSurrogate(raw.charAt(boundary-1)))boundary--;final int end=boundary;web.evaluateJavascript("window.backupText+="+JSONObject.quote(raw.substring(offset,end))+";window.backupText.length",v->{if(Integer.toString(end).equals(v))writeBackupChunks(d,raw,end,summary);else backupFinished(d,"部分恢复",summary+"\n阅读设置传输失败，可再次导入备份。");});
    }
    private String sizeText(long bytes){return android.text.format.Formatter.formatFileSize(this,bytes);}
    private void showStorage(){if(importing)return;busy(true);worker.execute(()->{try{BookLibrary.StorageStats s=library.storageStats();long readerCache=new ReaderDiskCache(getCacheDir()).size()+new FixedGeometryCache(getCacheDir()).size();long textCache=new LibraryTextIndex(getCacheDir()).size();runOnUiThread(()->{if(!alive())return;busy(false);shelfUi().dialog().setTitle("书库存储空间").setMessage("引用书籍："+s.references+" 本\n托管书籍："+s.managed+" 本\n\n内部电子书副本："+sizeText(s.epubBytes)+"\n封面："+sizeText(s.coverBytes)+"\n元数据（逻辑大小）："+sizeText(s.metadataBytes)+"\n书库合计："+sizeText(s.epubBytes+s.coverBytes+s.metadataBytes)+"\n\n阅读缓存："+sizeText(readerCache)+"\n正文索引："+sizeText(textCache)).setNeutralButton("清除阅读与索引缓存",(d,w)->clearReaderCache()).setPositiveButton("关闭",null).show();});}catch(Exception ex){runOnUiThread(()->{if(!alive())return;busy(false);imageToast("无法统计书库存储空间");});}});}
    private void clearReaderCache(){if(importing||reading)return;warmTabs.clear();busy(true);worker.execute(()->{try{new ReaderDiskCache(getCacheDir()).clear();new FixedGeometryCache(getCacheDir()).clear();new LibraryTextIndex(getCacheDir()).clear();runOnUiThread(()->{if(!alive())return;coverCache.clear();busy(false);});}catch(Exception ex){runOnUiThread(()->{if(!alive())return;busy(false);imageToast("缓存清理未完成");});}});}
    private void confirmReference(BookLibrary.Entry e){
        shelfUi().dialog().setTitle("转为引用").setMessage("选择内容完全相同的原文件。取得授权后删除内部副本，保留原文件和阅读记录。").setNegativeButton("取消",null).setPositiveButton("选择文件",(d,w)->{relinkKey=e.key;pick(TO_REFERENCE);}).show();
    }
    private void confirmManaged(BookLibrary.Entry e){
        shelfUi().dialog().setTitle("转为托管").setMessage("复制原文件至内部存储，占用额外空间。保留原文件和阅读记录。").setNegativeButton("取消",null).setPositiveButton("转换",(d,w)->convertManaged(e)).show();
    }
    private void convertManaged(BookLibrary.Entry entry){if(importing)return;busy(true);UiStyle.TaskProgress dialog=progress("正在转换为托管…");worker.execute(()->{File temp=null;try{
        BookLibrary.Entry e=library.get(entry.key);if(e.uri.isEmpty())throw new IOException("此书已是托管模式");
        temp=File.createTempFile("convert-",".epub",getCacheDir());try(InputStream in=getContentResolver().openInputStream(Uri.parse(e.uri))){BookLibrary.copy(in,temp,e.format);}
        try(EpubImporter.Result check=bookAccess.parse(temp,e.title,e.format)){if(!check.key.equals(e.key))throw new IOException("原始文件内容已改变，未转换");}
        library.toManaged(e,temp);releaseUnused(e.grant);record("Converted to managed: "+e.key);
        runOnUiThread(()->{if(!alive())return;busy(false);dialog.dismiss();refreshLibrary();});
        }catch(Exception ex){reportFailure(dialog,"转换失败",ex);}finally{if(temp!=null)temp.delete();}});
    }
    private int dp(int value){return (int)(value*getResources().getDisplayMetrics().density+.5f);}
    private void editDetails(BookLibrary.Entry e){
        LinearLayout fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);fields.setPadding(dp(20),dp(8),dp(20),dp(8));
        String[] names={"书名","作者","出版社","语言","出版日期","标签（用逗号、顿号分隔）"};String[] values={e.title,e.author,e.publisher,e.language,e.date,String.join("、",e.tags)};EditText[] input=new EditText[names.length];
        for(int i=0;i<names.length;i++){TextView label=new TextView(this);label.setText(names[i]);fields.addView(label);input[i]=new EditText(this);input[i].setSingleLine(true);input[i].setText(values[i]);shelfUi().input(input[i]);LinearLayout.LayoutParams fieldLp=new LinearLayout.LayoutParams(-1,-2);fieldLp.bottomMargin=dp(8);fields.addView(input[i],fieldLp);}
        ScrollView scroll=new ScrollView(this);scroll.addView(fields);
        AlertDialog dialog=shelfUi().dialog().setTitle("编辑书籍信息（仅书库）").setView(scroll).setNegativeButton("取消",null).setPositiveButton("保存",null).create();
        dialog.setOnShowListener(x->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String title=input[0].getText().toString().trim();if(title.isEmpty()){shelfUi().inputError(input[0],"书名不能为空");return;}try{library.edit(e,title,input[1].getText().toString(),input[2].getText().toString(),input[3].getText().toString(),input[4].getText().toString(),input[5].getText().toString());dialog.dismiss();refreshLibrary();}catch(Exception ex){imageToast("保存失败："+ex.getMessage());}}));dialog.show();shelfUi().styleDialog(dialog);
    }
    private void enrich(BookLibrary.Entry e,EpubImporter.Result book){new BookMetadata(library,this::record).enrich(e,book);}
    private void fetchDetails(BookLibrary.Entry e){
        if(e.enriched){imageToast("已经读取原书信息");return;}
        busy(true);UiStyle.TaskProgress dialog=progress("正在读取封面和书籍信息…");worker.execute(()->{try(EpubImporter.Result book=e.uri.isEmpty()?bookAccess.parse(e.epub,e.title,e.format):bookAccess.parseUri(Uri.parse(e.uri),e.title,e.format)){if(!book.key.equals(e.key))throw new IOException("书籍内容已变化，请重新定位");enrich(e,book);if(!library.get(e.key).enriched)throw new IOException("书籍信息保存失败");runOnUiThread(()->{if(!alive())return;busy(false);dialog.dismiss();refreshLibrary();});}catch(Exception ex){reportFailure(dialog,"无法补全书籍信息",ex);}});
    }
    private void retain(Uri uri){getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
    private void releaseUnused(String grant){if(grant==null||grant.isEmpty()||library.usesGrant(grant))return;try{getContentResolver().releasePersistableUriPermission(Uri.parse(grant),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}}
    private boolean alive(){return !rendererFailed&&!isFinishing()&&!isDestroyed();}
    private LinearLayout.LayoutParams librarySearchParams(boolean wide){
        LinearLayout.LayoutParams params=wide
            ?new LinearLayout.LayoutParams(0,dp(48),1)
            :new LinearLayout.LayoutParams(-1,dp(48));
        if(wide)params.setMarginEnd(dp(12));
        else{params.topMargin=dp(12);params.bottomMargin=dp(8);}
        return params;
    }
    private void updateLibraryWidth(int width,LinearLayout toolbar,View search,View filters){
        boolean wide=width>=dp(720);
        int gutter=Math.max(dp(16),(width-dp(1180))/2);
        libraryView.setPadding(gutter,dp(12),gutter,dp(8));
        toolbar.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        toolbar.setPadding(0,wide?dp(8):0,0,0);
        search.setLayoutParams(librarySearchParams(wide));
        filters.setLayoutParams(wide
            ?new LinearLayout.LayoutParams(dp(306),dp(44))
            :new LinearLayout.LayoutParams(-1,dp(44)));
        libraryGrid.setColumnWidth(dp(wide?132:106));
    }
    private void busy(boolean value){importing=value;libraryImport.setEnabled(!value);libraryList.setEnabled(!value);librarySearch.setEnabled(!value);libraryCategory.setEnabled(!value);librarySort.setEnabled(!value);libraryMore.setEnabled(!value);libraryMode.setEnabled(!value);libraryGrid.setEnabled(!value);if(librarySearchScope!=null)librarySearchScope.setEnabled(!value);if(shelfBooksTab!=null)shelfBooksTab.setEnabled(!value);if(shelfQuotesTab!=null)shelfQuotesTab.setEnabled(!value);if(shelfCorpusTab!=null)shelfCorpusTab.setEnabled(!value);}
    private void chooseSort(){
        BookQuery.Order[] orders=BookQuery.Order.values();String[] labels=new String[orders.length];for(int i=0;i<orders.length;i++)labels[i]=orders[i].label;
        shelfUi().dialog().setTitle("排序方式").setSingleChoiceItems(labels,sortOrder.ordinal(),(d,w)->{sortOrder=orders[w];getPreferences(MODE_PRIVATE).edit().putString("library_sort",sortOrder.name()).apply();d.dismiss();renderLibrary();}).setNegativeButton("取消",null).show();
    }
    private void chooseCategory(){
        BookQuery.Category[] categories=BookQuery.Category.values();String[] labels=new String[categories.length];for(int i=0;i<categories.length;i++)labels[i]=categories[i].label;
        shelfUi().dialog().setTitle("分类浏览").setItems(labels,(d,w)->{BookQuery.Category c=categories[w];if(c==BookQuery.Category.ALL){category=c;categoryValue="";renderLibrary();return;}chooseCategoryValue(c);}).setNegativeButton("取消",null).show();
    }
    private void chooseCategoryValue(BookQuery.Category c){
        List<String> values=BookQuery.values(allEntries,c);if(values.isEmpty()){imageToast("暂无该类信息");return;}
        Map<String,Integer> counts=BookQuery.counts(allEntries,c);String[] labels=new String[values.size()];for(int i=0;i<labels.length;i++){String v=values.get(i);labels[i]=BookQuery.display(v)+"（"+counts.getOrDefault(BookQuery.norm(v),0)+"）";}
        shelfUi().dialog().setTitle(c.label).setItems(labels,(d,w)->{category=c;categoryValue=values.get(w);renderLibrary();}).setNegativeButton("取消",null).show();
    }
    private void refreshLibrary(){int oldTabs=readingSessions.size();try{allEntries=library.listChecked();}catch(IOException ex){record("Library catalog read failed: "+ex);imageToast("无法读取书库，请检查存储空间");return;}Set<String> keys=new HashSet<>();for(BookLibrary.Entry e:allEntries){keys.add(e.key);readingSessions.rename(e.key,e.title);}readingSessions.retain(keys);if(readingSessions.size()==0)sessionBarOpen=false;tabStats.keySet().retainAll(keys);renderLibrary();renderSessionBar();if(sessionPersistenceReady&&readingSessions.size()!=oldTabs)persistReadingSessions(sessionResumeEnabled);}
    // A reimport uses the original metadata, which need not match the previous filters.
    // Clear filters only after successful imports, without changing the saved sort order.
    private void refreshAfterImport(){
        category=BookQuery.Category.ALL;categoryValue="";
        librarySearch.setText("");
        refreshLibrary();
        record("Library refreshed after import: "+allEntries.size()+" indexed / "+entries.size()+" visible");
    }
    private int SHELF_BG=UiStyle.SHELF_BG,SHELF_INK=UiStyle.SHELF_FG,SHELF_MUTED=UiStyle.mix(SHELF_BG,SHELF_INK,.74),SHELF_LINE=UiStyle.mix(SHELF_BG,SHELF_INK,.28),SHELF_ACCENT=0xff435d51;
    private AppColors activeColors=AppColors.read(AppColors.DEFAULT);
    AppColors activeAppColors(){return activeColors;}
    private AppColors appColors(){return AppColors.read(getPreferences(MODE_PRIVATE).getString(AppColors.KEY,AppColors.DEFAULT));}
    private void loadAppColors(){AppColors c=appColors();activeColors=c;SHELF_BG=c.bg;SHELF_INK=c.fg;SHELF_ACCENT=c.accent;SHELF_MUTED=UiStyle.mix(c.bg,c.fg,.74);SHELF_LINE=UiStyle.mix(c.bg,c.fg,.28);sessionBg=c.bg;sessionFg=c.fg;}
    private String appColorQuery(){return "&appColors="+Uri.encode(activeColors.value);}
    /** Real secondary page in the activity hierarchy, not a floating dialog. */
    private LinearLayout managementScreen(String id,String title,Runnable back){
        if(managementPage!=null)appRoot.removeView(managementPage);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setBackgroundColor(SHELF_BG);
        panel.setPadding(dp(16),dp(8),dp(16),dp(8));panel.setClickable(true);panel.setFocusableInTouchMode(true);
        LinearLayout header=new LinearLayout(this);header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Button prev=shelfButton("",false);UiStyle.button(prev,SHELF_BG,SHELF_INK,0);prev.setContentDescription("返回");prev.setTooltipText("返回");UiStyle.centerIcon(prev,new LookupIcon("back",dp(22),SHELF_INK));
        prev.setOnClickListener(v->backManagement());header.addView(prev,new LinearLayout.LayoutParams(dp(44),dp(44)));
        TextView heading=shelfText(title,20,SHELF_INK);heading.setTypeface(null,android.graphics.Typeface.BOLD);header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));panel.addView(header,new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);scroll.addView(body,new ScrollView.LayoutParams(-1,-2));panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        panel.addOnLayoutChangeListener((v,l,t,rr,b,ol,ot,orr,ob)->{int gutter=Math.max(dp(16),(rr-l-dp(840))/2);if(panel.getPaddingLeft()!=gutter)panel.setPadding(gutter,dp(8),gutter,dp(8));});
        managementPage=panel;managementPageName=id;managementBack=back;appRoot.addView(panel,new FrameLayout.LayoutParams(-1,-1));
        libraryView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);readerView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        panel.requestFocus();statsReset();return body;
    }
    private void backManagement(){if(colorBusy)return;((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(managementPage.getWindowToken(),0);if(managementBack!=null)managementBack.run();else closeManagement();}
    private void closeManagement(){if(managementPage==null)return;appRoot.removeView(managementPage);managementPage=null;managementPageName="";managementBack=null;colorPane=null;colorOperation++;colorBusy=false;libraryView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);readerView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);statsReset();}
    private void managementGroup(LinearLayout body,String title){TextView t=shelfText(title,13,SHELF_MUTED);t.setPadding(dp(10),dp(20),0,dp(5));body.addView(t);}
    private void managementRow(LinearLayout body,String title,Runnable action){
        LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(50));row.setPadding(dp(10),dp(4),dp(10),dp(4));row.setBackground(UiStyle.ripple(this,Color.TRANSPARENT,SHELF_INK,0));
        TextView text=shelfText(title,16,SHELF_INK);row.addView(text,new LinearLayout.LayoutParams(0,-2,1));TextView arrow=shelfText("›",22,SHELF_MUTED);row.addView(arrow);row.setOnClickListener(v->{if(!importing&&!colorBusy)action.run();});body.addView(row,new LinearLayout.LayoutParams(-1,-2));View line=new View(this);line.setBackgroundColor(SHELF_LINE);body.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
    }
    private void colorAction(LinearLayout body,String text,Runnable action){Button b=shelfButton(text,false);b.setOnClickListener(v->{if(!colorBusy)action.run();});body.addView(b,new LinearLayout.LayoutParams(-1,dp(48)));}
    private EditText[] colorFields(LinearLayout body,String[] values){EditText[] fields=new EditText[3];String[] labels={"背景色","文字色","强调色"};for(int i=0;i<3;i++){body.addView(shelfText(labels[i],14,SHELF_INK));EditText f=new EditText(this);f.setSingleLine(true);f.setText(values[i]);f.setHint("#RRGGBB");shelfUi().input(f);body.addView(f,new LinearLayout.LayoutParams(-1,-2));fields[i]=f;}return fields;}
    private String colorValues(EditText[] fields){return fields[0].getText().toString().trim()+","+fields[1].getText().toString().trim()+","+fields[2].getText().toString().trim();}
    private void selectColorPreset(EditText[] fields){String[] labels={"暖纸","白色","浅绿","夜间"};shelfUi().dialog().setTitle("选择配色").setItems(labels,(d,w)->{String[] values=GlobalReaderColors.PRESETS[w].split(",");for(int i=0;i<3;i++)fields[i].setText(values[i]);}).setNegativeButton("取消",null).show();}
    private void runColorScript(String script,java.util.function.Consumer<String> done){
        if(colorBusy||managementPage==null)return;
        final boolean shelf=!reading;final WebView pane=shelf?web:colorPane;if(pane==null){done.accept(null);return;}
        colorBusy=true;final int serial=++colorOperation;
        java.util.function.Consumer<String> finish=value->{if(serial!=colorOperation||!alive())return;colorOperation++;colorBusy=false;if(shelf){backupPageReady=null;pane.stopLoading();pane.loadUrl("about:blank");}done.accept(value);};
        Runnable evaluate=()->{try{pane.evaluateJavascript(script,finish::accept);}catch(RuntimeException e){finish.accept(null);}};
        if(shelf)backupPage(evaluate,()->finish.accept(null));else evaluate.run();
        statsHandler.postDelayed(()->{if(serial==colorOperation)finish.accept(null);},12000);
    }
    private void showColorManagement(WebView source){
        if(importing||colorBusy||!alive()||reading&&source==null)return;
        colorPane=source;final boolean inReader=reading;
        LinearLayout body=managementScreen("colors","配色管理",inReader?this::closeManagement:this::showManagement);
        managementGroup(body,"应用配色");
        EditText[] app= colorFields(body,activeColors.value.split(","));
        colorAction(body,"选择预设",()->selectColorPreset(app));
        colorAction(body,"保存应用配色",()->saveManagedAppColors(colorValues(app)));
        managementGroup(body,"全局阅读配色");
        TextView status=shelfText("正在读取阅读配色…",14,SHELF_MUTED);status.setPadding(dp(8),dp(5),dp(8),dp(8));body.addView(status);
        LinearLayout readerOptions=new LinearLayout(this);readerOptions.setOrientation(LinearLayout.VERTICAL);body.addView(readerOptions);readerOptions.setVisibility(View.GONE);
        TextView summary=shelfText("",14,SHELF_MUTED);body.addView(summary);summary.setPadding(dp(8),dp(12),dp(8),dp(12));summary.setText("独立设置的书籍优先采用自身配色。PDF、DjVu 等保留原页颜色；阅读背景默认跟随应用，独立深色模式除外。");
        runColorScript(GlobalReaderColors.readScript(),value->{
            try{JSONObject info=new JSONObject(value);String mode=info.getString("theme");int overrides=info.getInt("overrides");status.setText("当前："+GlobalReaderColors.label(mode)+"；独立配色书籍："+overrides+" 本");
                readerOptions.setVisibility(View.VISIBLE);
                colorAction(readerOptions,"全局阅读跟随应用",()->writeManagedReaderColors("shuheng-app",null,false));
                String[] themes={"shuheng-paper","shuheng-white","shuheng-green","shuheng-night"};String[] names={"暖纸","白色","浅绿","夜间"};
                for(int i=0;i<themes.length;i++){final String theme=themes[i];colorAction(readerOptions,names[i]+(theme.equals(mode)?"（当前）":""),()->writeManagedReaderColors(theme,null,false));}
                managementGroup(readerOptions,"自定义阅读配色");String raw=info.optString("colors","");String[] colors=GlobalReaderColors.validReader(raw)?raw.split(","):activeColors.value.split(",");EditText[] fields=colorFields(readerOptions,colors);
                colorAction(readerOptions,"保存自定义阅读配色",()->{String custom=colorValues(fields);if(!GlobalReaderColors.validReader(custom)){shelfUi().notice("请输入 #RRGGBB 颜色，文字与背景对比度至少 4.5:1，强调色至少 3:1");return;}writeManagedReaderColors("shuheng-custom",custom,false);});
                colorAction(readerOptions,"所有可重排书籍跟随应用",()->shelfUi().dialog().setTitle("统一阅读配色").setMessage("全局阅读及各书的独立配色都改为跟随应用，字体、字号、边距、自定义 CSS 和已保存方案不变。是否继续？").setNegativeButton("取消",null).setPositiveButton("确定",(d,w)->writeManagedReaderColors("shuheng-app",null,true)).show());
            }catch(Exception e){status.setText("无法读取阅读配色，请返回后重试");}
        });
    }
    private void writeManagedReaderColors(String theme,String colors,boolean all){
        runColorScript(GlobalReaderColors.writeScript(theme,colors,all),value->{if(!"true".equals(value)){shelfUi().notice("阅读配色保存未确认，请重新进入配色管理核对");return;}refreshManagedReaderColors();showColorManagement(colorPane);});
    }
    private void refreshManagedReaderColors(){
        String js="window.portRefreshColorSettings && window.portRefreshColorSettings("+JSONObject.quote(activeColors.value)+")";
        if(reading&&imported!=null&&web!=null)web.evaluateJavascript(js,null);
        if(reading&&referenceBook!=null&&referenceWeb!=null)referenceWeb.evaluateJavascript(js,null);
        if(pdfView!=null)pdfView.invalidate();if(referencePdf!=null)referencePdf.invalidate();if(sessionBarOpen)renderSessionBar();if(referenceKey!=null)renderSplitHeader();
    }
    private void saveManagedAppColors(String raw){
        if(!AppColors.valid(raw)){shelfUi().notice("请输入 #RRGGBB 颜色，文字和强调色与背景对比度均至少为 4.5:1");return;}
        if(raw.equalsIgnoreCase(activeColors.value))return;
        if(!getPreferences(MODE_PRIVATE).edit().putString(AppColors.KEY,raw).commit()){shelfUi().notice("应用配色保存失败");return;}
        if(!reading){persistReadingSessions(false);recreate();return;}
        // Keep the active reading session intact; restyle the hidden shelf when it is next shown.
        loadAppColors();shelfThemeDirty=true;getWindow().setStatusBarColor(SHELF_BG);getWindow().setNavigationBarColor(SHELF_BG);
        refreshManagedReaderColors();showColorManagement(colorPane);
    }
    private UiStyle shelfUi(){return new UiStyle(this,SHELF_BG,SHELF_INK);}
    private android.graphics.drawable.GradientDrawable shelfShape(int color,int radius,int stroke){return quotePages.shelfShape(color,radius,stroke);}
    private TextView shelfText(String text,int size,int color){return quotePages.shelfText(text,size,color);}
    private Button shelfButton(String text,boolean primary){return quotePages.shelfButton(text,primary);}
    /** Compact, borderless shelf-home actions only; preserve shared dialog/reader style. */
    private Button homeButton(String text,boolean primary){
        Button b=new Button(this);b.setText(text);b.setTextSize(14);b.setSingleLine(true);b.setAllCaps(false);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(44));b.setMinimumHeight(dp(44));
        b.setPadding(dp(4),0,dp(4),0);b.setStateListAnimator(null);styleHomeButton(b,primary);return b;
    }
    private void styleHomeButton(Button b,boolean primary){
        int ink=primary?SHELF_BG:SHELF_INK;
        b.setTextColor(new android.content.res.ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},new int[]{(ink&0xffffff)|0x66000000,ink}));
        android.graphics.drawable.RippleDrawable ripple=new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x22000000),
            shelfShape(primary?SHELF_ACCENT:SHELF_BG,10,0),shelfShape(Color.WHITE,10,0));
        b.setBackground(new android.graphics.drawable.InsetDrawable(ripple,dp(2),dp(5),dp(2),dp(5)));
    }
    private void applyScreenOrientation(){int mode=getPreferences(MODE_PRIVATE).getInt("screen_orientation",0);setRequestedOrientation(mode==1?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT:mode==2?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE:android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);}
    private UiStyle readerUi(Uri u){try{return new UiStyle(this,Color.parseColor(u.getQueryParameter("bg")),Color.parseColor(u.getQueryParameter("fg")));}catch(Exception ignored){return shelfUi();}}
    void chooseScreenOrientation(){chooseScreenOrientation(pdfView==null?shelfUi():pdfView.ui());}
    private void chooseScreenOrientation(UiStyle ui){int mode=getPreferences(MODE_PRIVATE).getInt("screen_orientation",0);ui.dialog().setTitle("屏幕方向").setSingleChoiceItems(new String[]{"跟随系统","锁定竖屏","锁定横屏"},Math.max(0,Math.min(2,mode)),(d,w)->{d.dismiss();flushReferencePosition();if(pdfView!=null)pdfView.saveState();getPreferences(MODE_PRIVATE).edit().putInt("screen_orientation",w).apply();applyScreenOrientation();}).setNegativeButton("取消",null).show();}
    private void showManagement(){
        if(importing||reading||colorBusy)return;
        ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(librarySearch.getWindowToken(),0);
        colorPane=null;LinearLayout body=managementScreen("management","管理",this::closeManagement);
        managementGroup(body,"阅读与外观");managementRow(body,"配色管理",()->showColorManagement(null));managementRow(body,"屏幕方向",this::chooseScreenOrientation);managementRow(body,"本地字体",this::manageFonts);
        managementGroup(body,"书库与数据");managementRow(body,"阅读统计",this::showReadingStats);managementRow(body,"存储管理",this::showStorage);managementRow(body,"备份与恢复",this::backupMenu);
        managementGroup(body,"关于与诊断");managementRow(body,"诊断日志",this::shareLogs);managementRow(body,"关于书衡",()->shelfUi().dialog().setTitle("书衡 1.1.2").setMessage("基于 Calibre 8.8.0 阅读引擎的非官方安卓移植项目。\n支持本地 EPUB、TXT、FB2、PDF、MOBI、DOCX、FB2.ZIP、HTML、Markdown、CBZ、RTF、AZW3、DjVu 阅读与书库管理。\nAZW3 原生模块："+(NativeFormats.AZW3?"已加载":"加载失败")+"；DjVu 原生模块："+(NativeFormats.DJVU?"已加载":"加载失败")+"。\n原生组件：libmobi 0.12（LGPL-3.0-or-later）、DjVuLibre 3.5.30（GPL-2.0-or-later）。").setPositiveButton("关闭",null).show());
    }
    private final CoverLoader coverCache=new CoverLoader();
    private final class ShelfBookRow extends LinearLayout {
        final boolean grid;final ImageView cover;final TextView title,subtitle,kind,tags;
        ShelfBookRow(boolean grid){
            super(MainActivity.this);this.grid=grid;setOrientation(grid?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);setGravity(grid?android.view.Gravity.TOP:android.view.Gravity.CENTER_VERTICAL);setPadding(dp(4),dp(8),dp(4),dp(8));
            cover=new ImageView(MainActivity.this);cover.setScaleType(ImageView.ScaleType.FIT_CENTER);cover.setBackground(shelfShape(0xffe9e4da,5,0));addView(cover,new LinearLayout.LayoutParams(grid?-1:dp(58),dp(grid?144:84)));
            LinearLayout details=new LinearLayout(MainActivity.this);details.setOrientation(LinearLayout.VERTICAL);details.setPadding(grid?0:dp(12),grid?dp(8):0,0,0);addView(details,grid?new LinearLayout.LayoutParams(-1,-2):new LinearLayout.LayoutParams(0,-2,1));
            title=shelfText("",grid?14:17,SHELF_INK);title.setTypeface(null,android.graphics.Typeface.BOLD);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);if(grid)title.setLines(2);details.addView(title);
            subtitle=shelfText("",grid?12:14,SHELF_MUTED);subtitle.setMaxLines(grid?1:2);subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);if(grid)subtitle.setSingleLine(true);details.addView(subtitle);
            kind=shelfText("",12,SHELF_MUTED);details.addView(kind);
            tags=shelfText("",12,SHELF_MUTED);tags.setMaxLines(2);tags.setEllipsize(android.text.TextUtils.TruncateAt.END);if(!grid)details.addView(tags);
        }
        void bind(BookLibrary.Entry e){
            title.setTextColor(SHELF_INK);subtitle.setTextColor(SHELF_MUTED);kind.setTextColor(SHELF_MUTED);tags.setTextColor(SHELF_MUTED);
            title.setText(e.title);subtitle.setText((e.author.isEmpty()?"未知作者":e.author)+(grid||e.publisher.isEmpty()?"":"，"+e.publisher));kind.setText((e.uri.isEmpty()?"托管 ":"引用 ")+e.format);
            tags.setText(grid?"":String.join("、",e.tags));tags.setVisibility(!grid&&!e.tags.isEmpty()?View.VISIBLE:View.GONE);
            cover.setContentDescription(e.title+" 封面");coverCache.bind(cover,new File(e.dir,"cover.jpg"));
        }
    }
    private void renderLibrary(){
        entries=BookQuery.select(allEntries,libraryBodyMode?"":librarySearch.getText().toString(),category,categoryValue,sortOrder);
        libraryCategory.setText(category==BookQuery.Category.ALL?"全部书籍":category.label+"："+BookQuery.display(categoryValue));librarySort.setText(sortOrder.label);
        libraryMode.setText(gridMode?"列表":"网格");libraryMode.setContentDescription(gridMode?"切换为列表视图":"切换为网格视图");
        libraryList.setVisibility(gridMode?View.GONE:View.VISIBLE);libraryGrid.setVisibility(gridMode?View.VISIBLE:View.GONE);
        AbsListView active=gridMode?libraryGrid:libraryList;AbsListView inactive=gridMode?libraryList:libraryGrid;inactive.setAdapter(null);
        final boolean grid=gridMode;active.setAdapter(new ArrayAdapter<BookLibrary.Entry>(this,android.R.layout.simple_list_item_1,entries){
            @Override public View getView(int position,View convertView,ViewGroup parent){ShelfBookRow row=convertView instanceof ShelfBookRow&&((ShelfBookRow)convertView).grid==grid?(ShelfBookRow)convertView:new ShelfBookRow(grid);row.bind(getItem(position));return row;}
        });
        libraryStatus.setText(allEntries.isEmpty()?"暂无书籍":entries.size()+" / "+allEntries.size()+" 本书"+(entries.isEmpty()?"，无匹配结果":""));
    }
    // Hide only system bars while reading. Do not extend the library under the bars.
    @SuppressWarnings("deprecation")
    private void updateReadingSystemBars(boolean immersive){
        android.view.Window window=getWindow();
        View decor=window.getDecorView();
        int legacyMask=View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        if(android.os.Build.VERSION.SDK_INT>=30){
            android.view.WindowInsetsController controller=window.getInsetsController();
            if(controller!=null){
                int bars=android.view.WindowInsets.Type.statusBars() | android.view.WindowInsets.Type.navigationBars();
                if(immersive){
                    controller.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    controller.hide(bars);
                }else{
                    // Also clear any legacy flags set before an insets controller was available.
                    decor.setSystemUiVisibility(decor.getSystemUiVisibility() & ~legacyMask);
                    controller.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_DEFAULT);
                    controller.show(bars);
                }
                return;
            }
        }
        int current=decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(immersive ? current | legacyMask : current & ~legacyMask);
    }
    @Override public void onWindowFocusChanged(boolean hasFocus){
        super.onWindowFocusChanged(hasFocus);
        if(!hasFocus)cancelSplitGesture();statsReset();if(hasFocus&&statsSession!=null)statsSession.touch(statsNow());
        // Restore reading mode after returning from system UI or a dialog.
        if(hasFocus && reading && !managingLookupSources)updateReadingSystemBars(true);
    }
    private SessionPersistence sessionPersistence(){return new SessionPersistence(ResearchDatabase.get(this));}
    private void persistReadingSessions(boolean resumeOnLaunch){
        if(!sessionPersistenceReady)return;
        String active=readingSessions.active();
        boolean resume=resumeOnLaunch&&active!=null&&readingSessions.size()>0;
        sessionResumeEnabled=resume;
        try{
            SplitSessionState split=referenceKey==null?pendingSplit:new SplitSessionState(active,referenceKey,splitSideBySide,splitSwapped,splitFraction,splitLastReference,splitSync,splitSyncPaused);
            if(!sessionPersistence().save(readingSessions,resume,sessionBarOpen,split))record("Reading session snapshot commit failed");
        }catch(RuntimeException e){record("Reading session snapshot error: "+e);}
    }
    private boolean restoreReadingSessions(){
        try{
            SessionPersistence.Restored restored=sessionPersistence().restore(readingSessions,key->library.get(key).title,this::record);
            if(restored==null)return false;
            sessionBarOpen=restored.barOpen;sessionResumeEnabled=restored.resume;
            pendingSplit=restored.split;
            if(restored.needsRewrite)persistReadingSessions(restored.resume);
            renderSessionBar();
            record("Restored reading sessions: "+readingSessions.size()+", resume="+restored.resume);
            return restored.resume;
        }catch(RuntimeException e){record("Reading session restore failed: "+e);return false;}
    }
    private void sessionOpenFailed(){pendingSplit=null;sessionResumeEnabled=false;persistReadingSessions(false);}
    private void activateReadingSession(String key,String title,boolean legacy){
        int previous=readingSessions.size();
        try{title=library.get(key).title;}catch(IOException ignored){}
        readingSessions.activate(key,title,legacy);
        sessionResumeEnabled=true;
        if(previous==1&&readingSessions.size()==2)sessionBarOpen=true;
        renderSessionBar();
        persistReadingSessions(true);
    }
    private void resumeSplitWhenReady(String primary,int attempts){
        final SplitSessionState saved=pendingSplit;
        if(saved==null||!saved.primary.equals(primary)||!Objects.equals(readingSessions.active(),primary)||!alive()||!reading)return;
        if(attempts>=100){pendingSplit=null;persistReadingSessions(true);imageToast("分屏未能自动恢复，已保留书籍标签");return;}
        statsHandler.postDelayed(()->{
            if(pendingSplit!=saved||!alive()||!reading||referenceKey!=null||!Objects.equals(readingSessions.active(),primary))return;
            Runnable retry=()->resumeSplitWhenReady(primary,attempts+1);
            if(!tabsAvailable()||!hasWindowFocus()){retry.run();return;}
            if(pdfView!=null){if(pdfView.prepareTabSwitch())restoreSplitBook(saved);else retry.run();}
            else if(web!=null&&imported!=null){web.evaluateJavascript("window.portBeginSessionSwitch && window.portBeginSessionSwitch()",value->{if(pendingSplit!=saved||!reading||!alive())return;if("\"ready\"".equals(value)&&tabsAvailable()&&hasWindowFocus())restoreSplitBook(saved);else retry.run();});}
            else retry.run();
        },300);
    }
    private void restoreSplitBook(SplitSessionState saved){
        if(pendingSplit!=saved||!saved.validFor(readingSessions)||!tabsAvailable())return;
        try{BookLibrary.Entry entry=library.get(saved.reference);if(!NativeFormats.fixed(entry.format)&&!ReaderEnginePolicy.reflowable(entry.format))throw new IOException("不支持的分屏引擎");loadReferenceBook(entry);}
        catch(Exception e){pendingSplit=null;persistReadingSessions(true);imageToast("无法恢复副书，已保留书籍标签");}
    }
    private void showShelfSessions(){
        if(importing||reading||sessionSwitchPending)return;
        final List<ReadingSessions.Tab> tabs=readingSessions.list();if(tabs.isEmpty())return;
        String[] names=new String[tabs.size()];for(int i=0;i<tabs.size();i++){ReadingSessions.Tab t=tabs.get(i);names[i]=(Objects.equals(t.key,readingSessions.active())?"● ":"")+t.title;}
        shelfUi().dialog().setTitle("已打开的书籍").setItems(names,(d,w)->{sessionBarOpen=true;openReadingTab(tabs.get(w).key);}).setNegativeButton("关闭",null).show();
    }
    void showReadingTabs(UiStyle ui){if(!reading||importing||sessionSwitchPending)return;sessionBg=ui.bg;sessionFg=ui.fg;sessionBarOpen=true;persistReadingSessions(true);renderSessionBar();}
    private void refreshTabPalette(int bg,int fg){if(sessionBg==bg&&sessionFg==fg)return;sessionBg=bg;sessionFg=fg;if(sessionBarOpen)renderSessionBar();if(referenceKey!=null)renderSplitHeader();}
    private void refreshWebTabPalette(){
        if(web==null||imported==null)return;final EpubImporter.Result current=imported;
        web.evaluateJavascript("window.portReaderPalette ? {bg:window.portReaderPalette.bg,fg:window.portReaderPalette.fg}:null",v->{if(!alive()||imported!=current||(!sessionBarOpen&&referenceKey==null))return;try{JSONObject p=new JSONObject(v);refreshTabPalette(Color.parseColor(p.getString("bg")),Color.parseColor(p.getString("fg")));}catch(Exception ignored){}});
    }
    private TextView tabIcon(String icon,String label,int ink,int fill,Runnable action){
        TextView b=new TextView(this);b.setGravity(android.view.Gravity.CENTER);b.setContentDescription(label);b.setTooltipText(label);b.setPadding(0,0,0,0);b.setBackground(UiStyle.ripple(this,fill,ink,0));UiStyle.centerIcon(b,new LookupIcon(icon,dp(21),ink));b.setFocusable(true);b.setOnClickListener(v->action.run());return b;
    }
    private void renderSessionBar(){
        if(librarySessions!=null){int n=readingSessions.size();librarySessions.setText("已打开（"+n+"）");librarySessions.setVisibility(n==0?View.GONE:View.VISIBLE);}
        if(sessionBar==null)return;
        sessionBar.setVisibility(reading&&sessionBarOpen&&readingSessions.size()>0?View.VISIBLE:View.GONE);
        if(sessionBar.getVisibility()!=View.VISIBLE)return;
        int previousScroll=sessionScroll==null?0:sessionScroll.getScrollX();
        UiStyle ui=new UiStyle(this,sessionBg,sessionFg);sessionBar.setBackgroundColor(ui.bg);sessionBar.removeAllViews();
        sessionScroll=new HorizontalScrollView(this);sessionScroll.setFillViewport(false);sessionScroll.setHorizontalScrollBarEnabled(false);sessionStrip=new LinearLayout(this);sessionStrip.setGravity(android.view.Gravity.CENTER_VERTICAL);sessionScroll.addView(sessionStrip,new HorizontalScrollView.LayoutParams(-2,-1));sessionBar.addView(sessionScroll,new LinearLayout.LayoutParams(0,-1,1));
        View selected=null;
        for(ReadingSessions.Tab tab:readingSessions.list()){
            boolean active=Objects.equals(tab.key,readingSessions.active()),reference=Objects.equals(tab.key,referenceKey);int fill=active||reference?ui.surface:ui.bg;
            LinearLayout cell=new LinearLayout(this);cell.setGravity(android.view.Gravity.CENTER_VERTICAL);cell.setBackground(UiStyle.shape(this,fill,UiStyle.CONTROL_RADIUS,active||reference?ui.line:0));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-2,dp(44));cp.setMargins(dp(2),0,dp(2),0);sessionStrip.addView(cell,cp);
            TextView name=new TextView(this);name.setText(reference?"◇ "+tab.title:tab.title);name.setTextColor(ui.fg);name.setTextSize(13);name.setSingleLine(true);name.setMaxWidth(dp(148));name.setMinWidth(dp(56));name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setGravity(android.view.Gravity.CENTER_VERTICAL);name.setPadding(dp(10),0,dp(2),0);name.setContentDescription(tab.title+(active?"，当前阅读":reference?"，分屏副书":"，切换到此书"));name.setTooltipText(tab.title+"（长按管理标签）");name.setOnLongClickListener(v->{showTabActions(tab.key);return true;});name.setSelected(active);name.setFocusable(true);name.setBackground(UiStyle.ripple(this,fill,ui.fg,0));name.setOnClickListener(v->switchReadingTab(tab.key));cell.addView(name,new LinearLayout.LayoutParams(-2,-1));
            cell.addView(tabIcon("close","关闭标签页："+tab.title,ui.fg,fill,()->closeReadingTab(tab.key)),new LinearLayout.LayoutParams(dp(44),-1));if(active)selected=cell;
        }
        if(readingSessions.size()>1)sessionBar.addView(tabIcon("spread",referenceKey==null?"双书分屏":"关闭分屏",ui.fg,ui.bg,()->{if(referenceKey==null)chooseSplitBook();else closeSplitThen(()->{});}),new LinearLayout.LayoutParams(dp(44),dp(44)));
        sessionBar.addView(tabIcon("plus","从书库打开书籍",ui.fg,ui.bg,()->withSavedReader(()->showLibrary(true))),new LinearLayout.LayoutParams(dp(44),dp(44)));
        sessionBar.addView(tabIcon("collapse","隐藏标签栏",ui.fg,ui.bg,()->{sessionBarOpen=false;persistReadingSessions(sessionResumeEnabled);renderSessionBar();}),new LinearLayout.LayoutParams(dp(44),dp(44)));
        final View activeCell=selected;final HorizontalScrollView scroll=sessionScroll;if(activeCell!=null)scroll.post(()->{if(sessionScroll==scroll){int x=previousScroll;int left=activeCell.getLeft(),right=activeCell.getRight();if(left<x)x=left;else if(right>x+scroll.getWidth())x=right-scroll.getWidth();scroll.scrollTo(Math.max(0,x),0);}});
    }
    private boolean tabsAvailable(){return alive()&&!importing&&!splitClosing&&!sessionSwitchPending&&!exportReading&&!imageActionBusy&&!dictionaryImporting&&!managingLookupSources&&!crossRequestBusy&&!crossDialogOpen&&lookupPanel==null;}
    // Stage 12.3: two real renderers. The active tab keeps the primary host and its
    // existing native actions. A second, distinct tab owns a separate resource lease.
    boolean splitReading(){return referenceKey!=null;}
    boolean isReferenceReader(PdfReaderView pane){return pane!=null&&pane==referencePdf;}
    void exitFixedReader(PdfReaderView pane){if(isReferenceReader(pane))closeSplitThen(()->{});else if(referenceKey!=null)showLibrary();else onBackPressed();}
    private void chooseSplitBook(){
        if(!tabsAvailable()||!reading||referenceKey!=null)return;
        List<ReadingSessions.Tab> candidates=new ArrayList<>();
        for(ReadingSessions.Tab tab:readingSessions.list())if(SplitLayout.distinct(readingSessions.active(),tab.key))candidates.add(tab);
        if(candidates.isEmpty()){imageToast("请先打开第二本书");return;}
        String[] labels=new String[candidates.size()];for(int i=0;i<labels.length;i++)labels[i]=candidates.get(i).title;
        new UiStyle(this,sessionBg,sessionFg).dialog().setTitle("选择分屏书籍").setItems(labels,(d,w)->openSplitBook(candidates.get(w).key)).setNegativeButton("取消",null).show();
    }
    private void openSplitBook(String key){
        if(!tabsAvailable()||!reading||referenceKey!=null||!SplitLayout.distinct(readingSessions.active(),key))return;
        ReadingSessions.Tab tab=readingSessions.get(key);if(tab==null)return;
        final BookLibrary.Entry entry;try{entry=library.get(key);}catch(IOException e){imageToast("书籍已不可用");return;}
        if(!NativeFormats.fixed(entry.format)&&!ReaderEnginePolicy.reflowable(entry.format)){imageToast("该格式暂不支持分屏副书");return;}
        withSavedReader(()->loadReferenceBook(entry));
    }
    private void loadReferenceBook(BookLibrary.Entry entry){
        if(!tabsAvailable()||!reading||referenceKey!=null||!SplitLayout.distinct(readingSessions.active(),entry.key))return;
        final String primaryKey=readingSessions.active();
        warmTabs.clear();busy(true);UiStyle.TaskProgress wait=progress("正在打开分屏书籍…");
        worker.execute(()->{
            EpubImporter.Result reflow=null;FixedPageSession fixed=null;boolean handed=false;
            try{
                if(NativeFormats.fixed(entry.format)){
                    fixed="DJVU".equals(entry.format)?(entry.uri.isEmpty()?DjvuSession.open(entry.epub,getCacheDir()):DjvuSession.open(getContentResolver(),Uri.parse(entry.uri),getCacheDir())):(entry.uri.isEmpty()?PdfSession.open(entry.epub):PdfSession.open(getContentResolver(),Uri.parse(entry.uri),getCacheDir()));
                    if(!entry.key.equals(fixed.bookKey()))throw new IOException("书籍内容与标识不一致");
                }else{
                    boolean deferred=ReaderEnginePolicy.deferredRequested(entry.format,false);
                    ReaderDiskCache.Source source=()->entry.uri.isEmpty()?new FileInputStream(entry.epub):getContentResolver().openInputStream(Uri.parse(entry.uri));
                    reflow=new ReaderDiskCache(getCacheDir()).open(entry.key,entry.format,entry.title,source,in->deferred?bookAccess.parsePreviewEpub(in):bookAccess.parseStream(in,entry.title,entry.format),this::record,deferred);
                    if(!entry.key.equals(reflow.key))throw new IOException("书籍内容与标识不一致");
                    requireFlowBook(reflow);
                }
                final EpubImporter.Result book=reflow;final FixedPageSession pages=fixed;final int count=pages==null?0:pages.count();library.touch(entry);
                runOnUiThread(()->{
                    if(!alive()||!reading||!Objects.equals(primaryKey,readingSessions.active())||referenceKey!=null){if(book!=null)book.close();if(pages!=null)pages.close();if(alive()){busy(false);wait.dismiss();}return;}
                    busy(false);wait.dismiss();
                    try{attachReferencePane(entry,book,pages,count);}catch(RuntimeException|OutOfMemoryError ex){record("Split attach: "+ex);boolean fixedOwned=referencePdf!=null;boolean bookOwned=referenceBook==book;disposeReferencePane();if(pages!=null&&!fixedOwned)worker.execute(pages::close);if(book!=null&&!bookOwned)book.close();imageToast("无法建立分屏，请尝试较小的书籍");}
                });handed=true;
            }catch(Exception|OutOfMemoryError ex){record("Split open: "+ex);String message=ex.getMessage()==null?"可用内存不足或无法读取书籍":ex.getMessage();runOnUiThread(()->{if(!alive())return;busy(false);wait.dismiss();pendingSplit=null;persistReadingSessions(sessionResumeEnabled);new UiStyle(this,sessionBg,sessionFg).dialog().setTitle("无法打开分屏书籍").setMessage(message).setPositiveButton("关闭",null).show();});}
            finally{if(!handed){if(reflow!=null)reflow.close();if(fixed!=null)fixed.close();}}
        });
    }
    private void attachReferencePane(BookLibrary.Entry entry,EpubImporter.Result book,FixedPageSession pages,int count){
        referenceKey=entry.key;referenceTitle=entry.title;referenceBook=book;splitFraction=.5f;splitSwapped=false;splitLastReference=false;
        splitSideBySide=SplitLayout.sideBySide(readerContent.getWidth(),readerContent.getHeight());splitSync=false;splitSyncPaused=false;
        SplitSessionState restored=pendingSplit;pendingSplit=null;
        if(restored!=null&&restored.primary.equals(readingSessions.active())&&restored.reference.equals(entry.key)){splitSideBySide=restored.sideBySide;splitSwapped=restored.swapped;splitFraction=restored.fraction;splitSync=restored.sync;splitSyncPaused=restored.syncPaused;}
        textSync=readSyncAnchor();if(textSync==null){splitSync=false;splitSyncPaused=false;}
        cancelSplitGesture();
        referencePane=new LinearLayout(this);referencePane.setOrientation(LinearLayout.VERTICAL);
        if(pages!=null){referencePdf=new PdfReaderView(this,pages,entry.key,entry.title,count,worker);referencePane.addView(referencePdf,new LinearLayout.LayoutParams(-1,0,1));}
        else{
            WebView pane=new WebView(this);referenceWeb=pane;pane.setBackgroundColor(sessionBg);configureReaderWeb(pane);referenceRecords=new ReaderRecordBridge(ResearchDatabase.get(this));pane.addJavascriptInterface(referenceRecords,"ShuhengRecords");
            pane.setWebChromeClient(new WebChromeClient(){@Override public boolean onConsoleMessage(ConsoleMessage m){record("Split "+m.messageLevel()+" "+m.message()+" @"+m.lineNumber());return true;}});
            pane.setWebViewClient(new WebViewClient(){
                @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){return readerResponse(r,book);}
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){
                    Uri u=r.getUrl();if(!r.isForMainFrame())return !ReaderResources.allowedReaderSubframe(u);if(!local(u))return true;
                    if(referenceWeb!=pane||splitClosing)return true;
                    String path=u.getPath();
                    if("/__library__".equals(path)){closeSplitThen(()->{});return true;}
                    if("/__reading_tabs__".equals(path)){showReadingTabs(new UiStyle(MainActivity.this,sessionBg,sessionFg));return true;}
                    if("/__color_management__".equals(path)){if(!importing&&!exportReading)showColorManagement(pane);return true;}
                    if("/__screen_direction__".equals(path)){chooseScreenOrientation(readerUi(u));return true;}
                    if("/__collect_quote__".equals(path)){collectQuote(pane,book);return true;}
                    if("/__copy_text__".equals(path)){copyPaneText(pane,book,true);return true;}
                    if("/__local_lookup__".equals(path)||"/__lookup__".equals(path)){openLookup("/__lookup__".equals(path)?u.getQueryParameter("url"):null,pane,book);return true;}
                    if("/__manage_lookup__".equals(path)){manageLookupSources(pane,book);return true;}
                    if("/__export_highlights__".equals(path)){beginHighlightExport(pane,book);return true;}
                    if("/__cross_search__".equals(path)){requestReaderCrossSearch(pane,book);return true;}
                    if("/__image_action__".equals(path)){imageAction(u.getQueryParameter("action"),u.getQueryParameter("path"),pane,book);return true;}
                    // Unhandled routes must never fall through to the primary reader.
                    if(path!=null&&path.startsWith("/__")){imageToast("请将此书切换为单书阅读后使用该功能");return true;}
                    return !("/continuous-reader".equals(path)&&entry.key.equals(u.getQueryParameter("book")));
                }
                @Override public void onPageFinished(WebView v,String url){if(referenceWeb==v)publishPaneSummary(v,book);}
                @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){record("Split WebView error "+r.getUrl()+" "+e.getDescription());}
                @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                    if(referenceWeb==v){if(referenceRecords!=null)referenceRecords.revoke();if(lookupReader==v)closeLookup();referenceWeb=null;if(v.getParent() instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);v.destroy();statsHandler.post(()->{if(referenceKey!=null&&referenceWeb==null&&alive()){disposeReferencePane();imageToast("副书渲染进程已退出，已恢复单书阅读");}});}
                    return true;
                }
            });
            referencePane.addView(pane,new LinearLayout.LayoutParams(-1,0,1));
        }
        splitDivider=new FrameLayout(this);splitDivider.setContentDescription("拖动调整分屏比例，轻触恢复等宽");splitDivider.setFocusable(true);
        View line=new View(this);line.setBackgroundColor(new UiStyle(this,sessionBg,sessionFg).line);((FrameLayout)splitDivider).addView(line,new FrameLayout.LayoutParams(dp(2),-1,android.view.Gravity.CENTER));
        splitDivider.setBackgroundColor(new UiStyle(this,sessionBg,sessionFg).field);
        splitDivider.setOnClickListener(v->requestSplitFraction(.5f));
        splitDivider.setOnTouchListener(new View.OnTouchListener(){float start,original,preview;boolean moved,dragging;
            @Override public boolean onTouch(View v,android.view.MotionEvent e){int a=e.getActionMasked();float point=splitSideBySide?e.getRawX():e.getRawY();
                if(a==android.view.MotionEvent.ACTION_DOWN){if(splitClosing)return false;splitDragging=true;statsReset();cancelSplitGesture();++splitResizeSerial;start=point;original=preview=splitFraction;moved=false;dragging=true;v.getParent().requestDisallowInterceptTouchEvent(true);return true;}
                if(!dragging)return true;
                if(a==android.view.MotionEvent.ACTION_MOVE){if(Math.abs(point-start)>dp(3))moved=true;if(moved){preview=SplitLayout.drag(original,point-start,splitAvailable(),dp(100));showSplitDragGuide(preview);}return true;}
                if(a==android.view.MotionEvent.ACTION_UP){dragging=false;splitDragging=false;statsReset();v.getParent().requestDisallowInterceptTouchEvent(false);clearSplitDragGuide();if(moved){preview=SplitLayout.drag(original,point-start,splitAvailable(),dp(100));requestSplitFraction(preview);}else v.performClick();return true;}
                if(a==android.view.MotionEvent.ACTION_CANCEL||a==android.view.MotionEvent.ACTION_POINTER_DOWN){dragging=false;splitDragging=false;statsReset();v.getParent().requestDisallowInterceptTouchEvent(false);clearSplitDragGuide();return true;}return true;
            }});
        splitHeader.setVisibility(View.VISIBLE);if(restored==null)sessionBarOpen=true;arrangeSplit();
        if(!canSync()){splitSync=false;splitSyncPaused=false;}
        if(imported!=null&&web!=null)web.evaluateJavascript("window.portSplitReading=true",null);
        setSplitActive(restored!=null&&restored.activeReference);renderSplitHeader();renderSessionBar();persistReadingSessions(true);statsReset();
        if(referencePdf!=null)referencePdf.start();else referenceWeb.loadUrl(HOME+"continuous-reader?book="+Uri.encode(entry.key)+"&splitReference=1&recordLease="+referenceRecords.bind(entry.key)+appColorQuery());
    }
    private int splitAvailable(){return Math.max(0,(splitSideBySide?readerContent.getWidth():readerContent.getHeight())-dp(12));}
    private LinearLayout.LayoutParams splitPaneParams(float weight){return splitSideBySide?new LinearLayout.LayoutParams(0,-1,weight):new LinearLayout.LayoutParams(-1,0,weight);}
    private void clearSplitDragGuide(){if(splitDragGuide!=null){if(readerContent!=null)readerContent.getOverlay().remove(splitDragGuide);splitDragGuide=null;}}
    private void showSplitDragGuide(float fraction){
        if(readerContent==null||referencePane==null)return;
        if(splitDragGuide==null){splitDragGuide=new android.graphics.drawable.ColorDrawable(new UiStyle(this,sessionBg,sessionFg).fg);readerContent.getOverlay().add(splitDragGuide);}
        int center=Math.round(splitAvailable()*fraction)+dp(6),half=Math.max(1,dp(2));
        if(splitSideBySide)splitDragGuide.setBounds(center-half,0,center+half,readerContent.getHeight());
        else splitDragGuide.setBounds(0,center-half,readerContent.getWidth(),center+half);
        readerContent.invalidate();
    }
    private void requestSplitFraction(float fraction){
        if(referencePane==null||splitClosing||!alive())return;
        cancelSplitGesture();statsReset();
        final float target=SplitLayout.clamp(fraction,splitAvailable(),dp(100));
        final int revision=++splitResizeSerial;final View pane=referencePane;final boolean horizontal=splitSideBySide;
        if(Math.abs(target-splitFraction)<.0001f)return;
        final List<WebView> readers=new ArrayList<>();if(web!=null&&imported!=null)readers.add(web);if(referenceWeb!=null)readers.add(referenceWeb);
        final int[] remaining={readers.size()};final boolean[] ready={true};
        Runnable apply=()->{if(revision!=splitResizeSerial||referencePane!=pane||splitClosing||!alive()||splitSideBySide!=horizontal)return;++splitResizeSerial;if(!ready[0]){imageToast("阅读位置尚未稳定，请稍后调整分屏");return;}splitFraction=target;updateSplitWeights();persistReadingSessions(sessionResumeEnabled);};
        if(readers.isEmpty()){apply.run();return;}
        // Snapshot both readers before issuing the single actual layout change.
        for(WebView reader:readers){try{reader.evaluateJavascript("!window.portCaptureViewportAnchor || window.portCaptureViewportAnchor()",value->{if(revision!=splitResizeSerial)return;ready[0]&="true".equals(value);if(--remaining[0]==0)apply.run();});}catch(RuntimeException ex){ready[0]=false;if(--remaining[0]==0)apply.run();}}
        statsHandler.postDelayed(()->{if(revision==splitResizeSerial){ready[0]=false;apply.run();}},1000);
    }
    private void updateSplitWeights(){
        if(referenceKey==null||referencePane==null||splitAvailable()<=0)return;
        float f=SplitLayout.clamp(splitFraction,splitAvailable(),dp(100));splitFraction=f;
        primaryPane.setLayoutParams(splitPaneParams(splitSwapped?1-f:f));referencePane.setLayoutParams(splitPaneParams(splitSwapped?f:1-f));
    }
    private void arrangeSplit(){
        if(referencePane==null)return;
        ++splitResizeSerial;clearSplitDragGuide();cancelSplitGesture();statsReset();
        readerContent.removeAllViews();readerContent.setOrientation(splitSideBySide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        readerContent.addView(splitSwapped?referencePane:primaryPane,splitPaneParams(splitFraction));
        readerContent.addView(splitDivider,splitSideBySide?new LinearLayout.LayoutParams(dp(12),-1):new LinearLayout.LayoutParams(-1,dp(12)));
        ((FrameLayout)splitDivider).getChildAt(0).setLayoutParams(new FrameLayout.LayoutParams(splitSideBySide?dp(2):-1,splitSideBySide?-1:dp(2),android.view.Gravity.CENTER));
        readerContent.addView(splitSwapped?primaryPane:referencePane,splitPaneParams(1-splitFraction));updateSplitWeights();
    }
    private void renderSplitHeader(){
        if(referenceKey==null||splitHeader==null)return;
        UiStyle ui=new UiStyle(this,sessionBg,sessionFg);splitHeader.setBackgroundColor(ui.bg);splitHeader.removeAllViews();if(splitDivider!=null){splitDivider.setBackgroundColor(ui.field);((FrameLayout)splitDivider).getChildAt(0).setBackgroundColor(ui.line);}
        TextView title=new TextView(this);title.setText("阅读："+(splitLastReference?referenceTitle:(readingSessions.get(readingSessions.active())==null?"主书":readingSessions.get(readingSessions.active()).title)));title.setTextColor(ui.fg);title.setTextSize(13);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setPadding(dp(10),0,0,0);title.setTooltipText(title.getText());title.setGravity(android.view.Gravity.CENTER_VERTICAL);splitHeader.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        splitHeader.addView(tabIcon("orientation",splitSideBySide?"改为上下分屏":"改为左右分屏",ui.fg,ui.bg,()->{if(!tabsAvailable())return;flushReferencePosition();if(imported!=null&&web!=null)web.evaluateJavascript("window.portFlowFlushPosition && window.portFlowFlushPosition()",null);splitSideBySide=!splitSideBySide;splitFraction=.5f;arrangeSplit();renderSplitHeader();persistReadingSessions(sessionResumeEnabled);}),new LinearLayout.LayoutParams(dp(44),dp(44)));
        splitHeader.addView(tabIcon("refresh","交换两侧书籍",ui.fg,ui.bg,()->{if(!tabsAvailable())return;splitSwapped=!splitSwapped;arrangeSplit();persistReadingSessions(sessionResumeEnabled);}),new LinearLayout.LayoutParams(dp(44),dp(44)));
        if(canSync())splitHeader.addView(tabIcon(splitSyncPaused?"follow_pause":splitSync?"follow_on":"follow_off",splitSyncPaused?"同步阅读（已暂停）":splitSync?"同步阅读":"设置同步范围并开启同步",ui.fg,splitSync?ui.surface:ui.bg,this::toggleTextSync),new LinearLayout.LayoutParams(dp(44),dp(44)));
        if(imported!=null||referenceBook!=null)splitHeader.addView(tabIcon("search","书籍联动检索",ui.fg,ui.bg,this::openSplitBookLookup),new LinearLayout.LayoutParams(dp(44),dp(44)));
        splitHeader.addView(tabIcon("expand","单独阅读副书",ui.fg,ui.bg,()->{if(!tabsAvailable())return;String key=referenceKey;switchReadingTab(key);}),new LinearLayout.LayoutParams(dp(44),dp(44)));
        splitHeader.addView(tabIcon("close","关闭分屏，保留两本书的标签",ui.fg,ui.bg,()->closeSplitThen(()->{})),new LinearLayout.LayoutParams(dp(44),dp(44)));
    }
    private void flushReferencePosition(){
        if(referencePdf!=null)referencePdf.saveState();
        if(referenceWeb!=null)referenceWeb.evaluateJavascript("window.portFlowFlushPosition && window.portFlowFlushPosition()",null);
    }
    private void closeSplitThen(Runnable after){
        if(referenceKey==null){after.run();return;}
        if(splitClosing||!alive()||importing||sessionSwitchPending||exportReading||imageActionBusy||dictionaryImporting||crossRequestBusy||crossDialogOpen||managingLookupSources||lookupPanel!=null)return;
        if(referencePdf!=null){if(!referencePdf.prepareTabSwitch()){imageToast("请先完成副书的加载或标注操作");return;}disposeReferencePane();after.run();return;}
        final WebView pane=referenceWeb;if(pane==null){disposeReferencePane();after.run();return;}
        splitClosing=true;final int serial=++splitCloseSerial;
        final long deadline=android.os.SystemClock.uptimeMillis()+4000;
        requestReferenceExit(pane,after,serial,deadline);
        statsHandler.postDelayed(()->{if(referenceExitCurrent(pane,serial)){splitClosing=false;splitCloseSerial++;confirmReferenceExit(pane,after,"timeout");}},4200);
    }
    private boolean referenceExitCurrent(WebView pane,int serial){return alive()&&referenceWeb==pane&&serial==splitCloseSerial&&splitClosing;}
    private void requestReferenceExit(WebView pane,Runnable after,int serial,long deadline){
        if(!referenceExitCurrent(pane,serial))return;
        pane.evaluateJavascript("window.portPrepareReferenceExit ? window.portPrepareReferenceExit() : 'unavailable'",value->{
            if(!referenceExitCurrent(pane,serial))return;
            String reason;
            try{Object parsed=value==null?null:new org.json.JSONTokener(value).nextValue();reason=parsed instanceof String?(String)parsed:"unavailable";}catch(org.json.JSONException e){reason="unavailable";}
            if("ready".equals(reason)){splitClosing=false;disposeReferencePane();after.run();return;}
            if(("loading".equals(reason)||"anchor".equals(reason)||"unavailable".equals(reason))&&android.os.SystemClock.uptimeMillis()<deadline){
                statsHandler.postDelayed(()->requestReferenceExit(pane,after,serial,deadline),150);return;
            }
            splitClosing=false;splitCloseSerial++;
            if("panel".equals(reason)||"ink".equals(reason)){record("Split close blocked: "+reason);imageToast("ink".equals(reason)?"请先完成并退出副书手写批注":"请先保存或关闭副书当前面板");return;}
            confirmReferenceExit(pane,after,reason);
        });
    }
    private void confirmReferenceExit(WebView pane,Runnable after,String reason){
        if(referenceWeb!=pane||!alive())return;
        record("Split close position not confirmed: "+reason);
        String detail;
        switch(reason){
            case "loading":detail="副书仍在加载章节或恢复阅读位置。";break;
            case "anchor":detail="副书当前没有可用的正文位置，请滚动到已加载的正文后重试。";break;
            case "storage":detail="副书阅读记录保存失败，请检查记录容量或存储状态。";break;
            case "timeout":detail="副书保存位置的响应超时。";break;
            default:detail="副书阅读引擎尚未返回有效状态。";
        }
        new UiStyle(this,sessionBg,sessionFg).dialog().setTitle("未能确认副书位置").setMessage(detail+"\n可以取消后重试，或关闭分屏并保留上一次已保存的阅读记录；最近位置及未完成操作可能无法恢复。").setNegativeButton("取消",null).setPositiveButton("关闭分屏",(d,w)->{if(referenceWeb==pane){disposeReferencePane();after.run();}}).show();
    }
    private void disposeReferencePane(){
        ++splitResizeSerial;clearSplitDragGuide();cancelSplitGesture();splitDragging=false;
        if(referenceKey==null&&referenceBook==null&&referenceWeb==null&&referencePdf==null)return;
        splitClosing=false;splitCloseSerial++;splitLastReference=false;splitSync=false;splitSyncPaused=false;textSync=null;pendingSplit=null;
        if(lookupReader!=null&&lookupReader==referenceWeb)closeLookup();
        if(referencePdf!=null){referencePdf.close();referencePdf=null;}
        if(referenceRecords!=null){referenceRecords.revoke();referenceRecords=null;}
        if(referenceWeb!=null){referenceWeb.stopLoading();if(referenceWeb.getParent() instanceof ViewGroup)((ViewGroup)referenceWeb.getParent()).removeView(referenceWeb);referenceWeb.destroy();referenceWeb=null;}
        if(referenceBook!=null){referenceBook.close();referenceBook=null;}
        referenceKey=null;referenceTitle=null;referencePane=null;splitDivider=null;
        if(readerContent!=null){readerContent.removeAllViews();readerContent.setOrientation(LinearLayout.HORIZONTAL);readerContent.addView(primaryPane,new LinearLayout.LayoutParams(-1,-1));}
        if(splitHeader!=null){splitHeader.removeAllViews();splitHeader.setVisibility(View.GONE);}
        if(alive()&&sessionPersistenceReady)setSplitActive(false);statsReset();if(statsSession!=null)statsSession.touch(statsNow());
        if(web!=null&&imported!=null&&alive()){web.evaluateJavascript("window.portSplitReading=false",null);publishSessionReadingSummary();}
        if(alive()){renderSessionBar();persistReadingSessions(sessionResumeEnabled);}
    }
    private void showTabActions(String key){
        if(!tabsAvailable()||!reading)return;ReadingSessions.Tab tab=readingSessions.get(key);if(tab==null)return;
        List<ReadingSessions.Tab> tabs=readingSessions.list();int at=tabs.indexOf(tab);
        List<String> labels=new ArrayList<>();List<Runnable> actions=new ArrayList<>();
        if(referenceKey==null&&!Objects.equals(key,readingSessions.active())){labels.add("与当前书分屏");actions.add(()->openSplitBook(key));}
        if(at>0){labels.add("向左移动");actions.add(()->{readingSessions.move(key,-1);persistReadingSessions(sessionResumeEnabled);renderSessionBar();});}
        if(at+1<tabs.size()){labels.add("向右移动");actions.add(()->{readingSessions.move(key,1);persistReadingSessions(sessionResumeEnabled);renderSessionBar();});}
        if(tabs.size()>1&&Objects.equals(key,readingSessions.active())){labels.add("关闭其他标签");actions.add(()->confirmCloseOtherTabs(key));}
        labels.add("关闭此标签");actions.add(()->closeReadingTab(key));
        new UiStyle(this,sessionBg,sessionFg).dialog().setTitle(tab.title).setItems(labels.toArray(new String[0]),(d,w)->{if(tabsAvailable()&&readingSessions.get(key)!=null)actions.get(w).run();}).setNegativeButton("取消",null).show();
    }
    private void confirmCloseOtherTabs(String keep){
        // Only close others from the active tab; when invoked on a dormant tab, first switch normally.
        if(!Objects.equals(keep,readingSessions.active())){imageToast("请先切换到要保留的书籍");return;}
        new UiStyle(this,sessionBg,sessionFg).dialog().setTitle("关闭其他标签？").setMessage("书籍及阅读记录将保留。").setNegativeButton("取消",null).setPositiveButton("关闭",(d,w)->{
            if(!tabsAvailable()||!Objects.equals(keep,readingSessions.active()))return;
            Runnable remove=()->{for(String key:readingSessions.others(keep)){readingSessions.remove(key);tabStats.remove(key);warmTabs.remove(key);}persistReadingSessions(sessionResumeEnabled);renderSessionBar();};
            if(referenceKey!=null)closeSplitThen(remove);else remove.run();
        }).show();
    }
    private void openReadingTab(String key){
        ReadingSessions.Tab t=readingSessions.get(key);if(t==null)return;
        if(!reading){sessionResumeEnabled=true;persistReadingSessions(true);}
        try{BookLibrary.Entry e=library.get(key);openStored(e,null,null,false,null);}catch(IOException e){sessionResumeEnabled=false;persistReadingSessions(false);imageToast("书籍已不可用，请在书库中重新定位");}
    }
    private void switchReadingTab(String key){if(!tabsAvailable()||!reading||Objects.equals(key,readingSessions.active()))return;withSavedReader(()->openReadingTab(key));}
    private void closeReadingTab(String key){
        if(!tabsAvailable()||readingSessions.get(key)==null)return;
        if(referenceKey!=null&&Objects.equals(referenceKey,key)){closeSplitThen(()->closeReadingTab(key));return;}
        if(!Objects.equals(key,readingSessions.active())){readingSessions.remove(key);tabStats.remove(key);warmTabs.remove(key);persistReadingSessions(sessionResumeEnabled);renderSessionBar();return;}
        withSavedReader(()->{readingSessions.remove(key);tabStats.remove(key);String next=readingSessions.active();showLibrary(false,next==null);if(next!=null)openReadingTab(next);else sessionBarOpen=false;});
    }
    private void withSavedReader(Runnable action){
        if(!tabsAvailable()||!reading)return;
        final Runnable next=referenceKey==null?action:()->closeSplitThen(action);
        if(pdfView!=null){if(!pdfView.prepareTabSwitch()){imageToast("请先完成当前阅读操作");return;}next.run();return;}
        final EpubImporter.Result current=imported;if(current==null||web==null)return;
        sessionSwitchPending=true;statsReset();final int serial=++sessionSwitchSerial;
        web.evaluateJavascript("window.portBeginSessionSwitch ? window.portBeginSessionSwitch() : 'blocked'",v->{
            if(!alive()||!sessionSwitchPending||sessionSwitchSerial!=serial)return;
            sessionSwitchPending=false;if(imported!=current||!reading)return;
            if("\"ready\"".equals(v))next.run();else imageToast("请先完成当前阅读操作，或待正文加载后重试");
        });
        statsHandler.postDelayed(()->{if(sessionSwitchPending&&sessionSwitchSerial==serial){sessionSwitchPending=false;sessionSwitchSerial++;imageToast("保存阅读位置超时，请重试");}},2500);
    }
    private void closeImported(){if(primaryRecords!=null)primaryRecords.revoke();EpubImporter.Result previous=imported;imported=null;if(previous!=null)previous.close();}
    private void parkImported(String nextKey){
        if(primaryRecords!=null)primaryRecords.revoke();EpubImporter.Result previous=imported;imported=null;if(previous==null)return;
        // Only verified disk-backed EPUB leases; one slot, bounded metadata and route count.
        boolean eligible=previous.verifiedRaw!=null&&!previous.key.equals(nextKey)&&readingSessions.get(previous.key)!=null&&previous.routes.size()<=4096;
        if(eligible){try{eligible="EPUB".equals(library.get(previous.key).format);}catch(IOException ex){eligible=false;}}
        long mem=0;if(eligible)for(EpubImporter.Resource r:previous.routes.values()){EpubImporter.Resource source=r.cacheSource();if(source.bytes!=null){mem+=source.size;if(mem>8L*1024*1024){eligible=false;break;}}}
        if(eligible)warmTabs.put(previous.key,previous);else previous.close();
    }
    private void trimReaderMemory(){warmTabs.clear();coverCache.clear();if(pdfView!=null)pdfView.trimMemory();if(referencePdf!=null)referencePdf.trimMemory();}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)trimReaderMemory();}
    @Override public void onLowMemory(){super.onLowMemory();trimReaderMemory();}
    private void showLibrary(){showLibrary(false);}
    private void showLibrary(boolean forceBooks){showLibrary(forceBooks,true);}
    private void showLibrary(boolean forceBooks,boolean refreshResearch){
        if(importing||sessionSwitchPending||splitClosing)return;
        if(referenceKey!=null){closeSplitThen(()->showLibrary(forceBooks,refreshResearch));return;}
        closeManagement();
        pendingSplit=null;if(sessionPersistenceReady)persistReadingSessions(sessionResumeEnabled);
        warmTabs.clear();statsStop();pendingCrossHit=null;pendingCrossKey=null;crossOrigins.clear();
        closeLookup();closePdf();reading=false;updateReadingSystemBars(false);readerView.setVisibility(View.GONE);libraryView.setVisibility(View.VISIBLE);if(forceBooks)showBooksHome();
        if(web!=null){web.stopLoading();web.loadUrl("about:blank");} closeImported();refreshLibrary();
        if(shelfThemeDirty){shelfThemeDirty=false;persistReadingSessions(false);recreate();return;}
        if(!forceBooks&&refreshResearch){if(shelfCorpusContent!=null)loadCorpusPage(activeCorpusId);else if(shelfQuoteContent!=null){busy(true);quoteTask(()->quoteSnapshot(),snapshot->{busy(false);if(!reading)renderQuotes(snapshot);},()->busy(false));}}
    }
    private void displayBook(EpubImporter.Result book){displayBook(book,null);}
    private void displayBook(EpubImporter.Result book,String flowPosition){
        try{requireFlowBook(book);}catch(Exception ex){book.close();pendingCrossHit=null;pendingCrossKey=null;sessionOpenFailed();shelfUi().dialog().setTitle("无法打开书籍").setMessage(ex.getMessage()).setPositiveButton("关闭",null).show();return;}
        closeLookup();closePdf();web.setVisibility(View.VISIBLE);web.stopLoading();parkImported(book.key);imported=book;statsStart(book);reading=true;libraryView.setVisibility(View.GONE);readerView.setVisibility(View.VISIBLE);updateReadingSystemBars(true);
        String destination=HOME+"continuous-reader?book="+Uri.encode(book.key)+"&recordLease="+primaryRecords.bind(book.key)+appColorQuery();
        if(statsSession!=null)statsSession.flowText=true;
        if(flowPosition!=null)destination+="&flowReturn="+Uri.encode(flowPosition);
        if(!crossOrigins.isEmpty())destination+="&crossBack=1";
        activateReadingSession(book.key,book.title,false);
        web.loadUrl(destination);resumeSplitWhenReady(book.key,0);
    }
    private static void requireFlowBook(EpubImporter.Result book)throws Exception{
        JSONObject m=new JSONArray(new String(book.routes.get("/manifest").read(),StandardCharsets.UTF_8)).getJSONObject(0);
        if(!ReaderEnginePolicy.reflowable(m.optString("book_format")))throw new IOException("该格式暂不支持可重排阅读");
        if(!ReaderEnginePolicy.compatible(m.optBoolean("is_comic"),m.optString("page_progression_direction"),m.optBoolean("has_maths"),m.optBoolean("has_smil")))throw new IOException("本书包含暂不支持的特殊排版或同步媒体。原书及阅读记录已保留。");
        if(!flowManifestCompatible(m))throw new IOException("本书包含超出连续阅读安全限制的章节。原书及阅读记录已保留。");
    }
    private static boolean flowManifestCompatible(JSONObject manifest){
        JSONArray spine=manifest.optJSONArray("spine");JSONObject files=manifest.optJSONObject("files");
        if(spine==null||spine.length()==0||files==null)return false;
        for(int i=0;i<spine.length();i++){JSONObject chapter=files.optJSONObject(spine.optString(i));if(chapter==null||!ReaderEnginePolicy.chapterCompatible(chapter.optBoolean("is_html"),chapter.optBoolean("is_virtualized"),chapter.optLong("size",-1)))return false;}
        return true;
    }
    private void restoreStartupSession(){
        boolean resumeSession=restoreReadingSessions();
        if(resumeSession){String active=readingSessions.active();if(active!=null)openReadingTab(active);}
    }
    private void closePdf(){if(pdfView!=null){pdfView.close();primaryPane.removeView(pdfView);pdfView=null;}if(web!=null)web.setVisibility(View.VISIBLE);}
    private void openPdf(BookLibrary.Entry entry){openPdf(entry,-1);}
    private void openPdf(BookLibrary.Entry entry,int quotePage){openPdf(entry,quotePage,null,false,null);}
    private void openPdf(BookLibrary.Entry entry,int quotePage,CrossOrigin origin,boolean returning,LibraryTextIndex.Hit hit){
        busy(true);UiStyle.TaskProgress dialog=progress("正在校验并打开 "+entry.format+"…");worker.execute(()->{FixedPageSession session=null;boolean handoff=false;try{
            session="DJVU".equals(entry.format)?(entry.uri.isEmpty()?DjvuSession.open(entry.epub,getCacheDir()):DjvuSession.open(getContentResolver(),Uri.parse(entry.uri),getCacheDir())):(entry.uri.isEmpty()?PdfSession.open(entry.epub):PdfSession.open(getContentResolver(),Uri.parse(entry.uri),getCacheDir()));
            if(!session.bookKey().equals(entry.key))throw new IOException("书籍内容与标识不一致");
            final int count=session.count();final FixedPageSession active=session;
            library.touch(entry);
            runOnUiThread(()->{if(!alive()){active.close();return;}busy(false);dialog.dismiss();closeLookup();closePdf();web.stopLoading();web.loadUrl("about:blank");web.setVisibility(View.GONE);warmTabs.clear();closeImported();
                if(returning&&!crossOrigins.isEmpty())crossOrigins.removeLast();if(origin==null&&!returning&&!Objects.equals(readingSessions.active(),entry.key))crossOrigins.clear();if(origin!=null&&!entry.key.equals(origin.key)){if(crossOrigins.size()>=16)crossOrigins.removeFirst();crossOrigins.addLast(origin);}
                pdfView=new PdfReaderView(this,active,entry.key,entry.title,count,worker);primaryPane.addView(pdfView,new LinearLayout.LayoutParams(-1,0,1));statsStart(entry.key,true,0,0);reading=true;libraryView.setVisibility(View.GONE);readerView.setVisibility(View.VISIBLE);updateReadingSystemBars(true);activateReadingSession(entry.key,entry.title,false);refreshTabPalette(pdfView.ui().bg,pdfView.ui().fg);if(quotePage>=0){if(quotePage<count)pdfView.jumpToQuotePage(quotePage);else imageToast("引文原页不存在");}pdfView.start();if(hit!=null)pdfView.showSearchMatch(hit);resumeSplitWhenReady(entry.key,0);});handoff=true;
        }catch(Exception ex){if(entry.uri.isEmpty())runOnUiThread(()->{if(!alive())return;sessionOpenFailed();reportFailure(dialog,"无法打开 "+entry.format,ex);});else runOnUiThread(()->{if(!alive())return;sessionOpenFailed();busy(false);dialog.dismiss();shelfUi().dialog().setTitle("无法打开引用 "+entry.format).setMessage(String.valueOf(ex.getMessage())).setNegativeButton("取消",null).setPositiveButton("重新定位",(d,w)->{relinkKey=entry.key;pick(RELINK);}).show();});}finally{if(!handoff&&session!=null)session.close();}});
    }
    private void styleShelfButton(Button button,int fill,int textColor,int lineColor){
        UiStyle.button(button,fill,textColor,lineColor);
    }
    private void chooseCrossSearchBooks(List<BookLibrary.Entry> source,Set<String> initialSelection,int bg,int fg,int line,int muted,int field,java.util.function.Consumer<LinkedHashSet<String>> onDone){
        chooseBookReferences("选择检索书籍",source,initialSelection,bg,fg,line,muted,field,onDone);
    }
    private void chooseBookReferences(String heading,List<BookLibrary.Entry> source,Set<String> initialSelection,int bg,int fg,int line,int muted,int field,java.util.function.Consumer<LinkedHashSet<String>> onDone){
        if(source.isEmpty()){imageToast("当前没有可选择的书籍");return;}
        android.app.Dialog dialog=new android.app.Dialog(this);dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(14),dp(12),dp(14),dp(12));panel.setBackgroundColor(bg);
        LinearLayout header=new LinearLayout(this);header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView title=shelfText(heading,17,fg);title.setTypeface(null,android.graphics.Typeface.BOLD);header.addView(title,new LinearLayout.LayoutParams(0,dp(48),1));
        Button close=shelfButton("",false);close.setContentDescription("关闭");close.setTooltipText("关闭");styleShelfButton(close,bg,fg,0);UiStyle.centerIcon(close,new LookupIcon("close",dp(22),fg));header.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));panel.addView(header);close.setOnClickListener(v->dialog.dismiss());
        EditText filter=new EditText(this);filter.setSingleLine(true);filter.setHint("筛选书名或作者");filter.setTextColor(fg);filter.setHintTextColor(muted);filter.setBackground(shelfShape(field,UiStyle.CONTROL_RADIUS,line));filter.setPadding(dp(12),0,dp(12),0);panel.addView(filter,new LinearLayout.LayoutParams(-1,dp(48)));
        TextView summary=shelfText("",13,muted);summary.setPadding(0,dp(8),0,dp(8));panel.addView(summary);
        LinearLayout commands=new LinearLayout(this);commands.setOrientation(LinearLayout.HORIZONTAL);
        Button all=shelfButton("全选当前列表",false),clear=shelfButton("清空",false),done=shelfButton("完成",true);
        for(Button button:new Button[]{all,clear,done})styleShelfButton(button,button==done?fg:field,button==done?bg:fg,0);
        commands.addView(all,new LinearLayout.LayoutParams(0,dp(44),1));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,dp(44),1);cp.leftMargin=dp(8);commands.addView(clear,cp);LinearLayout.LayoutParams dpLp=new LinearLayout.LayoutParams(0,dp(44),1);dpLp.leftMargin=dp(8);commands.addView(done,dpLp);panel.addView(commands);
        ListView list=new ListView(this);list.setDivider(new android.graphics.drawable.ColorDrawable(line));list.setDividerHeight(dp(1));list.setSelector(UiStyle.ripple(this,Color.TRANSPARENT,fg,0));panel.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        final LinkedHashSet<String> selected=new LinkedHashSet<>(initialSelection);final List<BookLibrary.Entry> visible=new ArrayList<>(source);
        final Runnable[] update=new Runnable[1];
        BaseAdapter adapter=new BaseAdapter(){
            @Override public int getCount(){return visible.size();}
            @Override public Object getItem(int position){return visible.get(position);} 
            @Override public long getItemId(int position){return position;}
            @Override public View getView(int position,View convertView,ViewGroup parent){
                BookLibrary.Entry entry=visible.get(position);
                LinearLayout row=new LinearLayout(MainActivity.this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(android.view.Gravity.CENTER_VERTICAL);row.setPadding(dp(10),dp(10),dp(10),dp(10));
                boolean opened=reading&&((imported!=null&&entry.key.equals(imported.key))||(referenceBook!=null&&entry.key.equals(referenceBook.key)));
                TextView name=shelfText(entry.title+(entry.author.isEmpty()?"":"，"+entry.author)+"（"+entry.format+"）"+(opened?"，当前阅读":""),15,fg);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
                CheckBox box=new CheckBox(MainActivity.this);box.setChecked(selected.contains(entry.key));box.setClickable(false);box.setFocusable(false);box.setButtonTintList(android.content.res.ColorStateList.valueOf(fg));row.addView(box);
                return row;
            }
        };
        list.setAdapter(adapter);
        update[0]=()->{summary.setText("已选 "+selected.size()+" 本；当前列表 "+visible.size()+" 本");adapter.notifyDataSetChanged();};
        list.setOnItemClickListener((parent,view,position,id)->{if(position<0||position>=visible.size())return;BookLibrary.Entry entry=visible.get(position);if(selected.contains(entry.key))selected.remove(entry.key);else selected.add(entry.key);update[0].run();});
        filter.addTextChangedListener(new android.text.TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count){}
            @Override public void afterTextChanged(android.text.Editable s){String needle=s.toString().trim().toLowerCase(Locale.ROOT);visible.clear();for(BookLibrary.Entry entry:source)if(needle.isEmpty()||(entry.title+" "+entry.author).toLowerCase(Locale.ROOT).contains(needle))visible.add(entry);update[0].run();}
        });
        all.setOnClickListener(v->{for(BookLibrary.Entry entry:visible)selected.add(entry.key);update[0].run();});
        clear.setOnClickListener(v->{selected.clear();update[0].run();});
        done.setOnClickListener(v->{onDone.accept(new LinkedHashSet<>(selected));dialog.dismiss();});
        update[0].run();
        dialog.setContentView(panel);dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bg));dialog.getWindow().setLayout(-1,-1);dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);}    
    }
    private void requestReaderCrossSearch(){requestReaderCrossSearch(web,imported);}
    private void requestReaderCrossSearch(WebView pane,EpubImporter.Result book){
        if(!paneCurrent(pane,book)||splitClosing||sessionSwitchPending||importing||exportReading||imageActionBusy||dictionaryImporting||managingLookupSources||crossRequestBusy||crossDialogOpen||!alive())return;
        crossRequestBusy=true;
        pane.evaluateJavascript("(function(){const x=window.portCrossRequest;window.portCrossRequest=null;return JSON.stringify(x||null);})()",value->{
            crossRequestBusy=false;if(!paneCurrent(pane,book)||importing||crossDialogOpen)return;
            try{Object decoded=new org.json.JSONTokener(value).nextValue();if(!(decoded instanceof String))return;JSONObject data=new JSONObject((String)decoded);String term=data.optString("term","").trim();if(term.length()>500)return;
                JSONObject flow=data.optJSONObject("flowPosition");String flowPosition=null;
                if(flow!=null){String chapter=flow.optString("chapter","");double ratio=flow.optDouble("ratio",-1);String quote=flow.optString("quote","");if(chapter.isEmpty()||chapter.length()>4096||!Double.isFinite(ratio)||ratio<0||ratio>1||quote.length()>40||flow.toString().length()>8192)throw new IOException("无效阅读位置");flowPosition=flow.toString();}
                if(flowPosition==null)throw new IOException("阅读位置尚未就绪");
                if(term.isEmpty()&&flowPosition==null)return;
                showLibraryTextSearch(term,new CrossOrigin(book.key,flowPosition),data.optJSONObject("palette"),data.has("caseSensitive")?Boolean.valueOf(data.optBoolean("caseSensitive")):null);
            }catch(Exception e){imageToast("无法读取选中文字");}
        });
    }
    private void submitLibraryBodySearch(){
        if(importing||reading||crossDialogOpen||!libraryBodyMode)return;
        String term=librarySearch.getText().toString().trim();if(term.isEmpty()||term.length()>500){shelfUi().inputError(librarySearch,"请输入 1–500 个字符");return;}
        ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(librarySearch.getWindowToken(),0);
        showLibraryTextSearch(term,null,null,null);
    }
    private void showLibraryTextSearch(String initialTerm,CrossOrigin origin,JSONObject palette,Boolean caseOverride){
        if(importing||crossDialogOpen||!alive()||(origin==null?reading:!reading||!((imported!=null&&origin.key.equals(imported.key))||(referenceBook!=null&&origin.key.equals(referenceBook.key))||fixedKeyCurrent(origin.key))))return;
        final boolean fromReader=origin!=null;
        int bg=SHELF_BG,fg=SHELF_INK,line=SHELF_LINE,muted=SHELF_MUTED,field=shelfUi().field,accent=SHELF_ACCENT,hitColor=0xfff3e0a0,hitText=0xff302c27;
        if(fromReader&&palette!=null){try{bg=Color.parseColor(palette.optString("bg"));fg=Color.parseColor(palette.optString("fg"));line=Color.parseColor(palette.optString("line"));muted=Color.parseColor(palette.optString("muted"));field=Color.parseColor(palette.optString("field"));accent=fg;hitColor=fg;hitText=bg;}catch(Exception ignored){}}
        final int ink=fg,headingColor=accent,mark=hitColor,markText=hitText;
        final int panelBg=bg,panelLine=line,panelMuted=muted,panelField=field;
        crossDialogOpen=true;
        final List<BookLibrary.Entry> all;try{all=library.list();}catch(UncheckedIOException ex){crossDialogOpen=false;record("Library search scope unavailable: "+ex);imageToast("无法读取书库");return;}
        final List<BookLibrary.Entry> filtered=freshFilteredBooks(all,entries);
        final List<BookLibrary.Entry> eligible=eligibleTextBooks(all);
        final LinkedHashSet<String> selectedKeys=new LinkedHashSet<>(crossSelectedKeys);
        Set<String> eligibleKeys=new HashSet<>();for(BookLibrary.Entry entry:eligible)eligibleKeys.add(entry.key);selectedKeys.retainAll(eligibleKeys);
        final int[] scopeMode={Math.max(0,Math.min(2,crossScopeMode))};
        android.app.Dialog dialog=new android.app.Dialog(this);dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(14),dp(12),dp(14),dp(8));panel.setBackgroundColor(panelBg);
        final boolean wide=getResources().getConfiguration().screenWidthDp>=600;
        LinearLayout content=new LinearLayout(this);content.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        LinearLayout controls=new LinearLayout(this);controls.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header=new LinearLayout(this);header.setGravity(android.view.Gravity.CENTER_VERTICAL);TextView title=shelfText("跨书检索",17,ink);title.setTypeface(null,android.graphics.Typeface.BOLD);header.addView(title,new LinearLayout.LayoutParams(0,dp(48),1));Button close=shelfButton("",false);close.setContentDescription("关闭");close.setTooltipText("关闭");styleShelfButton(close,panelBg,ink,0);UiStyle.centerIcon(close,new LookupIcon("close",dp(22),ink));header.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));panel.addView(header);close.setOnClickListener(v->dialog.dismiss());
        EditText query=new EditText(this);query.setSingleLine(true);query.setTextColor(ink);query.setHintTextColor(panelMuted);query.setHint("搜索正文");query.setText(initialTerm==null?crossQuery:initialTerm);query.setTextSize(16);query.setPadding(dp(12),0,dp(12),0);query.setBackground(shelfShape(panelField,UiStyle.CONTROL_RADIUS,panelLine));query.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);controls.addView(query,new LinearLayout.LayoutParams(-1,dp(48)));
        LinearLayout scopeBar=new LinearLayout(this);scopeBar.setOrientation(LinearLayout.HORIZONTAL);scopeBar.setPadding(0,dp(6),0,0);Button scopeAll=shelfButton("全书库",false),scopeFiltered=shelfButton("当前筛选",false),scopeSelected=shelfButton("选定书籍",false);scopeBar.addView(scopeAll,new LinearLayout.LayoutParams(0,dp(UiStyle.TOUCH),1));LinearLayout.LayoutParams sfLp=new LinearLayout.LayoutParams(0,dp(UiStyle.TOUCH),1);sfLp.leftMargin=dp(8);scopeBar.addView(scopeFiltered,sfLp);LinearLayout.LayoutParams ssLp=new LinearLayout.LayoutParams(0,dp(UiStyle.TOUCH),1);ssLp.leftMargin=dp(8);scopeBar.addView(scopeSelected,ssLp);controls.addView(scopeBar);
        LinearLayout opts=new LinearLayout(this);opts.setOrientation(LinearLayout.HORIZONTAL);opts.setPadding(0,dp(4),0,0);CheckBox exact=new CheckBox(this),rebuild=new CheckBox(this);exact.setText("区分大小写");exact.setChecked(caseOverride==null?crossCase:caseOverride);rebuild.setText("重建索引");exact.setTextColor(ink);rebuild.setTextColor(ink);android.content.res.ColorStateList tint=android.content.res.ColorStateList.valueOf(ink);exact.setButtonTintList(tint);rebuild.setButtonTintList(tint);opts.addView(exact,new LinearLayout.LayoutParams(0,-2,1));opts.addView(rebuild,new LinearLayout.LayoutParams(0,-2,1));controls.addView(opts);
        LinearLayout commands=new LinearLayout(this);commands.setOrientation(LinearLayout.HORIZONTAL);commands.setPadding(0,dp(4),0,0);Button search=shelfButton("搜索",true),stop=shelfButton("停止",false);styleShelfButton(search,ink,panelBg,0);styleShelfButton(stop,panelField,ink,0);commands.addView(search,new LinearLayout.LayoutParams(0,dp(44),1));LinearLayout.LayoutParams stopLp=new LinearLayout.LayoutParams(0,dp(44),1);stopLp.leftMargin=dp(8);commands.addView(stop,stopLp);stop.setEnabled(false);controls.addView(commands);
        LinearLayout exportActions=new LinearLayout(this);Button collectResults=shelfButton("批量收集引文",false),fullExport=shelfButton("完整结果导出",false);styleShelfButton(collectResults,panelField,ink,0);styleShelfButton(fullExport,panelField,ink,0);collectResults.setEnabled(false);fullExport.setEnabled(false);addQuoteFooterButton(exportActions,collectResults);addQuoteFooterButton(exportActions,fullExport);controls.addView(exportActions,new LinearLayout.LayoutParams(-1,-2));final FullQuoteSearch[] completedSearch={null};
        TextView status=shelfText("",13,panelMuted);status.setPadding(0,dp(4),0,dp(4));status.setMaxLines(4);controls.addView(status);status.setVisibility(View.GONE);status.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){status.setVisibility(s.length()==0?View.GONE:View.VISIBLE);}public void afterTextChanged(android.text.Editable s){}});status.setOnClickListener(v->new UiStyle(this,panelBg,ink).dialog().setMessage(status.getText()).setPositiveButton("关闭",null).show());
        ListView list=new ListView(this);list.setDivider(new android.graphics.drawable.ColorDrawable(panelLine));list.setDividerHeight(dp(1));list.setSelector(UiStyle.ripple(this,Color.TRANSPARENT,ink,0));if(wide){ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.addView(controls);content.addView(scroll,new LinearLayout.LayoutParams(dp(320),-1));LinearLayout.LayoutParams resultsLp=new LinearLayout.LayoutParams(0,-1,1);resultsLp.leftMargin=dp(12);content.addView(list,resultsLp);}
        else{content.addView(controls,new LinearLayout.LayoutParams(-1,-2));content.addView(list,new LinearLayout.LayoutParams(-1,0,1));}
        panel.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        final List<CrossGroup> groups=new ArrayList<>();
        final Set<String> expanded=new HashSet<>();
        final List<CrossListItem> items=new ArrayList<>();
        BaseAdapter adapter=new BaseAdapter(){
            @Override public int getCount(){return items.size();}
            @Override public Object getItem(int position){return items.get(position);} 
            @Override public long getItemId(int position){return position;}
            @Override public View getView(int position,View convertView,ViewGroup parent){
                CrossListItem item=items.get(position);
                if(item instanceof CrossGroupItem){
                    CrossGroup group=((CrossGroupItem)item).group;
                    LinearLayout row=new LinearLayout(MainActivity.this);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(android.view.Gravity.CENTER_VERTICAL);row.setPadding(dp(10),dp(10),dp(10),dp(10));
                    LinearLayout textBox=new LinearLayout(MainActivity.this);textBox.setOrientation(LinearLayout.VERTICAL);
                    TextView head=shelfText("《"+group.book.title+"》："+group.hits.size()+"条结果",15,headingColor);head.setTypeface(null,android.graphics.Typeface.BOLD);textBox.addView(head);
                    TextView hint=shelfText(group.book.author.isEmpty()?group.book.format:group.book.author+"（"+group.book.format+"）",12,panelMuted);hint.setPadding(0,dp(4),0,0);textBox.addView(hint);
                    row.addView(textBox,new LinearLayout.LayoutParams(0,-2,1));
                    TextView arrow=shelfText(expanded.contains(group.book.key)?"▾":"▸",18,headingColor);row.addView(arrow);
                    return row;
                }
                CrossRow r=((CrossHitItem)item).row;
                LinearLayout card=new LinearLayout(MainActivity.this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(18),dp(10),dp(10),dp(10));
                TextView h=shelfText(r.hit.chapter,13,panelMuted);h.setTypeface(null,android.graphics.Typeface.BOLD);card.addView(h);
                TextView body=shelfText("",15,ink);body.setPadding(0,dp(4),0,0);android.text.SpannableString text=new android.text.SpannableString(r.hit.before+r.hit.text+r.hit.after);text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),r.hit.before.length(),r.hit.before.length()+r.hit.text.length(),33);text.setSpan(new android.text.style.BackgroundColorSpan(mark),r.hit.before.length(),r.hit.before.length()+r.hit.text.length(),33);text.setSpan(new android.text.style.ForegroundColorSpan(markText),r.hit.before.length(),r.hit.before.length()+r.hit.text.length(),33);body.setText(text);card.addView(body);return card;
            }
        };
        list.setAdapter(adapter);
        final Runnable[] refreshList={null};
        refreshList[0]=()->{items.clear();items.addAll(flattenCrossGroups(groups,expanded));adapter.notifyDataSetChanged();collectResults.setEnabled(!groups.isEmpty());};
        UiStyle quoteUi=new UiStyle(this,panelBg,ink);fullExport.setOnClickListener(v->{if(completedSearch[0]!=null)showFullQuoteRange(completedSearch[0],quoteUi,0);});collectResults.setOnClickListener(v->{List<CrossRow> selected=new ArrayList<>();for(CrossGroup g:groups)selected.addAll(g.hits);chooseSearchQuoteResults(selected,quoteUi);});
        final Runnable[] updateScopeUi={null};
        updateScopeUi[0]=()->{
            int activeFill=ink,inactiveFill=panelField,activeText=panelBg,inactiveText=ink;
            styleShelfButton(scopeAll,scopeMode[0]==0?activeFill:inactiveFill,scopeMode[0]==0?activeText:inactiveText,panelLine);
            styleShelfButton(scopeFiltered,scopeMode[0]==1?activeFill:inactiveFill,scopeMode[0]==1?activeText:inactiveText,panelLine);
            styleShelfButton(scopeSelected,scopeMode[0]==2?activeFill:inactiveFill,scopeMode[0]==2?activeText:inactiveText,panelLine);
            scopeAll.setSelected(scopeMode[0]==0);scopeFiltered.setSelected(scopeMode[0]==1);scopeSelected.setSelected(scopeMode[0]==2);
            scopeSelected.setText(selectedKeys.isEmpty()?"选定书籍":"选定书籍（"+selectedKeys.size()+"）");
        };
        Runnable clearDisplayed=()->{completedSearch[0]=null;fullExport.setEnabled(false);groups.clear();expanded.clear();refreshList[0].run();status.setText("");};
        scopeAll.setOnClickListener(v->{if(scopeMode[0]!=0){scopeMode[0]=0;clearDisplayed.run();}updateScopeUi[0].run();});
        scopeFiltered.setOnClickListener(v->{if(scopeMode[0]!=1){scopeMode[0]=1;clearDisplayed.run();}updateScopeUi[0].run();});
        Runnable pickBooks=()->chooseCrossSearchBooks(eligible,selectedKeys,panelBg,ink,panelLine,panelMuted,panelField,result->{selectedKeys.clear();selectedKeys.addAll(result);scopeMode[0]=2;clearDisplayed.run();updateScopeUi[0].run();});
        scopeSelected.setOnClickListener(v->pickBooks.run());
        refreshList[0].run();updateScopeUi[0].run();
        final java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean(false);final boolean[] running={false};
        Runnable run=()->{
            if(running[0]||importing)return;
            String term=query.getText().toString().trim();
            if(term.isEmpty()){quoteUi.inputError(query,"请输入搜索内容");return;}
            boolean caseSensitive=exact.isChecked(),force=rebuild.isChecked();
            List<BookLibrary.Entry> selected=resolveCrossScope(all,filtered,selectedKeys,scopeMode[0]);
            if(selected.isEmpty()){if(scopeMode[0]==2)pickBooks.run();else quoteUi.notice("当前范围没有书籍");return;}
            crossQuery=term;if(!fromReader&&libraryBodyMode)librarySearch.setText(term);crossCase=caseSensitive;crossScopeMode=scopeMode[0];crossSelectedKeys.clear();crossSelectedKeys.addAll(selectedKeys);crossRows.clear();crossSummary="";completedSearch[0]=null;fullExport.setEnabled(false);cancelled.set(false);running[0]=true;busy(true);for(View control:new View[]{query,scopeAll,scopeFiltered,scopeSelected,exact,rebuild,search})control.setEnabled(false);stop.setEnabled(true);groups.clear();expanded.clear();refreshList[0].run();status.setText("正在检索…");((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(query.getWindowToken(),0);
            worker.execute(()->{
                List<CrossRow> found=new ArrayList<>();int skipped=0,failed=0,done=0;List<String> errors=new ArrayList<>();String fatal="";
                try{BookSearchService searchService=bookSearch();Set<String> keys=new HashSet<>();for(BookLibrary.Entry e:all)keys.add(e.key);searchService.prune(keys);for(BookLibrary.Entry e:selected){LibraryTextIndex.check(cancelled::get);if(!alive())break;final int progress=++done;runOnUiThread(()->{if(dialog.isShowing())status.setText("正在检索 "+progress+" / "+selected.size()+"："+e.title);});if(!searchableFormat(e.format)||"PDF".equals(e.format)&&android.os.Build.VERSION.SDK_INT<35){skipped++;continue;}try{List<LibraryTextIndex.Hit> hits;hits=searchService.queryAll(e,force,term,caseSensitive,cancelled::get,cancelled::get);for(LibraryTextIndex.Hit h:hits)found.add(new CrossRow(e,h));}catch(InterruptedIOException x){throw x;}catch(Exception|OutOfMemoryError x){failed++;if(errors.size()<3)errors.add(e.title+"："+String.valueOf(x.getMessage()));record("Library search: "+e.key+" "+x.getClass().getSimpleName());}}}catch(InterruptedIOException ignored){}catch(Exception|OutOfMemoryError ex){fatal="；搜索异常："+String.valueOf(ex.getMessage());}
                final String summary=(cancelled.get()?"已停止；":"")+found.size()+" 条结果 / "+buildCrossGroups(found).size()+" 本"+(skipped>0?"；跳过 "+skipped+" 本":"")+(failed>0?"；失败 "+failed+" 本":"")+fatal+(errors.isEmpty()?"":"\n"+String.join("\n",errors));
                runOnUiThread(()->{running[0]=false;if(!alive())return;busy(false);crossRows.clear();crossRows.addAll(found);crossSummary=summary;if(!dialog.isShowing())return;groups.clear();groups.addAll(buildCrossGroups(found));expanded.clear();refreshList[0].run();status.setText(summary);completedSearch[0]=cancelled.get()?null:new FullQuoteSearch(eligibleTextBooks(selected),term,caseSensitive);fullExport.setEnabled(completedSearch[0]!=null&&!completedSearch[0].keys.isEmpty());for(View control:new View[]{query,scopeAll,scopeFiltered,scopeSelected,exact,rebuild,search})control.setEnabled(true);stop.setEnabled(false);});
            });
        };
        search.setOnClickListener(v->run.run());
        query.setOnEditorActionListener((v,action,event)->{if(action==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH){run.run();return true;}return false;});
        stop.setOnClickListener(v->{cancelled.set(true);status.setText("正在停止…");});
        dialog.setOnDismissListener(d->{cancelled.set(true);crossDialogOpen=false;});
        list.setOnItemLongClickListener((parent,v,p,id)->{
            if(running[0]||importing||p<0||p>=items.size())return true;CrossListItem item=items.get(p);
            if(item instanceof CrossGroupItem){List<CrossRow> selected=new ArrayList<>(((CrossGroupItem)item).group.hits);chooseSearchQuoteResults(selected,quoteUi);}else collectSearchHit(((CrossHitItem)item).row,quoteUi);return true;
        });
        list.setOnItemClickListener((parent,v,p,id)->{
            if(running[0]||importing||p>=items.size())return;
            CrossListItem item=items.get(p);
            if(item instanceof CrossGroupItem){CrossGroup group=((CrossGroupItem)item).group;if(expanded.contains(group.book.key))expanded.remove(group.book.key);else expanded.add(group.book.key);refreshList[0].run();return;}
            CrossRow r=((CrossHitItem)item).row;
            try{BookLibrary.Entry current=library.get(r.book.key);dialog.dismiss();crossDialogOpen=false;if(jumpFixedHit(current,r.hit))return;
                WebView target=referenceBook!=null&&current.key.equals(referenceBook.key)?referenceWeb:imported!=null&&current.key.equals(imported.key)?web:null;
                if(target!=null){if(referenceKey!=null)setSplitActive(target==referenceWeb);target.evaluateJavascript("window.portCrossJump && window.portCrossJump("+r.hit.json().toString()+")",null);}
                else openStored(current,r.hit,origin,false,null);}catch(Exception ex){imageToast("书籍已移除或不可读取");}
        });
        panel.setFocusableInTouchMode(true);panel.requestFocus();dialog.setContentView(panel);dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(panelBg));dialog.getWindow().setLayout(-1,-1);dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);} 
    }
    private void openStored(BookLibrary.Entry entry){openStored(entry,null,null,false,null);}
    private void openStored(BookLibrary.Entry entry,LibraryTextIndex.Hit hit){openStored(entry,hit,null,false,null);}
    private void openStored(BookLibrary.Entry entry,LibraryTextIndex.Hit hit,CrossOrigin origin,boolean returning,String flowPosition){
        if(referenceKey!=null){closeSplitThen(()->openStored(entry,hit,origin,returning,flowPosition));return;}
        if(NativeFormats.fixed(entry.format)){openPdf(entry,hit==null?-1:hit.section,origin,returning,hit);return;}
        final boolean allowDeferred=ReaderEnginePolicy.deferredRequested(entry.format,hit!=null);
        final EpubImporter.Result warm="EPUB".equals(entry.format)?warmTabs.take(entry.key):null;
        busy(true);UiStyle.TaskProgress dialog=progress(warm==null?"正在打开电子书…":"正在切换书籍…");worker.execute(()->{
            EpubImporter.Result pending=warm;boolean handed=false;try{
                ReaderDiskCache cache=new ReaderDiskCache(getCacheDir());ReaderDiskCache.Source source=()->entry.uri.isEmpty()?new FileInputStream(entry.epub):getContentResolver().openInputStream(Uri.parse(entry.uri));
                if(pending!=null&&((pending.deferred&&!allowDeferred)||!cache.verifyWarmEpub(pending,source))){pending.close();pending=null;}
                if(pending==null)pending=cache.open(entry.key,entry.format,entry.title,source,in->allowDeferred?bookAccess.parsePreviewEpub(in):bookAccess.parseStream(in,entry.title,entry.format),this::record,allowDeferred);
                else record("Warm tab resource hit: "+entry.key);
                final EpubImporter.Result book=pending;if(!book.key.equals(entry.key))throw new IOException("书籍内容与标识不一致");try{requireFlowBook(book);}catch(Exception unsupported){runOnUiThread(()->{if(!alive())return;sessionOpenFailed();reportFailure(dialog,"无法打开书籍",unsupported);});return;}enrich(entry,book);library.touch(entry);runOnUiThread(()->{if(!alive()){book.close();return;}busy(false);dialog.dismiss();pendingCrossHit=hit;pendingCrossKey=hit==null?null:book.key;if(returning&&!crossOrigins.isEmpty())crossOrigins.removeLast();if(origin==null&&!returning&&!Objects.equals(readingSessions.active(),book.key))crossOrigins.clear();if(origin!=null){if(crossOrigins.size()>=16)crossOrigins.removeFirst();crossOrigins.addLast(origin);}displayBook(book,flowPosition);});handed=true;}
            catch(Exception e){if(entry.uri.isEmpty())runOnUiThread(()->{if(!alive())return;sessionOpenFailed();reportFailure(dialog,"无法打开书籍",e);});else runOnUiThread(()->{if(!alive())return;sessionOpenFailed();busy(false);dialog.dismiss();shelfUi().dialog().setTitle("无法打开引用书籍").setMessage("原始文件可能已移动、修改或授权已失效。可重新定位同一本书。\n"+e.getMessage()).setNegativeButton("取消",null).setPositiveButton("重新定位",(d,w)->{relinkKey=entry.key;pick(RELINK);}).show();});}finally{if(!handed&&pending!=null)pending.close();}
        });
    }
    private UiStyle.TaskProgress progress(String message){return (reading?new UiStyle(this,sessionBg,sessionFg):shelfUi()).taskProgress(message,false,null);}
    private void reportFailure(UiStyle.TaskProgress dialog,String title,Exception e){record(title+": "+e);runOnUiThread(()->{if(!alive())return;busy(false);dialog.dismiss();shelfUi().dialog().setTitle(title).setMessage(String.valueOf(e.getMessage())).setPositiveButton("关闭",null).show();});}
    private void confirmDelete(BookLibrary.Entry entry){
        if(importing||reading)return;
        // Use the same visual components as the book library rather than a stock list dialog.
        android.app.Dialog dialog=new android.app.Dialog(this);dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(18),dp(16),dp(18),dp(12));panel.setBackground(shelfShape(SHELF_BG,14,SHELF_LINE));
        TextView heading=shelfText("移除书籍",17,SHELF_INK);heading.setTypeface(null,android.graphics.Typeface.BOLD);panel.addView(heading);
        TextView name=shelfText(entry.title,16,SHELF_INK);name.setMaxLines(3);name.setEllipsize(android.text.TextUtils.TruncateAt.END);name.setPadding(0,dp(10),0,dp(10));panel.addView(name);
        TextView details=shelfText(entry.uri.isEmpty()?"删除托管副本，保留外部原文件。":"保留外部原文件。",14,SHELF_MUTED);panel.addView(details);
        addDeleteChoice(panel,"仅移除书籍","保留阅读记录，重新导入后可恢复。",false,()->{dialog.dismiss();removeBook(entry,false);});
        addDeleteChoice(panel,"彻底删除书籍及记录","清除全部关联阅读记录，不可撤销。",true,()->{dialog.dismiss();confirmEraseRecords(entry);});
        Button cancel=shelfButton("取消",false);cancel.setOnClickListener(v->dialog.dismiss());panel.addView(cancel,new LinearLayout.LayoutParams(-1,dp(48)));
        dialog.setContentView(panel);dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels-dp(32),dp(440)),-2);}
    }
    private void addDeleteChoice(LinearLayout panel,String title,String description,boolean destructive,Runnable action){
        LinearLayout choice=new LinearLayout(this);choice.setOrientation(LinearLayout.VERTICAL);choice.setPadding(dp(12),dp(12),dp(12),dp(12));choice.setBackground(UiStyle.ripple(this,shelfUi().field,SHELF_INK,SHELF_LINE));choice.setFocusable(true);choice.setClickable(true);choice.setContentDescription(title+"。"+description);
        TextView label=shelfText(title,16,destructive?0xffa33131:SHELF_ACCENT);label.setTypeface(null,android.graphics.Typeface.BOLD);choice.addView(label);TextView caption=shelfText(description,13,SHELF_MUTED);caption.setPadding(0,dp(5),0,0);choice.addView(caption);choice.setOnClickListener(v->action.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(12);panel.addView(choice,lp);
    }
    private void confirmEraseRecords(BookLibrary.Entry entry){
        if(importing||reading)return;
        android.app.Dialog dialog=new android.app.Dialog(this);dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(18),dp(16),dp(18),dp(12));panel.setBackground(shelfShape(SHELF_BG,14,SHELF_LINE));
        TextView title=shelfText("确认彻底删除",17,0xffa33131);title.setTypeface(null,android.graphics.Typeface.BOLD);panel.addView(title);
        TextView message=shelfText("《"+entry.title+"》的书库记录和阅读数据将被清除。原始外部文件、其他书籍及已导出的备份不受影响。",15,SHELF_INK);message.setPadding(0,dp(12),0,dp(12));panel.addView(message);
        LinearLayout row=new LinearLayout(this);Button cancel=shelfButton("取消",false),erase=shelfButton("彻底删除",true);UiStyle.button(erase,0xffa33131,Color.WHITE,0);cancel.setOnClickListener(v->dialog.dismiss());erase.setOnClickListener(v->{dialog.dismiss();removeBook(entry,true);});row.addView(cancel,new LinearLayout.LayoutParams(0,dp(48),1));LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(0,dp(48),1);ep.leftMargin=dp(8);row.addView(erase,ep);panel.addView(row);
        dialog.setContentView(panel);dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));dialog.getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels-dp(32),dp(440)),-2);}
    }
    private void removeBook(BookLibrary.Entry entry,boolean erase){
        if(importing||reading)return;busy(true);UiStyle.TaskProgress d=progress(erase?"正在清除书籍及阅读记录…":"正在移除书籍…");
        if(!erase){finishBookRemoval(entry,false,d);return;}
        // Load a clean document of the reader origin, not the old book's active scripts.
        backupPage(()->{
            final java.util.concurrent.atomic.AtomicBoolean settled=new java.util.concurrent.atomic.AtomicBoolean(false);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(()->{if(settled.compareAndSet(false,true))deleteFinished(d,false,"未能确认网页阅读记录已清除。书籍仍保留，请重试。部分记录可能已清除。");},10000);
            web.evaluateJavascript(BookRecordDeletion.webScript(entry.key),value->{if(!settled.compareAndSet(false,true)||!alive())return;if(!"true".equals(value)){deleteFinished(d,false,"无法清除网页阅读记录。书籍仍保留，请重试。部分记录可能已清除。");return;}finishBookRemoval(entry,true,d);});
        },()->deleteFinished(d,false,"无法访问阅读记录，未移除书籍。请重试。"));
    }
    private void finishBookRemoval(BookLibrary.Entry entry,boolean erase,UiStyle.TaskProgress d){
        worker.execute(()->{try{
            new ReaderDiskCache(getCacheDir()).remove(entry.key);
            if(erase)ResearchDatabase.get(this).eraseRecords(entry.key);
            try{library.delete(entry.key);}finally{if(!library.contains(entry.key)){releaseUnused(entry.grant);try{new LibraryTextIndex(getCacheDir()).remove(entry.key);}catch(IOException ex){record("Index cleanup: "+ex);}}}
            runOnUiThread(()->deleteFinished(d,true,erase?"书籍及关联阅读记录已删除":"书籍已移除，阅读记录已保留"));
        }catch(Exception ex){record("Delete error: "+ex);runOnUiThread(()->deleteFinished(d,false,(erase?"彻底删除未全部完成，部分记录可能已清除。\n":"移除未全部完成。\n")+String.valueOf(ex.getMessage())));}});
    }
    private void deleteFinished(UiStyle.TaskProgress d,boolean ok,String message){
        if(!alive())return;backupPageReady=null;if(web!=null){web.stopLoading();web.loadUrl("about:blank");}d.dismiss();busy(false);refreshLibrary();Set<String> remaining=new HashSet<>();for(BookLibrary.Entry e:allEntries)remaining.add(e.key);crossRows.removeIf(r->!remaining.contains(r.book.key));
        if(!ok) shelfUi().dialog().setTitle("操作未完成").setMessage(message).setPositiveButton("关闭",null).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==FONT_OPEN){if(result==RESULT_OK&&data!=null&&data.getData()!=null)importFont(data.getData());return;}
        if(request==DICTIONARY_OPEN){if(result==RESULT_OK&&data!=null)importDictionary(data);return;}
        if(request==IMAGE_SAVE){File snapshot=pendingImageSave;pendingImageSave=null;if(snapshot!=null){if(result==RESULT_OK&&data!=null&&data.getData()!=null){Uri dest=data.getData();worker.execute(()->{try(InputStream in=new FileInputStream(snapshot);OutputStream out=getContentResolver().openOutputStream(dest,"wt")){if(out==null)throw new IOException("无法打开目标文件");copyImageStream(in,out);}catch(Exception ex){runOnUiThread(()->imageToast("保存图片失败："+ex.getMessage()));}finally{snapshot.delete();}});}else snapshot.delete();}return;}
        if(request==QUOTES_SAVE){quoteExport.onResult(result,data);return;}
        if(request==HIGHLIGHTS_SAVE){String text=pendingHighlightExport;pendingHighlightExport=null;if(result==RESULT_OK&&data!=null&&data.getData()!=null&&text!=null){Uri dest=data.getData();worker.execute(()->{try(OutputStream out=getContentResolver().openOutputStream(dest,"wt")){if(out==null)throw new IOException("无法打开目标文件");out.write(text.getBytes(StandardCharsets.UTF_8));}catch(Exception ex){runOnUiThread(()->highlightExportError(null,ex));}});}return;}
        if(request==QUOTE_BACKUP_SAVE||request==QUOTE_BACKUP_OPEN){if(result==RESULT_OK&&data!=null&&data.getData()!=null&&!importing)runQuoteBackup(data.getData(),request==QUOTE_BACKUP_SAVE);return;}
        if(request==BACKUP_SAVE||request==BACKUP_OPEN){if(result==RESULT_OK&&data!=null&&data.getData()!=null&&!importing){if(request==BACKUP_SAVE)exportBackup(data.getData());else restoreBackup(data.getData());}return;}
        if((request!=OPEN_EPUB&&request!=OPEN_COPY&&request!=OPEN_FOLDER&&request!=RELINK&&request!=TO_REFERENCE)||result!=RESULT_OK||data==null||data.getData()==null||importing)return;
        Uri uri=data.getData();String target=relinkKey;relinkKey=null;
        busy(true);UiStyle.TaskProgress dialog=progress(request==OPEN_FOLDER?"正在扫描文件夹…":"正在导入电子书…");
        worker.execute(()->{File temp=null;boolean retained=false,handed=false;EpubImporter.Result pending=null;try{
            if(request!=OPEN_COPY){retain(uri);retained=true;}
            if(request==OPEN_FOLDER){int[] counts=new int[4];scanFolder(uri,android.provider.DocumentsContract.getTreeDocumentId(uri),0,counts,new HashSet<String>());String msg="新增 "+counts[0]+" 本，重复 "+counts[1]+" 本，失败 "+counts[2]+" 本"+(counts[3]>=1000?"（达到本次扫描上限）":"");
                runOnUiThread(()->{if(!alive())return;refreshAfterImport();busy(false);dialog.dismiss();showLibrary();shelfUi().dialog().setTitle("文件夹导入完成").setMessage(msg).setPositiveButton("关闭",null).show();});return;}
            if(request==TO_REFERENCE){
                if(target==null)throw new IOException("未找到待转换书籍");BookLibrary.Entry old=library.get(target);
                try(EpubImporter.Result check=bookAccess.parseUri(uri,old.title,old.format)){if(!check.key.equals(old.key))throw new IOException("所选文件与原书内容不一致，内部副本已保留");}
                BookLibrary.Entry converted=library.toReference(old,uri.toString(),uri.toString());boolean residual=converted.epub.exists();
                record("Converted to reference: "+old.key+" residual="+residual);
                runOnUiThread(()->{if(!alive())return;busy(false);dialog.dismiss();refreshLibrary();if(residual)imageToast("已转为引用，但内部副本未能删除");});return;
            }
            String name=bookAccess.displayName(uri);String format=request==RELINK&&target!=null?library.get(target).format:bookAccess.fileFormat(uri,name);
            EpubImporter.Result book;
            if(request==OPEN_COPY){temp=File.createTempFile("import-",".epub",getCacheDir());try(InputStream in=getContentResolver().openInputStream(uri)){BookLibrary.copy(in,temp,format);}if("EPUB".equals(format)){try(InputStream in=new FileInputStream(temp)){book=bookAccess.parseNewImport(in,name,format);}}else book=bookAccess.parse(temp,name,format);}else if(request!=RELINK&&"EPUB".equals(format)){try(InputStream in=getContentResolver().openInputStream(uri)){book=bookAccess.parseNewImport(in,name,format);}}else book=bookAccess.parseUri(uri,name,format);pending=book;
            boolean duplicate=library.contains(book.key);BookLibrary.Entry entry;
            if(request==RELINK){if(target==null||!target.equals(book.key))throw new IOException("所选文件与原书内容不一致，原记录已保留");BookLibrary.Entry old=library.get(target);entry=library.relink(old,uri.toString(),uri.toString());releaseUnused(old.grant);}
            else if(request==OPEN_COPY)entry=library.add(temp,book.key,book.title,BookMetadata.author(book),format);
            else entry=library.addReference(book.key,book.title,BookMetadata.author(book),uri.toString(),uri.toString(),format);
            enrich(entry,book);library.touch(entry);
            boolean indexed=false;for(BookLibrary.Entry item:library.list())if(item.key.equals(book.key)){indexed=true;break;}
            if(!indexed)throw new IOException("书籍已读取，但未能在书库索引中找到，书籍文件已保留");
            record("Library import: "+book.key+" duplicate="+duplicate+" mode="+(entry.uri.isEmpty()?"managed":"reference"));
            runOnUiThread(()->{if(!alive()){book.close();return;}refreshAfterImport();busy(false);dialog.dismiss();if(NativeFormats.fixed(entry.format)){book.close();openStored(entry);}else displayBook(book);});handed=true;
        }catch(Exception e){reportFailure(dialog,"无法导入电子书",e);}finally{if(!handed&&pending!=null)pending.close();if(temp!=null)temp.delete();if(retained)releaseUnused(uri.toString());}});
    }
    private void scanFolder(Uri tree,String parent,int depth,int[] counts,Set<String> seen)throws Exception {
        if(depth>16||counts[3]>=1000||!seen.add(parent))return;
        Uri children=android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree,parent);
        String[] columns={android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE};
        List<String[]> items=new ArrayList<>();
        try(android.database.Cursor c=getContentResolver().query(children,columns,null,null,null)){
            if(c==null)throw new IOException("无法读取文件夹");while(c.moveToNext()&&counts[3]<1000){counts[3]++;items.add(new String[]{c.getString(0),c.getString(1),c.getString(2)});}
        }
        for(String[] item:items){if(Thread.currentThread().isInterrupted())throw new IOException("导入已取消");
            if(android.provider.DocumentsContract.Document.MIME_TYPE_DIR.equals(item[2])){try{scanFolder(tree,item[0],depth+1,counts,seen);}catch(Exception e){counts[2]++;record("Folder scan error: "+e);}continue;}
            if(ExtraFormats.detect(item[1],item[2])==null&&!"application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(item[2])&&!"application/x-mobipocket-ebook".equals(item[2])&&!"application/pdf".equals(item[2])&&!"application/epub+zip".equals(item[2])&&(item[1]==null||!(item[1].toLowerCase(Locale.ROOT).endsWith(".epub")||item[1].toLowerCase(Locale.ROOT).endsWith(".txt")||item[1].toLowerCase(Locale.ROOT).endsWith(".fb2")||item[1].toLowerCase(Locale.ROOT).endsWith(".pdf")||item[1].toLowerCase(Locale.ROOT).endsWith(".mobi")||item[1].toLowerCase(Locale.ROOT).endsWith(".docx"))))continue;
            try{Uri u=android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,item[0]);String format=bookAccess.fileFormat(u,item[1]==null?"":item[1]);try(EpubImporter.Result book=bookAccess.parseUri(u,item[1],format)){if(library.contains(book.key)){counts[1]++;continue;}enrich(library.addReference(book.key,book.title,BookMetadata.author(book),u.toString(),tree.toString(),format),book);counts[0]++;}}catch(Exception e){counts[2]++;record("Folder import error: "+e);}
        }
    }
    private void shortcut(String name){ if(web!=null)web.evaluateJavascript("if(window.probeCall)window.probeCall('trigger_shortcut',"+JSONObject.quote(name)+");",null); }
    private void shareLogs(){ String body=logText(); shelfUi().dialog().setTitle("诊断日志").setMessage("日志可能包含选中的书籍文字和 CSS 设置。是否分享？").setNegativeButton("取消",null).setNeutralButton("复制",(d,w)->{android.content.ClipboardManager c=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);c.setPrimaryClip(android.content.ClipData.newPlainText("书衡诊断日志",body));}).setPositiveButton("分享",(d,w)->{Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_SUBJECT,"书衡诊断日志");i.putExtra(Intent.EXTRA_TEXT,body);startActivity(Intent.createChooser(i,"分享日志"));}).show(); }
    private void backFromReader(){
        if(importing||splitClosing)return;
        if(referenceKey!=null){closeSplitThen(()->{});return;}
        if(crossOrigins.isEmpty()){showLibrary();return;}
        CrossOrigin origin=crossOrigins.peekLast();try{openStored(library.get(origin.key),null,null,true,origin.flowPosition);}catch(Exception e){crossOrigins.removeLast();imageToast("来源书籍已不可用");if(crossOrigins.isEmpty())showLibrary();}
    }
    @Override public void onBackPressed(){
        if(managementPage!=null){if(!importing)backManagement();return;}
        if(sessionSwitchPending||splitClosing||imageActionBusy||dictionaryImporting||importing||exportReading||readerBackPending)return;
        if(lookupPanel!=null){if(!lookupPanel.back())closeLookup();return;}
        if(!reading){if(shelfCorpusContent!=null&&activeCorpusId!=null){loadCorpusPage(null);return;}if(shelfQuoteContent!=null&&quoteHomeBack!=null&&quoteHomeBack.getAsBoolean())return;moveTaskToBack(true);return;}
        final boolean ref=referenceKey!=null&&splitLastReference;
        PdfReaderView fixed=ref?referencePdf:pdfView;
        if(fixed!=null){if(!fixed.clearTextSelection()&&!fixed.dismissMenu()&&!fixed.finishInk())backFromReader();return;}
        final WebView pane=ref?referenceWeb:web;
        final EpubImporter.Result book=ref?referenceBook:imported;
        if(pane==null||book==null){backFromReader();return;}
        readerBackPending=true;final int serial=++readerBackSerial;
        statsHandler.postDelayed(()->{if(readerBackPending&&serial==readerBackSerial){readerBackPending=false;readerBackSerial++;imageToast("返回操作超时，请重试");}},2500);
        pane.evaluateJavascript("Boolean(window.portReaderBack && window.portReaderBack())",value->{
            if(serial!=readerBackSerial)return;readerBackPending=false;
            if(!reading||sessionSwitchPending||splitClosing||importing||exportReading||lookupPanel!=null||!paneCurrent(pane,book))return;
            if(ref!=(referenceKey!=null&&splitLastReference))return;
            if("false".equals(value))backFromReader();
        });
    }
    @Override protected void onDestroy(){quoteExport.close();if(sessionPersistenceReady)persistReadingSessions(sessionResumeEnabled);sessionPersistenceReady=false;pendingSplit=null;statsHandler.removeCallbacks(statsTick);statsStop();closeLookup();flushReferencePosition();disposeReferencePane();closePdf();warmTabs.clear();closeImported();coverCache.close();worker.shutdown();if(web!=null){web.stopLoading();web.destroy();web=null;}super.onDestroy();}
}
