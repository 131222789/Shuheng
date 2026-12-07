package org.calibreport.probe;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.concurrent.*;

/** Dedicated bounded thumbnail worker. All binding, invalidation and delivery are on the UI thread. */
final class CoverLoader {
    private final CoverCache cache=new CoverCache();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor executor=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(64),new ThreadPoolExecutor.DiscardOldestPolicy());
    private volatile long generation;
    private volatile boolean closed;
    void bind(ImageView view,File file){
        Object previous=view.getTag();if(previous instanceof Request){Request old=(Request)previous;old.cancelled=true;executor.remove(old);}
        view.setTag(null);
        Bitmap hit=cache.peek(file);
        if(hit!=null){view.setImageBitmap(hit);return;}
        view.setImageResource(android.R.drawable.ic_menu_agenda);
        if(closed||!file.isFile())return;
        Request req=new Request(view,file,generation);view.setTag(req);executor.execute(req);
    }
    private final class Request implements Runnable {
        final WeakReference<ImageView> target;final File file;final long epoch;volatile boolean cancelled;
        Request(ImageView view,File file,long epoch){target=new WeakReference<>(view);this.file=file;this.epoch=epoch;}
        public void run(){
            if(cancelled||closed||epoch!=generation||target.get()==null)return;
            Bitmap bitmap=cache.get(file);
            if(bitmap==null||cancelled||closed||epoch!=generation)return;
            ui.post(()->{ImageView view=target.get();if(!cancelled&&!closed&&epoch==generation&&view!=null&&view.getTag()==this){view.setImageBitmap(bitmap);view.setTag(null);}});
        }
    }
    void clear(){generation++;executor.getQueue().clear();cache.clear();ui.removeCallbacksAndMessages(null);}
    void close(){closed=true;clear();executor.shutdownNow();}
}
