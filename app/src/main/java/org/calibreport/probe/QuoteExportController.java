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
import org.calibreport.probe.QuoteService.FullQuoteSearch;
import org.calibreport.probe.QuoteExportService.StagedQuoteExport;
import org.calibreport.probe.QuoteExportService.QuoteExportSource;

/** Export UI, request lifecycle and temporary-file ownership. No MainActivity dependency. */
final class QuoteExportController {
    private final Activity activity;
    private final QuotePages pages;
    private final Executor worker;
    private final Supplier<QuoteService> service;
    private final int requestCode;
    QuoteExportController(Activity activity,QuotePages pages,Executor worker,Supplier<QuoteService> service,int requestCode){
        this.activity=activity;this.pages=pages;this.worker=worker;this.service=service;this.requestCode=requestCode;
    }
    private boolean alive(){return !activity.isFinishing()&&!activity.isDestroyed();}
    private void imageToast(String text){if(alive())pages.shelfUi().notice(text);}
    private StagedQuoteExport pendingQuoteExport;
    private boolean quoteExportPreparing;
    private java.util.concurrent.atomic.AtomicBoolean quoteExportCancellation;
    void showQuoteExportMenu(List<QuoteStore.Quote> quotes,UiStyle ui,Runnable back){
        if(quotes.isEmpty()){imageToast("没有可导出的引文");return;}
        final List<QuoteStore.Quote> captured=new ArrayList<>(quotes);
        showQuoteExportOptions("导出 "+captured.size()+" 条引文",ui,back,false,(sink,cancelled)->{for(QuoteStore.Quote q:captured){LibraryTextIndex.check(cancelled);sink.accept(q);}},captured.get(0));
    }
    void showFullQuoteRange(FullQuoteSearch request,UiStyle ui,int initial){
        if(request.keys.isEmpty()){imageToast("没有可检索正文的书籍");return;}
        LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);
        TextView info=pages.shelfText("检索词："+request.term+"\n检索范围："+request.keys.size()+" 本书\n扫描完整范围，不受显示条数限制。同一引文范围只导出一次。",14,ui.muted);info.setPadding(pages.dp(4),pages.dp(8),pages.dp(4),pages.dp(8));body.addView(info);
        RadioGroup group=new RadioGroup(activity);group.setOrientation(LinearLayout.VERTICAL);final int[] selected={request.includesPdf&&!PdfQuoteRanges.supports(initial)?0:initial};
        if(request.includesPdf)body.addView(pages.shelfText("PDF 不提供可靠段落结构；句子及字符范围限于原页。",13,ui.muted));
        for(int i=0;i<SearchQuoteExtractor.LABELS.length;i++){if(request.includesPdf&&!PdfQuoteRanges.supports(i))continue;final int choice=i;RadioButton button=new RadioButton(activity);button.setId(View.generateViewId());button.setText(SearchQuoteExtractor.LABELS[i]);button.setTextSize(15);button.setTextColor(ui.fg);button.setButtonTintList(android.content.res.ColorStateList.valueOf(ui.fg));button.setMinHeight(pages.dp(44));group.addView(button,new RadioGroup.LayoutParams(-1,-2));if(i==selected[0])group.check(button.getId());button.setOnClickListener(v->selected[0]=choice);}body.addView(group);
        LinearLayout footer=new LinearLayout(activity);Button cancel=pages.quoteMenuButton("取消",ui,false),next=pages.quoteMenuButton("下一步",ui,true);pages.addQuoteFooterButton(footer,cancel);pages.addQuoteFooterButton(footer,next);
        android.app.Dialog dialog=pages.quotePage(ui,"导出完整检索结果",pages.quoteScroll(body),footer,null);cancel.setOnClickListener(v->dialog.dismiss());next.setOnClickListener(v->{int choice=selected[0];String range=SearchQuoteExtractor.LABELS[choice];dialog.dismiss();showQuoteExportOptions("完整检索："+request.term+"\n"+request.keys.size()+" 本书；"+range,ui,()->showFullQuoteRange(request,ui,choice),true,(sink,cancelled)->streamFullSearchQuotes(request,range,sink,cancelled),null);});pages.showQuoteSubmenu(dialog);
    }
    // The full export traverses verified original sections, using the same literal matching and
    // index projection as the display search. It never builds a giant list or saves to QuoteStore.
    private void streamFullSearchQuotes(FullQuoteSearch request,String range,QuoteExportFormats.Sink sink,java.util.function.BooleanSupplier cancelled)throws Exception{service.get().streamFullSearchQuotes(request,range,sink,cancelled);}
    private static final class QuoteExportDraft {
        QuoteExportFormats.Format format=QuoteExportFormats.Format.TXT;
        boolean custom;String template;String templateName="";final boolean[] fields;
        QuoteExportDraft(String template,boolean full){this.template=template;fields=new boolean[]{true,!full,!full,false};}
    }
    QuoteTemplateLibrary templateLibrary()throws IOException{return new QuoteTemplateLibrary(ResearchDatabase.get(activity));}
    private void chooseSavedTemplate(UiStyle ui,QuoteExportDraft draft,EditText editor,Button choose){
        try{Map<String,String> saved=templateLibrary().snapshot();if(saved.isEmpty()){imageToast("暂无已保存模板，请先另存模板");return;}
            String[] names=saved.keySet().toArray(new String[0]);ui.dialog().setTitle("选择模板").setItems(names,(d,i)->{draft.templateName=names[i];choose.setText(names[i]);editor.setText(saved.get(names[i]));}).setNegativeButton("取消",null).show();
        }catch(Exception e){imageToast(String.valueOf(e.getMessage()));}
    }
    private void saveNamedTemplate(UiStyle ui,QuoteExportDraft draft,Button choose,boolean replace){
        try{QuoteTemplate.compile(draft.template);QuoteTemplateLibrary lib=templateLibrary();String body=draft.template;
            if(replace){String name=draft.templateName;if(name.isEmpty()){imageToast("请先选择已保存模板");return;}
                ui.dialog().setTitle("更新模板？").setMessage(name).setNegativeButton("取消",null).setPositiveButton("更新",(d,i)->{try{lib.save(name,body,true);}catch(Exception e){imageToast(String.valueOf(e.getMessage()));}}).show();return;}
            pages.quoteNameDialog(ui,"另存为新模板","",lib.snapshot().keySet(),name->{try{lib.save(name,body,false);draft.templateName=name;choose.setText(name);}catch(Exception e){imageToast(String.valueOf(e.getMessage()));}});
        }catch(Exception e){imageToast(String.valueOf(e.getMessage()));}
    }
    private void manageSavedTemplates(UiStyle ui,QuoteExportDraft draft,Button choose){
        try{QuoteTemplateLibrary lib=templateLibrary();String[] names=lib.snapshot().keySet().toArray(new String[0]);if(names.length==0){imageToast("暂无已保存模板");return;}
            ui.dialog().setTitle("管理模板").setItems(names,(d,i)->{String name=names[i];ui.dialog().setTitle(name).setItems(new String[]{"重命名","删除"},(x,k)->{
                if(k==0)pages.quoteNameDialog(ui,"重命名模板",name,Arrays.asList(names),next->{try{lib.rename(name,next);if(name.equals(draft.templateName)){draft.templateName=next;choose.setText(next);}}catch(Exception e){imageToast(String.valueOf(e.getMessage()));}});
                else ui.dialog().setTitle("删除模板？").setMessage(name).setNegativeButton("取消",null).setPositiveButton("删除",(y,n)->{try{lib.delete(name);if(name.equals(draft.templateName)){draft.templateName="";choose.setText("选择已保存模板");}}catch(Exception e){imageToast(String.valueOf(e.getMessage()));}}).show();
            }).setNegativeButton("取消",null).show();}).setNegativeButton("取消",null).show();
        }catch(Exception e){imageToast(String.valueOf(e.getMessage()));}
    }
    private void showQuoteExportOptions(String summary,UiStyle ui,Runnable back,boolean full,QuoteExportSource source,QuoteStore.Quote sample){
        QuoteExportDraft draft=new QuoteExportDraft(QuoteTemplate.DEFAULT,full);
        try{Map<String,String> saved=templateLibrary().snapshot();if(!saved.isEmpty()){draft.templateName=saved.keySet().iterator().next();draft.template=saved.get(draft.templateName);}}catch(Exception ex){imageToast("无法读取已保存模板："+String.valueOf(ex.getMessage()));}
        showQuoteExportOptions(summary,ui,back,full,source,sample,draft);
    }
    private void showQuoteExportOptions(String summary,UiStyle ui,Runnable back,boolean full,QuoteExportSource source,QuoteStore.Quote sample,QuoteExportDraft draft){
        if(pendingQuoteExport!=null||quoteExportPreparing){imageToast("上一次导出尚未结束");return;}
        LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);
        TextView count=pages.shelfText(summary,15,ui.fg);count.setPadding(pages.dp(4),pages.dp(8),pages.dp(4),pages.dp(8));body.addView(count);
        body.addView(pages.shelfText("文件格式",14,ui.muted));RadioGroup formats=new RadioGroup(activity);formats.setOrientation(LinearLayout.VERTICAL);
        Runnable[] refresh={()->{}};
        for(QuoteExportFormats.Format f:QuoteExportFormats.Format.values()){RadioButton button=new RadioButton(activity);button.setId(View.generateViewId());button.setText(f.label);button.setTextColor(ui.fg);button.setButtonTintList(android.content.res.ColorStateList.valueOf(ui.fg));button.setMinHeight(pages.dp(44));formats.addView(button,new RadioGroup.LayoutParams(-1,-2));if(f==draft.format)formats.check(button.getId());button.setOnClickListener(v->{draft.format=f;refresh[0].run();});}body.addView(formats);
        TextView hint=pages.shelfText("CSV 使用固定字段结构；请在表格软件中以文本列导入，避免公式解析。",12,ui.muted);body.addView(hint);
        CheckBox custom=new CheckBox(activity);custom.setText("使用自定义模板");custom.setTextColor(ui.fg);custom.setButtonTintList(android.content.res.ColorStateList.valueOf(ui.fg));custom.setChecked(draft.custom);custom.setMinHeight(pages.dp(44));body.addView(custom);
        LinearLayout standard=new LinearLayout(activity);standard.setOrientation(LinearLayout.VERTICAL);body.addView(standard);
        String[] labels={"出处（书名、作者、出版信息及章节）","引文集","个人备注","前后文"};
        for(int i=0;i<labels.length;i++){final int field=i;CheckBox check=new CheckBox(activity);check.setText(labels[i]);check.setTextColor(ui.fg);check.setButtonTintList(android.content.res.ColorStateList.valueOf(ui.fg));check.setChecked(draft.fields[i]);check.setMinHeight(pages.dp(44));if(full&&(i==1||i==2))check.setEnabled(false);check.setOnClickListener(v->draft.fields[field]=check.isChecked());standard.addView(check);}
        LinearLayout templatePanel=new LinearLayout(activity);templatePanel.setOrientation(LinearLayout.VERTICAL);body.addView(templatePanel);
        LinearLayout libraryTools=new LinearLayout(activity);Button choose=pages.quoteMenuButton(draft.templateName.isEmpty()?"选择已保存模板":draft.templateName,ui,false),manage=pages.quoteMenuButton("管理模板",ui,false);pages.addQuoteFooterButton(libraryTools,choose);pages.addQuoteFooterButton(libraryTools,manage);templatePanel.addView(libraryTools);
        templatePanel.addView(pages.shelfText("模板按每条引文执行，必须包含正文。缺失字段留空；双花括号表示普通花括号。",13,ui.muted));
        EditText editor=new EditText(activity);editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);editor.setMinLines(4);editor.setMaxLines(8);editor.setTextSize(15);editor.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(QuoteTemplate.MAX_TEMPLATE)});editor.setText(draft.template);ui.input(editor);templatePanel.addView(editor,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout templateTools=new LinearLayout(activity);Button insert=pages.quoteMenuButton("插入字段",ui,false),reset=pages.quoteMenuButton("恢复默认",ui,false);pages.addQuoteFooterButton(templateTools,insert);pages.addQuoteFooterButton(templateTools,reset);templatePanel.addView(templateTools);
        LinearLayout persistTools=new LinearLayout(activity);Button remember=pages.quoteMenuButton("另存模板",ui,false),update=pages.quoteMenuButton("更新所选模板",ui,false);pages.addQuoteFooterButton(persistTools,remember);pages.addQuoteFooterButton(persistTools,update);templatePanel.addView(persistTools);
        TextView previewLabel=pages.shelfText(sample==null?"模板预览（示例数据）":"模板预览（第一条引文）",14,ui.muted);previewLabel.setPadding(0,pages.dp(12),0,pages.dp(4));templatePanel.addView(previewLabel);
        TextView preview=pages.shelfText("",16,ui.fg);preview.setLineSpacing(pages.dp(4),1.12f);preview.setPadding(pages.dp(12),pages.dp(12),pages.dp(12),pages.dp(12));preview.setBackground(pages.shelfShape(ui.field,UiStyle.CONTROL_RADIUS,ui.line));ReadOnlySelection.install(preview,ui);templatePanel.addView(preview,new LinearLayout.LayoutParams(-1,-2));
        QuoteStore.Quote example=sample==null?new QuoteStore.Quote("00000000-0000-0000-0000-000000000000",String.join("",Collections.nCopies(64,"0")),"示例书名","示例作者","示例出版社","2026","zh","EPUB","chapter.xhtml","第一章",12,"这是一段示例引文。","这是前文。","这是后文。",Collections.emptyList(),"",1):sample.withSource(resolveQuoteSource(sample.book));
        LinearLayout footer=new LinearLayout(activity);Button cancel=pages.quoteMenuButton("取消",ui,false),save=pages.quoteMenuButton("生成并保存",ui,true);pages.addQuoteFooterButton(footer,cancel);pages.addQuoteFooterButton(footer,save);
        refresh[0]=()->{boolean allowed=draft.format!=QuoteExportFormats.Format.CSV;boolean active=allowed&&draft.custom;hint.setVisibility(allowed?View.GONE:View.VISIBLE);custom.setVisibility(allowed?View.VISIBLE:View.GONE);standard.setVisibility(active?View.GONE:View.VISIBLE);templatePanel.setVisibility(active?View.VISIBLE:View.GONE);save.setEnabled(true);remember.setEnabled(true);update.setEnabled(true);if(active){try{preview.setText(QuoteExportFormats.renderTemplate(QuoteTemplate.compile(draft.template),example,1,draft.format));}catch(IllegalArgumentException ex){preview.setText(ex.getMessage());save.setEnabled(false);remember.setEnabled(false);update.setEnabled(false);}}};
        custom.setOnClickListener(v->{draft.custom=custom.isChecked();refresh[0].run();});
        editor.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence t,int start,int count,int after){}public void onTextChanged(CharSequence t,int start,int before,int count){draft.template=t.toString();refresh[0].run();}public void afterTextChanged(android.text.Editable e){}});
        insert.setOnClickListener(v->{String[] names=QuoteTemplate.FIELDS.toArray(new String[0]);ui.dialog().setTitle("插入字段").setItems(names,(d,i)->{int a=Math.max(0,Math.min(editor.getSelectionStart(),editor.getSelectionEnd())),b=Math.max(a,Math.max(editor.getSelectionStart(),editor.getSelectionEnd()));editor.getText().replace(a,b,"{"+names[i]+"}");}).setNegativeButton("取消",null).show();});
        reset.setOnClickListener(v->{draft.templateName="";choose.setText("选择已保存模板");editor.setText(QuoteTemplate.DEFAULT);refresh[0].run();});
        choose.setOnClickListener(v->chooseSavedTemplate(ui,draft,editor,choose));manage.setOnClickListener(v->manageSavedTemplates(ui,draft,choose));
        remember.setOnClickListener(v->saveNamedTemplate(ui,draft,choose,false));update.setOnClickListener(v->saveNamedTemplate(ui,draft,choose,true));
        android.app.Dialog dialog=pages.quotePage(ui,"导出引文",pages.quoteScroll(body),footer,back);cancel.setOnClickListener(v->{dialog.dismiss();if(back!=null)back.run();});
        save.setOnClickListener(v->{if(pendingQuoteExport!=null||quoteExportPreparing)return;try{QuoteTemplate template=draft.custom&&draft.format!=QuoteExportFormats.Format.CSV?QuoteTemplate.compile(draft.template):null;QuoteExportFormats.Options options=new QuoteExportFormats.Options(draft.format,draft.fields[0],draft.fields[1],draft.fields[2],draft.fields[3],template);dialog.dismiss();stageQuoteExport(source,options,ui,()->showQuoteExportOptions(summary,ui,back,full,source,sample,draft));}catch(IllegalArgumentException ex){imageToast(ex.getMessage());}});
        refresh[0].run();body.setFocusableInTouchMode(true);body.requestFocus();pages.showQuoteSubmenu(dialog);
    }
    private QuoteStore.SourceMetadata resolveQuoteSource(String key){return service.get().resolveQuoteSource(key);}
    private void stageQuoteExport(QuoteExportSource source,QuoteExportFormats.Options options,UiStyle ui,Runnable back){
        quoteExportPreparing=true;final java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean();quoteExportCancellation=cancelled;
        AlertDialog progress=ui.dialog().setTitle("生成引文文件").setMessage("正在核验并导出，请稍候。取消不会写入目标文件。").setNegativeButton("取消",(a,b)->cancelled.set(true)).create();progress.setOnCancelListener(d->cancelled.set(true));progress.show();ui.styleDialog(progress);
        worker.execute(()->{StagedQuoteExport ready=null;try{final StagedQuoteExport generated=QuoteExportService.stage(activity.getCacheDir(),source,options,cancelled::get,this::resolveQuoteSource);ready=generated;activity.runOnUiThread(()->{quoteExportPreparing=false;quoteExportCancellation=null;if(!alive()){generated.file.delete();return;}if(cancelled.get()){generated.file.delete();progress.dismiss();back.run();return;}progress.dismiss();pendingQuoteExport=generated;try{activity.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(generated.format.mime).putExtra(Intent.EXTRA_TITLE,"书衡引文."+generated.format.ext),requestCode);}catch(Exception ex){pendingQuoteExport=null;generated.file.delete();imageToast("无法打开保存位置");back.run();}});ready=null;
        }catch(Exception|OutOfMemoryError ex){activity.runOnUiThread(()->{quoteExportPreparing=false;quoteExportCancellation=null;if(!alive())return;progress.dismiss();if(cancelled.get()){back.run();}else{ui.dialog().setTitle("引文导出失败").setMessage(String.valueOf(ex.getMessage())).setPositiveButton("返回",(a,b)->back.run()).show();}});}finally{if(ready!=null)ready.file.delete();}});
    }
    private void finishQuoteExport(Uri dest,StagedQuoteExport request){
        quoteExportPreparing=true;worker.execute(()->{try{try(InputStream in=new BufferedInputStream(new FileInputStream(request.file));OutputStream out=activity.getContentResolver().openOutputStream(dest,"wt")){if(out==null)throw new IOException("无法打开目标文件");byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);out.flush();}}catch(Exception ex){activity.runOnUiThread(()->{if(alive())imageToast("引文文件写入失败，目标可能不完整："+String.valueOf(ex.getMessage()));});}finally{request.file.delete();activity.runOnUiThread(()->quoteExportPreparing=false);}});
    }
    void onResult(int result,Intent data){
        StagedQuoteExport export=pendingQuoteExport;pendingQuoteExport=null;
        if(export!=null){if(result==Activity.RESULT_OK&&data!=null&&data.getData()!=null)finishQuoteExport(data.getData(),export);else export.file.delete();}
    }
    void close(){if(quoteExportCancellation!=null)quoteExportCancellation.set(true);if(pendingQuoteExport!=null){pendingQuoteExport.file.delete();pendingQuoteExport=null;}}
}
