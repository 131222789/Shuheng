"""Run actual thumbnail worker with deterministic Android-shaped fixtures, not device decoding."""
from pathlib import Path
import ast, tempfile, subprocess
root=Path(__file__).resolve().parents[2];j=root/'app/src/main/java/org/calibreport/probe'
old=ast.parse((Path(__file__).parent/'rc5_cover_cache_test.py').read_text())
files=ast.literal_eval(next(x.value for x in old.body if isinstance(x,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='files' for t in x.targets)))
files.pop('org/calibreport/probe/CoverTest.java')
files.update({
'android/graphics/Bitmap.java':'''package android.graphics; public class Bitmap {public final String path; Bitmap(String p){path=p;} public int getAllocationByteCount(){return 1024;}}''',
'android/graphics/BitmapFactory.java':'''package android.graphics; import java.util.concurrent.*;public class BitmapFactory {public static volatile CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);public static volatile boolean block=true;public static volatile Thread thread;public static class Options {public boolean inJustDecodeBounds;public int outWidth,outHeight,inSampleSize;}public static Bitmap decodeFile(String path,Options o){thread=Thread.currentThread();if(o.inJustDecodeBounds){if(block){entered.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}}o.outWidth=1024;o.outHeight=512;return null;}return new Bitmap(path);}}''',
'android/os/Looper.java':'package android.os; public class Looper {public static Looper getMainLooper(){return new Looper();}}',
'android/os/Handler.java':'''package android.os;import java.util.concurrent.*;public class Handler {public static final BlockingQueue<Runnable> queue=new LinkedBlockingQueue<>();public Handler(Looper l){}public boolean post(Runnable r){queue.add(r);return true;}public void removeCallbacksAndMessages(Object o){queue.clear();}}''',
'android/widget/ImageView.java':'''package android.widget;import android.graphics.Bitmap;public class ImageView {private Object tag;public Bitmap bitmap;public Object getTag(){return tag;}public void setTag(Object x){tag=x;}public void setImageBitmap(Bitmap b){bitmap=b;}public void setImageResource(int i){bitmap=null;}}''',
'android/R.java':'package android; public class R {public static class drawable {public static final int ic_menu_agenda=1;}}',
'org/calibreport/probe/CoverLoaderTest.java':'''package org.calibreport.probe;import android.graphics.*;import android.os.*;import android.widget.*;import java.io.*;import java.nio.file.*;import java.util.concurrent.*;
public class CoverLoaderTest{static int n;static void check(boolean ok){if(!ok)throw new AssertionError("check "+(n+1));n++;}static void drain()throws Exception{Runnable r=Handler.queue.poll(5,TimeUnit.SECONDS);check(r!=null);r.run();}
public static void main(String[] args)throws Exception{File a=new File(args[0],"a.jpg"),b=new File(args[0],"b.jpg");Files.write(a.toPath(),new byte[]{1});Files.write(b.toPath(),new byte[]{2});CoverLoader l=new CoverLoader();ImageView row=new ImageView();try{
l.bind(row,a);check(row.bitmap==null);check(BitmapFactory.entered.await(5,TimeUnit.SECONDS));check(BitmapFactory.thread!=Thread.currentThread());l.bind(row,b);BitmapFactory.block=false;BitmapFactory.release.countDown();drain();check(row.bitmap!=null&&row.bitmap.path.equals(b.getPath()));check(Handler.queue.isEmpty());
l.bind(row,b);check(row.bitmap!=null&&row.bitmap.path.equals(b.getPath()));l.bind(row,new File(args[0],"missing.jpg"));check(row.bitmap==null);
l.clear();BitmapFactory.entered=new CountDownLatch(1);BitmapFactory.release=new CountDownLatch(1);BitmapFactory.block=true;l.bind(row,a);check(BitmapFactory.entered.await(5,TimeUnit.SECONDS));l.clear();BitmapFactory.block=false;BitmapFactory.release.countDown();l.bind(row,b);drain();check(row.bitmap!=null&&row.bitmap.path.equals(b.getPath()));check(Handler.queue.isEmpty());
l.close();l.bind(row,a);check(row.bitmap==null);System.out.println("PASS "+n+" async cover checks: worker thread, recycled row, cache hit, missing file, clear and close");}finally{BitmapFactory.release.countDown();l.close();}}}'''
})
with tempfile.TemporaryDirectory() as d:
 d=Path(d)
 for name,code in files.items():
  p=d/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(code,encoding='utf-8')
 subprocess.run(['javac','-encoding','UTF-8','-d',str(d),*[str(d/k) for k in files],str(j/'CoverCache.java'),str(j/'CoverLoader.java')],check=True)
 subprocess.run(['java','-cp',str(d),'org.calibreport.probe.CoverLoaderTest',str(d)],check=True)
