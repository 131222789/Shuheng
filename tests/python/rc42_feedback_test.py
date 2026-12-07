"""Audit explicit success removal and execute the new progress/notice code using UI-shaped fixtures.
No claims about actual Android rendering or event delivery.
"""
from pathlib import Path
import subprocess,tempfile,re
root=Path(__file__).resolve().parents[2];j=root/'app/src/main/java/org/calibreport/probe';ui=(j/'UiStyle.java').read_text();main=(j/'MainActivity.java').read_text();pdf=(j/'PdfReaderView.java').read_text();exp=(j/'QuoteExportController.java').read_text()
for path in j.rglob('*.java'):
 s=path.read_text();assert not re.search(r'\bToast\.makeText\(|\bProgressDialog\b|\.setError\(',s),path
assert 'if(residual)imageToast("已转为引用，但内部副本未能删除")' in main
assert 'if(!ok) shelfUi().dialog().setTitle("操作未完成")' in main
assert 'if(success&&save)return' in main and 'backupFinished(d,null,null)' in main
assert '"部分恢复"' in main and '"恢复完成"' in main and '"文件夹导入完成"' in main
assert 'if(result!=null)imageToast(result)' in main
assert '"保存图片失败："' in main and '"引文文件写入失败，目标可能不完整："' in exp
assert 'textProgress=ui().taskProgress(message,true,()->{if(generation==textGeneration)cancelText();})' in pdf
assert 'if(alive())imageToast("已导出 ' not in exp
assert 'taskProgress(message,false,null)' in main
assert 'new AlertDialog.Builder(activity)' not in (j/'LookupPanel.java').read_text()
methods=ui[ui.index('    private static final class NoticeState'):ui.index('    AlertDialog.Builder dialog()')]
for name in ('android.app.Activity','android.os.Looper','android.view.Window','android.R.attr','android.R.color'):
 methods=methods.replace(name,name.split('.')[-1])
# Android-shaped classes only for the changed production methods; intentional minimal model.
stub=r'''import java.util.*;import java.util.function.*;
class UiStyle {
 static class attr{static int progressBarStyleHorizontal=1;}static class color{static int transparent=0;}
 static class Looper{static Looper main=new Looper();static Looper myLooper(){return main;}static Looper getMainLooper(){return main;}}
 static class Context{Resources getResources(){return new Resources();}}
 static class Activity extends Context{boolean finishing,destroyed;boolean isFinishing(){return finishing;}boolean isDestroyed(){return destroyed;}void runOnUiThread(Runnable r){r.run();}}
 static class Resources{Metrics getDisplayMetrics(){return new Metrics();}}static class Metrics{int widthPixels=720;}
 static class Window{static int FEATURE_NO_TITLE=1;int width;void setBackgroundDrawableResource(int n){}void setDimAmount(float f){}void setLayout(int w,int h){width=w;}}
 static class Dialog{boolean showing,cancellable,outside;int dismisses;Consumer<Dialog> cancelListener,dismissListener;Window window=new Window();Dialog(Context c){}void requestWindowFeature(int i){}void setContentView(View v){}void setCancelable(boolean b){cancellable=b;}void setCanceledOnTouchOutside(boolean b){outside=b;}void setOnCancelListener(Consumer<Dialog> l){cancelListener=l;}void setOnDismissListener(Consumer<Dialog> l){dismissListener=l;}public void show(){showing=true;}void dismiss(){if(!showing)return;showing=false;dismisses++;if(dismissListener!=null)dismissListener.accept(this);}void cancel(){if(showing&&cancellable){dismiss();if(cancelListener!=null)cancelListener.accept(this);}}boolean isShowing(){return showing;}Window getWindow(){return window;}}
 static class AlertDialog extends Dialog{String message;AlertDialog(){super(null);}void setMessage(CharSequence s){message=s.toString();}static class Builder{AlertDialog d=new AlertDialog();Builder setTitle(CharSequence s){return this;}Builder setMessage(CharSequence s){d.setMessage(s);return this;}Builder setPositiveButton(CharSequence s,Object o){return this;}AlertDialog create(){return d;}}}
 static class View{static final int ACCESSIBILITY_LIVE_REGION_POLITE=1;void setAccessibilityLiveRegion(int i){}}
 static class TextView extends View{String text;TextView(Context c){}void setText(CharSequence s){text=s.toString();}void setTextColor(int i){}void setTextSize(float f){}void setIncludeFontPadding(boolean b){}}
 static class EditText extends TextView{EditText(Context c){super(c);}boolean focused;boolean requestFocus(){focused=true;return true;}}
 static class Button extends TextView{Button(Context c){super(c);}void setOnClickListener(Consumer<View> l){}}
 static class LinearLayout extends View{static final int VERTICAL=1;LinearLayout(Context c){}static class LayoutParams{int topMargin,bottomMargin,gravity;LayoutParams(int w,int h){}}void setOrientation(int i){}void setPadding(int a,int b,int c,int d){}void setBackground(Object o){}void addView(View v,LayoutParams p){}}
 static class ProgressBar extends View{ProgressBar(Context c,Object o,int i){}void setIndeterminate(boolean b){}void setIndeterminateTintList(ColorStateList l){}}
 static class ColorStateList{static ColorStateList valueOf(int c){return new ColorStateList();}}static class Color{static final int TRANSPARENT=0;}static class Gravity{static final int END=1;}
 final Context context;int bg=1,fg=2;static int PANEL_RADIUS=14,TOUCH=44;UiStyle(Context c){context=c;}int dp(int x){return x;}static Object shape(Context c,int f,int r,int b){return null;}static void button(TextView v,int f,int t,int b){}AlertDialog.Builder dialog(){return new AlertDialog.Builder();}void styleDialog(Dialog d){}
 static void check(boolean b){if(!b)throw new AssertionError();}
'''
checks=r'''public static void main(String[] args){Activity a=new Activity();UiStyle u=new UiStyle(a);u.notice("错误一");NoticeState n=notices.get(a);AlertDialog d=n.dialog.get();check(d.showing);u.notice("错误一");check(notices.get(a)==n&&n.messages.size()==1);u.notice("错误二");check(d.message.contains("错误一")&&d.message.contains("错误二"));d.dismiss();check(!notices.containsKey(a));EditText input=new EditText(a);u.inputError(input,"请输入");check(input.focused);notices.get(a).dialog.get().dismiss();a.finishing=true;u.notice("不应出现");check(!notices.containsKey(a));a.finishing=false;
 int[] cancelled={0};TaskProgress p=u.taskProgress("正在读取",true,()->cancelled[0]++);check(p.showing&&p.cancellable&&!p.outside);p.setMessage("正在搜索 2 / 4");check(p.messageView.text.equals("正在搜索 2 / 4"));p.cancel();check(cancelled[0]==1&&!p.showing);TaskProgress q=u.taskProgress("正在保存",false,()->cancelled[0]++);check(!q.cancellable&&!q.outside&&q.showing);q.cancel();check(cancelled[0]==1&&q.showing);q.dismiss();check(!q.showing&&cancelled[0]==1);System.out.println("PASS notification dedup, field focus, lifecycle guard, progress update and cancellation (typed fixture)");}}
'''
with tempfile.TemporaryDirectory() as d:
 p=Path(d)/'UiStyle.java';p.write_text(stub+methods+checks,encoding='utf-8');subprocess.run(['javac','-encoding','UTF-8','-d',d,str(p)],check=True);subprocess.run(['java','-cp',d,'UiStyle'],check=True)
print('PASS native feedback audit and explicit success/error branching')
