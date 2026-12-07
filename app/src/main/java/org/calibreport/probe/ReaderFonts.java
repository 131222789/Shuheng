package org.calibreport.probe;

import android.content.Context;
import android.webkit.WebResourceResponse;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.json.*;

/** Platform font catalog and web font responses. */
final class ReaderFonts {
    private final Context context;
    private final Consumer<String> log;
    ReaderFonts(Context context,Consumer<String> log){this.context=context;this.log=log;}
    synchronized void invalidate(){systemFonts=null;}
    private volatile SystemFontCatalog systemFonts;
    private synchronized SystemFontCatalog systemFontCatalog(){
        if(systemFonts!=null)return systemFonts;
        Set<File> files=new HashSet<>();
        if(android.os.Build.VERSION.SDK_INT>=29){
            try{for(android.graphics.fonts.Font f:android.graphics.fonts.SystemFonts.getAvailableFonts()){File file=f.getFile();if(file!=null)files.add(file);}}catch(RuntimeException|LinkageError e){log.accept("System font API: "+e);}
        }
        // Older Android releases, and vendor variants with incomplete font APIs.
        for(String dir:new String[]{"/system/fonts","/product/fonts","/system_ext/fonts","/vendor/fonts","/odm/fonts"}){
            try{File[] list=new File(dir).listFiles(f->f.isFile()&&f.getName().toLowerCase(Locale.ROOT).matches(".*\\.(ttf|otf|ttc|otc)"));if(list!=null)Collections.addAll(files,list);}catch(SecurityException ignored){}
        }
        files.addAll(new ImportedFonts(new File(context.getFilesDir(),"imported-fonts")).files());
        systemFonts=SystemFontCatalog.readCached(files,context.getCacheDir());
        log.accept("Installed font families: "+systemFonts.families.size());return systemFonts;
    }
    WebResourceResponse fontCatalogResponse(){
        JSONArray rows = new JSONArray();
        try {
            Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            for (BundledFont font : BundledFont.values()) {
                JSONObject face = new JSONObject();
                face.put("id", font.id);
                face.put("weight", BundledFont.MIN_WEIGHT);
                face.put("maxWeight", BundledFont.MAX_WEIGHT);
                face.put("italic", false);
                JSONObject row = new JSONObject();
                row.put("name", font.name);
                row.put("faces", new JSONArray().put(face));
                rows.put(row);
                names.add(font.name);
            }
            for (Map.Entry<String, List<SystemFontCatalog.Face>> entry : systemFontCatalog().families.entrySet()) {
                if (!names.add(entry.getKey())) continue;
                JSONArray faces = new JSONArray();
                for (SystemFontCatalog.Face font : entry.getValue()) {
                    JSONObject face = new JSONObject();
                    face.put("id", font.id);
                    face.put("version", font.version());
                    face.put("weight", font.weight);
                    face.put("italic", font.italic);
                    faces.put(face);
                }
                JSONObject row = new JSONObject();
                row.put("name", entry.getKey());
                row.put("faces", faces);
                rows.put(row);
            }
        } catch (Exception e) {
            // A device catalog failure should still leave the bundled families available.
            log.accept("Font catalog error: " + e);
        }
        // Parse quoted JSON, not executable font metadata.
        String script = "window.portSystemFonts=JSON.parse(" + JSONObject.quote(rows.toString()) + ");";
        return new WebResourceResponse("application/javascript", "UTF-8", 200, "OK",
                Collections.singletonMap("Cache-Control", "no-store"),
                new ByteArrayInputStream(script.getBytes(StandardCharsets.UTF_8)));
    }
    void warm(){try{
        SystemFontCatalog.sweepCache(context.getCacheDir());
        SystemFontCatalog catalog=systemFontCatalog();
        String recent=context.getSharedPreferences("font-cache-v1",Context.MODE_PRIVATE).getString("recent", "");
        for(SystemFontCatalog.Face face:catalog.byId.values())if(face.index>=0&&face.version().equals(recent)){try(InputStream in=face.open(context.getCacheDir())){/* materialize once */}break;}
    }catch(IOException|RuntimeException e){log.accept("Font warmup: "+e);}}
    WebResourceResponse fontResource(String path){
        String[] parts=path.split("/",-1);String id=parts[0];
        if (!id.matches("[0-9]{1,6}")||parts.length>2||parts.length==2&&!parts[1].matches("[a-f0-9]{64}")) return fail(404, "Not Found");
        Map<String, String> headers = new HashMap<>();
        headers.put("X-Content-Type-Options", "nosniff");
        // Calibre loads fonts from its opaque-origin sandboxed reader iframe.
        headers.put("Access-Control-Allow-Origin", "*");
        try {
            BundledFont bundled = BundledFont.find(id);
            if (bundled != null && parts.length==1) {
                headers.put("Cache-Control", "public, max-age=31536000, immutable");
                return new WebResourceResponse("font/woff2", null, 200, "OK", headers,
                        context.getAssets().open(bundled.asset));
            }
            SystemFontCatalog.Face face = systemFontCatalog().byId.get(id);
            if (face == null) return fail(404, "Not Found");
            String version=face.version();if(parts.length==2&&!version.equals(parts[1]))return fail(404,"Font Changed");
            InputStream stream=face.open(context.getCacheDir());
            headers.put("Cache-Control", parts.length==2?"public, max-age=31536000, immutable":"no-store");
            if(face.index>=0)context.getSharedPreferences("font-cache-v1",Context.MODE_PRIVATE).edit().putString("recent",version).apply();
            return new WebResourceResponse(face.mime(), null, 200, "OK", headers, stream);
        } catch (IOException | RuntimeException e) {
            log.accept("Font load error: " + e);
            return fail(500, "Font Error");
        }
    }
    private static WebResourceResponse fail(int status,String reason) {
        return new WebResourceResponse("text/plain","UTF-8",status,reason,Collections.emptyMap(),new ByteArrayInputStream(reason.getBytes(StandardCharsets.UTF_8)));
    }
}
