package org.calibreport.probe;
import android.graphics.Bitmap;
import android.content.ContentResolver;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
/** Optional bundled DjVu decoder; all native calls occur on the existing serial reader worker. */
final class DjvuSession implements FixedPageSession {
    final AdapterCache work;final String key;final int pages;long handle;
    private DjvuSession(AdapterCache work,String key,long handle,int pages){this.work=work;this.key=key;this.handle=handle;this.pages=pages;}
    static DjvuSession open(InputStream in,File cache)throws Exception{
        if(!NativeFormats.DJVU)throw new IOException("DjVu 模块未安装，请使用包含 DjVuLibre 的原生构建");
        AdapterCache work=new AdapterCache(cache);long h=0;boolean ok=false;
        try{AdapterCache.Source src=work.source(in,"DJVU",ExtraFormats.limit("DJVU"));try(DataInputStream s=new DataInputStream(new FileInputStream(src.file))){byte[] head=new byte[16];s.readFully(head);if(!MobiImporter.magic(head,0,"AT&TFORM")||!(MobiImporter.magic(head,12,"DJVU")||MobiImporter.magic(head,12,"DJVM")))throw new IOException("无效 DjVu 文件头");}
            h=NativeFormats.openDjvu(src.file.getAbsolutePath());if(h==0)throw new IOException("DjVu 解码失败或非单文件文档");int n=NativeFormats.djvuCount(h);if(n<1||n>20000)throw new IOException("DjVu 页数超限");DjvuSession result=new DjvuSession(work,src.key,h,n);ok=true;return result;
        }finally{if(!ok){try{if(h!=0)NativeFormats.closeDjvu(h);}finally{work.close();}}}
    }
    static DjvuSession open(File file,File cache)throws Exception{try(InputStream in=new FileInputStream(file)){return open(in,cache);}}
    static DjvuSession open(ContentResolver resolver,Uri uri,File cache)throws Exception{try(InputStream in=resolver.openInputStream(uri)){if(in==null)throw new IOException("无法读取 DjVu");return open(in,cache);}}
    public String bookKey(){return key;}public int count(){return pages;}
    public synchronized int[] size(int page)throws IOException{if(handle==0||page<0||page>=pages)throw new IOException("DjVu 页码无效");int[] wh=NativeFormats.djvuSize(handle,page);if(wh==null||wh.length!=2||wh[0]<1||wh[1]<1||wh[0]>100000||wh[1]>100000||(long)wh[0]*wh[1]>120000000L)throw new IOException("DjVu 页面尺寸无效");return wh;}
    public synchronized Bitmap render(int page,int maxSide)throws IOException{if(maxSide<1)throw new IOException("DjVu 渲染尺寸无效");int[] wh=size(page);double scale=(double)Math.min(2400,maxSide)/Math.max(wh[0],wh[1]);int w=Math.max(1,(int)Math.round(wh[0]*scale)),h=Math.max(1,(int)Math.round(wh[1]*scale));int[] pixels=NativeFormats.djvuRender(handle,page,w,h);if(pixels==null||pixels.length!=w*h)throw new IOException("DjVu 页面解码失败");return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);}
    public synchronized void close(){if(handle==0)return;long h=handle;handle=0;try{NativeFormats.closeDjvu(h);}finally{work.close();}}
    static EpubImporter.Result inspect(InputStream in,String name,File cache)throws Exception{try(DjvuSession s=open(in,cache)){Map<String,EpubImporter.Resource> routes=new HashMap<>();Bitmap b=s.render(0,240);try{ByteArrayOutputStream out=new ByteArrayOutputStream();if(!b.compress(Bitmap.CompressFormat.JPEG,85,out))throw new IOException("无法生成 DjVu 封面");routes.put("/book/djvu-cover.jpg",new EpubImporter.Resource("image/jpeg",out.toByteArray()));}finally{b.recycle();}String title=ExtraFormats.base(name);JSONObject m=new JSONObject().put("book_format","DJVU").put("raster_cover_name","djvu-cover.jpg").put("page_count",s.count());JSONObject meta=new JSONObject().put("title",title).put("authors",new JSONArray().put("未知作者"));routes.put("/manifest",new EpubImporter.Resource("application/json",new JSONArray().put(m).put(meta).toString().getBytes(StandardCharsets.UTF_8)));return new EpubImporter.Result(routes,title,s.bookKey());}}
}
