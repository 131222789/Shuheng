package org.calibreport.probe;

import android.app.Activity;
import android.app.Dialog;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;
import java.util.function.Consumer;

final class LookupSourceEditor {
    interface Save {void run(JSONArray next, Consumer<Boolean> done);}
    private final Activity activity;private JSONArray items;private final Save save;private final Runnable onClose,importDict;private final DictionaryStore dictionaries;private final LookupUi ui;private boolean finished,committing;
    LookupSourceEditor(Activity a,JSONArray items,Save save,Runnable close,DictionaryStore dict,Runnable imp,int bg,int fg){activity=a;this.items=items;this.save=save;onClose=close;dictionaries=dict;importDict=imp;ui=new LookupUi(a,bg,fg);}
    private boolean alive(){return !activity.isFinishing()&&!activity.isDestroyed();}private void finish(){if(!finished){finished=true;onClose.run();}}
    void show(){if(!alive()){finish();return;}LinearLayout body=ui.column();Dialog d=ui.dialog("查询源管理",body);d.setOnCancelListener(x->finish());ui.add(body,ui.label("本地词典",13));
        for(DictionaryStore.Source s:dictionaries.sources())ui.add(body,ui.action(s.title+"  ›",()->{d.dismiss();removeDictionary(s);}));
        ui.add(body,ui.action("＋ 导入本地词典",()->{d.dismiss();finish();importDict.run();}));ui.add(body,ui.label("网络查询源",13));
        for(int i=0;i<items.length();i++){final int index=i;JSONObject e=items.optJSONObject(i);String t=e==null?"":e.optString("title",""),url=e==null?"":e.optString("url","");ui.add(body,ui.action((t.trim().isEmpty()?"（未命名）":t)+"\n"+url+(LookupSelection.validTemplate(url).isEmpty()?"\n网址无效":""),()->{d.dismiss();edit(index);}));}
        ui.add(body,ui.action("＋ 添加网络查询源",()->{d.dismiss();edit(-1);}));ui.add(body,ui.primary("完成",()->{d.dismiss();finish();}));ui.show(d);}
    private void removeDictionary(DictionaryStore.Source s){LinearLayout b=ui.column();Dialog d=ui.dialog(s.title,b);d.setOnCancelListener(x->show());ui.add(b,ui.label("删除内部副本及索引，保留原文件。",15));ui.add(b,ui.danger("删除本地词典",()->{try{dictionaries.remove(s.id);d.dismiss();show();}catch(Exception ex){ui.style.notice(ex.getMessage());}}));ui.add(b,ui.action("取消",()->{d.dismiss();show();}));ui.show(d);}
    private void edit(int index){if(!alive()){finish();return;}JSONObject current=index<0?null:items.optJSONObject(index);LinearLayout b=ui.column();Dialog d=ui.dialog(index<0?"添加网络查询源":"编辑网络查询源",b);d.setOnCancelListener(x->show());EditText name=new EditText(activity);name.setHint("查询源名称");name.setSingleLine(true);ui.editStyle(name);EditText url=new EditText(activity);url.setHint("https://example.org/?q={word}");url.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);url.setSingleLine(false);url.setMinLines(2);ui.editStyle(url);if(current!=null){name.setText(current.optString("title",""));url.setText(current.optString("url",""));}ui.add(b,name);ui.add(b,url);ui.add(b,ui.label("{word} 为选中文字。HTTPS 支持内嵌查询。",13));
        ui.add(b,ui.primary("保存",()->{String title=name.getText().toString().trim(),template=url.getText().toString().trim();if(title.isEmpty()||title.length()>100){ui.style.inputError(name,"请输入1—100字符的名称");return;}if(LookupSelection.validTemplate(template).isEmpty()){ui.style.inputError(url,"请输入含 {word} 的有效网址");return;}try{JSONArray next=new JSONArray(items.toString());JSONObject e=new JSONObject().put("title",title).put("url",template);if(index<0)next.put(e);else next.put(index,e);commit(d,next);}catch(Exception ex){ui.style.notice("无法保存");}}));
        if(index>=0)ui.add(b,ui.action("删除",()->{LinearLayout confirm=ui.column();Dialog c=ui.dialog("删除此查询源？",confirm);ui.add(confirm,ui.danger("确认删除",()->{c.dismiss();try{JSONArray next=new JSONArray(items.toString());next.remove(index);commit(d,next);}catch(Exception ex){ui.style.notice("无法删除");}}));ui.add(confirm,ui.action("取消",c::dismiss));ui.show(c);}));ui.add(b,ui.action("取消",()->{d.dismiss();show();}));ui.show(d);name.requestFocus();if(d.getWindow()!=null)d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);}
    private void commit(Dialog d,JSONArray next){if(committing)return;committing=true;d.setCancelable(false);save.run(next,ok->{committing=false;if(!alive()){finish();return;}if(ok){items=next;d.dismiss();show();}else{d.setCancelable(true);ui.style.notice("保存失败，原查询源未更改");}});}
}
