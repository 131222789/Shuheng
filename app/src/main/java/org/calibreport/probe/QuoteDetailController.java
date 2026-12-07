package org.calibreport.probe;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.*;
/** Isolated detail page; source navigation and store mutations are explicit callbacks. */
final class QuoteDetailController {
    @FunctionalInterface interface EditAction {void accept(QuoteStore.Quote q,UiStyle ui,Runnable reload);}
    private final Activity activity;
    private final QuotePages pages;
    private final Executor worker;
    private final Supplier<QuoteService> service;
    private final QuoteExportController export;
    private final Consumer<QuoteStore.Quote> openSource;
    private final EditAction edit;
    private final BiConsumer<QuoteStore.Quote,Runnable> delete;
    QuoteDetailController(Activity activity,QuotePages pages,Executor worker,Supplier<QuoteService> service,QuoteExportController export,Consumer<QuoteStore.Quote> openSource,EditAction edit,BiConsumer<QuoteStore.Quote,Runnable> delete){
        this.activity=activity;this.pages=pages;this.worker=worker;this.service=service;this.export=export;this.openSource=openSource;this.edit=edit;this.delete=delete;
    }
    private boolean alive(){return !activity.isFinishing()&&!activity.isDestroyed();}
    private void imageToast(String text){if(alive())pages.shelfUi().notice(text);}
    void showQuoteDetail(QuoteStore.Quote original,Runnable reload){
        UiStyle ui=pages.shelfUi();QuoteStore.Quote q=original.withSource(service.get().resolveQuoteSource(original.book));
        LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(pages.dp(4),pages.dp(6),pages.dp(4),pages.dp(12));
        TextView title=pages.shelfText("《"+q.title+"》",21,ui.fg);title.setTypeface(null,android.graphics.Typeface.BOLD);body.addView(title);
        String metadata=String.join("，",Arrays.asList(q.author,q.publisher,q.date).stream().filter(x->!x.isEmpty()).toArray(String[]::new));
        TextView source=pages.shelfText((metadata.isEmpty()?"":metadata+"\n")+(q.chapterTitle.isEmpty()?q.chapter:q.chapterTitle),14,ui.muted);source.setPadding(0,pages.dp(6),0,pages.dp(14));body.addView(source);
        LinearLayout controls=new LinearLayout(activity);Button mode=pages.quoteMenuButton("只看引文",ui,false),locate=pages.quoteMenuButton("定位引文",ui,false);pages.addQuoteFooterButton(controls,mode);pages.addQuoteFooterButton(controls,locate);
        Button smaller=pages.quoteMenuButton("A−",ui,false),larger=pages.quoteMenuButton("A+",ui,false);smaller.setContentDescription("减小字号");larger.setContentDescription("增大字号");for(Button button:Arrays.asList(smaller,larger)){button.setMinWidth(0);button.setPadding(0,0,0,0);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(pages.dp(44),pages.dp(48));lp.leftMargin=pages.dp(4);controls.addView(button,lp);}
        TextView contextLabel=pages.shelfText("",13,ui.muted);contextLabel.setPadding(0,pages.dp(12),0,pages.dp(8));body.addView(contextLabel);
        Button extend=pages.quoteMenuButton("读取更长前后文",ui,false);body.addView(extend,new LinearLayout.LayoutParams(-1,pages.dp(48)));
        TextView passage=pages.shelfText("",18,ui.fg);ReadOnlySelection.install(passage,ui);passage.setLineSpacing(pages.dp(5),1.18f);passage.setPadding(pages.dp(4),pages.dp(16),pages.dp(4),pages.dp(12));body.addView(passage,new LinearLayout.LayoutParams(-1,-2));
        TextView groups=pages.shelfText("引文集："+q.groupLabel(),14,ui.muted);groups.setPadding(0,pages.dp(18),0,pages.dp(6));body.addView(groups);
        if(!q.note.isEmpty()){body.addView(pages.shelfText("备注",14,ui.muted));TextView note=pages.shelfText(q.note,16,ui.fg);ReadOnlySelection.install(note,ui);note.setLineSpacing(pages.dp(4),1.12f);note.setPadding(0,pages.dp(6),0,pages.dp(8));body.addView(note);}
        ScrollView scroll=pages.quoteScroll(body);LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);content.addView(controls,new LinearLayout.LayoutParams(-1,-2));content.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));LinearLayout footer=new LinearLayout(activity);Button more=pages.quoteMenuButton("更多操作",ui,false),open=pages.quoteMenuButton("返回原文",ui,true);pages.addQuoteFooterButton(footer,more);pages.addQuoteFooterButton(footer,open);
        android.app.Dialog dialog=pages.quotePage(ui,"引文详情",content,footer,null);
        QuoteReadingContext[] context={QuoteReadingContext.saved(q)};boolean[] continuous={true};int[] size={18};boolean[] loading={false};
        Runnable render=()->{QuoteReadingContext c=context[0];boolean show=continuous[0];String text=c.display(show);int start=c.quoteStart(show);android.text.SpannableString styled=new android.text.SpannableString(text);styled.setSpan(new android.text.style.BackgroundColorSpan(ui.surface),start,start+q.text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);styled.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),start,start+q.text.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);passage.setText(styled);passage.setTextSize(size[0]);mode.setText(show?"只看引文":"连读前后文");contextLabel.setText(show?(c.extended?"原书核验上下文，已标记引文":"已保存的上下文，已标记引文")+"\n按提取文本显示，原书段落排版可能未保留。":"引文原文");extend.setVisibility(show&&!c.extended?View.VISIBLE:View.GONE);extend.setEnabled(!loading[0]);smaller.setEnabled(size[0]>14);larger.setEnabled(size[0]<28);};
        Runnable focusQuote=()->passage.post(()->{if(!dialog.isShowing()||passage.getLayout()==null)return;int line=passage.getLayout().getLineForOffset(context[0].quoteStart(continuous[0]));scroll.smoothScrollTo(0,Math.max(0,passage.getTop()+passage.getTotalPaddingTop()+passage.getLayout().getLineTop(line)-pages.dp(12)));});
        mode.setOnClickListener(v->{continuous[0]=!continuous[0];render.run();focusQuote.run();});locate.setOnClickListener(v->focusQuote.run());smaller.setOnClickListener(v->{size[0]=Math.max(14,size[0]-2);render.run();});larger.setOnClickListener(v->{size[0]=Math.min(28,size[0]+2);render.run();});
        extend.setOnClickListener(v->{if(loading[0])return;loading[0]=true;extend.setEnabled(false);extend.setText("正在读取原书…");worker.execute(()->{try{QuoteReadingContext expanded=service.get().readContext(q);activity.runOnUiThread(()->{if(!alive()||!dialog.isShowing())return;loading[0]=false;context[0]=expanded;render.run();if(continuous[0])focusQuote.run();});}catch(Exception|OutOfMemoryError ex){activity.runOnUiThread(()->{if(!alive()||!dialog.isShowing())return;loading[0]=false;extend.setText("读取更长前后文");render.run();imageToast("无法核验扩展上下文，保留已保存内容："+String.valueOf(ex.getMessage()));});}});});
        open.setOnClickListener(v->{dialog.dismiss();openSource.accept(q);});
        more.setOnClickListener(v->ui.dialog().setTitle("引文操作").setItems(new String[]{"复制引文与出处","编辑备注及引文集","导出引文","删除引文"},(x,i)->{
            if(i==0){try{android.content.ClipboardManager clip=(android.content.ClipboardManager)activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);if(clip==null)throw new IOException("剪贴板不可用");clip.setPrimaryClip(android.content.ClipData.newPlainText("书衡引文",q.citation()));}catch(Exception e){imageToast("复制失败");}}
            else if(i==1){dialog.dismiss();edit.accept(q,ui,reload);}
            else if(i==2){dialog.dismiss();export.showQuoteExportMenu(Collections.singletonList(q),ui,()->showQuoteDetail(q,reload));}
            else ui.dialog().setTitle("删除此引文？").setMessage("将删除引文本身及其所有归属，不影响原书、高亮或批注。此操作不可撤销。").setNegativeButton("取消",null).setPositiveButton("删除",(a,b)->delete.accept(q,()->{dialog.dismiss();reload.run();})).show();
        }).setNegativeButton("关闭",null).show());
        render.run();content.setFocusableInTouchMode(true);content.requestFocus();pages.showQuoteSubmenu(dialog);
    }
}
