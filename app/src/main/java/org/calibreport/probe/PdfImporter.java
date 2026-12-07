package org.calibreport.probe;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** PDF metadata adapter; the PDF itself is never passed into the Calibre HTML engine. */
final class PdfImporter {
    static Bitmap render(PdfRenderer r,int index,int maxSide)throws IOException{
        try(PdfRenderer.Page page=r.openPage(index)){
            int w=page.getWidth(),h=page.getHeight();if(w<=0||h<=0)throw new IOException("无效 PDF 页面尺寸");
            float scale=(float)maxSide/Math.max(w,h);int bw=Math.max(1,Math.round(w*scale)),bh=Math.max(1,Math.round(h*scale));
            Bitmap b=Bitmap.createBitmap(bw,bh,Bitmap.Config.ARGB_8888);
            try{b.eraseColor(Color.WHITE);Matrix m=new Matrix();m.setScale(scale,scale);page.render(b,null,m,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);return b;}catch(RuntimeException ex){b.recycle();throw ex;}
        }
    }
    static EpubImporter.Result parse(File f,String name)throws Exception{
        try(PdfSession session=PdfSession.open(f)){return parse(session,name);}
    }
    static EpubImporter.Result parse(PdfSession session,String name)throws Exception{
        String key=session.key,title=PdfSource.title(name);Map<String,EpubImporter.Resource> routes=new HashMap<>();
        try{PdfRenderer r=session.renderer;
            if(r.getPageCount()<1)throw new IOException("PDF 没有页面");
            Bitmap b=render(r,0,240);try{ByteArrayOutputStream out=new ByteArrayOutputStream();if(!b.compress(Bitmap.CompressFormat.JPEG,85,out))throw new IOException("无法生成 PDF 封面");routes.put("/book/pdf-cover.jpg",new EpubImporter.Resource("image/jpeg",out.toByteArray()));}finally{b.recycle();}
            JSONObject m=new JSONObject().put("book_format","PDF").put("raster_cover_name","pdf-cover.jpg").put("page_count",r.getPageCount());
            JSONObject meta=new JSONObject().put("title",title).put("authors",new JSONArray().put("未知作者"));
            routes.put("/manifest",new EpubImporter.Resource("application/json",new JSONArray().put(m).put(meta).toString().getBytes(StandardCharsets.UTF_8)));
        }catch(SecurityException ex){throw new IOException("暂不支持加密或需要密码的 PDF",ex);}
        return new EpubImporter.Result(routes,title,key);
    }
}
