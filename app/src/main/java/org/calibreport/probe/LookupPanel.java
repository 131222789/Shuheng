package org.calibreport.probe;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.ViewConfiguration;
import android.net.Uri;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.*;
import android.widget.*;
import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;

/** A separate, unprivileged web view over (not inside) the book viewport. */
final class LookupPanel extends FrameLayout {
    static final class Source {
        final String title, url, template;
        Source(String title, String url, String template) { this.title=title; this.url=url; this.template=template; }
    }
    private final Activity activity;
    private final Runnable onClose;
    private final java.util.function.BiConsumer<Integer,Integer> onInsets;
    private final LookupSelection selection=new LookupSelection();
    private final LinearLayout sheet;
    private final TextView status;
    private final ImageButton sizeButton, sourceButton, followButton;
    private final WebView browser, localBrowser;
    private final FrameLayout pageArea;
    private final LinearLayout bookNav;
    private final ImageButton dockButton;
    private final Button bookScope;
    private final BookLookupResults bookResults;
    private Runnable chooseBooks, chooseCurrentBook, leaveBooks;
    private java.util.function.Consumer<String> bookSearch;
    private boolean bookMode, docked;
    void setBookSource(Runnable choose,Runnable leave){chooseBooks=choose;leaveBooks=leave;}
    void setCurrentBookSource(Runnable choose){chooseCurrentBook=choose;}
    boolean isBookMode(){return bookMode&&!disposed;}
    String bookTerm(){return lastTerm;}
    int readerBg(){return chromeBg;}
    int readerFg(){return chromeFg;}
    void useBooks(String scope,java.util.function.Consumer<String> search){
        if(disposed)return;
        bookMode=true;bookSearch=search;localId="";browser.stopLoading();localBrowser.stopLoading();browser.setVisibility(View.GONE);localBrowser.setVisibility(View.GONE);
        nav.setVisibility(View.GONE);bookNav.setVisibility(View.VISIBLE);bookResults.setVisibility(View.VISIBLE);bookScope.setText(scope);status.setText("书籍联动检索");refreshFollow();resizeSheet();search.accept(lastTerm);
    }
    private void exitBooks(){if(!bookMode)return;bookMode=false;docked=false;bookSearch=null;bookResults.clear();bookResults.setVisibility(View.GONE);bookNav.setVisibility(View.GONE);nav.setVisibility(View.VISIBLE);if(leaveBooks!=null)leaveBooks.run();resizeSheet();}
    void bookMessage(String text){if(isBookMode())bookResults.message(text);}
    void bookHits(String text,List<BookLookupResults.Hit> hits,Runnable collect,java.util.function.Consumer<String> group,Runnable export){if(isBookMode())bookResults.showHits(text,hits,collect,group,export);}
    void beginBookLookup(List<Source> values,String word,String template){
        if(disposed)return;sources.clear();sources.addAll(values);selection.start(word,template);lastTerm=cleanTerm(word);observedTerm=lastTerm;sourceButton.setEnabled(true);sourceButton.setAlpha(1f);
        // The range chooser may be dismissed; leave a usable book-search panel underneath.
        useBooks("选择检索书籍",term->bookMessage("请先选择检索书籍"));if(chooseBooks!=null)chooseBooks.run();
    }
    private final DictionaryStore dictionaries;
    private volatile String localId="", localTerm="";
    private String lastTerm="", observedTerm="";
    private volatile String localTitle="";
    private boolean clearLocalHistory;
    private volatile int dictBg=0xfff5f0e6, dictFg=0xff302c27;
    private final boolean startLocal;
    private final ImageButton backButton,forwardButton,externalButton;
    private static final String DICT_HOST="shuheng-dict.invalid", DICT_HOME="https://"+DICT_HOST+"/";
    private boolean isLocal(){return !bookMode&&!localId.isEmpty();}
    private String cleanTerm(String text){if(text==null)return "";String t=text.replace("\u00ad", "").trim();return t.length()>500?"":t;}
    private WebView active(){return isBookMode()?null:isLocal()?localBrowser:browser;}
    private static String cssColor(int c){return String.format(java.util.Locale.ROOT,"#%06x",c&0xffffff);}
    private void localLookup(String word){localTerm=cleanTerm(word);status.setText(localTitle);localBrowser.stopLoading();localBrowser.loadUrl(DICT_HOME+"__entry__?word="+Uri.encode(localTerm));}
    private void selectDictionary(DictionaryStore.Source source){exitBooks();browser.stopLoading();browser.setVisibility(View.GONE);localId=source.id;localTitle=source.title;localBrowser.setVisibility(View.VISIBLE);clearLocalHistory=true;externalButton.setEnabled(false);externalButton.setAlpha(.38f);refreshFollow();localLookup(lastTerm);}
    private WebResourceResponse denied(){return new WebResourceResponse("text/plain","UTF-8",403,"Forbidden",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
    private WebResourceResponse localResponse(Uri u){
        String id=localId;if(id.isEmpty()||!"https".equals(u.getScheme())||!DICT_HOST.equals(u.getHost())||u.getPort()!=-1||u.getUserInfo()!=null)return denied();
        String path=u.getPath();if(path==null)return denied();
        try{if(path.equals("/__entry__")){String word=cleanTerm(u.getQueryParameter("word"));String definition=word.isEmpty()?null:dictionaries.lookup(id,word);String html="<!doctype html><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><style>body{background:"+cssColor(dictBg)+";color:"+cssColor(dictFg)+";font:16px/1.55 sans-serif;margin:12px;overflow-wrap:anywhere}img{max-width:100%;height:auto}a{color:inherit;text-decoration:underline}</style><h3>"+DictionaryStore.escape(word)+"</h3>"+(word.isEmpty()?"请选择正文文字进行查询。":definition==null?"未找到该词条。":definition);
            return localBytes("text/html","UTF-8",html.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            String lower=path.toLowerCase(java.util.Locale.ROOT);String mime=lower.endsWith(".css")?"text/css":lower.endsWith(".png")?"image/png":lower.endsWith(".jpg")||lower.endsWith(".jpeg")?"image/jpeg":lower.endsWith(".gif")?"image/gif":lower.endsWith(".webp")?"image/webp":lower.endsWith(".mp3")?"audio/mpeg":lower.endsWith(".wav")?"audio/wav":null;
            if(mime==null)return denied();byte[] data=dictionaries.resource(id,path);return data==null?denied():localBytes(mime,mime.equals("text/css")?"UTF-8":null,data);
        }catch(Exception ex){if(path.equals("/__entry__"))return localBytes("text/html","UTF-8",("<meta charset='utf-8'><p>词典读取失败："+DictionaryStore.escape(String.valueOf(ex.getMessage()))+"</p>").getBytes(java.nio.charset.StandardCharsets.UTF_8));return denied();}
    }
    private WebResourceResponse localBytes(String mime,String enc,byte[] b){java.util.Map<String,String> h=new java.util.HashMap<>();h.put("Content-Security-Policy","default-src 'none'; script-src 'none'; style-src 'unsafe-inline' https://"+DICT_HOST+"; img-src data: https://"+DICT_HOST+"; media-src https://"+DICT_HOST+"; form-action 'none'; base-uri 'none'; frame-src 'none'; connect-src 'none'");h.put("Cache-Control","no-store");h.put("X-Content-Type-Options","nosniff");return new WebResourceResponse(mime,enc,200,"OK",h,new ByteArrayInputStream(b));}

    private final FrameLayout handle;
    private final LinearLayout header, nav;
    private final android.graphics.drawable.GradientDrawable gripBg;
    private int chromeBg=0xfff5f0e6, chromeFg=0xff302c27;
    private boolean chromeInitialized;
    private final List<Source> sources=new ArrayList<>();
    private float fraction=.58f, dragY, startFraction;
    private String requestedUrl;
    private boolean disposed;
    private Runnable manageSources;
    void setManageSources(Runnable action){manageSources=action;sourceButton.setEnabled(true);sourceButton.setAlpha(1f);}

    LookupPanel(Activity activity, String url, Runnable onClose, java.util.function.BiConsumer<Integer,Integer> onInsets,DictionaryStore dictionaries) {
        super(activity);
        this.activity=activity; this.onClose=onClose; this.onInsets=onInsets;
        requestedUrl=url;this.dictionaries=dictionaries;startLocal=url==null;
        browser=new WebView(activity);browser.setBackgroundColor(Color.WHITE);
        setBackgroundColor(Color.TRANSPARENT);
        setClickable(false); // the uncovered area must pass touches to the book
        sheet=new LinearLayout(activity); sheet.setOrientation(LinearLayout.VERTICAL); sheet.setBackgroundColor(Color.WHITE);
        sheet.setElevation(dp(12)); sheet.setClickable(true);
        addView(sheet,new FrameLayout.LayoutParams(-1,dp(300),Gravity.BOTTOM));
        handle=new FrameLayout(activity);handle.setBackgroundColor(0xfff1f3ee);
        handle.setContentDescription("拖动调整高度");
        View grip=new View(activity);gripBg=new android.graphics.drawable.GradientDrawable();gripBg.setColor(0xff789184);gripBg.setCornerRadius(dp(3));grip.setBackground(gripBg);
        handle.addView(grip,new FrameLayout.LayoutParams(dp(36),dp(4),Gravity.CENTER));
        sheet.addView(handle,new LinearLayout.LayoutParams(-1,dp(24)));
        status=new TextView(activity);
        final Runnable handleHint=()->{if(!disposed&&status!=null){CharSequence old=status.getText();status.setText("拖动调整高度");status.postDelayed(()->{if(!disposed&&"拖动调整高度".contentEquals(status.getText()))status.setText(old);},1600);}};
        final float[] downX={0}; final boolean[] moved={false};
        handle.setOnTouchListener((v,e)->{
            switch(e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: dragY=e.getRawY();downX[0]=e.getRawX();startFraction=fraction;moved[0]=false;v.postDelayed(handleHint,ViewConfiguration.getLongPressTimeout());return true;
                case MotionEvent.ACTION_MOVE:
                    if(!moved[0]&&Math.max(Math.abs(dragY-e.getRawY()),Math.abs(downX[0]-e.getRawX()))>ViewConfiguration.get(activity).getScaledTouchSlop()){moved[0]=true;v.removeCallbacks(handleHint);}
                    if(moved[0]&&!docked&&getHeight()>0){fraction=Math.max(.30f,Math.min(1f,startFraction+(dragY-e.getRawY())/getHeight()));resizeSheet();}return true;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: v.removeCallbacks(handleHint);return true;
                default:return true;
            }
        });
        header=new LinearLayout(activity); header.setGravity(Gravity.CENTER_VERTICAL); header.setBackgroundColor(0xfff5f0e6);
        status.setSingleLine(true);status.setEllipsize(android.text.TextUtils.TruncateAt.END);status.setTextSize(14);status.setTextColor(0xff302c27);status.setPadding(dp(10),0,dp(4),0);
        header.addView(status,new LinearLayout.LayoutParams(0,dp(44),1));status.setGravity(Gravity.CENTER_VERTICAL);
        sourceButton=button(header,"source","查询源",v->chooseSource());sourceButton.setEnabled(false);sourceButton.setAlpha(.38f);
        followButton=button(header,"follow_on","联动：开启",v->{selection.enabled=!selection.enabled;refreshFollow();if(bookMode&&selection.enabled&&!observedTerm.isEmpty()){lastTerm=observedTerm;if(bookSearch!=null)bookSearch.accept(lastTerm);}});followButton.setEnabled(false);followButton.setAlpha(.38f);
        sizeButton=button(header,"expand","全屏",v->{if(docked)docked=false;else fraction=fraction>=.95f?.58f:1f;resizeSheet();});
        button(header,"close","关闭",v->onClose.run()); sheet.addView(header,new LinearLayout.LayoutParams(-1,dp(44)));
        nav=new LinearLayout(activity); nav.setGravity(Gravity.CENTER_VERTICAL);nav.setBackgroundColor(0xfff1f3ee);
        backButton=buttonWeighted(nav,"back","后退",v->{if(browserCanBack())active().goBack();});
        forwardButton=buttonWeighted(nav,"forward","前进",v->{if(!disposed&&active()!=null&&active().canGoForward())active().goForward();});
        buttonWeighted(nav,"refresh","刷新",v->{if(!disposed){if(isLocal()){localLookup(localTerm);return;}String u=browser.getUrl();if(LookupPolicy.allowed(u,true))browser.reload();else load(requestedUrl);}});
        externalButton=buttonWeighted(nav,"external","外部打开",v->external());
        sheet.addView(nav,new LinearLayout.LayoutParams(-1,dp(44)));
        bookNav=new LinearLayout(activity);bookNav.setGravity(Gravity.CENTER_VERTICAL);bookNav.setVisibility(View.GONE);
        bookScope=new Button(activity);bookScope.setSingleLine(true);bookScope.setEllipsize(android.text.TextUtils.TruncateAt.END);bookScope.setTextSize(13);bookScope.setOnClickListener(v->{if(chooseBooks!=null)chooseBooks.run();});bookScope.setContentDescription("选择检索书籍");bookNav.addView(bookScope,new LinearLayout.LayoutParams(0,dp(44),1));
        button(bookNav,"refresh","重新检索",v->{if(bookSearch!=null)bookSearch.accept(lastTerm);});
        dockButton=button(bookNav,"spread","侧边检索面板",v->{if(getWidth()<dp(600)){new UiStyle(activity,chromeBg,chromeFg).notice("宽屏可使用侧边检索面板");return;}docked=!docked;resizeSheet();});
        sheet.addView(bookNav,new LinearLayout.LayoutParams(-1,dp(44)));
        pageArea=new FrameLayout(activity);sheet.addView(pageArea,new LinearLayout.LayoutParams(-1,0,1));pageArea.addView(browser,new FrameLayout.LayoutParams(-1,-1));
        localBrowser=new WebView(activity);localBrowser.setVisibility(View.GONE);pageArea.addView(localBrowser,new FrameLayout.LayoutParams(-1,-1));
        WebSettings ls=localBrowser.getSettings();ls.setJavaScriptEnabled(false);ls.setDomStorageEnabled(false);ls.setAllowFileAccess(false);ls.setAllowContentAccess(false);ls.setAllowFileAccessFromFileURLs(false);ls.setAllowUniversalAccessFromFileURLs(false);ls.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);ls.setSupportMultipleWindows(false);ls.setGeolocationEnabled(false);ls.setMediaPlaybackRequiresUserGesture(true);
        localBrowser.setWebViewClient(new WebViewClient(){
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){return localResponse(r.getUrl());}
            @Override public void onPageFinished(WebView v,String url){if(!disposed&&isLocal()&&clearLocalHistory){clearLocalHistory=false;v.clearHistory();}}
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){Uri u=Uri.parse(url);if(isLocal()&&DICT_HOST.equals(u.getHost())&&"/__entry__".equals(u.getPath()))localTerm=cleanTerm(u.getQueryParameter("word"));}
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){Uri u=r.getUrl();if(r.isForMainFrame()&&"entry".equals(u.getScheme())&&u.toString().startsWith("entry://")){String q=Uri.decode(u.toString().substring("entry://".length()));localLookup(q);return true;}return !("https".equals(u.getScheme())&&DICT_HOST.equals(u.getHost())&&"/__entry__".equals(u.getPath()));}
        });
        WebSettings s=browser.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);s.setAllowUniversalAccessFromFileURLs(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSupportMultipleWindows(false);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setGeolocationEnabled(false);s.setMediaPlaybackRequiresUserGesture(true);s.setBuiltInZoomControls(true);s.setDisplayZoomControls(false);s.setSafeBrowsingEnabled(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(browser,false);
        browser.setWebChromeClient(new WebChromeClient(){
            @Override public void onPermissionRequest(PermissionRequest r){r.deny();}
            @Override public void onGeolocationPermissionsShowPrompt(String origin,GeolocationPermissions.Callback c){c.invoke(origin,false,false);}
            @Override public boolean onCreateWindow(WebView view,boolean dialog,boolean gesture,android.os.Message result){return false;}
        });
        browser.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest r){return DICT_HOST.equals(r.getUrl().getHost())||!LookupPolicy.allowed(r.getUrl().toString(),true);}
            @Override public WebResourceResponse shouldInterceptRequest(WebView view,WebResourceRequest r){
                String raw=r.getUrl().toString();String scheme=r.getUrl().getScheme();
                if("data".equals(scheme)||"blob".equals(scheme))return null;
                if(!DICT_HOST.equals(r.getUrl().getHost())&&LookupPolicy.allowed(raw,true))return null;
                return new WebResourceResponse("text/plain","UTF-8",403,"Forbidden",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){if(!disposed&&!bookMode&&!isLocal()&&!"about:blank".equals(url)){if(!LookupPolicy.allowed(url,true)){v.stopLoading();new UiStyle(activity,chromeBg,chromeFg).notice("已拦截不安全网址");}else status.setText(Uri.parse(url).getHost());}}
            @Override public void onPageFinished(WebView v,String url){if(!disposed&&!bookMode&&!isLocal()&&LookupPolicy.allowed(url,true))status.setText(Uri.parse(url).getHost());}
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError e){if(!disposed&&!bookMode&&!isLocal()&&r.isForMainFrame())new UiStyle(activity,chromeBg,chromeFg).notice("网页加载失败，可刷新或外部打开");}
            @Override public void onReceivedSslError(WebView v,SslErrorHandler h,android.net.http.SslError error){h.cancel();if(!disposed)new UiStyle(activity,chromeBg,chromeFg).notice("网站证书无效，已停止加载");}
        });
        browser.setDownloadListener((u,a,b,c,d)->new UiStyle(activity,chromeBg,chromeFg).notice("面板暂不支持下载，请使用外部浏览器"));
        bookResults=new BookLookupResults(activity);bookResults.setVisibility(View.GONE);pageArea.addView(bookResults,new FrameLayout.LayoutParams(-1,-1));
        setReaderColors(chromeBg,chromeFg);
        if(!startLocal)load(url);else browser.setVisibility(View.GONE);

    }
    void setReaderColors(int bg,int fg){
        if(disposed||(chromeInitialized&&chromeBg==bg&&chromeFg==fg))return;
        chromeInitialized=true;chromeBg=bg;chromeFg=fg;dictBg=bg;dictFg=fg;if(isLocal())localLookup(localTerm);
        sheet.setBackgroundColor(bg);handle.setBackgroundColor(bg);header.setBackgroundColor(bg);nav.setBackgroundColor(bg);bookNav.setBackgroundColor(bg);UiStyle.button(bookScope,bg,fg,0);bookResults.colors(bg,fg);
        gripBg.setColor(fg);status.setTextColor(fg);
        for(LinearLayout row:new LinearLayout[]{header,nav,bookNav})for(int i=0;i<row.getChildCount();i++)if(row.getChildAt(i) instanceof ImageButton){ImageButton b=(ImageButton)row.getChildAt(i);b.setColorFilter(fg);b.setBackground(UiStyle.ripple(activity,bg,fg,0));}
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void setIcon(ImageButton b,String icon,String label){
        b.setImageDrawable(new LookupIcon(icon,dp(22),chromeFg));b.setColorFilter(chromeFg);
        b.setContentDescription(label);b.setTooltipText(label);
        b.setAlpha(b.isEnabled()?1f:.38f);
    }
    private ImageButton makeButton(String icon,String label,OnClickListener click){
        ImageButton b=new ImageButton(activity);b.setScaleType(ImageView.ScaleType.CENTER);b.setPadding(0,0,0,0);
        b.setBackground(UiStyle.ripple(activity,chromeBg,chromeFg,0));
        setIcon(b,icon,label);b.setOnClickListener(click);return b;
    }
    private ImageButton button(LinearLayout parent,String icon,String label,OnClickListener click){ImageButton b=makeButton(icon,label,click);parent.addView(b,new LinearLayout.LayoutParams(dp(44),-1));return b;}
    private ImageButton buttonWeighted(LinearLayout parent,String icon,String label,OnClickListener click){ImageButton b=makeButton(icon,label,click);parent.addView(b,new LinearLayout.LayoutParams(0,-1,1));return b;}
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){super.onSizeChanged(w,h,ow,oh);if(!disposed)post(this::resizeSheet);}
    private void resizeSheet(){
        if(disposed||getHeight()<=0)return;FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)sheet.getLayoutParams();
        if(getWidth()<dp(600)||!bookMode)docked=false;
        dockButton.setEnabled(getWidth()>=dp(600));setIcon(dockButton,"spread",docked?"底部查询面板":"侧边检索面板");
        int w=docked?Math.min(dp(560),Math.max(dp(300),Math.round(getWidth()*.42f))):-1;
        int h=docked?-1:Math.min(getHeight(),Math.max(dp(200),Math.round(getHeight()*fraction)));int gravity=docked?Gravity.RIGHT:Gravity.BOTTOM;
        if(p.height!=h||p.width!=w||p.gravity!=gravity){p.height=h;p.width=w;p.gravity=gravity;sheet.setLayoutParams(p);}
        handle.setVisibility(docked?View.GONE:View.VISIBLE);setIcon(sizeButton,docked||fraction>=.95f?"collapse":"expand",docked||fraction>=.95f?"还原":"全屏");
        onInsets.accept(docked?w:0,docked?0:Math.min(h,Math.max(0,getHeight()-dp(120))));
    }
    void setSources(List<Source> values,String word,String template){if(disposed)return;sources.clear();sources.addAll(values);sourceButton.setEnabled(chooseBooks!=null||manageSources!=null||!sources.isEmpty());sourceButton.setAlpha(sourceButton.isEnabled()?1f:.38f);selection.start(word,template);lastTerm=cleanTerm(word);observedTerm=lastTerm;if(startLocal){if(chooseCurrentBook!=null||chooseBooks!=null||!dictionaries.sources().isEmpty()||!sources.isEmpty())chooseSource();else if(manageSources!=null)manageSources.run();}refreshFollow();}
    private void refreshFollow(){followButton.setEnabled(bookMode||isLocal()||selection.hasTemplate());setIcon(followButton,selection.enabled?"follow_on":"follow_off",selection.enabled?"联动：开启":"联动：关闭");}
    void observeSelection(String text){if(disposed)return;String term=cleanTerm(text);if(term.isEmpty()||term.equals(observedTerm))return;observedTerm=term;if(!selection.enabled)return;lastTerm=term;if(bookMode){if(bookSearch!=null)bookSearch.accept(term);return;}if(isLocal()){localLookup(term);return;}String url=selection.observe(text);if(url!=null)load(url);}
    private void chooseSource(){
        if(disposed)return;
        List<DictionaryStore.Source> local=dictionaries.sources();List<String> titles=new ArrayList<>();for(DictionaryStore.Source source:local)titles.add("本地："+source.title);for(Source source:sources)titles.add("网络："+source.title);
        if(chooseCurrentBook!=null)titles.add("本书联动搜索");if(chooseBooks!=null)titles.add("书籍：指定书籍联动检索");if(manageSources!=null)titles.add("管理查询源");new LookupUi(activity,chromeBg,chromeFg).choose("切换查询源",titles,i->{if(disposed)return;if(i<local.size()){selectDictionary(local.get(i));return;}i-=local.size();if(i<sources.size()){Source source=sources.get(i);boolean enabled=selection.enabled;selection.start(lastTerm,source.template);selection.enabled=enabled;String url=selection.switchTemplate(source.template);load(url==null?source.url:url);refreshFollow();return;}i-=sources.size();if(chooseCurrentBook!=null){if(i==0){chooseCurrentBook.run();return;}i--;}if(chooseBooks!=null){if(i==0){chooseBooks.run();return;}i--;}if(i==0&&manageSources!=null)manageSources.run();});
    }
    private void load(String url){if(disposed)return;if(!LookupPolicy.allowed(url,false)){new UiStyle(activity,chromeBg,chromeFg).notice("查询网址无效");return;}exitBooks();localId="";localBrowser.stopLoading();localBrowser.setVisibility(View.GONE);browser.setVisibility(View.VISIBLE);externalButton.setEnabled(true);externalButton.setAlpha(1f);requestedUrl=url; if(!LookupPolicy.allowed(url,true)){browser.stopLoading();browser.loadUrl("about:blank");status.setText(Uri.parse(url).getHost());new UiStyle(activity,chromeBg,chromeFg).notice("HTTP 网址，请使用外部打开");return;}status.setText(Uri.parse(url).getHost());browser.stopLoading();browser.loadUrl(url);}
    private boolean browserCanBack(){return !disposed&&active()!=null&&active().canGoBack();}
    boolean back(){if(browserCanBack()){active().goBack();return true;}return false;}
    private void external(){if(disposed||bookMode||isLocal())return;String active=browser.getUrl();if(!LookupPolicy.allowed(active,true)||!LookupPolicy.allowed(requestedUrl,true))active=requestedUrl;if(!LookupPolicy.allowed(active,false))return;final String url=active;new UiStyle(activity,chromeBg,chromeFg).dialog().setTitle("外部打开").setMessage("将在系统浏览器中打开 "+Uri.parse(url).getHost()+"。").setNegativeButton("取消",null).setPositiveButton("打开",(d,w)->{try{activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));}catch(Exception e){new UiStyle(activity,chromeBg,chromeFg).notice("无法打开浏览器");}}).show();}
    void dispose(){if(disposed)return;exitBooks();disposed=true;browser.stopLoading();pageArea.removeView(browser);browser.destroy();localBrowser.stopLoading();pageArea.removeView(localBrowser);localBrowser.destroy();}
}
