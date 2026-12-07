package org.calibreport.probe;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;
import java.util.Locale;

/** Read-only private snapshot provider. Android enforces per-URI grants. */
public final class ImageShareProvider extends ContentProvider {
    static String extension(String mime){switch(mime){case "image/jpeg":return "jpg";case "image/png":return "png";case "image/gif":return "gif";case "image/webp":return "webp";case "image/bmp":return "bmp";case "image/avif":return "avif";default:return null;}}
    static String mime(String name){String ext=name.substring(name.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);switch(ext){case "jpg":return "image/jpeg";case "png":return "image/png";case "gif":return "image/gif";case "webp":return "image/webp";case "bmp":return "image/bmp";case "avif":return "image/avif";default:return null;}}
    @Override public boolean onCreate(){return true;}
    private File resolve(Uri uri)throws FileNotFoundException{
        List<String> parts=uri.getPathSegments();if(parts.size()!=1||!parts.get(0).matches("[a-f0-9]{32}\\.(jpg|png|gif|webp|bmp|avif)"))throw new FileNotFoundException();
        File f=new File(new File(getContext().getCacheDir(),"image-shares"),parts.get(0));if(!f.isFile())throw new FileNotFoundException();return f;
    }
    @Override public String getType(Uri uri){try{return mime(resolve(uri).getName());}catch(FileNotFoundException e){return null;}}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{if(!"r".equals(mode))throw new FileNotFoundException("Read only");return ParcelFileDescriptor.open(resolve(uri),ParcelFileDescriptor.MODE_READ_ONLY);}
    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort){
        String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;MatrixCursor cursor=new MatrixCursor(cols);try{File f=resolve(uri);Object[] row=new Object[cols.length];for(int i=0;i<cols.length;i++){if(OpenableColumns.DISPLAY_NAME.equals(cols[i]))row[i]="书衡图片."+f.getName().substring(f.getName().lastIndexOf('.')+1);else if(OpenableColumns.SIZE.equals(cols[i]))row[i]=f.length();}cursor.addRow(row);}catch(FileNotFoundException ignored){}return cursor;
    }
    @Override public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues values,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String s,String[] a){throw new UnsupportedOperationException();}
}
