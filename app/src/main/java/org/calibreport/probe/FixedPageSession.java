package org.calibreport.probe;
import android.graphics.Bitmap;
import java.io.IOException;
interface FixedPageSession extends AutoCloseable {
    String bookKey();int count();int[] size(int page)throws IOException;Bitmap render(int page,int maxSide)throws IOException;void close();
    default boolean supportsText(){return false;}
    default PdfTextSelection selectText(int page,float x,float y,PdfTextSelection anchor,boolean movingStart)throws IOException{throw new IOException("当前解码器不支持正文选词");}
    default java.util.List<PdfTextSelection.Box> searchBoxes(LibraryTextIndex.Hit hit)throws IOException{return java.util.Collections.emptyList();}
    default String pageText(int page)throws IOException{throw new IOException("当前解码器不支持文本提取");}
}
