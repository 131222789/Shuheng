package org.calibreport.probe;

import android.content.ContentResolver;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.system.Os;
import android.system.OsConstants;
import java.io.*;

/** Worker-owned PDF session. A seekable SAF descriptor needs no private copy. */
final class PdfSession implements FixedPageSession, PdfTextDocument {
    final PdfRenderer renderer;
    final String key;
    private final File temporary;
    private boolean closed;
    private PdfSession(PdfRenderer r,String k,File t){renderer=r;key=k;temporary=t;}
    static PdfSession open(File file)throws Exception{return openFile(file,null);}
    private static PdfSession openFile(File file,File temporary)throws Exception {
        return fromDescriptor(ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY),temporary);
    }
    static PdfSession open(ContentResolver resolver,Uri uri,File cache)throws Exception {
        ParcelFileDescriptor fd=null;
        try{fd=resolver.openFileDescriptor(uri,"r");}catch(FileNotFoundException|UnsupportedOperationException ignored){}
        if(fd!=null){
            boolean seekable=false;
            try{Os.lseek(fd.getFileDescriptor(),0,OsConstants.SEEK_SET);seekable=true;}catch(android.system.ErrnoException ignored){}
            if(seekable)return fromDescriptor(fd,null);
            fd.close();
        }
        File temp=File.createTempFile("pdf-session-",".pdf",cache);boolean success=false;
        try{try(InputStream in=resolver.openInputStream(uri)){BookLibrary.copy(in,temp,"PDF");}PdfSession s=openFile(temp,temp);success=true;return s;}
        finally{if(!success)temp.delete();}
    }
    private static PdfSession fromDescriptor(ParcelFileDescriptor fd,File temporary)throws Exception {
        boolean handed=false;PdfRenderer r=null;
        try{
            long size=fd.getStatSize();if(size>BookLibrary.MAX_FILE)throw new IOException("PDF 文件超过 "+(BookLibrary.MAX_FILE/BookLimits.MIB)+" MiB");
            Os.lseek(fd.getFileDescriptor(),0,OsConstants.SEEK_SET);
            String key;
            try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.dup(fd.getFileDescriptor()))){key=PdfSource.key(in);}
            Os.lseek(fd.getFileDescriptor(),0,OsConstants.SEEK_SET);
            r=new PdfRenderer(fd);handed=true;
            if(r.getPageCount()<1)throw new IOException("PDF 没有页面");
            PdfSession result=new PdfSession(r,key,temporary);r=null;return result;
        }catch(SecurityException ex){throw new IOException("暂不支持加密或需要密码的 PDF",ex);}
        finally{if(r!=null)r.close();else if(!handed)fd.close();}
    }
    public String bookKey(){return key;}
    public int count(){return renderer.getPageCount();}
    public int[] size(int n){try(PdfRenderer.Page page=renderer.openPage(n)){return new int[]{page.getWidth(),page.getHeight()};}}
    public android.graphics.Bitmap render(int n,int maxSide)throws IOException{return PdfImporter.render(renderer,n,maxSide);}
    @Override public boolean supportsText(){return android.os.Build.VERSION.SDK_INT>=35;}
    @Override public String pageText(int n)throws IOException{
        if(!supportsText())throw new IOException("PDF 文字提取需要 Android 15 或更新版本");
        try(PdfRenderer.Page page=renderer.openPage(n)){return TextApi35.read(page);}
    }
    @Override public PdfTextSelection selectText(int n,float x,float y,PdfTextSelection anchor,boolean movingStart)throws IOException{
        if(!supportsText())throw new IOException("PDF 正文选词需要 Android 15 或更新版本");
        try(PdfRenderer.Page page=renderer.openPage(n)){return TextApi35.select(page,n,x,y,anchor,movingStart);}
    }
    @Override public java.util.List<PdfTextSelection.Box> searchBoxes(LibraryTextIndex.Hit hit)throws IOException{
        if(!supportsText())return java.util.Collections.emptyList();try(PdfRenderer.Page page=renderer.openPage(hit.section)){return TextApi35.searchBoxes(page,hit);}
    }
    // Keep newer Android classes isolated from the API 26 execution path.
    private static final class TextApi35 {
        static java.util.List<PdfTextSelection.Box> searchBoxes(PdfRenderer.Page page,LibraryTextIndex.Hit hit)throws IOException{
            String raw=read(page);if(!TextAnchor.matches(raw,hit.offset,hit.text))return java.util.Collections.emptyList();
            java.util.List<android.graphics.pdf.models.PageMatchBounds> matches=page.searchText(hit.text);java.util.List<Integer> offsets=new java.util.ArrayList<>();java.util.regex.Matcher m=java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(hit.text),java.util.regex.Pattern.CASE_INSENSITIVE|java.util.regex.Pattern.UNICODE_CASE).matcher(raw);while(m.find())offsets.add(m.start());
            if(matches==null||matches.size()!=offsets.size())return java.util.Collections.emptyList();java.util.Set<Integer> nativeOffsets=new java.util.HashSet<>();android.graphics.pdf.models.PageMatchBounds chosen=null;for(android.graphics.pdf.models.PageMatchBounds match:matches){int index=match.getTextStartIndex();nativeOffsets.add(index);if(index==hit.offset)chosen=match;}if(chosen==null||!nativeOffsets.equals(new java.util.HashSet<>(offsets)))return java.util.Collections.emptyList();
            java.util.List<PdfTextSelection.Box> boxes=new java.util.ArrayList<>();int w=page.getWidth(),h=page.getHeight();if(w<=0||h<=0)return boxes;for(android.graphics.RectF rect:chosen.getBounds()){float l=PdfTextSelection.clamp(rect.left/w),t=PdfTextSelection.clamp(rect.top/h),r=PdfTextSelection.clamp(rect.right/w),b=PdfTextSelection.clamp(rect.bottom/h);if(l<r&&t<b){if(boxes.size()>=PdfTextSelection.MAX_RECTS)return java.util.Collections.emptyList();boxes.add(new PdfTextSelection.Box(l,t,r,b));}}return boxes;
        }
        static PdfTextSelection select(PdfRenderer.Page page,int n,float x,float y,PdfTextSelection anchor,boolean movingStart)throws IOException{
            int w=page.getWidth(),h=page.getHeight();if(w<=0||h<=0)return null;
            android.graphics.pdf.models.selection.SelectionBoundary moving=new android.graphics.pdf.models.selection.SelectionBoundary(new android.graphics.Point(Math.min(w-1,Math.round(PdfTextSelection.clamp(x)*w)),Math.min(h-1,Math.round(PdfTextSelection.clamp(y)*h))));
            if(anchor!=null&&anchor.page!=n)throw new IOException("选区页码不匹配");
            android.graphics.pdf.models.selection.SelectionBoundary fixed=moving,pointFixed=moving;
            if(anchor!=null){
                float fx=movingStart?anchor.ex:anchor.sx,fy=movingStart?anchor.ey:anchor.sy;
                pointFixed=new android.graphics.pdf.models.selection.SelectionBoundary(new android.graphics.Point(Math.min(w-1,Math.round(fx*w)),Math.min(h-1,Math.round(fy*h))));
                int index=movingStart?anchor.stop:anchor.start;
                fixed=index>=0?new android.graphics.pdf.models.selection.SelectionBoundary(index):pointFixed;
            }
            android.graphics.pdf.models.selection.PageSelection selected;
            try{selected=page.selectContent(movingStart?moving:fixed,movingStart?fixed:moving);}
            catch(RuntimeException e){if(fixed==pointFixed)throw e;selected=page.selectContent(movingStart?moving:pointFixed,movingStart?pointFixed:moving);}
            if(selected==null&&fixed!=pointFixed)selected=page.selectContent(movingStart?moving:pointFixed,movingStart?pointFixed:moving);
            if(selected==null)return null;
            StringBuilder text=new StringBuilder();java.util.List<PdfTextSelection.Box> boxes=new java.util.ArrayList<>();
            for(android.graphics.pdf.content.PdfPageTextContent item:selected.getSelectedTextContents()){
                String value=item.getText();if(value==null||value.isEmpty())continue;
                if((long)text.length()+value.length()+1>PdfTextSelection.MAX_TEXT)throw new IOException("选区文字过长");
                if(text.length()>0)text.append('\n');text.append(value);
                if(item.getBounds()==null)continue;
                for(android.graphics.RectF r:item.getBounds()){
                    if(r==null||!Float.isFinite(r.left)||!Float.isFinite(r.top)||!Float.isFinite(r.right)||!Float.isFinite(r.bottom))continue;
                    float l=PdfTextSelection.clamp(r.left/w),t=PdfTextSelection.clamp(r.top/h),rr=PdfTextSelection.clamp(r.right/w),b=PdfTextSelection.clamp(r.bottom/h);
                    if(l>=rr||t>=b)continue;if(boxes.size()>=PdfTextSelection.MAX_RECTS)throw new IOException("选区过大");boxes.add(new PdfTextSelection.Box(l,t,rr,b));
                }
            }
            if(boxes.isEmpty()||text.toString().trim().isEmpty())return null;
            // A long press in a margin must not select the nearest unrelated word.
            if(anchor==null){boolean near=false;for(PdfTextSelection.Box b:boxes)if(x>=b.l-5f/w&&x<=b.r+5f/w&&y>=b.t-5f/h&&y<=b.b+5f/h){near=true;break;}if(!near)return null;}
            android.graphics.pdf.models.selection.SelectionBoundary a=selected.getStart(),b=selected.getStop();
            if(a!=null&&b!=null&&a.getIndex()>=0&&b.getIndex()>=0&&a.getIndex()>b.getIndex()){android.graphics.pdf.models.selection.SelectionBoundary tmp=a;a=b;b=tmp;}
            int start=a==null?-1:a.getIndex(),stop=b==null?-1:b.getIndex();
            if(!PdfTextSelection.validRange(start,stop)){start=-1;stop=-1;}
            android.graphics.Point ap=a==null?null:a.getPoint(),bp=b==null?null:b.getPoint();PdfTextSelection.Box first=boxes.get(0),last=boxes.get(boxes.size()-1);
            return new PdfTextSelection(n,start,stop,text.toString(),ap==null?first.l:PdfTextSelection.clamp(ap.x/(float)w),ap==null?first.b:PdfTextSelection.clamp(ap.y/(float)h),bp==null?last.r:PdfTextSelection.clamp(bp.x/(float)w),bp==null?last.b:PdfTextSelection.clamp(bp.y/(float)h),boxes);
        }
        static String read(PdfRenderer.Page page)throws IOException{
            StringBuilder result=new StringBuilder();
            for(android.graphics.pdf.content.PdfPageTextContent item:page.getTextContents()){
                String text=item.getText();if(text==null||text.isEmpty())continue;
                if((long)result.length()+text.length()+1>FixedTextSearch.MAX_PAGE_CHARS)throw new IOException("本页文字超过安全上限");
                if(result.length()>0)result.append('\n');result.append(text);
            }
            return result.toString();
        }
    }
    @Override public void close(){if(closed)return;closed=true;try{renderer.close();}finally{if(temporary!=null)temporary.delete();}}
}
