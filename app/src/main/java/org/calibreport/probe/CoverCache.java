package org.calibreport.probe;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import java.io.File;

/** Thread-safe thumbnail cache. Bitmaps may still be held by visible rows: never recycle on eviction. */
final class CoverCache {
    private static final int LIMIT=8*1024*1024, MAX_SIDE=512;
    private final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(LIMIT){
        @Override protected int sizeOf(String key,Bitmap value){return value.getAllocationByteCount();}
    };
    private long generation;
    private static String key(File file){return file.getAbsolutePath()+"\n"+file.length()+":"+file.lastModified();}
    synchronized Bitmap peek(File file){return file.isFile()?cache.get(key(file)):null;}
    Bitmap get(File file){
        if(!file.isFile())return null;
        String key=key(file);final long epoch;
        synchronized(this){Bitmap existing=cache.get(key);if(existing!=null)return existing;epoch=generation;}
        try{
            BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(file.getPath(),options);
            if(options.outWidth<=0||options.outHeight<=0)return null;
            options.inSampleSize=1;
            while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>MAX_SIDE)options.inSampleSize*=2;
            options.inJustDecodeBounds=false;
            Bitmap result=BitmapFactory.decodeFile(file.getPath(),options);
            synchronized(this){if(result!=null&&generation==epoch&&file.isFile()&&key.equals(key(file)))cache.put(key,result);else if(generation!=epoch||!file.isFile()||!key.equals(key(file)))return null;}
            return result;
        }catch(OutOfMemoryError e){clear();return null;}
        catch(RuntimeException e){return null;}
    }
    synchronized void clear(){generation++;cache.evictAll();}
}
