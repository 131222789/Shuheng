package org.calibreport.probe;

import android.app.AlertDialog;
import android.content.Context;
import java.io.IOException;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.view.*;
import android.widget.*;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import java.util.concurrent.ExecutorService;
import java.util.*;

/** Single-page and spread reader. All renderer calls run on the serial worker. */
final class PdfReaderView extends View {
    private final MainActivity activity;private final FixedPageSession session;private final String key,title;private final int count;private final ExecutorService worker;
    private final ReadingRecordStorage records;private final boolean stateReadable;private final PdfViewState state;private PopupWindow popup;private final ScaleGestureDetector pinch;private final GestureDetector gestures;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private Bitmap bitmap;private int page,requested;private volatile boolean closed;private boolean loading;private float zoom=1f,dx,dy;private final float density;private String error="";
    private final PdfPageGestures edgeSwipe=new PdfPageGestures();
    private boolean doubleTapped=false;
    private PdfStripLayout strip;private double stripScroll;private boolean stripPending;
    private final LinkedHashMap<Integer,Bitmap> stripCache=new LinkedHashMap<>();
    private long deferPrefetchUntil;
    void trimMemory(){deferPrefetchUntil=android.os.SystemClock.uptimeMillis()+30000;stripCache.keySet().removeIf(p->p!=page&&(strip==null||!pageVisible(p)));}

    private final HashSet<Integer> stripFailed=new HashSet<>();
    private final OverScroller fling;private int flingLast;private boolean flingTouch;
    private UiStyle.TaskProgress textProgress;private volatile int textGeneration;private int matchGeneration,matchPage=-1,hitIndex=-1;private List<LibraryTextIndex.Hit> textHits=Collections.emptyList();private List<PdfTextSelection.Box> matchBoxes=Collections.emptyList();private String searchTerm="";private boolean searchExact;
    private int inkPage=-1,lastInkPage=-1;private boolean inkOutside;
    private float pinchX,pinchY;
    private final PdfInk ink; private final boolean inkReadable;
    private final Paint inkPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private LinearLayout inkBar; private int inkMode=0,highlightColor=PdfInk.COLORS[0],penColor=PdfInk.COLORS[4];
    private PdfInk.Stroke liveStroke; private boolean inkDirty,inkMulti;
    PdfReaderView(MainActivity a,FixedPageSession session,String key,String title,int count,ExecutorService worker){
        super(a);this.activity=a;this.session=session;this.key=key;this.title=title;this.count=count;this.worker=worker;
        density=getResources().getDisplayMetrics().density;records=ResearchDatabase.get(a);FixedReadingRecord saved;boolean viewReadable=true;
        try{saved=FixedReadingRecord.decode(records.readRecord(ReadingRecordStorage.FIXED,key));}catch(IOException|IllegalArgumentException e){saved=FixedReadingRecord.decode(null);viewReadable=false;new UiStyle(a,UiStyle.SHELF_BG,UiStyle.SHELF_FG).notice("阅读位置读取失败，已禁止覆盖原记录");}stateReadable=viewReadable;
        page=Math.max(0,Math.min(count-1,saved.page));requested=page;state=saved.view;state.restrict(count);zoom=state.zoom;
        PdfInk loaded;boolean readable=true;try{String raw=records.readRecord(ReadingRecordStorage.INK,key);loaded=PdfInk.decode(raw==null?"":raw);loaded.restrict(count);}catch(IOException|IllegalArgumentException e){loaded=new PdfInk();readable=false;new UiStyle(a,UiStyle.SHELF_BG,UiStyle.SHELF_FG).notice("标注记录读取失败，已禁止修改以保护原记录");}ink=loaded;inkReadable=readable;
        fling=new OverScroller(a);setContentDescription("固定版式阅读区域，滑动阅读，双指缩放，轻触打开菜单");
        pinch=new ScaleGestureDetector(a,new ScaleGestureDetector.SimpleOnScaleGestureListener(){@Override public boolean onScaleBegin(ScaleGestureDetector d){pinchX=d.getFocusX();pinchY=d.getFocusY();stopFling();return true;}@Override public boolean onScale(ScaleGestureDetector d){if(loading)return true;if(usesStrip()){if(strip!=null){stripZoom(PdfViewState.zoom(zoom*d.getScaleFactor()),pinchX,pinchY,d.getFocusX(),d.getFocusY());pinchX=d.getFocusX();pinchY=d.getFocusY();}return true;}if(bitmap==null)return true;float old=zoom;zoom=PdfViewState.zoom(zoom*d.getScaleFactor());if(old>0){float ratio=zoom/old;dx=dx*ratio+(d.getFocusX()-getWidth()/2f)*(1-ratio);dy=dy*ratio+(d.getFocusY()-getHeight()/2f)*(1-ratio);}clamp();invalidate();return true;}});
        pinch.setQuickScaleEnabled(false);
        gestures=new GestureDetector(a,new GestureDetector.SimpleOnGestureListener(){@Override public boolean onDown(android.view.MotionEvent e){return true;}@Override public boolean onSingleTapUp(android.view.MotionEvent e){return true;}@Override public void onLongPress(MotionEvent e){startTextSelection(e.getX(),e.getY());}@Override public boolean onScroll(android.view.MotionEvent a,android.view.MotionEvent b,float x,float y){if(!loading&&!multi&&!doubleTapped&&!pinch.isInProgress()&&usesStrip()&&strip!=null){float beforeX=dx;double beforeY=stripScroll;stripMove(-x,y);if(pagedStrip())edgeSwipe.drag(b.getX()-startX,b.getY()-startY,-x,-y,dx-beforeX,(float)(beforeY-stripScroll));return true;}if(!loading&&!multi&&!doubleTapped&&!pinch.isInProgress()&&bitmap!=null){
            float oldX=dx,oldY=dy;dx-=x;dy-=y;clamp();
            edgeSwipe.drag(b.getX()-startX,b.getY()-startY,-x,-y,dx-oldX,dy-oldY);invalidate();
        }return true;}@Override public boolean onFling(android.view.MotionEvent a,android.view.MotionEvent b,float vx,float vy){if(state.continuous&&strip!=null&&!multi&&!doubleTapped&&Math.abs(vy)>Math.abs(vx)*.65f){stopFling();flingLast=0;fling.fling(0,0,0,Math.round(-vy),0,0,-10000000,10000000);postInvalidateOnAnimation();}return true;}@Override public boolean onDoubleTap(android.view.MotionEvent e){doubleTapped=true;edgeSwipe.reset();if(!loading){if(usesStrip()&&strip!=null)stripZoom(zoom>1.01f?1:2,e.getX(),e.getY(),e.getX(),e.getY());else{zoom=zoom>1.01f?1:2;dx=dy=0;clamp();invalidate();}}return true;}});
        // Single taps must wait for double-tap recognition to avoid opening menus mid-zoom.
        gestures.setOnDoubleTapListener(new GestureDetector.OnDoubleTapListener(){public boolean onSingleTapConfirmed(android.view.MotionEvent e){if(!flingTouch&&e.getY()<getHeight()*.18f)menu();else if(!flingTouch&&usesStrip()&&strip!=null&&strip.spread){int hit=strip.hit(stripScroll,e.getX(),e.getY(),dx);if(hit>=0&&pageVisible(hit)){page=hit;saveState();invalidate();}}return true;}public boolean onDoubleTap(android.view.MotionEvent e){doubleTapped=true;edgeSwipe.reset();if(!loading){if(usesStrip()&&strip!=null)stripZoom(zoom>1.01f?1:2,e.getX(),e.getY(),e.getX(),e.getY());else{zoom=zoom>1.01f?1:2;dx=dy=0;clamp();invalidate();}}return true;}public boolean onDoubleTapEvent(android.view.MotionEvent e){return true;}});
    }
    String bookKey(){return key;}
    private final LinkedHashMap<Integer,ReadingStats.Amount> statsPageAmounts=new LinkedHashMap<>(16,.75f,true);private boolean statsTextPending;
    ReadingStats.Amount statsPageAmount(){if(!session.supportsText()||closed)return null;int p=page;ReadingStats.Amount cached=statsPageAmounts.get(p);if(cached!=null||statsTextPending)return cached;statsTextPending=true;worker.execute(()->{ReadingStats.Amount a=new ReadingStats.Amount();try{if(!closed)a=ReadingStats.count(session.pageText(p));}catch(Exception|LinkageError|OutOfMemoryError ignored){}final ReadingStats.Amount result=a;activity.runOnUiThread(()->{statsTextPending=false;if(closed)return;statsPageAmounts.put(p,result);while(statsPageAmounts.size()>32)statsPageAmounts.remove(statsPageAmounts.keySet().iterator().next());});});return null;}
    int statsPage(){return page;}
    boolean statsVisible(){return !closed&&!loading&&inkMode==0&&selection==null&&!selectionPending&&textProgress==null&&popup==null&&(usesStrip()?strip!=null&&stripCache.containsKey(page):bitmap!=null);}
    void start(){if(usesStrip())startStrip();else go(page,PdfPageGestures.Axis.NONE);}
    private void startStrip(){
        if(closed)return;stopFling();bitmap=null;error="";
        if(strip!=null){buildStrip();stripScroll=restoreScroll();restoreStripPage();invalidate();return;}
        loading=true;invalidate();worker.execute(()->{PdfStripLayout layout=null;String failure="";try{
            if(count>FixedGeometryCache.MAX_PAGES)throw new IllegalArgumentException("页数超过连续模式上限");
            FixedGeometryCache cache=new FixedGeometryCache(activity.getCacheDir());boolean djvu=session instanceof DjvuSession;
            layout=cache.read(djvu,key,count);
            if(layout==null){int[] widths=new int[count],heights=new int[count];boolean complete=true;
                for(int i=0;i<count;i++){if(closed)return;try{int[] wh=session.size(i);if(wh[0]<1||wh[1]<1)throw new IOException("无效页面尺寸");widths[i]=wh[0];heights[i]=wh[1];}catch(Exception e){complete=false;widths[i]=612;heights[i]=792;}}
                if(closed)return;layout=new PdfStripLayout(widths,heights);if(complete)cache.write(djvu,key,widths,heights);
            }
        }catch(Exception|OutOfMemoryError e){failure=String.valueOf(e.getMessage());}
        final PdfStripLayout result=layout;final String msg=failure;activity.runOnUiThread(()->{if(closed)return;loading=false;if(result==null){state.continuous=false;state.layout=0;ui().notice("连续布局失败，已切换单页："+msg);go(page,PdfPageGestures.Axis.NONE);return;}strip=result;if(getWidth()==0||getHeight()==0){invalidate();return;}buildStrip();stripScroll=restoreScroll();restoreStripPage();invalidate();});});
    }
    private boolean usesStrip(){return state.continuous||state.layout!=0;}
    private boolean pagedStrip(){return usesStrip()&&!state.continuous;}
    private double restoreScroll(){return pagedStrip()?strip.pagedRestore(page,state.stripFraction):strip.restore(page,state.stripFraction);}
    private double anchorScroll(int p,float fraction,float screenY){return pagedStrip()?strip.pagedAnchor(p,fraction,screenY):strip.anchor(p,fraction,screenY);}
    private void buildStrip(){strip.build(getWidth(),getHeight(),zoom,state.widthFit,state.turns,dp(6),state.spread(getWidth()/density,getHeight()/density),state.cover,state.rtl);}
    private boolean pageVisible(int p){return strip!=null&&strip.vw>0&&(!pagedStrip()||(p>=strip.first(page)&&p<=strip.last(page)))&&strip.tops[p]+strip.hs[p]>stripScroll&&strip.tops[p]<stripScroll+getHeight();}
    private void restoreStripPage(){if(!pageVisible(page))updateStripPage();else dx=PdfPageGestures.bound(dx,strip.limitX(page));}
    private int adjacentPage(int direction){return usesStrip()&&strip!=null&&strip.spread?strip.adjacent(page,direction):page+direction;}

