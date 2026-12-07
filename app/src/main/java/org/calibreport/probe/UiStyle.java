package org.calibreport.probe;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.*;

/** Shared native chrome; never applied to a book page or a system picker. */
final class UiStyle {
    static final int SHELF_BG=0xfff5f0e6,SHELF_FG=0xff302c27;
    static final int CONTROL_RADIUS=8,PANEL_RADIUS=14,TOUCH=44;
    final Context context; final int bg,fg,line,field,surface,muted;
    UiStyle(Context c,int b,int f){context=c;bg=b;fg=f;line=mix(b,f,.28);field=mix(b,f,.045);surface=mix(b,f,.12);muted=mix(b,f,.74);}
    static int mix(int a,int b,double n){return Color.rgb((int)Math.round(Color.red(a)+(Color.red(b)-Color.red(a))*n),(int)Math.round(Color.green(a)+(Color.green(b)-Color.green(a))*n),(int)Math.round(Color.blue(a)+(Color.blue(b)-Color.blue(a))*n));}
    int dp(int n){return Math.round(n*context.getResources().getDisplayMetrics().density);}
    static GradientDrawable shape(Context c,int fill,int radius,int border){GradientDrawable g=new GradientDrawable();g.setColor(fill);g.setCornerRadius(radius*c.getResources().getDisplayMetrics().density);if(border!=0)g.setStroke(Math.max(1,Math.round(c.getResources().getDisplayMetrics().density)),border);return g;}
    static RippleDrawable ripple(Context c,int fill,int ink,int border){return new RippleDrawable(ColorStateList.valueOf((ink&0x00ffffff)|0x22000000),shape(c,fill,CONTROL_RADIUS,border),shape(c,Color.WHITE,CONTROL_RADIUS,0));}
    static void button(TextView v,int fill,int ink,int border){
        v.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},new int[]{(ink&0xffffff)|0x66000000,ink}));
        // Keep hit targets large; the visible outlined surface is more compact.
        int densityPad=Math.round(4*v.getResources().getDisplayMetrics().density);
        android.graphics.drawable.Drawable background=ripple(v.getContext(),fill,ink,border);
        v.setBackground(border==0?background:new InsetDrawable(background,densityPad,densityPad,densityPad,densityPad));
        v.setMinHeight(Math.round(TOUCH*v.getResources().getDisplayMetrics().density));v.setGravity(Gravity.CENTER);v.setIncludeFontPadding(false);
        if(v instanceof Button){((Button)v).setAllCaps(false);v.setStateListAnimator(null);v.setMinWidth(0);v.setMinimumWidth(0);v.setPadding(densityPad*2,0,densityPad*2,0);}
    }
    static void centerIcon(TextView v,android.graphics.drawable.Drawable icon){
        android.graphics.drawable.Drawable base=v.getBackground();
        if(base==null)base=new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT);
        android.graphics.drawable.LayerDrawable layers=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base,icon});
        layers.setLayerSize(1,icon.getIntrinsicWidth(),icon.getIntrinsicHeight());layers.setLayerGravity(1,Gravity.CENTER);
        v.setCompoundDrawables(null,null,null,null);v.setBackground(layers);
    }
    void input(EditText v){v.setTextColor(fg);v.setHintTextColor(muted);v.setBackground(shape(context,field,CONTROL_RADIUS,line));v.setPadding(dp(12),dp(8),dp(12),dp(8));v.setMinHeight(dp(TOUCH));v.setTextSize(15);v.setIncludeFontPadding(false);v.setHighlightColor(surface);}
    void styleDialog(Dialog d){if(d.getWindow()==null)return;d.getWindow().setBackgroundDrawable(new InsetDrawable(shape(context,bg,PANEL_RADIUS,0),dp(8)));d.getWindow().setDimAmount(.32f);styleTree(d.getWindow().getDecorView());if(d instanceof AlertDialog){AlertDialog a=(AlertDialog)d;for(int id:new int[]{AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL}){Button b=a.getButton(id);if(b!=null){b.setTextSize(14);button(b,id==AlertDialog.BUTTON_POSITIVE?surface:Color.TRANSPARENT,fg,0);}}ListView list=a.getListView();if(list!=null){list.setDivider(new android.graphics.drawable.ColorDrawable(line));list.setDividerHeight(dp(1));list.setSelector(ripple(context,Color.TRANSPARENT,fg,0));list.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{for(int i=0;i<list.getChildCount();i++)styleTree(list.getChildAt(i));});list.setOnScrollListener(new AbsListView.OnScrollListener(){public void onScrollStateChanged(AbsListView v,int state){}public void onScroll(AbsListView v,int first,int visible,int total){for(int i=0;i<v.getChildCount();i++)styleTree(v.getChildAt(i));}});}}}

    private void styleTree(View v){if(v instanceof EditText)input((EditText)v);else if(v instanceof TextView){TextView t=(TextView)v;t.setTextColor(fg);t.setIncludeFontPadding(false);if(t instanceof CheckedTextView)((CheckedTextView)t).setCheckMarkTintList(ColorStateList.valueOf(fg));if(t instanceof CompoundButton)((CompoundButton)t).setButtonTintList(ColorStateList.valueOf(fg));}if(v instanceof ProgressBar){((ProgressBar)v).setIndeterminateTintList(ColorStateList.valueOf(fg));((ProgressBar)v).setProgressTintList(ColorStateList.valueOf(fg));}if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)styleTree(g.getChildAt(i));}}
    // Only actionable messages reach this channel; routine success is silent at the call site.
    // Use an app-themed window rather than an OS toast (which can show the app icon).
    private static final class NoticeState {
        final java.lang.ref.WeakReference<AlertDialog> dialog;
        final java.util.LinkedHashSet<String> messages=new java.util.LinkedHashSet<>();
        NoticeState(AlertDialog d,String message){dialog=new java.lang.ref.WeakReference<>(d);messages.add(message);}
    }
    private static final java.util.WeakHashMap<android.app.Activity,NoticeState> notices=new java.util.WeakHashMap<>();
    void notice(String message){
        if(!(context instanceof android.app.Activity))return;
        android.app.Activity owner=(android.app.Activity)context;
        if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper()){owner.runOnUiThread(()->notice(message));return;}
        if(owner.isFinishing()||owner.isDestroyed())return;
        String text=message==null||message.trim().isEmpty()?"操作未完成，请重试":message;
        NoticeState ref=notices.get(owner);
        AlertDialog active=ref==null?null:ref.dialog.get();
        if(active!=null&&active.isShowing()){if(ref.messages.size()<8&&ref.messages.add(text))active.setMessage(String.join("\n\n",ref.messages));return;}
        AlertDialog d=dialog().setTitle("提示").setMessage(text).setPositiveButton("关闭",null).create();
        d.setOnDismissListener(x->{NoticeState current=notices.get(owner);if(current!=null&&current.dialog.get()==d)notices.remove(owner);});
        d.show();styleDialog(d);notices.put(owner,new NoticeState(d,text));
    }
    void inputError(EditText input,String message){input.requestFocus();notice(message);}
    // A compact app-owned progress surface. Cancel is offered only for operations
    // with an existing cancellation handler; tapping outside never cancels work.
    static final class TaskProgress extends Dialog {
        private final UiStyle ui;
        private final TextView messageView;
        TaskProgress(UiStyle ui,String message,boolean cancellable,Runnable onCancel){
            super(ui.context);this.ui=ui;
            requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
            LinearLayout body=new LinearLayout(ui.context);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(ui.dp(20),ui.dp(18),ui.dp(20),ui.dp(12));
            body.setBackground(shape(ui.context,ui.bg,PANEL_RADIUS,0));
            messageView=new TextView(ui.context);messageView.setTextColor(ui.fg);messageView.setTextSize(15);messageView.setIncludeFontPadding(false);messageView.setText(message);messageView.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            body.addView(messageView,new LinearLayout.LayoutParams(-1,-2));
            ProgressBar indicator=new ProgressBar(ui.context,null,android.R.attr.progressBarStyleHorizontal);indicator.setIndeterminate(true);indicator.setIndeterminateTintList(ColorStateList.valueOf(ui.fg));
            LinearLayout.LayoutParams bar=new LinearLayout.LayoutParams(-1,ui.dp(8));bar.topMargin=ui.dp(16);bar.bottomMargin=ui.dp(8);body.addView(indicator,bar);
            if(cancellable){Button cancel=new Button(ui.context);cancel.setText("取消");button(cancel,Color.TRANSPARENT,ui.fg,0);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,ui.dp(TOUCH));p.gravity=Gravity.END;body.addView(cancel,p);cancel.setOnClickListener(v->cancel());}
            setContentView(body);setCancelable(cancellable);setCanceledOnTouchOutside(false);if(cancellable&&onCancel!=null)setOnCancelListener(d->onCancel.run());
        }
        void setMessage(String message){messageView.setText(message);}
        @Override public void show(){super.show();android.view.Window w=getWindow();if(w!=null){w.setBackgroundDrawableResource(android.R.color.transparent);w.setDimAmount(.32f);w.setLayout(Math.min(ui.context.getResources().getDisplayMetrics().widthPixels-ui.dp(32),ui.dp(400)),-2);}}
    }
    TaskProgress taskProgress(String message,boolean cancellable,Runnable onCancel){TaskProgress d=new TaskProgress(this,message,cancellable,onCancel);d.show();return d;}
    AlertDialog.Builder dialog(){return new AlertDialog.Builder(context,Color.red(bg)+Color.green(bg)+Color.blue(bg)<384?R.style.ShuhengDialogDark:R.style.ShuhengDialog){@Override public AlertDialog show(){AlertDialog d=super.show();styleDialog(d);return d;}};}
}
