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
/** Shared submenu layout and shelf controls. RC2 preserves the existing theme and dimensions. */
final class QuotePages {
    private final Activity activity;
    private AppColors colors(){return activity instanceof MainActivity?((MainActivity)activity).activeAppColors():AppColors.read(activity.getPreferences(Activity.MODE_PRIVATE).getString(AppColors.KEY,AppColors.DEFAULT));}
    QuotePages(Activity activity){this.activity=activity;}
    int dp(int value){return (int)(value*activity.getResources().getDisplayMetrics().density+.5f);}
    UiStyle shelfUi(){return new UiStyle(activity,colors().bg,colors().fg);}
    void styleShelfButton(Button button,int fill,int textColor,int lineColor){UiStyle.button(button,fill,textColor,lineColor);}
    android.graphics.drawable.GradientDrawable shelfShape(int color,int radius,int stroke){
        return UiStyle.shape(activity,color,radius,stroke);
    }
    TextView shelfText(String text,int size,int color){TextView t=new TextView(activity);t.setText(text);t.setTextSize(size);t.setTextColor(color);return t;}
    Button shelfButton(String text,boolean primary){
        Button b=new Button(activity);b.setText(text);b.setTextSize(14);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(4),0,dp(4),0);
        AppColors c=colors();UiStyle.button(b,primary?c.accent:shelfUi().field,primary?c.bg:c.fg,0);return b;
    }
    void addQuoteFooterButton(LinearLayout footer,Button button){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);if(footer.getChildCount()>0)lp.leftMargin=dp(8);footer.addView(button,lp);
    }
    ScrollView quoteScroll(LinearLayout body){ScrollView scroll=new ScrollView(activity);scroll.setFillViewport(false);scroll.addView(body,new ScrollView.LayoutParams(-1,-2));return scroll;}
    android.app.Dialog quotePage(UiStyle ui,String title,View body,LinearLayout footer,Runnable back){
        android.app.Dialog dialog=new android.app.Dialog(activity);dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(14),dp(10),dp(14),dp(12));panel.setBackgroundColor(ui.bg);
        LinearLayout header=new LinearLayout(activity);header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Button prev=shelfButton("",false);prev.setContentDescription("返回");prev.setTooltipText("返回");styleShelfButton(prev,ui.bg,ui.fg,0);UiStyle.centerIcon(prev,new LookupIcon("back",dp(22),ui.fg));header.addView(prev,new LinearLayout.LayoutParams(dp(44),dp(44)));
        TextView head=shelfText(title,17,ui.fg);head.setTypeface(null,android.graphics.Typeface.BOLD);head.setGravity(android.view.Gravity.CENTER_VERTICAL);header.addView(head,new LinearLayout.LayoutParams(0,dp(44),1));panel.addView(header,new LinearLayout.LayoutParams(-1,-2));
        prev.setOnClickListener(v->{dialog.dismiss();if(back!=null)back.run();});dialog.setOnCancelListener(d->{if(back!=null)back.run();});
        panel.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        footer.setPadding(0,dp(8),0,0);panel.addView(footer,new LinearLayout.LayoutParams(-1,-2));
        dialog.setContentView(panel);return dialog;
    }
    void showQuoteSubmenu(android.app.Dialog dialog){
        dialog.show();if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));dialog.getWindow().setLayout(-1,-1);dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);}
    }
    Button quoteMenuButton(String label,UiStyle ui,boolean primary){Button b=shelfButton(label,primary);styleShelfButton(b,primary?ui.fg:ui.field,primary?ui.bg:ui.fg,0);return b;}
    void quoteNameDialog(UiStyle ui,String title,String initial,Collection<String> existing,java.util.function.Consumer<String> done){
        EditText input=new EditText(activity);input.setSingleLine(true);input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(QuoteStore.MAX_COLLECTION)});input.setHint(title.contains("模板")?"模板名称":"引文集名称");input.setText(initial);ui.input(input);
        LinearLayout form=new LinearLayout(activity);form.setPadding(dp(16),dp(8),dp(16),dp(8));form.addView(input,new LinearLayout.LayoutParams(-1,-2));
        AlertDialog d=ui.dialog().setTitle(title).setView(form).setNegativeButton("取消",null).setPositiveButton("确定",null).create();d.show();ui.styleDialog(d);
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{String name;try{name=title.contains("模板")?QuoteTemplateLibrary.name(input.getText().toString()):QuoteStore.namedGroup(input.getText().toString());if(existing.contains(name)&&!name.equals(initial))throw new IllegalArgumentException("同名名称已存在");}catch(IllegalArgumentException e){ui.inputError(input,e.getMessage());return;}d.dismiss();done.accept(name);});
    }
}
