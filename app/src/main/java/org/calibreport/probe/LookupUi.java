package org.calibreport.probe;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Native inputs, with the same color and geometry as the mobile reader. */
final class LookupUi {
    final Activity activity; final int bg,fg,line; final UiStyle style; LookupUi(Activity a,int b,int f){activity=a;bg=b;fg=f;style=new UiStyle(a,b,f);line=style.line;}
    int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
    GradientDrawable surface(int fill,boolean border){return UiStyle.shape(activity,fill,UiStyle.CONTROL_RADIUS,border?line:0);}
    TextView label(String t,int size){TextView v=new TextView(activity);v.setText(t);v.setTextColor(fg);v.setTextSize(size);return v;}
    LinearLayout column(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(dp(16),dp(12),dp(16),dp(12));return l;}
    TextView action(String t,Runnable r){return action(t,r,0);}
    TextView primary(String t,Runnable r){return action(t,r,1);}
    TextView danger(String t,Runnable r){return action(t,r,2);}
    private TextView action(String t,Runnable r,int kind){TextView v=label(t,15);v.setGravity(Gravity.CENTER_VERTICAL);v.setMinHeight(dp(48));v.setPadding(dp(12),dp(8),dp(12),dp(8));int fill=kind==1?fg:kind==2?0xffa33131:style.field,ink=kind==1?bg:kind==2?Color.WHITE:fg;UiStyle.button(v,fill,ink,0);v.setFocusable(true);v.setOnClickListener(x->r.run());return v;}
    void add(LinearLayout l,android.view.View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(8);l.addView(v,p);}
    void editStyle(EditText e){style.input(e);}
    Dialog dialog(String title,LinearLayout body){Dialog d=new Dialog(activity);d.requestWindowFeature(Window.FEATURE_NO_TITLE);LinearLayout frame=column();frame.setBackground(UiStyle.shape(activity,bg,UiStyle.PANEL_RADIUS,line));LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);TextView t=label(title,17);row.addView(t,new LinearLayout.LayoutParams(0,dp(44),1));TextView close=label("",22);close.setPadding(0,0,0,0);close.setContentDescription("关闭");close.setTooltipText("关闭");close.setBackground(UiStyle.ripple(activity,bg,fg,0));UiStyle.centerIcon(close,new LookupIcon("close",dp(22),fg));close.setGravity(Gravity.CENTER);row.addView(close,new LinearLayout.LayoutParams(dp(44),dp(44)));close.setOnClickListener(v->d.cancel());frame.addView(row);ScrollView scroll=new ScrollView(activity);scroll.addView(body);frame.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));d.setContentView(frame);Window w=d.getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);w.setDimAmount(.32f);}return d;}
    void show(Dialog d){d.show();Window w=d.getWindow();if(w!=null)w.setLayout(Math.min(activity.getResources().getDisplayMetrics().widthPixels-dp(24),dp(560)),Math.min(activity.getResources().getDisplayMetrics().heightPixels*3/4,dp(640)));}
    void choose(String title,List<String> rows,java.util.function.IntConsumer action){LinearLayout b=column();Dialog d=dialog(title,b);for(int i=0;i<rows.size();i++){final int n=i;add(b,action(rows.get(i),()->{d.dismiss();action.accept(n);}));}show(d);}
}
