package org.calibreport.probe;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.Selection;
import android.text.Spannable;
import android.view.ActionMode;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

/** Read-only passages use native selection ranges/handles, but app-owned copy actions. */
final class ReadOnlySelection {
    private ReadOnlySelection(){}
    static void install(TextView text,UiStyle ui){
        text.setTextIsSelectable(true);text.setCustomSelectionActionModeCallback(new ActionMode.Callback(){
            PopupWindow popup;
            private void dismiss(){if(popup!=null){popup.dismiss();popup=null;}}
            @Override public boolean onCreateActionMode(ActionMode mode,Menu menu){
                menu.clear();dismiss();
                LinearLayout bar=new LinearLayout(text.getContext());bar.setGravity(Gravity.CENTER);bar.setPadding(ui.dp(4),ui.dp(2),ui.dp(4),ui.dp(2));bar.setBackground(UiStyle.shape(text.getContext(),ui.bg,UiStyle.CONTROL_RADIUS,ui.line));
                Button copy=new Button(text.getContext()),all=new Button(text.getContext());copy.setText("复制");all.setText("全选");UiStyle.button(copy,ui.surface,ui.fg,0);UiStyle.button(all,ui.bg,ui.fg,0);bar.addView(copy,new LinearLayout.LayoutParams(ui.dp(72),ui.dp(44)));bar.addView(all,new LinearLayout.LayoutParams(ui.dp(72),ui.dp(44)));
                copy.setOnClickListener(v->{CharSequence content=text.getText();int a=text.getSelectionStart(),b=text.getSelectionEnd();if(a>=0&&b>=0&&a!=b&&Math.max(a,b)<=content.length()){ClipboardManager cb=(ClipboardManager)text.getContext().getSystemService(Context.CLIPBOARD_SERVICE);if(cb!=null)cb.setPrimaryClip(ClipData.newPlainText("书衡",content.subSequence(Math.min(a,b),Math.max(a,b)).toString()));}mode.finish();});
                all.setOnClickListener(v->{if(text.getText() instanceof Spannable)Selection.setSelection((Spannable)text.getText(),0,text.length());});
                popup=new PopupWindow(bar,-2,-2,false);popup.setTouchable(true);popup.setOutsideTouchable(false);popup.setElevation(ui.dp(4));
                final PopupWindow pending=popup;text.post(()->{if(popup==pending&&text.isShown()&&text.getWindowToken()!=null){try{pending.showAtLocation(text,Gravity.TOP|Gravity.CENTER_HORIZONTAL,0,ui.dp(56));}catch(RuntimeException ex){mode.finish();}}});return true;
            }
            @Override public boolean onPrepareActionMode(ActionMode mode,Menu menu){menu.clear();return true;}
            @Override public boolean onActionItemClicked(ActionMode mode,MenuItem item){return false;}
            @Override public void onDestroyActionMode(ActionMode mode){dismiss();}
        });
    }
}
