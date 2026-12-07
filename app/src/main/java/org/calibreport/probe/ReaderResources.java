package org.calibreport.probe;

import android.content.Context;
import android.net.Uri;
import android.webkit.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import org.json.*;

/** WebView resource boundary. Each request receives an explicit document lease. */
final class ReaderResources {
    static final String HOST="appassets.androidplatform.net";
    static final String BACKUP_PAGE="/__library_backup__";
    private final Context context;
    private final ReaderFonts readerFonts;
    private final Consumer<String> log;
    private final Map<String,Route> routes=new HashMap<>();
    ReaderResources(Context context,ReaderFonts fonts,Consumer<String> log){this.context=context;this.readerFonts=fonts;this.log=log;}
    int size(){return routes.size();}
    private static class Route {
        final String mime, file;
        Route(String mime, String file) { this.mime=mime; this.file=file; }
    }
    void loadRoutes() throws Exception {
        try(InputStream in=context.getAssets().open("reader/routes.json"); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] b=new byte[4096]; int n; while((n=in.read(b))!=-1) out.write(b,0,n);
            JSONObject root=new JSONObject(out.toString("UTF-8"));
            Iterator<String> keys=root.keys();
            while(keys.hasNext()) { String k=keys.next(); JSONObject o=root.getJSONObject(k); String f=o.getString("file");
                if(!f.matches("[a-f0-9]{64}\\.bin")) throw new IOException("Invalid asset name");
                routes.put(k,new Route(o.getString("mime"),f)); }
        }
    }
    static boolean local(Uri uri) { return "https".equals(uri.getScheme()) && HOST.equals(uri.getHost()) && uri.getPort()==-1 && uri.getUserInfo()==null; }
    // Reader-created srcdoc frames are used for chapters and isolated footnotes.
    static boolean allowedReaderSubframe(Uri uri) { return local(uri)||"about:blank".equals(uri.toString())||"about:srcdoc".equals(uri.toString()); }
    private WebResourceResponse fail(int status,String reason) {
        return new WebResourceResponse("text/plain","UTF-8",status,reason,Collections.emptyMap(),new ByteArrayInputStream(reason.getBytes(StandardCharsets.UTF_8)));
    }
    static void configureReaderWeb(WebView view){
        WebSettings s=view.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSupportMultipleWindows(false);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setTextZoom(100);
        s.setBuiltInZoomControls(false);s.setDisplayZoomControls(false);
    }
    WebResourceResponse readerResponse(WebResourceRequest r,EpubImporter.Result current){
                Uri u=r.getUrl(); if(!local(u)) { if("https".equals(u.getScheme())||"http".equals(u.getScheme())) return fail(403,"Forbidden"); return null; }
                if(!"GET".equals(r.getMethod())) return fail(405,"Method Not Allowed");
                String path=u.getPath(); if(path==null||path.isEmpty())path="/";
                if("/".equals(path)||"/viewer.js".equals(path)||"/bridge.js".equals(path)||"/book/__index__".equals(path)||"/book/__popup__".equals(path))return fail(404,"Not Found");
                if("/__system_fonts__.js".equals(path))return readerFonts.fontCatalogResponse();
                if(path.startsWith("/__system_font__/"))return readerFonts.fontResource(path.substring("/__system_font__/".length()));
                if(BACKUP_PAGE.equals(path))return new WebResourceResponse("text/html","UTF-8",200,"OK",Collections.singletonMap("Cache-Control","no-store"),new ByteArrayInputStream("<!doctype html><html><head><meta charset=utf-8><title>书库备份</title></head><body></body></html>".getBytes(StandardCharsets.UTF_8)));
                if(current!=null){EpubImporter.Resource res=current.routes.get(path);if(res!=null){String enc=res.mime.startsWith("text/")||res.mime.equals("application/json")||res.mime.equals("application/xhtml+xml")?"UTF-8":null;Map<String,String> h=new HashMap<>();h.put("Cache-Control","no-store");h.put("X-Content-Type-Options","nosniff");try{return new WebResourceResponse(res.mime,enc,200,"OK",h,res.open());}catch(IOException ex){log.accept("EPUB cache read: "+ex);return fail(500,"Book Resource Error");}}if(path.startsWith("/book/")&&!path.equals("/book/__index__")&&!path.equals("/book/__popup__")){log.accept("Missing book resource: "+path);return fail(404,"Not Found");}}
                Route route=routes.get(path);
                if(route==null) {log.accept("404 "+path); return fail(404,"Not Found");}
                try { Map<String,String> headers=new HashMap<>(); headers.put("Cache-Control","no-store");
                    // Keep the same response type as the validated browser server.
                    String encoding=route.mime.startsWith("text/")||route.mime.equals("application/json")?"UTF-8":null;
                    return new WebResourceResponse(route.mime,encoding,200,"OK",headers,context.getAssets().open("reader/"+route.file));
                } catch(IOException e){log.accept("asset error "+path+" "+e);return fail(500,"Asset Error");}
    }
}