    private void updateStripPage(){if(strip==null)return;if(pagedStrip()){stripScroll=strip.pagedClamp(page,stripScroll);if(!pageVisible(page))for(int p=strip.first(page);p<=strip.last(page);p++)if(pageVisible(p)){page=p;break;}}else{stripScroll=strip.clamp(stripScroll);page=strip.current(stripScroll,page);}dx=PdfPageGestures.bound(dx,strip.limitX(page));}
    private void stopFling(){if(!fling.isFinished())fling.forceFinished(true);}
    private void stripMove(float x,float y){if(strip==null)return;stripScroll+=y;dx+=x;updateStripPage();invalidate();}
    private void stripZoom(float value,float oldX,float oldY,float newX,float newY){if(strip==null)return;int hit=strip.hit(stripScroll,oldX,oldY,dx),p=hit>=0&&pageVisible(hit)?hit:pagedStrip()?page:strip.focus(stripScroll,oldY);float f=strip.fraction(p,stripScroll+oldY),oldWidth=strip.ws[p],rel=(oldX-strip.centerX(p,dx))/oldWidth;zoom=value;buildStrip();stripScroll=anchorScroll(p,f,newY);dx=newX-getWidth()/2f-strip.offsets[p]-rel*strip.ws[p];page=p;restoreStripPage();invalidate();}
    private void stripRelayout(){if(strip==null)return;if(strip.vw<=0){buildStrip();stripScroll=restoreScroll();restoreStripPage();invalidate();return;}int p=page;float f=strip.fraction(p,stripScroll+strip.vh/2),horizontal=Math.max(-.5f,Math.min(.5f,(strip.vw/2-strip.centerX(p,dx))/strip.ws[p]));buildStrip();stripScroll=anchorScroll(p,f,getHeight()/2f);dx=-strip.offsets[p]-horizontal*strip.ws[p];page=p;restoreStripPage();invalidate();}
    @Override public void computeScroll(){if(!state.continuous||strip==null)return;if(fling.computeScrollOffset()){int v=fling.getCurrY();double old=stripScroll;int delta=v-flingLast;stripMove(0,delta);flingLast=v;if(old==stripScroll&&delta!=0)stopFling();if(!fling.isFinished())postInvalidateOnAnimation();else saveState();}}
    private void toggleContinuous(){if(loading)return;stopFling();boolean before=usesStrip();state.continuous=!state.continuous;state.stripFraction=-1;if(before&&usesStrip()&&strip!=null){stripScroll=restoreScroll();restoreStripPage();invalidate();}else if(usesStrip())startStrip();else{stripCache.clear();go(page,PdfPageGestures.Axis.NONE);}saveState();}
    private int renderSize(int p){float w=strip.ws[p],h=strip.hs[p],longest=Math.max(w,h);double ratio=Math.min(strip.widths[p],strip.heights[p])/(double)Math.max(strip.widths[p],strip.heights[p]);return (int)Math.max(1,Math.min(Math.min(2400,Math.sqrt(2000000/ratio)),Math.max(480,longest*1.15)));}
    private void requestStrip(int p){if(stripPending||closed)return;stripPending=true;int size=renderSize(p);worker.execute(()->{Bitmap b=null;try{if(!closed)b=session.render(p,size);}catch(Exception|OutOfMemoryError ignored){}final Bitmap result=b;activity.runOnUiThread(()->{stripPending=false;if(closed||!usesStrip()){if(result!=null)result.recycle();return;}if(strip==null||!wantedStripPages().contains(p)||(android.os.SystemClock.uptimeMillis()<deferPrefetchUntil&&!pageVisible(p))){if(result!=null)result.recycle();invalidate();return;}if(result==null)stripFailed.add(p);else {stripCache.put(p,result);trimStripCache();}invalidate();});});}
    private void trimStripCache(){long bytes=0;for(Bitmap b:stripCache.values())bytes+=b.getAllocationByteCount();while(bytes>48L*1024*1024&&stripCache.size()>2){Integer victim=null;for(int candidate:stripCache.keySet())if(candidate!=page&&!pageVisible(candidate)){victim=candidate;break;}if(victim==null)break;bytes-=stripCache.remove(victim).getAllocationByteCount();}}
    private ArrayList<Integer> wantedStripPages(){
        int first=pagedStrip()?strip.first(page):strip.at(stripScroll),last=pagedStrip()?strip.last(page):strip.last(strip.at(stripScroll+getHeight()));
        ArrayList<Integer> wanted=new ArrayList<>();wanted.add(page);for(int d=1;wanted.size()<6&&(page-d>=first||page+d<=last);d++){if(page-d>=first)wanted.add(page-d);if(wanted.size()<6&&page+d<=last)wanted.add(page+d);}for(int p=last+1;p<count&&p<=last+2&&wanted.size()<6;p++)wanted.add(p);for(int p=first-1;p>=0&&p>=first-2&&wanted.size()<6;p--)wanted.add(p);
        return wanted;
    }
    private void drawStrip(Canvas c){
        if(strip==null||strip.vw<=0||getHeight()<=0)return;int first=pagedStrip()?strip.first(page):strip.at(stripScroll),last=pagedStrip()?strip.last(page):strip.last(strip.at(stripScroll+getHeight()));
        ArrayList<Integer> wanted=wantedStripPages();
        stripCache.keySet().removeIf(i->!wanted.contains(i));
        for(int i=first;i<=last;i++){float w=strip.unrotatedW(i),h=strip.unrotatedH(i);c.save();c.translate(strip.centerX(i,dx),strip.centerY(i,stripScroll));c.rotate(state.turns*90f);RectF dest=new RectF(-w/2,-h/2,w/2,h/2);Bitmap b=stripCache.get(i);paint.setColor(Color.WHITE);if(b!=null)c.drawBitmap(b,null,dest,paint);else{c.drawRect(dest,paint);paint.setColor(0xff777777);paint.setTextSize(dp(14));paint.setTextAlign(Paint.Align.CENTER);c.drawText(stripFailed.contains(i)?"无法渲染第 "+(i+1)+" 页":"第 "+(i+1)+" 页",0,0,paint);paint.setTextAlign(Paint.Align.LEFT);}drawInk(c,w,h,i);drawTextMarks(c,w,h,i);c.restore();}
        // Visible missing pages always precede speculative prefetch. Do not decode nearby
        // pages during a fling or pinch; a completed obsolete request is discarded above.
        if(!stripPending)for(int p:wanted)if(pageVisible(p)&&!stripCache.containsKey(p)&&!stripFailed.contains(p)){requestStrip(p);return;}
        if(!stripPending&&!pinch.isInProgress()&&fling.isFinished()){
            for(int p:wanted){Bitmap b=stripCache.get(p);if(pageVisible(p)&&b!=null&&!stripFailed.contains(p)&&renderSize(p)>Math.max(b.getWidth(),b.getHeight())*1.6f){requestStrip(p);return;}}
            if(android.os.SystemClock.uptimeMillis()>=deferPrefetchUntil)for(int p:wanted)if(!stripCache.containsKey(p)&&!stripFailed.contains(p)){requestStrip(p);return;}
        }

    }
    private void go(int n){go(n,PdfPageGestures.Axis.VERTICAL);}
    private void go(int n,PdfPageGestures.Axis axis){
        matchGeneration++;matchPage=-1;matchBoxes=Collections.emptyList();
        if(closed||loading||n<0||n>=count)return;
        clearTextSelection();
        if(usesStrip()&&strip!=null){stopFling();int direction=Integer.compare(n,page);page=n;stripScroll=pagedStrip()?(axis==PdfPageGestures.Axis.VERTICAL&&direction<0?strip.pagedBottom(n):strip.pagedTop(n)):strip.jump(n);dx=PdfPageGestures.bound(-strip.offsets[n],strip.limitX(n));saveState();invalidate();return;}
        int direction=Integer.compare(n,page);
        float relativeX=PdfPageGestures.fraction(dx,limitX()),relativeY=PdfPageGestures.fraction(dy,limitY());
        requested=n;loading=true;error="";edgeSwipe.reset();invalidate();worker.execute(()->{
        Bitmap b=null;String err="";try{b=session.render(n,2400);}catch(Exception ex){err=String.valueOf(ex.getMessage());}catch(OutOfMemoryError ex){err="页面过大，内存不足";}
        final Bitmap result=b;final String message=err;activity.runOnUiThread(()->{if(closed){if(result!=null)result.recycle();return;}loading=false;if(result!=null){bitmap=result;page=requested;
            // Keep the fit-relative zoom. Enter the opposite edge on the travel axis;
            // retain relative position on the other axis, even for different page sizes.
            if(direction==0){dx=0;dy=state.widthFit?limitY():0;}
            else if(axis==PdfPageGestures.Axis.VERTICAL){dx=relativeX*limitX();dy=PdfPageGestures.enter(direction)*limitY();}
            else if(axis==PdfPageGestures.Axis.HORIZONTAL){dx=PdfPageGestures.enter(direction)*limitX();dy=relativeY*limitY();}
            else{dx=0;dy=limitY();}
            clamp();saveState();}else{error="无法渲染页面："+message;}invalidate();});
    });}
    private float fit(){return bitmap==null?1:PdfViewState.fit(getWidth(),getHeight(),bitmap.getWidth(),bitmap.getHeight(),state.widthFit,state.turns);}
    private float rotatedW(){return bitmap==null?0:((state.turns&1)==0?bitmap.getWidth():bitmap.getHeight());}
    private float rotatedH(){return bitmap==null?0:((state.turns&1)==0?bitmap.getHeight():bitmap.getWidth());}
    private float limitX(){return PdfPageGestures.limit(rotatedW()*fit()*zoom,getWidth());}
    private float limitY(){return PdfPageGestures.limit(rotatedH()*fit()*zoom,getHeight());}
    private void clamp(){dx=PdfPageGestures.bound(dx,limitX());dy=PdfPageGestures.bound(dy,limitY());}
    private String pageLabel(){return usesStrip()&&strip!=null&&strip.spread&&strip.first(page)!=strip.last(page)?(strip.first(page)+1)+"–"+(strip.last(page)+1)+" / "+count+"（"+(page+1)+"）":(page+1)+" / "+count;}
    private void chooseSpread(){if(loading)return;String[] options={"单页","双页","自动"};dialog().setTitle("页面布局").setSingleChoiceItems(options,state.layout,(d,w)->{d.dismiss();boolean before=usesStrip();state.layout=w;if(!before&&usesStrip()){state.stripFraction=-1;startStrip();}else if(before&&!usesStrip()){stripCache.clear();go(page,PdfPageGestures.Axis.NONE);}else if(usesStrip()&&strip!=null)stripRelayout();saveState();invalidate();}).setNegativeButton("取消",null).show();}
    private void spreadSettings(){if(loading)return;boolean[] values={state.cover,state.rtl};dialog().setTitle("双页设置").setMultiChoiceItems(new String[]{"封面单独显示","从右向左排列"},values,(d,w,b)->values[w]=b).setPositiveButton("保存",(d,w)->{state.cover=values[0];state.rtl=values[1];if(usesStrip()&&strip!=null)stripRelayout();saveState();invalidate();}).setNegativeButton("取消",null).show();}
    private AppColors appColors(){return activity.activeAppColors();}
    private int bg(){return state.dark?0xff101010:appColors().bg;}
    private int fg(){return state.dark?0xffeeeeee:appColors().fg;}
    private int field(){return ui().field;}
    UiStyle ui(){return new UiStyle(activity,bg(),fg());}
    boolean saveState(){state.zoom=zoom;if(!loading&&usesStrip()&&strip!=null&&strip.vw>0){state.stripFraction=pagedStrip()?strip.fraction(page,stripScroll+getHeight()/2f):strip.savedFraction(page,stripScroll);}if(!stateReadable)return false;try{records.writeRecord(ReadingRecordStorage.FIXED,key,new FixedReadingRecord(page,state).encode());return true;}catch(IOException e){ui().notice("阅读位置保存失败");return false;}}
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){if(w<=0||h<=0)return;clearTextSelection();if(usesStrip()&&strip!=null){stopFling();if(strip.vw<=0){buildStrip();stripScroll=restoreScroll();restoreStripPage();invalidate();}else stripRelayout();dismissMenu();return;}if(bitmap!=null&&ow>0&&oh>0){float oldFit=PdfViewState.fit(ow,oh,bitmap.getWidth(),bitmap.getHeight(),state.widthFit,state.turns);float fx=PdfPageGestures.fraction(dx,PdfPageGestures.limit(rotatedW()*oldFit*zoom,ow)),fy=PdfPageGestures.fraction(dy,PdfPageGestures.limit(rotatedH()*oldFit*zoom,oh));dx=fx*limitX();dy=fy*limitY();}clamp();if(ow==0&&state.widthFit)dy=limitY();dismissMenu();}
    @Override protected void onDraw(Canvas c){super.onDraw(c);c.drawColor(bg());if(usesStrip()){drawStrip(c);}else if(bitmap!=null){float s=fit()*zoom,w=bitmap.getWidth()*s,h=bitmap.getHeight()*s;c.save();c.translate(getWidth()/2f+dx,getHeight()/2f+dy);c.rotate(state.turns*90f);paint.setColor(Color.WHITE);c.drawBitmap(bitmap,null,new RectF(-w/2,-h/2,w/2,h/2),paint);drawInk(c,w,h,page);drawTextMarks(c,w,h,page);c.restore();}drawHandles(c);String msg=loading?"正在加载…":error.isEmpty()?(pageLabel()):error;paint.setTextSize(14*density);paint.setColor(bg());float width=Math.min(getWidth(),paint.measureText(msg)+20*density);c.drawRect(getWidth()-width,getHeight()-28*density,getWidth(),getHeight(),paint);paint.setColor(fg());paint.setTextAlign(Paint.Align.RIGHT);c.drawText(msg,getWidth()-8*density,getHeight()-8*density,paint);paint.setTextAlign(Paint.Align.LEFT);}
    private boolean multi=false;private float startX,startY;
    @Override public boolean onTouchEvent(android.view.MotionEvent e){
        if(inkMode!=0)return touchInk(e);
        if(touchSelection(e))return true;
        int action=e.getActionMasked();
        if(action==android.view.MotionEvent.ACTION_DOWN){flingTouch=!fling.isFinished();stopFling();multi=false;doubleTapped=false;edgeSwipe.reset();startX=e.getX();startY=e.getY();}
        if(action==android.view.MotionEvent.ACTION_POINTER_DOWN){multi=true;edgeSwipe.reset();android.view.MotionEvent cancel=android.view.MotionEvent.obtain(e);cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);gestures.onTouchEvent(cancel);cancel.recycle();}
        pinch.onTouchEvent(e);if(!multi)gestures.onTouchEvent(e);
        if(action==android.view.MotionEvent.ACTION_UP){
            if(!state.continuous&&!multi&&!doubleTapped&&!loading&&(usesStrip()?strip!=null:bitmap!=null)){
                int direction=edgeSwipe.direction(48*density);
                PdfPageGestures.Axis axis=edgeSwipe.axis();
                if(direction!=0){if(axis==PdfPageGestures.Axis.HORIZONTAL&&usesStrip()&&strip!=null&&strip.spread&&state.rtl)direction=-direction;go(adjacentPage(direction),axis);}
            }
            if((bitmap!=null||strip!=null)&&!loading)saveState();edgeSwipe.reset();
        }else if(action==android.view.MotionEvent.ACTION_CANCEL){edgeSwipe.reset();}
        return true;
    }
    // Text selection lives in page-relative coordinates, never in the raster bitmap.
    private PdfTextSelection selection;private int selectionEpoch,dragHandle;private PdfTextSelection dragAnchor;private boolean selectingGesture,selectionPending;
    private PopupWindow selectionBar;private float dragX,dragY,dragOffsetX,dragOffsetY;private long lastDragRequest;private int selectionActionPage;
    private final Paint handlePaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private int selectionAccent(){return state.dark?0xff90bddf:appColors().accent;}
    private int visiblePageAt(float x,float y){if(loading)return -1;if(usesStrip()){if(strip==null)return -1;int p=strip.hit(stripScroll,x,y,dx);return p>=0&&pageVisible(p)&&stripCache.containsKey(p)?p:-1;}return bitmap==null?-1:page;}
    private float[] geometry(int p){if(usesStrip()){if(strip==null||!pageVisible(p)||!stripCache.containsKey(p))return null;return new float[]{strip.unrotatedW(p),strip.unrotatedH(p),strip.centerX(p,dx),strip.centerY(p,stripScroll)};}if(bitmap==null||p!=page||loading)return null;float s=fit()*zoom;return new float[]{bitmap.getWidth()*s,bitmap.getHeight()*s,getWidth()/2f+dx,getHeight()/2f+dy};}
    private float[] normalized(int p,float x,float y){float[] g=geometry(p);return g==null?null:PdfInk.inverse(x-g[2],y-g[3],g[0],g[1],state.turns);}
    private float[] handle(PdfTextSelection s,boolean first){float[] g=geometry(s.page);return g==null?null:PdfTextSelection.screen(first?s.sx:s.ex,first?s.sy:s.ey,g[0],g[1],state.turns,g[2],g[3]);}
    private void drawTextBoxes(Canvas c,List<PdfTextSelection.Box> boxes,int color,int alpha,float w,float h){inkPaint.setStyle(Paint.Style.FILL);inkPaint.setColor(color);inkPaint.setAlpha(alpha);for(PdfTextSelection.Box b:boxes)c.drawRect((b.l-.5f)*w,(b.t-.5f)*h,(b.r-.5f)*w,(b.b-.5f)*h,inkPaint);}
    private void drawTextMarks(Canvas c,float w,float h,int p){for(PdfInk.Mark m:ink.marks)if(m.page==p)drawTextBoxes(c,m.boxes,m.color,85,w,h);if(matchPage==p)drawTextBoxes(c,matchBoxes,0xffedbe40,95,w,h);if(selection!=null&&selection.page==p)drawTextBoxes(c,selection.boxes,selectionAccent(),59,w,h);}
    // Same mirrored 44x40 SVG silhouette as the reflowable reader, anchored at (32,7)/(12,7).
    private void drawHandle(Canvas c,float x,float y,boolean first,boolean active){
        c.save();c.translate(x,y);c.scale(first?density:-density,density);c.translate(-32,-7);
        Path shape=new Path();shape.moveTo(32,7);shape.lineTo(32,18);shape.cubicTo(32,25,27,29,20,29);
        shape.cubicTo(15.03f,29,11,24.97f,11,20);shape.cubicTo(11,15.03f,15.03f,11,20,11);shape.cubicTo(24,11,28,14,32,12);shape.close();
        int alpha=active?255:143;handlePaint.setStyle(Paint.Style.FILL);handlePaint.setColor(selectionAccent());handlePaint.setAlpha(alpha);c.drawPath(shape,handlePaint);
        handlePaint.setStyle(Paint.Style.STROKE);handlePaint.setStrokeJoin(Paint.Join.ROUND);handlePaint.setStrokeWidth(1.1f);handlePaint.setColor(bg());handlePaint.setAlpha(alpha);c.drawPath(shape,handlePaint);
        handlePaint.setColor(selectionAccent());handlePaint.setAlpha(alpha);handlePaint.setStrokeWidth(2);handlePaint.setStrokeCap(Paint.Cap.ROUND);c.drawLine(32,7,32,18,handlePaint);c.restore();
    }
    private void drawHandles(Canvas c){if(selection==null)return;for(boolean first:new boolean[]{true,false}){int id=first?1:2;float[] pt=handle(selection,first);if(dragHandle==id)drawHandle(c,dragX,dragY,first,true);else if(pt!=null)drawHandle(c,pt[0],pt[1],first,false);}}
    private float handleDistance(float[] anchor,boolean first,float x,float y){
        return anchor==null?Float.MAX_VALUE:PdfSelectionChrome.hitDistance(anchor[0],anchor[1],first,x,y,density);
    }
    private void hideSelectionBar(){if(selectionBar!=null){PopupWindow p=selectionBar;selectionBar=null;p.dismiss();}}
    boolean clearTextSelection(){boolean had=selection!=null||selectionPending||selectionBar!=null;selectionEpoch++;selectionPending=false;selection=null;selectingGesture=false;dragHandle=0;dragAnchor=null;selectionActionPage=0;hideSelectionBar();invalidate();return had;}
    private void startTextSelection(float x,float y){if(closed||loading||inkMode!=0||!session.supportsText())return;int p=visiblePageAt(x,y);float[] pt=p<0?null:normalized(p,x,y);if(pt==null||!PdfInk.inside(pt[0],pt[1]))return;stopFling();edgeSwipe.reset();clearTextSelection();selectingGesture=true;requestSelection(p,pt[0],pt[1],null,false);}
    private void requestSelection(int p,float x,float y,PdfTextSelection anchor,boolean first){
        int token=++selectionEpoch;selectionPending=true;hideSelectionBar();worker.execute(()->{PdfTextSelection value=null;String failure="";try{if(!closed)value=session.selectText(p,x,y,anchor,first);}catch(Exception|LinkageError|OutOfMemoryError e){android.util.Log.w("ShuhengPdf","Selection failed on page "+(p+1),e);failure="无法读取文字选区（"+e.getClass().getSimpleName()+"）";}final PdfTextSelection next=value;final String message=failure;activity.runOnUiThread(()->{if(closed||token!=selectionEpoch)return;selectionPending=false;if(geometry(p)==null){clearTextSelection();return;}if(next!=null){selection=next;activity.observeFixedSelection(this,next.text);}else if(anchor==null){selection=null;ui().notice(message.isEmpty()?"此处未获取文字选区":message);}else if(dragHandle==0)ui().notice(message.isEmpty()?"未能扩展选区":message);invalidate();if(!selectingGesture&&dragHandle==0)showSelectionBar();});});
    }
    private boolean touchSelection(MotionEvent e){int action=e.getActionMasked();if(action==MotionEvent.ACTION_POINTER_DOWN){clearTextSelection();selectingGesture=false;return false;}
        if(selectingGesture){if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){selectingGesture=false;edgeSwipe.reset();if(action==MotionEvent.ACTION_CANCEL)clearTextSelection();else if(!selectionPending)showSelectionBar();}return true;}
        if(action==MotionEvent.ACTION_DOWN&&selectionPending){clearTextSelection();return false;}
        if(selection==null)return false;
        if(action==MotionEvent.ACTION_DOWN){float[] a=handle(selection,true),b=handle(selection,false);float da=handleDistance(a,true,e.getX(),e.getY()),db=handleDistance(b,false,e.getX(),e.getY());if(Math.min(da,db)<Float.MAX_VALUE){dragHandle=da<=db?1:2;dragAnchor=selection;lastDragRequest=0;float[] anchor=dragHandle==1?a:b;dragOffsetX=e.getX()-anchor[0];dragOffsetY=e.getY()-anchor[1];dragX=anchor[0];dragY=anchor[1];hideSelectionBar();invalidate();return true;}clearTextSelection();return false;}
        if(dragHandle!=0){if(action==MotionEvent.ACTION_MOVE){dragX=e.getX()-dragOffsetX;dragY=e.getY()-dragOffsetY;long now=android.os.SystemClock.uptimeMillis();if(!selectionPending&&now-lastDragRequest>=90){float[] pt=normalized(selection.page,dragX,dragY);if(pt!=null){lastDragRequest=now;requestSelection(selection.page,PdfTextSelection.clamp(pt[0]),PdfTextSelection.clamp(pt[1]),dragAnchor,dragHandle==1);}}invalidate();}else if(action==MotionEvent.ACTION_UP){int p=selection.page;boolean first=dragHandle==1;PdfTextSelection fixed=dragAnchor;dragHandle=0;dragAnchor=null;float[] pt=normalized(p,e.getX()-dragOffsetX,e.getY()-dragOffsetY);if(pt!=null)requestSelection(p,PdfTextSelection.clamp(pt[0]),PdfTextSelection.clamp(pt[1]),fixed,first);else clearTextSelection();}else if(action==MotionEvent.ACTION_CANCEL){dragHandle=0;dragAnchor=null;selectionEpoch++;selectionPending=false;invalidate();showSelectionBar();}return true;}return false;
    }
    private static final class SelectionAction{final int icon;final String desc;final Runnable run;SelectionAction(int icon,String desc,Runnable run){this.icon=icon;this.desc=desc;this.run=run;}}
    private void selectionAction(LinearLayout row,SelectionAction action,int width){
        // The icon is the ImageButton's content, not a layer of its background.
        ImageButton b=new ImageButton(activity);b.setBackground(UiStyle.ripple(activity,Color.TRANSPARENT,fg(),0));b.setImageResource(action.icon);b.setImageTintList(ColorStateList.valueOf(fg()));b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);b.setPadding(0,0,0,0);b.setContentDescription(action.desc);b.setTooltipText(action.desc);b.setOnClickListener(v->action.run.run());row.addView(b,new LinearLayout.LayoutParams(width,dp(44)));
    }
    private void showSelectionBar(){if(closed||selection==null||selectionPending||selectingGesture||dragHandle!=0||!isShown())return;hideSelectionBar();PdfTextSelection selected=selection;float[] a=handle(selected,true),b=handle(selected,false),g=geometry(selected.page);if(a==null||b==null||g==null)return;
        List<SelectionAction> items=new ArrayList<>();
        items.add(new SelectionAction(org.calibreport.probe.R.drawable.selection_copy,"复制",()->{android.content.ClipboardManager cm=(android.content.ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);cm.setPrimaryClip(android.content.ClipData.newPlainText("PDF",selected.text));clearTextSelection();ui().notice("已复制");}));
        items.add(new SelectionAction(org.calibreport.probe.R.drawable.selection_search,"词典与查询",()->{clearTextSelection();activity.lookupFixedText(this,selected.text);}));
        if(inkReadable)items.add(new SelectionAction(org.calibreport.probe.R.drawable.selection_highlight,"文字高亮",()->saveMark(selected,"",highlightColor)));
        items.add(new SelectionAction(org.calibreport.probe.R.drawable.selection_quote,"收集引文",()->collectSelectedQuote(selected)));
        if(inkReadable)items.add(new SelectionAction(org.calibreport.probe.R.drawable.selection_pencil,"文字笔记",()->editSelectedMark(selected)));
        items.add(new SelectionAction(org.calibreport.probe.R.drawable.selection_book_search,"全文搜索选中文字",()->{clearTextSelection();searchText(selected.text.trim());}));
        items.add(new SelectionAction(org.calibreport.probe.R.drawable.selection_book_search,"跨书检索",()->{clearTextSelection();activity.requestFixedCrossSearch(this,selected.text.trim());}));
        items.add(new SelectionAction(org.calibreport.probe.R.drawable.selection_close,"取消选词",this::clearTextSelection));
        int available=Math.max(1,getWidth()-dp(12)),inset=dp(2),cell=dp(44);int slots=Math.max(2,(available-2*inset)/cell);int perPage=PdfSelectionChrome.perPage(items.size(),slots),pages=(items.size()+perPage-1)/perPage;selectionActionPage=Math.min(selectionActionPage,pages-1);
        int first=selectionActionPage*perPage,last=Math.min(first+perPage,items.size()),visible=last-first+(pages>1?1:0);int width=Math.min(available,visible*cell+2*inset);cell=Math.max(1,Math.min(cell,(width-2*inset)/visible));
        LinearLayout actions=row();actions.setPadding(inset,inset,inset,inset);actions.setBackground(UiStyle.shape(activity,(bg()&0x00ffffff)|0xdb000000,UiStyle.CONTROL_RADIUS,ui().line));
        for(int i=first;i<last;i++)selectionAction(actions,items.get(i),cell);
        if(pages>1)selectionAction(actions,new SelectionAction(org.calibreport.probe.R.drawable.selection_more,selectionActionPage==pages-1?"返回常用操作":"更多操作",()->{selectionActionPage=(selectionActionPage+1)%pages;showSelectionBar();}),cell);
        int height=dp(52),edge=dp(6);float leftBound=Math.min(a[0],b[0]),rightBound=Math.max(a[0],b[0]),topBound=Math.min(a[1],b[1]),bottomBound=Math.max(a[1],b[1]);
        for(PdfTextSelection.Box box:selected.boxes){float[] p1=PdfTextSelection.screen(box.l,box.t,g[0],g[1],state.turns,g[2],g[3]),p2=PdfTextSelection.screen(box.r,box.b,g[0],g[1],state.turns,g[2],g[3]);leftBound=Math.min(leftBound,Math.min(p1[0],p2[0]));rightBound=Math.max(rightBound,Math.max(p1[0],p2[0]));topBound=Math.min(topBound,Math.min(p1[1],p2[1]));bottomBound=Math.max(bottomBound,Math.max(p1[1],p2[1]));}
        int left=PdfSelectionChrome.position((leftBound+rightBound)/2-width/2f,edge,getWidth()-width-edge),top=PdfSelectionChrome.toolbarY(topBound,bottomBound,height,getHeight(),density);
        PopupWindow p=new PopupWindow(actions,width,height,false);p.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));p.setElevation(dp(3));p.setTouchable(true);p.setOutsideTouchable(false);p.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);selectionBar=p;int[] xy=new int[2];getLocationInWindow(xy);p.showAtLocation(this,Gravity.TOP|Gravity.LEFT,xy[0]+left,xy[1]+top);
    }
    private void collectSelectedQuote(PdfTextSelection s){if(s.text.length()>QuoteStore.MAX_TEXT){ui().notice("单条引文最多4000字符");return;}clearTextSelection();worker.execute(()->{String raw=null;try{if(!closed)raw=session.pageText(s.page);}catch(Exception|LinkageError ignored){}final String pageText=raw;activity.runOnUiThread(()->{if(!closed)activity.collectFixedQuote(this,key,s,pageText);});});}
    private void saveMark(PdfTextSelection s,String note,int color){if(s.text.length()>4000){ui().notice("单条文字批注最多4000字符");return;}try{PdfInk.Mark old=null;for(PdfInk.Mark m:ink.marks)if(m.matches(s.page,s.start,s.stop,s.text,s.boxes)){old=m;break;}saveMarkRecord(new PdfInk.Mark(s.page,s.start,s.stop,color,s.text,note.isEmpty()&&old!=null?old.note:note,s.boxes));}catch(IllegalArgumentException e){ui().notice("文字批注内容无效");}}
    private boolean saveMarkRecord(PdfInk.Mark m){if(!inkReadable)return false;ArrayList<PdfInk.Mark> old=new ArrayList<>(ink.marks);if(!ink.putMark(m)){ui().notice("文字批注数量或容量已达上限");return false;}try{records.writeRecord(ReadingRecordStorage.INK,key,ink.encode());inkDirty=false;clearTextSelection();invalidate();return true;}catch(IOException e){ink.marks.clear();ink.marks.addAll(old);ui().notice("文字批注保存失败");return false;}}
    private void editSelectedMark(PdfTextSelection s){hideSelectionBar();PdfInk.Mark existing=null;for(PdfInk.Mark m:ink.marks)if(m.matches(s.page,s.start,s.stop,s.text,s.boxes)){existing=m;break;}final PdfInk.Mark old=existing;EditText note=new EditText(activity);note.setHint("笔记");note.setText(old==null?"":old.note);note.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4000)});ui().input(note);dialog().setTitle("文字笔记").setView(note).setNegativeButton("取消",(d,w)->showSelectionBar()).setPositiveButton("保存",(d,w)->{try{saveMarkRecord(new PdfInk.Mark(s.page,s.start,s.stop,old==null?highlightColor:old.color,s.text,note.getText().toString(),s.boxes));}catch(IllegalArgumentException e){ui().notice("笔记内容无效");}}).show();}
    private void exportTextMarks(){List<PdfInk.Mark> list=new ArrayList<>(ink.marks);list.sort(Comparator.comparingInt((PdfInk.Mark m)->m.page).thenComparingInt(m->m.start));StringBuilder out=new StringBuilder(title).append("\n\n");for(PdfInk.Mark m:list){out.append("第 ").append(m.page+1).append(" 页\n").append(m.text).append("\n");if(!m.note.isEmpty())out.append("笔记：").append(m.note).append("\n");out.append("\n");}activity.exportFixedNotes(this,out.toString());}
    private void textMarks(){clearTextSelection();if(ink.marks.isEmpty()){ui().notice("暂无文字批注");return;}List<PdfInk.Mark> list=new ArrayList<>(ink.marks);list.sort(Comparator.comparingInt((PdfInk.Mark m)->m.page).thenComparingInt(m->m.start));String[] labels=new String[list.size()];for(int i=0;i<labels.length;i++){PdfInk.Mark m=list.get(i);labels[i]="第 "+(m.page+1)+" 页  "+m.text+(m.note.isEmpty()?"":"\n"+m.note);}dialog().setTitle("文字批注").setItems(labels,(d,w)->markDetail(list.get(w))).setNegativeButton("关闭",null).show();}
    private void markDetail(PdfInk.Mark m){dialog().setTitle("第 "+(m.page+1)+" 页 · "+(m.text.length()>45?m.text.substring(0,45)+"…":m.text)).setItems(new String[]{"定位原页","编辑笔记","更改颜色","删除批注"},(d,w)->{if(w==0)go(m.page,PdfPageGestures.Axis.NONE);else if(w==1){EditText input=new EditText(activity);input.setText(m.note);input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4000)});ui().input(input);dialog().setTitle("编辑笔记").setView(input).setNegativeButton("取消",null).setPositiveButton("保存",(a,b)->{try{saveMarkRecord(m.edited(m.color,input.getText().toString()));}catch(IllegalArgumentException e){ui().notice("笔记内容无效");}}).show();}else if(w==2){dialog().setTitle("文字高亮颜色").setItems(new String[]{"黄色","绿色","蓝色","粉色","红色","黑色"},(a,b)->saveMarkRecord(m.edited(PdfInk.COLORS[b],m.note))).setNegativeButton("取消",null).show();}else dialog().setTitle("删除这条文字批注？").setNegativeButton("取消",null).setPositiveButton("删除",(a,b)->{int at=ink.marks.indexOf(m);if(at<0)return;ink.marks.remove(at);try{records.writeRecord(ReadingRecordStorage.INK,key,ink.encode());invalidate();}catch(IOException e){ink.marks.add(at,m);ui().notice("删除失败");}}).show();}).setNegativeButton("关闭",null).show();}
    void jumpToQuotePage(int p){if(p>=0&&p<count){page=p;requested=p;state.stripFraction=-1;}}
    private void drawStroke(Canvas c,PdfInk.Stroke s,float w,float h){
        if(s.size()==0)return;inkPaint.setColor(s.color);inkPaint.setAlpha(s.highlight?95:255);inkPaint.setStrokeWidth(Math.max(.5f,s.width/65535f*Math.min(w,h)));inkPaint.setStrokeCap(Paint.Cap.ROUND);inkPaint.setStrokeJoin(Paint.Join.ROUND);inkPaint.setStyle(Paint.Style.STROKE);
        float x=s.x(0)*w-w/2,y=s.y(0)*h-h/2;if(s.size()==1){inkPaint.setStyle(Paint.Style.FILL);c.drawCircle(x,y,inkPaint.getStrokeWidth()/2,inkPaint);return;}
        Path path=new Path();path.moveTo(x,y);for(int i=1;i<s.size();i++)path.lineTo(s.x(i)*w-w/2,s.y(i)*h-h/2);c.drawPath(path,inkPaint);
    }
    private void drawInk(Canvas c,float w,float h,int p){c.save();c.clipRect(-w/2,-h/2,w/2,h/2);for(PdfInk.Stroke s:ink.strokes)if(s.page==p)drawStroke(c,s,w,h);if(liveStroke!=null&&liveStroke.page==p)drawStroke(c,liveStroke,w,h);c.restore();}
    private float[] inkPoint(float x,float y){if(usesStrip()&&strip!=null)return PdfInk.inverse(x-strip.centerX(inkPage,dx),y-strip.centerY(inkPage,stripScroll),strip.unrotatedW(inkPage),strip.unrotatedH(inkPage),state.turns);float s=fit()*zoom;return PdfInk.inverse(x-getWidth()/2f-dx,y-getHeight()/2f-dy,bitmap.getWidth()*s,bitmap.getHeight()*s,state.turns);}
    private void inkSample(float x,float y){if(inkPage<0||inkOutside)return;float[] pt=inkPoint(x,y);if(!PdfInk.inside(pt[0],pt[1])){inkOutside=true;return;}if(inkMode==3){float w,h;if(usesStrip()){w=strip.unrotatedW(inkPage);h=strip.unrotatedH(inkPage);}else{float s=fit()*zoom;w=bitmap.getWidth()*s;h=bitmap.getHeight()*s;}if(ink.erase(inkPage,pt[0],pt[1],w,h,dp(9)))inkDirty=true;}else if(liveStroke!=null)liveStroke.add(pt[0],pt[1]);}
    private void persistInk(){if(inkReadable&&inkDirty){try{records.writeRecord(ReadingRecordStorage.INK,key,ink.encode());inkDirty=false;}catch(IOException e){ui().notice("标注保存失败");}}}
    private boolean touchInk(MotionEvent e){
        if(loading||(usesStrip()?strip==null:bitmap==null))return true;int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){stopFling();inkMulti=false;inkOutside=false;liveStroke=null;inkPage=usesStrip()?strip.hit(stripScroll,e.getX(),e.getY(),dx):page;if(usesStrip()&&inkPage>=0&&(!pageVisible(inkPage)||!stripCache.containsKey(inkPage)))inkPage=-1;if(inkPage>=0){lastInkPage=inkPage;float[] pt=inkPoint(e.getX(),e.getY());if(PdfInk.inside(pt[0],pt[1])&&inkMode!=3){liveStroke=new PdfInk.Stroke(inkPage,inkMode==1,inkMode==1?highlightColor:penColor,PdfInk.quantize(inkMode==1?.026f:.0038f));}if(inkMode!=3)inkSample(e.getX(),e.getY());}}
        else if(action==MotionEvent.ACTION_POINTER_DOWN){inkMulti=true;liveStroke=null;persistInk();}
        pinch.onTouchEvent(e);
        if(!inkMulti&&(action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP)){for(int i=0;i<e.getHistorySize();i++)inkSample(e.getHistoricalX(i),e.getHistoricalY(i));inkSample(e.getX(),e.getY());}
        if(action==MotionEvent.ACTION_UP){if(liveStroke!=null){if(ink.add(liveStroke))inkDirty=true;else ui().notice("标注数量已达上限");}liveStroke=null;persistInk();saveState();}
        if(action==MotionEvent.ACTION_CANCEL){liveStroke=null;persistInk();}
        invalidate();return true;
    }
    private void inkButton(LinearLayout r,int type,String desc,Runnable action){
        View b=new View(activity){final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);@Override protected void onDraw(Canvas c){super.onDraw(c);c.save();c.translate(getWidth()/2f,getHeight()/2f);float unit=dp(24)/24f;c.scale(unit,unit);p.setColor(fg());p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(Paint.Style.STROKE);if(type==1||type==2){Path a=new Path();a.moveTo(-8,8);a.lineTo(-6,1);a.lineTo(5,-10);a.lineTo(10,-5);a.lineTo(-1,6);a.close();c.drawPath(a,p);if(type==1){p.setColor(highlightColor);p.setStrokeWidth(4);c.drawLine(-8,10,8,10,p);}else{p.setColor(penColor);p.setStrokeWidth(2);c.drawLine(-8,11,8,11,p);}}else if(type==3){Path a=new Path();a.moveTo(-9,1);a.lineTo(2,-10);a.lineTo(10,-2);a.lineTo(-1,9);a.lineTo(-4,9);a.close();c.drawPath(a,p);c.drawLine(-3,-5,5,3,p);}else if(type==4){c.drawLine(-9,-3,-3,-9,p);c.drawLine(-9,-3,-3,3,p);c.drawArc(-9,-3,9,10,190,230,false,p);}else if(type==5){p.setStyle(Paint.Style.FILL);p.setColor(inkMode==1?highlightColor:penColor);c.drawCircle(0,0,8,p);p.setStyle(Paint.Style.STROKE);p.setColor(fg());c.drawCircle(0,0,8,p);}else{c.drawLine(-8,0,-2,6,p);c.drawLine(-2,6,9,-7,p);}c.restore();}};
        b.setContentDescription(desc);b.setTooltipText(desc);b.setBackground(UiStyle.ripple(activity,type==inkMode?ui().surface:bg(),fg(),type==inkMode?ui().line:0));b.setOnClickListener(v->action.run());r.addView(b,new LinearLayout.LayoutParams(0,dp(48),1));
    }
    private void startInk(){clearTextSelection();if(!inkReadable||loading||(usesStrip()?strip==null:bitmap==null))return;stopFling();lastInkPage=-1;inkMode=1;refreshInkBar();invalidate();}
    private void refreshInkBar(){if(!(getParent() instanceof LinearLayout))return;LinearLayout parent=(LinearLayout)getParent();if(inkBar!=null)parent.removeView(inkBar);inkBar=row();inkBar.setBackgroundColor(bg());inkButton(inkBar,1,"荧光笔",()->{inkMode=1;refreshInkBar();});inkButton(inkBar,2,"自由手绘笔",()->{inkMode=2;refreshInkBar();});inkButton(inkBar,3,"橡皮擦：擦除整笔",()->{inkMode=3;refreshInkBar();});inkButton(inkBar,4,"撤销本页最近一笔",()->{if(ink.undo(lastInkPage>=0?lastInkPage:page)){inkDirty=true;persistInk();invalidate();}});inkButton(inkBar,5,"选择颜色",this::inkColors);inkButton(inkBar,6,"完成标注",this::finishInk);parent.addView(inkBar,parent.indexOfChild(this),new LinearLayout.LayoutParams(-1,dp(48)));}
    private void inkColors(){
        if(inkMode==0||inkMode==3)return;
        final int tool=inkMode, selected=tool==1?highlightColor:penColor;
        final String[] names={"黄色","绿色","蓝色","粉色","红色","黑色"};
        LinearLayout palette=row();palette.setPadding(dp(4),dp(10),dp(4),dp(10));palette.setBackgroundColor(bg());
        AlertDialog picker=dialog().setView(palette).create();
        for(int i=0;i<PdfInk.COLORS.length;i++){
            final int color=PdfInk.COLORS[i];
            View swatch=new View(activity){final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas c){super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(dp(13),Math.min(x,y)-dp(4));if(r<=0)return;
                    p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawCircle(x,y,r,p);
                    p.setStyle(Paint.Style.STROKE);p.setColor(fg());p.setStrokeWidth(dp(1));c.drawCircle(x,y,r,p);
                    if(color==selected){p.setStrokeWidth(dp(2));c.drawCircle(x,y,r+dp(3),p);}
                }
            };
            swatch.setContentDescription(names[i]);swatch.setTooltipText(names[i]);swatch.setSelected(color==selected);swatch.setFocusable(true);
            swatch.setOnClickListener(v->{if(tool==1)highlightColor=color;else penColor=color;picker.dismiss();refreshInkBar();});
            palette.addView(swatch,new LinearLayout.LayoutParams(0,dp(52),1));
        }
        picker.setCanceledOnTouchOutside(true);picker.show();ui().styleDialog(picker);
    }
    boolean finishInk(){if(inkMode==0)return false;liveStroke=null;persistInk();inkMode=0;if(inkBar!=null&&inkBar.getParent() instanceof android.view.ViewGroup)((android.view.ViewGroup)inkBar.getParent()).removeView(inkBar);inkBar=null;clamp();invalidate();return true;}
    private int dp(float value){return Math.round(value*density);}
    private LinearLayout row(){LinearLayout r=new LinearLayout(activity);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    private TextView label(String text,int size){TextView t=new TextView(activity);t.setText(text);t.setTextColor(fg());t.setTextSize(size);t.setGravity(Gravity.CENTER);t.setPadding(dp(6),dp(5),dp(6),dp(5));return t;}
    private String menuIcon(String text,String desc){
        if(desc.equals("已打开的书籍"))return "spread";if(desc.equals("返回书库"))return "back";if(desc.equals("关闭菜单"))return "close";if(desc.equals("上一页"))return "prev";if(desc.equals("下一页"))return "next";
        switch(text){case "整页":return "page";case "页宽":return "width";case "旋转":return "refresh";case "添加书签":return "bookmark";case "取消书签":return "unbookmark";case "书签列表":return "list";case "浅色背景":case "深色背景":return "theme";case "手写批注":return "pen";case "逐页模式":case "连续滚动":return "scroll";case "单页布局":case "双页布局":case "自动布局":return "spread";case "双页设置":return "settings";case "屏幕方向":return "orientation";case "文字批注":return "list";case "全文搜索":case "跨书检索":return "search";case "书籍信息":return "list";case "导出笔记":return "export";case "上一条":return "prev";case "下一条":return "next";case "搜索结果":return "list";default:return null;}
    }
    private void button(LinearLayout row,String text,String description,boolean enabled,Runnable action){
        String icon=menuIcon(text,description);boolean compact=text.equals("‹")||text.equals("›")||text.equals("×")||description.equals("已打开的书籍");TextView b=label(compact&&icon!=null?"":text,12);b.setMinHeight(dp(44));b.setIncludeFontPadding(false);b.setContentDescription(description);b.setTooltipText(description);b.setEnabled(enabled);b.setAlpha(enabled?1f:.4f);b.setBackground(UiStyle.ripple(activity,bg(),fg(),0));
        if(icon!=null){if(compact)UiStyle.centerIcon(b,new LookupIcon(icon,dp(22),fg()));else{b.setCompoundDrawablesWithIntrinsicBounds(null,new LookupIcon(icon,dp(22),fg()),null,null);b.setCompoundDrawablePadding(dp(3));}}b.setPadding(dp(2),dp(4),dp(2),dp(4));b.setOnClickListener(v->{dismissMenu();action.run();});row.addView(b,new LinearLayout.LayoutParams(0,dp(compact?48:60),1));
    }
    boolean dismissMenu(){if(popup==null)return false;PopupWindow p=popup;popup=null;p.dismiss();return true;}
    private void menu(){clearTextSelection();
        if(closed||getWidth()==0)return;
        stopFling();
        if(dismissMenu())return;
        boolean wide=getWidth()>=dp(600);
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);panel.setBackground(UiStyle.shape(activity,bg(),UiStyle.PANEL_RADIUS,ui().line));panel.setPadding(dp(10),dp(5),dp(10),dp(8));
        LinearLayout top=row();button(top,"‹",activity.isReferenceReader(this)?"关闭分屏":"返回书库",true,()->activity.exitFixedReader(this));TextView name=label(title,15);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);top.addView(name,new LinearLayout.LayoutParams(0,dp(48),4));button(top,"","已打开的书籍",true,()->activity.showReadingTabs(ui()));button(top,"×","关闭菜单",true,()->{});
        LinearLayout navigation=row();button(navigation,"‹","上一页",!loading&&adjacentPage(-1)>=0,()->go(adjacentPage(-1)));
        SeekBar seek=new SeekBar(activity);seek.setMax(Math.max(0,count-1));seek.setProgress(page);seek.setEnabled(!loading&&count>1);seek.setProgressTintList(ColorStateList.valueOf(fg()));seek.setThumbTintList(ColorStateList.valueOf(fg()));seek.setProgressBackgroundTintList(ColorStateList.valueOf(field()));navigation.addView(seek,new LinearLayout.LayoutParams(0,dp(48),5));
        TextView pos=label(pageLabel(),13);pos.setMinHeight(dp(48));pos.setContentDescription("跳转页码");pos.setOnClickListener(v->{dismissMenu();jump();});pos.setEnabled(!loading);navigation.addView(pos);button(navigation,"›","下一页",!loading&&adjacentPage(1)<count,()->go(adjacentPage(1)));if(wide){
            LinearLayout header=row();
            header.addView(top,new LinearLayout.LayoutParams(0,-2,1));
            header.addView(navigation,new LinearLayout.LayoutParams(0,-2,1));
            panel.addView(header);
        }else{
            panel.addView(top);
            panel.addView(navigation);
        }
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int value,boolean user){if(user)pos.setText((value+1)+" / "+count);}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){int n=s.getProgress();dismissMenu();go(n,PdfPageGestures.Axis.NONE);}});
        LinearLayout layout=row();button(layout,"整页","适合整页",!loading,()->setFit(false));button(layout,"页宽","适合页宽",!loading,()->setFit(true));button(layout,"旋转","顺时针旋转 90°",!loading,()->{state.turns=(state.turns+1)%4;dx=0;if(usesStrip())stripRelayout();else{dy=state.widthFit?limitY():0;clamp();}saveState();invalidate();});
        LinearLayout marks=row();button(marks,state.bookmarks.contains(page)?"取消书签":"添加书签","切换当前页书签",!loading,()->{if(state.toggle(page)){saveState();}else ui().notice("书签数量已达上限");});button(marks,"书签列表","查看或删除书签",!loading,this::bookmarks);button(marks,state.dark?"浅色背景":"深色背景","切换阅读背景（不改变页面颜色）",true,()->{state.dark=!state.dark;saveState();invalidate();});
        LinearLayout annotate=row();button(annotate,"手写批注","荧光笔与自由手绘",!loading&&inkReadable&&(usesStrip()?strip!=null:bitmap!=null),this::startInk);button(annotate,state.continuous?"逐页模式":"连续滚动","切换阅读模式",!loading,this::toggleContinuous);
        LinearLayout spreadRow=row();button(spreadRow,new String[]{"单页布局","双页布局","自动布局"}[state.layout],"单页、双页或自动",!loading,this::chooseSpread);button(spreadRow,"双页设置","封面与左右顺序",!loading,this::spreadSettings);button(spreadRow,"屏幕方向","跟随系统或锁定方向",true,activity::chooseScreenOrientation);
        LinearLayout textRow=row();
        if((session instanceof PdfSession&&!ink.marks.isEmpty())||session.supportsText())button(textRow,"文字批注","查看文字高亮及笔记",!loading&&inkReadable,this::textMarks);
        if(session.supportsText()){
            button(textRow,"全文搜索","检索 PDF 嵌入文字",!loading,this::chooseTextSearch);button(textRow,"跨书检索","检索其他书籍正文",!loading,()->activity.requestFixedCrossSearch(this,""));
            if(!textHits.isEmpty()){button(textRow,"上一条","上一条搜索命中",!loading,()->stepTextHit(-1));button(textRow,"下一条","下一条搜索命中",!loading,()->stepTextHit(1));button(textRow,"搜索结果","查看所有搜索命中",!loading,this::showTextResults);}
        }
        button(textRow,"书籍信息","查看书籍元数据",true,()->activity.showFixedBookInfo(this));if(!ink.marks.isEmpty())button(textRow,"导出笔记","导出本书文字批注",true,this::exportTextMarks);
        // Keep action order, style and handlers; pack every available action into equal thirds.
        appendThreeColumnMenu(panel,layout,marks,annotate,spreadRow,textRow);
        TextView stats=label(activity.sessionReadingSummary(key)+(hitIndex>=0?" · 搜索 "+(hitIndex+1)+" / "+textHits.size():""),12);stats.setSingleLine(false);stats.setTextColor(ui().muted);stats.setAlpha(.8f);panel.addView(stats,new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll=new ScrollView(activity);scroll.addView(panel);
        int width=Math.min(getWidth(),dp(wide?960:760));
        panel.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
        int height=Math.min(panel.getMeasuredHeight(),getHeight());
        PopupWindow p=new PopupWindow(scroll,width,height,true);p.setBackgroundDrawable(UiStyle.shape(activity,bg(),UiStyle.PANEL_RADIUS,ui().line));p.setOutsideTouchable(true);p.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);p.setOnDismissListener(()->{if(popup==p)popup=null;});popup=p;if(activity.splitReading()){int[] xy=new int[2];getLocationInWindow(xy);p.showAtLocation(this,Gravity.TOP|Gravity.LEFT,xy[0]+Math.max(0,(getWidth()-width)/2),xy[1]);}else p.showAtLocation(this,Gravity.TOP|Gravity.CENTER_HORIZONTAL,0,0);
    }
    private void appendThreeColumnMenu(LinearLayout panel,LinearLayout... sources){
        LinearLayout target=null;
        int column=0;
        for(LinearLayout source:sources){
            while(source.getChildCount()>0){
                View action=source.getChildAt(0);
                android.view.ViewGroup.LayoutParams params=action.getLayoutParams();
                source.removeViewAt(0);
                if(column==0){target=row();panel.addView(target,new LinearLayout.LayoutParams(-1,-2));}
                target.addView(action,params);
                column=(column+1)%3;
            }
        }
        // Blank cells take the same weight and height, without a visual or touch target.
        if(column!=0){
            while(column<3){
                View spacer=new View(activity);spacer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                target.addView(spacer,new LinearLayout.LayoutParams(0,dp(60),1));
                column++;
            }
        }
    }
    private void cancelText(){textGeneration++;if(textProgress!=null){textProgress.dismiss();textProgress=null;}}
    private int textTask(String message){stopFling();cancelText();int generation=textGeneration;textProgress=ui().taskProgress(message,true,()->{if(generation==textGeneration)cancelText();});return generation;}
    private void chooseTextSearch(){if(closed||!session.supportsText())return;LinearLayout form=new LinearLayout(activity);form.setOrientation(LinearLayout.VERTICAL);EditText query=new EditText(activity);query.setSingleLine(true);query.setHint("输入检索词");query.setText(searchTerm);query.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});ui().input(query);form.addView(query);CheckBox exact=new CheckBox(activity);exact.setText("区分大小写");exact.setChecked(searchExact);exact.setTextColor(fg());form.addView(exact);dialog().setTitle("全文搜索").setView(form).setNegativeButton("取消",null).setPositiveButton("搜索",(d,w)->{searchExact=exact.isChecked();searchText(query.getText().toString().trim());}).show();}
    private void searchText(String term){if(closed||!session.supportsText())return;if(term.isEmpty()||term.length()>500){ui().notice("请输入 1–500 字符");return;}searchTerm=term;textHits=Collections.emptyList();hitIndex=-1;matchGeneration++;matchPage=-1;matchBoxes=Collections.emptyList();final boolean exact=searchExact;int token=textTask("正在检索 PDF 正文…");worker.execute(()->{List<LibraryTextIndex.Hit> hits=null;String error="";try{hits=activity.searchFixedBook(key,term,exact,()->closed||token!=textGeneration);}catch(Exception|LinkageError|OutOfMemoryError e){error=String.valueOf(e.getMessage());}final List<LibraryTextIndex.Hit> result=hits;final String message=error;activity.runOnUiThread(()->{if(closed||token!=textGeneration)return;cancelText();if(result==null){ui().notice("全文搜索失败："+message);return;}textHits=result;hitIndex=-1;if(textHits.isEmpty()){ui().notice("未找到文字（扫描页需要 OCR）");return;}showTextResults();});});}
    private void showTextResults(){if(textHits.isEmpty())return;ListAdapter results=new BaseAdapter(){public int getCount(){return textHits.size();}public Object getItem(int i){return textHits.get(i);}public long getItemId(int i){return i;}public View getView(int i,View convertView,ViewGroup parent){TextView label=convertView instanceof TextView?(TextView)convertView:new TextView(activity);label.setTextSize(15);label.setTextColor(fg());label.setPadding(dp(16),dp(10),dp(16),dp(10));LibraryTextIndex.Hit h=textHits.get(i);String prefix=h.chapter+"\n"+h.before;android.text.SpannableString snippet=new android.text.SpannableString(prefix+h.text+h.after);snippet.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),prefix.length(),prefix.length()+h.text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);label.setText(snippet);return label;}};AlertDialog d=dialog().setTitle(textHits.size()+" 条搜索结果").setAdapter(results,(a,w)->{hitIndex=w;jumpSearchHit(textHits.get(w));}).setNegativeButton("关闭",null).setPositiveButton("批量提取",(a,w)->activity.collectFixedResults(this,textHits)).setNeutralButton("完整导出",(a,w)->activity.exportFixedSearch(this,searchTerm,searchExact)).create();d.show();ui().styleDialog(d);if(hitIndex>=0)d.getListView().setSelection(hitIndex);d.getListView().setOnItemLongClickListener((parent,v,p,id)->{d.dismiss();activity.collectFixedHit(this,textHits.get(p));return true;});}
    private void stepTextHit(int direction){if(textHits.isEmpty()||loading)return;hitIndex=hitIndex<0?(direction>0?0:textHits.size()-1):Math.floorMod(hitIndex+direction,textHits.size());jumpSearchHit(textHits.get(hitIndex));}
    void jumpSearchHit(LibraryTextIndex.Hit hit){if(closed||loading||hit.section<0||hit.section>=count)return;go(hit.section,PdfPageGestures.Axis.NONE);showSearchMatch(hit);}
    void showSearchMatch(LibraryTextIndex.Hit hit){int token=++matchGeneration;matchPage=-1;matchBoxes=Collections.emptyList();worker.execute(()->{List<PdfTextSelection.Box> boxes=Collections.emptyList();try{if(!closed)boxes=session.searchBoxes(hit);}catch(Exception|LinkageError|OutOfMemoryError ignored){}final List<PdfTextSelection.Box> result=boxes;activity.runOnUiThread(()->{if(closed||token!=matchGeneration)return;matchPage=hit.section;matchBoxes=result;if(!result.isEmpty()&&page==hit.section){PdfTextSelection.Box b=result.get(0);float[] g=usesStrip()&&strip!=null&&strip.vw>0?new float[]{strip.unrotatedW(page),strip.unrotatedH(page),strip.centerX(page,dx),strip.centerY(page,stripScroll)}:geometry(page);if(g!=null){float[] pt=PdfTextSelection.screen((b.l+b.r)/2,(b.t+b.b)/2,g[0],g[1],state.turns,g[2],g[3]);if(usesStrip()&&strip!=null){stripScroll=anchorScroll(page,strip.fraction(page,stripScroll+pt[1]),getHeight()/2f);dx=PdfPageGestures.bound(dx+getWidth()/2f-pt[0],strip.limitX(page));restoreStripPage();}else{dx+=getWidth()/2f-pt[0];dy+=getHeight()/2f-pt[1];clamp();}saveState();}}invalidate();if(result.isEmpty())ui().notice("已定位原页；无法核验命中坐标");});});}

    private void setFit(boolean width){stopFling();state.widthFit=width;zoom=1;dx=0;if(usesStrip())stripRelayout();else{dy=width?limitY():0;clamp();}saveState();invalidate();}
    private AlertDialog.Builder dialog(){return ui().dialog();}
    private void bookmarks(){if(closed)return;Integer[] pages=state.bookmarks.toArray(new Integer[0]);if(pages.length==0){dialog().setTitle("书签").setMessage("暂无书签").setPositiveButton("关闭",null).show();return;}String[] labels=new String[pages.length];for(int i=0;i<pages.length;i++)labels[i]="第 "+(pages[i]+1)+" 页";
        dialog().setTitle("书签").setItems(labels,(d,w)->go(pages[w],PdfPageGestures.Axis.NONE)).setNegativeButton("关闭",null).setNeutralButton("删除书签",(d,w)->dialog().setTitle("选择要删除的书签").setItems(labels,(a,b)->{state.bookmarks.remove(pages[b]);saveState();bookmarks();}).setNegativeButton("取消",null).show()).show();}
    private void jump(){if(closed||loading)return;EditText input=new EditText(activity);input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);input.setText(Integer.toString(page+1));AlertDialog d=dialog().setTitle("跳转页码（1–"+count+"）").setView(input).setNegativeButton("取消",null).setPositiveButton("跳转",null).create();d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{try{int n=Integer.parseInt(input.getText().toString());if(n<1||n>count)throw new NumberFormatException();go(n-1,PdfPageGestures.Axis.NONE);d.dismiss();}catch(NumberFormatException e){ui().inputError(input,"请输入有效页码");}}));d.show();ui().styleDialog(d);}
    boolean prepareTabSwitch(){if(closed||loading||inkMode!=0)return false;clearTextSelection();stopFling();dismissMenu();return saveState();}
    void close(){if(closed)return;clearTextSelection();activity.closeFixedLookup(this);cancelText();stopFling();dismissMenu();finishInk();persistInk();saveState();closed=true;bitmap=null;stripCache.clear();worker.execute(session::close);}
}
