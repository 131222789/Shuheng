package org.calibreport.probe;

import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.json.*;

/** Metadata enrichment and thumbnail generation, independent of the library view. */
final class BookMetadata {
    private final BookLibrary library;
    private final Consumer<String> log;
    BookMetadata(BookLibrary library,Consumer<String> log){this.library=library;this.log=log;}
    private android.graphics.Bitmap decodeResource(EpubImporter.Resource r,android.graphics.BitmapFactory.Options opts){try(InputStream in=r.open()){return android.graphics.BitmapFactory.decodeStream(in,null,opts);}catch(IOException e){log.accept("Cover resource: "+e);return null;}}
    private byte[] thumbnail(EpubImporter.Resource resource){
        if(resource==null||!resource.mime.startsWith("image/"))return null;
        android.graphics.BitmapFactory.Options opts=new android.graphics.BitmapFactory.Options();opts.inJustDecodeBounds=true;decodeResource(resource,opts);
        if(opts.outWidth<=0||opts.outHeight<=0)return null;opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>512)opts.inSampleSize*=2;opts.inJustDecodeBounds=false;
        android.graphics.Bitmap original=null,scaled=null;try{original=decodeResource(resource,opts);if(original==null)return null;float scale=Math.min(1f,Math.min(160f/original.getWidth(),240f/original.getHeight()));scaled=android.graphics.Bitmap.createScaledBitmap(original,Math.max(1,Math.round(original.getWidth()*scale)),Math.max(1,Math.round(original.getHeight()*scale)),true);ByteArrayOutputStream out=new ByteArrayOutputStream();return scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG,85,out)?out.toByteArray():null;}catch(RuntimeException ex){log.accept("Cover decode: "+ex);return null;}finally{if(scaled!=null&&scaled!=original)scaled.recycle();if(original!=null)original.recycle();}
    }
    void enrich(BookLibrary.Entry e,EpubImporter.Result book){
        if(e.enriched)return;try{JSONArray manifest=new JSONArray(new String(book.routes.get("/manifest").bytes,StandardCharsets.UTF_8));JSONObject m=manifest.getJSONObject(0),meta=manifest.getJSONObject(1);String cover=m.isNull("raster_cover_name")?"":m.optString("raster_cover_name","");JSONArray langs=meta.optJSONArray("languages");library.enrich(e,meta.optString("publisher",""),langs==null?"":langs.optString(0,""),meta.optString("publication_date",""),cover.isEmpty()?null:thumbnail(book.routes.get("/book/"+cover)));}catch(Exception ex){log.accept("Metadata enrichment: "+ex);}
    }
    static String author(EpubImporter.Result book)throws Exception{
        JSONArray data=new JSONArray(new String(book.routes.get("/manifest").bytes,StandardCharsets.UTF_8));JSONArray a=data.getJSONObject(1).optJSONArray("authors");
        List<String> names=new ArrayList<>();if(a!=null)for(int i=0;i<a.length();i++)names.add(a.optString(i));return names.isEmpty()?"未知作者":String.join("、",names);
    }
}
